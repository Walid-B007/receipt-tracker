# Receipt Tracker (Android)

A native Android grocery receipt tracker built with **Kotlin**, **Jetpack Compose (Material 3)**, **Google ML Kit Document Scanner**, **On-Device Offline AI (ML Kit Text Recognition + LiteRT-LM Local LLM)**, optional **Gemini Vision** cloud mode, and **Room (SQLite)** local storage.

## How It Works

```text
ML Kit Document Scanner (on-device crop, deskew, multi-page capture)
        │
        ▼
Local Optimized JPEG Storage (context.filesDir/receipts)
        │
        ├──► [Default] On-Device Offline Pipeline:
        │       ML Kit Text Recognition v2 (full-res OCR + row alignment)
        │               │
        │               ▼
        │       LiteRT-LM Local Text LLM (Qwen3 4B / Qwen2.5 1.5B / imported .litertlm)
        │
        └──► [Optional] Cloud Gemini Vision REST API
        │
        ▼
Shared ReceiptJsonParser (strips <think>/fences, recovers cut-off JSON, normalizes numbers and dates)
        │
        ▼
Deterministic Math Reconciliation (items - discounts + tax ≈ total, or tax already included)
        │
        ▼
Review & Edit Screen ──► Room SQLite ──► Insights Charts & CSV/JSON Export
```

## Features

- **100% Offline On-Device Extraction (Default):** Pairs bundled **ML Kit Text Recognition v2 (Latin)** with **LiteRT-LM** (`litertlm-android:0.21.0`) running locally on your phone (OpenCL GPU acceleration with automatic CPU fallback).
  - **One-tap model download** in **Settings** (`Qwen3 4B INT4` ~2.3 GB recommended for flagship devices like Galaxy S26 Ultra, or `Qwen2.5 1.5B Q8` ~1.6 GB). An interrupted download resumes where it stopped.
  - **Import any `.litertlm` model** from device storage via file picker (e.g., `Gemma 4 E4B/E2B` or other LiteRT-LM community builds).
- **Optional Cloud Gemini Vision Mode:** Switch anytime in **Settings → How receipts are read** to use `gemini-3.8-flash` or `gemini-3.5-flash-lite` with your own API key. A stored 2.5 model is moved to its replacement automatically.
- **Multi-page receipt scanning:** Uses Google ML Kit Document Scanner (`play-services-mlkit-document-scanner:16.0.0`) with gallery import, auto-cropping, and up to 5 pages per receipt.
- **Spatial OCR row alignment:** Reconstructs two-column receipt rows from bounding boxes so item names stay aligned with prices before entering the local LLM.
- **Deterministic math check:** Flags mismatches greater than `0.05` between `(items - discounts + tax)` and the receipt total, with a one-tap fix button. Receipts whose prices already include tax (VAT) balance too.
- **Amounts and dates as printed:** Reads `12,50` and `12.50`, `1.234,56` and `1,234.56`, and day-first or month-first dates.
- **100% local storage:** All receipts, line items, scanned images, and downloaded models stay on the device, and are excluded from Android cloud backup. Make a backup regularly and keep it somewhere else.
- **Item labels:** The same product is recognised across receipts and store spellings, with a category, type, pack size and price per kg, litre or piece. Corrections apply to old and new receipts; the receipts themselves stay as scanned.
- **Search & Insights:** Search across store names, items, and categories. Three tabs show your spending, prices compared between stores, and all items with what is likely needed again (a guess from how often you buy it). See spending by category, store, month and item, what changed, price changes with a history per item, which store was cheaper per kg or litre for the same variety, a forecast with an optional monthly budget, and receipts worth checking. Each currency is totalled separately.
- **Backup & restore:** Settings → Backup saves receipts, photos, item corrections, pack sizes and budget in one file. Restoring adds what is missing and never deletes. The file is not encrypted and never contains the API key.
- **Export:** Save receipts as **CSV** (Excel/Google Sheets) or **JSON** for other programs via Android's document picker (no storage permissions required). An export cannot be restored.

## Setup & Running in Android Studio

> **Note:** To build from the command line on Windows, see [HANDOVER.md](HANDOVER.md) for paths and commands. The steps below are for Android Studio.

1. **Install Android Studio** in a version that supports **Android Gradle Plugin 9.5** and **Android SDK 36**.
2. **Open this folder** (`Receipt Tracker`) in Android Studio and wait for Gradle sync to complete.
3. **Run the app** on an Android device (recommended — e.g., **Samsung Galaxy S26 Ultra**) or an emulator with **Google Play services** (API 26+).
   - *Note:* ML Kit Document Scanner requires a device with at least 1.7 GB RAM and Google Play services.
