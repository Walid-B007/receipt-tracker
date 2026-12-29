# Receipt Tracker (Android) — Project Plan

## 1. Project Overview & Goals

A native Android grocery receipt tracker built with **Kotlin**, **Jetpack Compose (Material 3)**, **Room (SQLite)**, **DataStore**, and **Google ML Kit Document Scanner**, designed to run **100% offline by default** on flagship Android hardware such as the **Samsung Galaxy S26 Ultra** (Snapdragon 8 Elite Gen 5, Adreno 840 GPU, upgraded Hexagon NPU, 12–16 GB LPDDR5X RAM).

### Core Design Goals
- **Offline & private by default:** Scanned receipt images, extracted items, local LLM models, and SQLite records remain on device with zero recurring API cost.
- **High digit/price accuracy:** Use full-resolution **ML Kit Text Recognition v2 (Latin)** OCR with spatial row alignment instead of downscaled vision-encoder pixels, then hand aligned text to a local text LLM for abbreviation expansion, deduplication, categorization, and JSON structuring.
- **Cloud optionality:** Keep **Cloud Gemini Vision** (`gemini-3.8-flash` / `gemini-3.5-flash-lite`) available as a toggle in **Settings**.
- **Deterministic safety net:** Always validate `(sum(items) - discounts + tax) ≈ total` (within `0.05`) and allow review/editing before saving.

---

## 2. Agreed Extraction Architecture

```mermaid
flowchart TD
    A["ML Kit Document Scanner\n(up to 5 pages, crop/deskew)"] --> B["Local JPEG Storage\n(context.filesDir/receipts)"]
    B --> C{"Extraction Mode\n(SettingsStore)"}
    C -->|"ON_DEVICE (Default)"| D["ML Kit Text Recognition v2\n(bundled Latin OCR + bounding boxes)"]
    D --> E["ReceiptOcrLayoutFormatter\n(2-column row alignment + page headers)"]
    E --> F["LiteRT-LM Local Text LLM\n(GPU OpenCL, CPU fallback)"]
    C -->|"CLOUD_GEMINI (Optional)"| G["Gemini Vision REST API\n(gemini-3.8-flash / 3.5-flash-lite)"]
    F --> H["ReceiptJsonParser\n(strip <think>/fences, balanced JSON)"]
    G --> H
    H --> I["ReceiptReconciler\n(deterministic math check, ±0.05)"]
    I --> J["Review & Edit Screen"]
    J --> K["Room SQLite\n(Receipts & Line Items)"]
    K --> L["Search, Insights Charts & CSV/JSON Export"]
```

### Stage-by-Stage Details

1. **Stage 1 — Document Capture & Local Image Storage**
   - Uses `com.google.android.gms:play-services-mlkit-document-scanner:16.0.0` (gallery import enabled, up to 5 pages per receipt, JPEG output).
   - Images are copied to app-private storage (`context.filesDir/receipts`) via `ReceiptImageStorage`.

2. **Stage 2A (Default) — On-Device Offline Pipeline**
   - **OCR Engine (`MlKitReceiptOcr`):** Bundled `com.google.mlkit:text-recognition:16.0.1` (English/Latin script, zero-network offline execution). Awaited with `suspendCancellableCoroutine` (no `kotlinx-coroutines-play-services` dependency required) and closed in `finally`.
   - **Spatial Row Alignment (`ReceiptOcrLayoutFormatter`):** Pure Kotlin formatter that groups OCR bounding boxes onto horizontal rows (`abs(lineCenterY - rowAvgCenterY) <= max(rowAvgHeight, lineHeight) * 0.55`), sorts fragments left-to-right, separates wide column gaps with `"    "`, and prefixes multi-page receipts with `--- PAGE X ---`. This preserves two-column item-to-price alignment for the text LLM.
   - **Local LLM Inference (`LocalLlmReceiptExtractor`):** Uses `com.google.ai.edge.litertlm:litertlm-android:0.21.0`.
     - Caches a single `Engine` instance behind a `Mutex` (keyed by model path and preferred backend) to avoid reloading multi-GB weights on every scan.
     - Configures `maxNumTokens = 4096`, `cacheDir = context.cacheDir/litertlm_cache`, and low-temperature sampling (`topK = 20`, `topP = 0.9`, `temperature = 0.1`).
     - Appends `/no_think` for `Qwen3` models to suppress long reasoning traces.
     - Streams output via `conversation.sendMessageStream(...)` and reports live progress updates to the Review screen.
   - **Hardware Acceleration:**
     - Defaults to `Backend.GPU()` using OpenCL on the Adreno 840 GPU.
     - Declares optional native libraries in `app/src/main/AndroidManifest.xml`:
       - `<uses-native-library android:name="libvndksupport.so" android:required="false" />`
       - `<uses-native-library android:name="libOpenCL.so" android:required="false" />`
     - Automatically falls back to `Backend.CPU()` if GPU initialization throws.
     - Handles `OutOfMemoryError` by unloading the cached engine and returning an actionable error message.