4. **First-time AI Setup** inside the app under **Settings**:
   - **On-Device Offline (default):** Tap **Download** on **Qwen3 4B (INT4)** (or **Import a .litertlm file**), wait for it to finish, and optionally tap **Test model**.
   - **Cloud Gemini Vision (optional):** Choose **Google Gemini** under **How receipts are read** and enter your API key from [Google AI Studio](https://aistudio.google.com/apikey) (or, for debug builds only, set `GEMINI_API_KEY=...` in untracked `local.properties`).

## Running Unit Tests

In Android Studio, right-click `app/src/test/java/com/receipttracker/app` and select **Run 'Tests in ...'**, or run from a terminal where JDK/Gradle are available:

```bash
./gradlew testDebugUnitTest
```

Included tests cover:
- `ReceiptReconcilerTest` (math tolerance, mismatches, date/empty warnings)
- `ReceiptExporterTest` (RFC 4180 CSV escaping, empty-item receipts, JSON envelope)
- `GeminiResponseParserTest` (candidate parsing, markdown fence stripping, category normalization, API error messages)
- `ReceiptJsonParserTest` (`<think>` stripping, prose/fence JSON extraction, negative clamping, blank item fallback)
- `ReceiptOcrLayoutFormatterTest` (two-column row alignment, distinct vertical rows, multi-page headers)
- `MoneyUtilsTest` and `ReceiptDatesTest` (decimal conventions, signs, ambiguous and impossible dates)
- `ProductCatalogTest` (store spellings, printed lines, pack sizes, item types, grouping, corrections and links)
- `SpendingInsightsTest` (separate currencies, empty months, period comparison, price changes, store comparison, forecast, duplicates)
- `TrackedItemsTest` (buying rhythm, order of the item list, pictures, chart colours)
- `BackupTest` (full round trip with photos, damaged and foreign files, what a restore adds or leaves alone)
- `ReceiptGroundingTest` (printed rows, and repairing a model answer that skipped or changed them)
- `SecurityTest` (scan folder boundary, malformed API keys, spreadsheet formulas, pinned model downloads)
- `PicturesTest` (which picture an item gets)
- `ReceiptFormTest` (blank totals, unsaved changes, search escaping, image scaling, model migration)

## Pictures

The pictures of groceries, stores and empty screens were made with Google Gemini (prompt and originals in `design/`). They are part of the app; nothing is loaded from the internet. Stores are shown as a shop front with a letter. Pictures with store logos are trademarks and not part of this repository; to use your own, add `store_aldi.webp`, `store_coles.webp`, `store_spudshed.webp` or `store_woolworths.webp` to `app/src/main/res/drawable-nodpi`.

The typeface is [Figtree](https://github.com/erikdkennedy/figtree) (SIL Open Font License, see `app/src/main/assets/licenses/figtree-ofl.txt`).

## Project Structure

- `app/src/main/java/com/receipttracker/app/data/model/` — `GroceryCategory`, `ReceiptExtractionModels`, `ReceiptJsonParser`, `MoneyUtils`, `ReceiptDates`, `ReceiptReconciler`, `ProductCatalog`, `ProductKind`, `PrintedLine`, `StoreNames`, `SpendingInsights`, `TrackedItems`, `PrintedReceiptParser`, `ReceiptGrounding`
- `app/src/main/java/com/receipttracker/app/data/local/` — Room database (`ReceiptDatabase`, `ReceiptDao`, `ProductLabelDao`, entities), `SettingsStore` (DataStore), `ApiKeyCipher` (Android Keystore), `ReceiptImageStorage`
- `app/src/main/java/com/receipttracker/app/data/ondevice/` — `ReceiptOcrLayoutFormatter`, `MlKitReceiptOcr`, `LocalModelCatalog`, `LocalModelManager`, `LocalLlmReceiptExtractor`
- `app/src/main/java/com/receipttracker/app/data/remote/` — `GeminiReceiptExtractor` & `GeminiResponseParser`
- `app/src/main/java/com/receipttracker/app/data/` — `ReceiptRepository`, `ReceiptExporter`, `BackupFile`, `ReceiptBackup`
- `app/src/main/java/com/receipttracker/app/ui/` — Material 3 theme, shared components, navigation, and screens (`receipts`, `review`, `detail`, `insights`, `settings`)