3. **Stage 2B (Optional) — Cloud Gemini Vision API**
   - Uses existing `GeminiReceiptExtractor` (`gemini-3.8-flash` or `gemini-3.5-flash-lite`) with structured JSON schema output and user-provided API key stored encrypted on the phone (or, in debug builds, an optional `GEMINI_API_KEY` in `local.properties`).

4. **Stage 3 — Shared Defensive JSON Normalization (`ReceiptJsonParser`)**
   - Used by both on-device and cloud extractors.
   - Strips `<think>...</think>` blocks (including unclosed `<think>` tags if truncated before `{`) and markdown code fences.
   - Extracts the outermost balanced `{ ... }` JSON object while respecting string literals and backslash escapes.
   - Normalizes store name, uppercase ISO currency (defaulting to configured currency/`USD`), non-negative `tax`/`discounts`/`total`, positive item `quantity`, fallback item `name`, and `GroceryCategory` enum values.

5. **Stage 4 — Reconciliation, Review & Persistence**
   - `ReceiptReconciler` verifies `sum(items) - discounts + tax ≈ total` (within `0.05`), or the same without tax when prices already include it, and surfaces warnings plus a one-tap **Use … as total** fix.
   - Users review/edit extracted data on `ReviewReceiptScreen`, then persist into Room SQLite (`ReceiptDatabase`).
   - Supports full-text search and RFC 4180 CSV / JSON export via Android's document picker.

6. **Stage 5 — Labels & Insights**
   - `ProductCatalog` groups the scanned lines into products and labels them; user corrections are stored in `product_labels`. Scanned receipts are never changed.
   - `SpendingInsights` works only on the catalog.

---

## 3. Local Model Management Strategy

- **Storage location:** App-private `context.filesDir/llm_models` (models are **never** bundled inside the APK).
- **One-tap in-app downloads** (`LocalModelCatalog` + `LocalModelManager`, ungated Hugging Face `litert-community` builds):
  | Preset | File Name | Approx. Size | Notes |
  | :--- | :--- | :--- | :--- |
  | **Qwen3 4B (INT4)** *(Recommended)* | `qwen3_4b_mixed_int4.litertlm` | ~2.3 GB | Best accuracy & JSON structure for 12 GB+ RAM phones (e.g. Galaxy S26 Ultra) |
  | **Qwen2.5 1.5B Instruct (Q8)** | `Qwen2.5-1.5B-Instruct_multi-prefill-seq_q8_ekv4096.litertlm` | ~1.6 GB | Smaller download and faster parsing for shorter receipts |
- **Safe transfers:** Downloads stream to a `.part` file with throttled `ModelTransferState` progress updates, support immediate cancellation, keep the `.part` file when the connection drops so the next try resumes it (HTTP Range), delete it on cancel, check free space first, and rename on completion.
- **File-picker import:** `ActivityResultContracts.OpenDocument` allows importing any user-supplied `.litertlm` model from device storage (e.g., **Gemma 4 E4B** / **Gemma 4 E2B** or newer community exports). Rejects non-`.litertlm` files and sanitizes filenames.
- **Deletion & cache cleanup:** Unloads the cached `Engine` before deletion, validates canonical paths stay inside `modelsDir`, clears stale LiteRT-LM cache files, and updates `installedModelsFlow` reactively so setup banners stay in sync.
- **Settings UI Controls:**
  - **How receipts are read:** `On this phone` vs. `Google Gemini`.
  - **AI model:** Installed models list (select/delete), **Test model**, preset downloads with live progress, **Cancel** and **Resume**, and **Import a .litertlm file**.
  - **Run the model on:** `GPU` vs. `CPU`.
  - **Cloud Gemini settings** (shown when Cloud mode is selected): API key input/save/test and model selector.
  - **Always available:** Default Currency chips and Export CSV / Export JSON buttons.

---

## 4. Implementation Status Checklist

### Completed in Workspace
- [x] Gradle dependencies updated (`gradle/libs.versions.toml`, `app/build.gradle.kts`) for `mlkit-text-recognition:16.0.1` and `litertlm-android:0.21.0`.
- [x] Build toolchain upgraded for `litertlm-android:0.21.0` (which ships Java 25 bytecode / Kotlin 2.4.0 metadata): **Gradle `9.6.0`**, **AGP `9.5.3`** (built-in Kotlin; removed `org.jetbrains.kotlin.android` and moved `jvmTarget` to top-level `kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }`), **Kotlin `2.4.10`**, **KSP `2.3.16`**, **Room `2.8.5`**, **Compose BOM `2025.08.00`**, and `compileSdk`/`targetSdk = 36`.
- [x] `gradle.properties` tuned (`-Xmx4096m -XX:MaxMetaspaceSize=1024m`, `org.gradle.parallel=true`, `org.gradle.caching=true`) to prevent GC thrashing in the OneDrive-synced workspace.
- [x] OpenCL native library declarations added to `app/src/main/AndroidManifest.xml`.
- [x] Shared robust JSON parser implemented (`data/model/ReceiptJsonParser.kt`) and wired into `GeminiReceiptExtractor.kt`; `ExtractionOutcome.Error` extended with `needsSetup`.
- [x] Spatial OCR row aligner (`data/ondevice/ReceiptOcrLayoutFormatter.kt`) and bundled ML Kit OCR wrapper (`data/ondevice/MlKitReceiptOcr.kt`) implemented.
- [x] Local model catalog (`data/ondevice/LocalModelCatalog.kt`), download/import manager (`data/ondevice/LocalModelManager.kt`), and LiteRT-LM extractor (`data/ondevice/LocalLlmReceiptExtractor.kt`) implemented.
- [x] `SettingsStore`, `AppContainer`, and `ReceiptRepository` wired for `ExtractionMode.ON_DEVICE` (default) and `ExtractionMode.CLOUD_GEMINI`.
- [x] `Receipts`, `Review`, and `Settings` ViewModels/Screens and navigation updated for live OCR/LLM progress, setup banners, model download/import/delete/test, and GPU/CPU toggle.
- [x] Runtime `FlowRow` `NoSuchMethodError` crash caught during emulator testing and fixed (`compose-bom = "2025.08.00"` + `debugImplementation(platform(libs.androidx.compose.bom))`), aligning compile and runtime `foundation-layout` on `1.9.0`.
- [x] Guarded `"Set total to ..."` quick-fix button in `ReviewReceiptScreen.kt` with `report.expectedTotalCents >= 0L` so entering discounts before line items does not suggest a negative grand total.
- [x] Unit tests added: `ReceiptJsonParserTest.kt` and `ReceiptOcrLayoutFormatterTest.kt`.
- [x] `README.md` updated to document the new offline-first architecture.

### Verified Locally (JDK 17 + Android SDK + Emulator)
- [x] Run `./gradlew testDebugUnitTest` to verify all unit tests (`ReceiptReconcilerTest`, `ReceiptExporterTest`, `GeminiResponseParserTest`, `ReceiptJsonParserTest`, `ReceiptOcrLayoutFormatterTest`) pass (**16/16 passed** after `compose-bom:2025.08.00` upgrade).
- [x] Run `./gradlew assembleDebug` to confirm compilation against resolved `litertlm-android:0.21.0` and `text-recognition:16.0.1` artifacts (**`app-debug.apk`, 122.8 MB**).
- [x] Emulator smoke & visual verification on `ReceiptTracker_API35` (`-gpu angle_indirect`): verified `Receipts` (empty + setup banner + Room persistence across reboot/reinstall), `Review Receipt`, `Edit Receipt`, live math reconciliation banner, `Add Item` dialog (**all 12 `FlowRow` category chips with zero crashes**), and `Receipt Details`.

### Version 1.1.0
- [x] Printed rows, prices, dates and totals are read from the OCR text by code (`PrintedReceiptParser`), and the model's answer is checked against them (`ReceiptGrounding`).
- [x] Resumable model downloads and a storage check before the engine starts.
- [x] Redesigned Receipts, Review, Details, Insights and Settings screens with complete light and dark themes.
- [x] Settings, Insights, export and scanner checked on the emulator; on-device reading checked with the real Qwen2.5 1.5B model.
- [x] Unit tests extended from 16 to 56.

### Version 1.1.1
- [x] Security review: one high, three medium and six low findings fixed (HANDOVER.md, section 8).
- [x] Release build for the phone, and unit tests extended to 60.

### Version 1.2.0
- [x] Item labels as a separate layer over the scanned receipts, with user corrections and links (HANDOVER.md, section 9).
- [x] New insights: price changes and history, cheaper elsewhere, top items, category changes, forecast and budget, receipts worth checking.
- [x] Unit tests extended to 82.

### Version 1.3.0
- [x] Stores are compared by variety and per kg, litre or piece; pack sizes missing on receipts can be entered once per item.
- [x] Unit tests extended to 87.

### Version 1.4.0
- [x] Backup and restore of receipts, photos, item corrections, pack sizes and budget in one file.
- [x] Unit tests extended to 95.

### Version 1.5.0
- [x] New design with pictures, store badges, a new app icon and Insights in three tabs: Spending, Prices and Items (HANDOVER.md, section 10).
- [x] Items show whether they are likely needed again, from how often they are bought.
- [x] Unit tests extended to 101.

### Version 1.6.0
- [x] Renewed design with the owner's own pictures of items and stores, a new typeface, highlighted totals, a larger category chart and an item shelf (HANDOVER.md, section 10).
- [x] Unit tests extended to 104.

### Later Ideas
- [ ] Savings and tax overview, shopping habits, restock reminders as notifications.

### Pending Manual / On-Device Verification
- [ ] Install the release APK on the **Samsung Galaxy S26 Ultra** (with Google Play services).
- [ ] Download **Qwen3 4B (INT4)** in **Settings** and tap **Test model** to see whether the GPU is used.
- [ ] Scan real multi-column and multi-page grocery receipts.
- [ ] Read one receipt with a real Gemini API key.

> See [HANDOVER.md](HANDOVER.md) for the full local Windows environment setup, verified dependency versions, complete troubleshooting log (10 resolved issues), and copy-paste command cheat sheet.
