# Receipt Tracker (Android) — Session Handover & Troubleshooting Log

> Companion document to [PROJECT_PLAN.md](PROJECT_PLAN.md) and [README.md](README.md).  
> Last updated: **2026-12-29**

---

## 1. Current State & Quick Start

**Version 1.6.0** (code 8) builds cleanly and passes **104/104 unit tests**. It adds item labels, the new insights, comparing by variety, backups (section 9) and the new design (section 10) to 1.1.1 (sections 7 and 8).

- **APK for the phone:** `app/build/outputs/apk/release/app-release.apk` (**~115 MB**). Do not put the debug APK on a phone with real receipts (section 8).
  - Contains native libraries for **`arm64-v8a`**, **`armeabi-v7a`**, **`x86`**, and **`x86_64`** (including `libLiteRt.so`, `libLiteRtClGlAccelerator.so`, `liblitert_jni.so`, `liblitertlm_jni.so`, and `libmlkit_google_ocr_pipeline.so`).
  - Ready for sideloading on a **Samsung Galaxy S26 Ultra** (`arm64-v8a`) via `adb install -r`.
- **Emulator AVD:** `ReceiptTracker_API35` is pre-created with the 1.6.0 release APK already installed.
  - Always launch with **`-gpu angle_indirect -cores 4`** on this laptop (see Troubleshooting #6).

---

## 2. Local Windows Development Environment

Everything is installed at **user scope** (no admin/UAC required):

| Component | Version / Details | Path |
| :--- | :--- | :--- |
| **JDK** | Eclipse Temurin OpenJDK `17.0.21.1+2` | `%LOCALAPPDATA%\Android\jdk-17` |
| **Android SDK Root** | `cmdline-tools/latest`, `platform-tools` (`adb`) | `%LOCALAPPDATA%\Android\Sdk` |
| **SDK Platforms** | `platforms;android-35`, `platforms;android-36` | `...\Sdk\platforms\` |
| **SDK Build-Tools** | `34.0.0` (auto-installed by AGP), `35.0.0`, `36.0.0` | `...\Sdk\build-tools\` |
| **Android Emulator** | `37.3.10` (`WHPX 10.0.26300` verified usable) | `...\Sdk\emulator\emulator.exe` |
| **System Image** | `system-images;android-35;google_apis_playstore;x86_64` | `...\Sdk\system-images\android-35\google_apis_playstore\x86_64\` |
| **AVD** | `ReceiptTracker_API35` (`pixel_7`, `4096 MB` RAM, `8192M` data, `hw.keyboard=yes`) | `%USERPROFILE%\.android\avd\ReceiptTracker_API35.avd` |
| **Gradle Wrapper** | Official `gradlew`, `gradlew.bat`, `gradle-wrapper.jar` | Workspace root (also cached dist at `%LOCALAPPDATA%\Android\gradle-8.9-dist`) |
| **Host GPUs** | Dual GPU: `NVIDIA Quadro P1000` + `Intel(R) UHD Graphics 630` | Windows 10/11 (PowerShell 5.1) |

### Persisted User Environment Variables
- `JAVA_HOME` = `%LOCALAPPDATA%\Android\jdk-17`
- `ANDROID_HOME` = `%LOCALAPPDATA%\Android\Sdk`
- `ANDROID_SDK_ROOT` = `%LOCALAPPDATA%\Android\Sdk`
- `Path` includes `%LOCALAPPDATA%\Android\jdk-17\bin` and `%LOCALAPPDATA%\Android\Sdk\platform-tools`
- `local.properties` (gitignored):
  ```properties
  sdk.dir=C\:\\Users\\<you>\\AppData\\Local\\Android\\Sdk
  ```

---

## 3. Verified Build & Dependency Versions

| Tool / Library | Pinned Version | Notes |
| :--- | :--- | :--- |
| Gradle | `9.6.0` | Configured in `gradle/wrapper/gradle-wrapper.properties` |
| Android Gradle Plugin (AGP) | `9.5.3` | Built-in Kotlin enabled; `org.jetbrains.kotlin.android` removed |
| Kotlin | `2.4.10` | Matches `litertlm-android:0.21.0` metadata (`mv=[2,4,0]`) |
| KSP | `2.3.16` | Decoupled standalone KSP2 versioning |
| Compose BOM | `2025.08.00` | Compose `1.9.0`. If `ui-tooling` ever comes back as `debugImplementation`, it needs the BOM there too |
| Room | `2.8.5` | KSP compiler; `exportSchema = false` |
| `compileSdk` / `targetSdk` | `36` | `minSdk = 26` |
| `litertlm-android` | `0.21.0` | `com.google.ai.edge.litertlm:litertlm-android` (Java 25 bytecode) |
| `guava` | `33.7.2-android` | Only a constraint: LiteRT-LM brings in 33.5.0, which has CVE-2026-102554 |
| `play-services-mlkit-document-scanner` | `16.0.0` | Requires Google Play services & >= 1.7 GB RAM |
| `text-recognition` | `16.0.1` | `com.google.mlkit:text-recognition` (bundled Latin OCR) |

Key `gradle.properties` tuning:
```properties
org.gradle.jvmargs=-Xmx4096m -XX:MaxMetaspaceSize=1024m -Dfile.encoding=UTF-8
org.gradle.parallel=true
org.gradle.caching=true
android.useAndroidX=true
kotlin.code.style=official
android.nonTransitiveRClass=true
```

---

## 4. Complete Troubleshooting Log

### Issue 1 — `compose-bom:2024.12.00` Not Found
- **Symptom:** `:app:checkDebugAarMetadata` failed: `Could not find androidx.compose:compose-bom:2024.12.00`.
- **Root Cause:** That exact patch date tag was never published on Google Maven.
- **Fix:** Updated `compose-bom` in `gradle/libs.versions.toml` to `2024.12.01`, and later to **`2025.08.00`** to fix Issue 4 below.

### Issue 2 — `D8: Unsupported class file major version 69` on `litertlm-android:0.21.0`
- **Symptom:** `:app:mergeExtDexDebug` failed under AGP `8.7.3` with:
  `litertlm-android-0.21.0-runtime.jar: D8: java.lang.IllegalArgumentException: Unsupported class file major version 69`
- **Root Cause:** `javap` inspection of `litertlm-android-0.21.0-runtime.jar` confirmed it was compiled with **Java 25 bytecode (`major version: 69`)** and **Kotlin `2.4.0` metadata (`mv=[2,4,0]`)**. AGP `8.7.3` / Kotlin `2.1.0` cannot parse either.
- **Fix:** Upgraded the toolchain while keeping `litertlm-android:0.21.0` intact (and verified `LocalLlmReceiptExtractor.kt` API calls against `0.21.0` via `javap`):
  - `gradle/wrapper/gradle-wrapper.properties` → `gradle-9.6.0-bin.zip`
  - `gradle/libs.versions.toml` → `agp = "9.5.3"`, `kotlin = "2.4.10"`, `ksp = "2.3.16"`, `room = "2.8.5"`; removed `kotlin-android` plugin (AGP 9 has built-in Kotlin).
  - `build.gradle.kts` → removed `alias(libs.plugins.kotlin.android) apply false`.
  - `app/build.gradle.kts` → removed `alias(libs.plugins.kotlin.android)`, updated `compileSdk = 36` / `targetSdk = 36`, removed `kotlinOptions { jvmTarget = "17" }`, and added top-level:
    ```kotlin
    kotlin {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }
    ```
  - Installed Android SDK `platforms;android-36` and `build-tools;36.0.0`.

### Issue 3 — Gradle Build Appearing "Frozen" on `:app:compileDebugKotlin` / `:app:mergeExtDexDebug`
- **Symptom:** Long silent pauses (4–6 min) during `:app:compileDebugKotlin` and `:app:mergeExtDexDebug`.
- **Root Cause:** `app/build` timestamps showed the build was still making progress, but the default `-Xmx2048m` heap caused heavy GC thrashing during cold Kotlin `2.4` + Compose + KSP2 compilation and D8 dexing—compounded by OneDrive syncing the workspace folder and running Gradle concurrently with the emulator.
- **Fix:** Raised JVM heap to `-Xmx4096m -XX:MaxMetaspaceSize=1024m`, enabled `org.gradle.parallel=true` and `org.gradle.caching=true` in `gradle.properties`, used `--console=plain`, and stopped the emulator before running Gradle. Warm unit test runs now finish in **~43 seconds**.

### Issue 4 — Runtime Crash: `NoSuchMethodError` on `FlowLayoutKt.FlowRow`
- **Symptom:** Tapping **`+ Add Item`** in `ReviewReceiptScreen` crashed the app:
  ```text
  java.lang.NoSuchMethodError: No static method FlowRow(... FlowRowOverflow ...)
  in class androidx.compose.foundation.layout.FlowLayoutKt
  at ReviewReceiptScreen.kt:653 (LineItemEditorDialog)
  ```
  This would also have crashed **`SettingsScreen`** (currency chips use `FlowRow`) on physical phones.
- **Root Cause:** `:app:dependencyInsight` revealed a compile-vs-runtime version split:
  - `debugCompileClasspath` resolved `androidx.compose.foundation:foundation-layout:1.7.6` (from `compose-bom:2024.12.01`).
  - `debugRuntimeClasspath` resolved **`1.9.0`** because `debugImplementation(libs.androidx.ui.tooling)` lacked `platform(libs.androidx.compose.bom)` and pulled transitive `1.9.0` artifacts upward at runtime.
- **Fix:**
  1. `gradle/libs.versions.toml`: bumped `compose-bom` from `2024.12.01` to **`2025.08.00`** (maps cleanly to Compose `1.9.0`).
  2. `app/build.gradle.kts`: added `debugImplementation(platform(libs.androidx.compose.bom))` above `debugImplementation(libs.androidx.ui.tooling)`.
- **Verification:** Rebuilt APK, reinstalled on emulator, tapped **`+ Add Item`** → all 12 grocery category chips rendered cleanly inside `LineItemEditorDialog` with zero `AndroidRuntime` crashes.

### Issue 5 — Negative Quick-Fix Total in Reconciliation Banner
- **Symptom:** Typing `Discounts = 1.00` before adding any line items caused the reconciliation banner to offer **`Set total to -$1.00`**.
- **Fix:** In `ReviewReceiptScreen.kt`, changed the guard from `if (!report.isBalanced)` to `if (!report.isBalanced && report.expectedTotalCents >= 0L)`.
- **Related Minor Observation:** While testing via `adb`, an accidental trailing `-` (`"12.84-"`) made `MoneyUtils.parseAmountToCents()` return `null` (`$0.00`). Worth considering stricter numeric input filtering in a future polish pass (not blocking normal typing).

### Issue 6 — Emulator Black Screen Under `-gpu auto`
- **Symptom:** With `-gpu auto`, the emulator booted internally (`Boot completed in 281666 ms`), but every screenshot was a `15,580 byte` solid black PNG with `mCurrentFocus=null` and `uiautomator dump` returned `null root node`. Host log showed: `NVIDIA Quadro P1000` + `Intel(R) UHD Graphics 630`, `Failed to load opengl32sw`, `UpdateLayeredWindowIndirect failed`, and `EGL_BAD_ATTRIBUTE`.
- **Fix:** Launch the emulator with **`-gpu angle_indirect -cores 4`** (D3D11 ANGLE backend). It booted in **~63 seconds** with crisp rendering and low CPU overhead.
  - *Note:* `-gpu swiftshader_indirect` also fixes the black screen, but software rendering causes heavy CPU load and occasional `system_server` crashes when combined with Gradle builds.

### Issue 7 — PowerShell 5.1 Hang When Clearing AVD `.lock` Files
- **Symptom:** `Remove-Item "...\*.lock" -Force` appeared to hang silently before launching `emulator.exe`.
- **Root Cause:** `hardware-qemu.ini.lock` is a **directory**, not a file. Without `-Recurse`, PowerShell 5.1 pauses waiting for an interactive confirmation prompt.
- **Fix:** Always pass `-Recurse -Force`:
  ```powershell
  Remove-Item -Recurse -Force "$env:USERPROFILE\.android\avd\ReceiptTracker_API35.avd\*.lock" -ErrorAction SilentlyContinue
  ```

### Issue 8 — Emulator OS ANRs & ADB Daemon Restarts
- **Symptom:** During automated `adb shell input` runs, the Android 15 emulator periodically showed OS-level dialogs (`System UI isn't responding`, `Gboard isn't responding`, `Process system isn't responding`) and once soft-rebooted `system_server` (`DeadSystemException`) while Gradle was running concurrently. Additionally, calling `adb` across separate PowerShell invocations intermittently restarted the ADB daemon (`device offline`).
- **Notes / Mitigations:**
  - Zero `com.receipttracker.app` crashes occurred in `logcat` after the Compose BOM fix.
  - Always run Gradle builds and the emulator sequentially (never concurrently).
  - Use `adb wait-for-device` at the start of scripts and batch multiple `adb shell` actions into one command.
  - When dismissing a soft keyboard via `adb`, prefer tapping the collapse chevron or `keyevent 4` instead of `keyevent 111` (ESC didn't dismiss Gboard's numeric keypad).

### Issue 9 — App Killed While Loading the AI Model (Storage Full)
- **Symptom:** Tapping **Test model** closed the app without an error. `logcat` showed `Fatal signal 6 (SIGABRT)` in `libLiteRt.so`, right after `XNNPack weight cache: cannot append buffer to cache file`.
- **Root Cause:** The first time a model runs on the CPU, LiteRT-LM writes a cache about as large as the model (1.55 GB for the 1.6 GB Qwen2.5). When storage runs out, native code aborts the process, which Kotlin cannot catch.
- **Fix:** `LocalModelManager.requireSpaceForEngineCache` checks the space first and shows how much to free. Downloads also reserve room for the cache.

### Issue 10 — Small Model Skips Items, Changes Dates and Totals
- **Symptom:** For a clean test receipt, Qwen2.5 1.5B returned no items, the date `2026-12-12` instead of `28/12/2026`, and the total plus tax.
- **Fix:** `PrintedReceiptParser` reads rows, prices, date, total, tax and discounts from the OCR text without AI. `ReceiptGrounding` then checks the model's answer against it. The model still supplies readable names and categories.
- **To see what the model received and answered:** `adb shell setprop log.tag.ReceiptLlm DEBUG`, scan, then `adb logcat -s ReceiptLlm`. Debug builds only, and off by default, because receipts are private.

---

## 5. Verification Status (v1.1.0; for 1.1.1 see section 8)

### Passed
- **Unit tests:** 56/56, no failures, none skipped.
- **Lint:** no errors; 20 warnings, mostly newer library versions being available.
- **On the emulator:**
  - Receipts, Insights, Settings, receipt details and the review form, in light and dark mode, at 150% text size, and in landscape (Receipts screen).
  - Manual entry: `12,50` read as 12.50, mismatch warning, *Use … as total*, remove and undo an item, discard confirmation, save, edit, delete (the scan is deleted too).
  - Search by category name and with a literal `%`.
  - CSV and JSON export, checked by reading the files back.
  - Scanner launch, gallery import and cropping.
  - Model download: cut off by airplane mode, resumed, cancelled. Import of a `.litertlm` file through the file picker.
  - **On-device reading with the real Qwen2.5 1.5B model** on two generated receipts (euro with tax included, dollar with tax on top and a weighed item). Every price, date, discount, tax and total came out right. It ran on the CPU, because the emulator's GPU cannot run the model.
  - Gemini: a wrong API key is reported properly. No successful Gemini read was made, as that needs a real key.

### Known limits
- Qwen2.5 1.5B guesses badly at strong abbreviations (it read `ORG BBY SPNCH` as "Organic Blueberry Sauce"). The review screen therefore shows the printed text under each item. Qwen3 4B should do better but has not been tried.
- The first load of a model needs about as much free storage again as the model itself (see Issue 9).

### Remaining (Manual / Physical Phone)
- Install on the **Samsung Galaxy S26 Ultra**, download **Qwen3 4B (INT4)**, tap **Test model** and check whether it reports GPU or CPU.
- Scan real, long and multi-page grocery receipts.
- One successful read with a real Gemini API key.
- Consider moving `build/` outside OneDrive: the first compile took almost 5 minutes there.

---

## 6. Command Cheat Sheet (PowerShell 5.1)

```powershell
# 1. Set env vars for current shell (new terminals inherit User env vars automatically)
$env:JAVA_HOME = "$env:LOCALAPPDATA\Android\jdk-17"
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"

# 2. Run all unit tests
.\gradlew.bat testDebugUnitTest --console=plain --no-daemon

# 3. Build the APK for the phone (stop emulator first to avoid RAM contention); assembleDebug is for development only
.\gradlew.bat assembleRelease --console=plain --no-daemon

# 4. Clean stale AVD locks and launch visible emulator (use ANGLE D3D11 on this laptop)
Get-Process qemu-system-x86_64, emulator -ErrorAction SilentlyContinue | Stop-Process -Force -ErrorAction SilentlyContinue
Remove-Item -Recurse -Force "$env:USERPROFILE\.android\avd\ReceiptTracker_API35.avd\*.lock" -ErrorAction SilentlyContinue
& "$env:ANDROID_HOME\emulator\emulator.exe" -avd ReceiptTracker_API35 -gpu angle_indirect -cores 4 -no-snapshot-load

# 5. Install on connected phone or running emulator
& "$env:ANDROID_HOME\platform-tools\adb.exe" install -r "app\build\outputs\apk\release\app-release.apk"

# 6. Check for app crashes in logcat
& "$env:ANDROID_HOME\platform-tools\adb.exe" logcat -d -s AndroidRuntime:E
```

---

## 7. What Changed in v1.1.0

### Fixed
| Problem | Now |
| :--- | :--- |
| `12,50` was read as 1,250.00 | Both decimal conventions work, also `1.234,56`, `12.84-` and `(12.84)` |
| Keyboard covered the lower form fields | The form scrolls, and the save bar stays above the keyboard |
| Back threw away a new receipt without asking | Asks first if there is something to lose |
| Opening Settings from a scan could lose the scan | Settings opens on top, and the scan is still there on return |
| Insights added different currencies together | One currency at a time, with a switch |
| Search missed "Dairy & Eggs" | Matches the visible category names |
| Impossible dates could be saved | Date picker only, and printed dates are validated |
| Tax-included (VAT) receipts always showed a mismatch | Recognised as balanced |
| Interrupted model downloads restarted from zero | They resume |
| Full storage killed the app while loading a model | Checked first, with a clear message (Issue 9) |
| Scans were shrunk to 1600 px | Kept sharp, up to 4096 px and 8 megapixels |
| Gemini 2.5 Flash is deprecated | `gemini-3.8-flash` and `gemini-3.5-flash-lite`; stored settings are migrated |

### New structure
- `data/model/PrintedReceipt.kt` and `ReceiptGrounding.kt`: read the printed rows and check the model against them.
- `data/model/SpendingInsights.kt`, `ReceiptDates.kt`: testable logic taken out of the view models and SQL.
- `ui/theme`: complete light and dark colour schemes. `ui/components`: shared cards, notices, category icons.
- `res/xml` backup rules: receipts, the API key and models stay out of cloud backup.
- The Room schema is unchanged, so existing receipts are kept when updating.

---

## 8. Security Review (v1.1.1)

### Fixed
| Severity | Problem | Now |
| :--- | :--- | :--- |
| **High** | Any installed app could open the review screen on a file path of its choice, through the extras Navigation reads for deep links. *Discard* then deleted that private file, for example the receipt database. In Gemini mode the file would have been uploaded. Reproduced on the emulator with a test app. | `MainActivity` drops whatever intent it was started with. Independently, `ReceiptImageStorage.ownScans` allows only files directly inside `files/receipts` to be read, uploaded or deleted. |
| **Medium** | The debug APK was meant for the phone. It is debuggable, so USB debugging gives access to all app data, and it had an exported Compose `PreviewActivity`. | `assembleRelease` gives a normal, non-debuggable APK, signed with this computer's key so it updates an installed debug build. The unused preview libraries are gone. |
| **Medium** | Model downloads were not verified, and the address followed the repository's latest version. The file goes to a native engine. | Fixed revision and SHA-256 for each model. A wrong or oversized file is deleted. Redirects may not leave HTTPS. |
| **Medium** | An API key pasted with a stray character (such as `…`) crashed the app, and OkHttp's error put the whole key in the crash log. | Checked first, with a message that does not repeat the key. |
| **Low** | Google's scanner left a second copy of every scanned page in the app's cache, which stayed after the receipt was deleted. | Removed as soon as the scan is stored. |
| **Low** | The API key was stored as plain text in the app's private settings. | Encrypted with an Android Keystore key (`ApiKeyCipher`). An existing key is converted at first start. |
| **Low** | A `GEMINI_API_KEY` in `local.properties` was built into every APK, where anyone can read it. | Debug builds only. |
| **Low** | Receipt text starting with `=`, `+`, `-` or `@` could run as a formula when the CSV is opened in Excel. | Such cells get a leading apostrophe. |
| **Low** | Keyboards could learn the API key. Model input and output could be logged in any build. | Password keyboard; logging in debug builds only. |
| **Low** | Guava 33.5.0 (through LiteRT-LM) has CVE-2026-102554. The app does not use the affected feature. | 33.7.2 |

Not a security issue, but found on the way: too little storage before a model download was reported as "Could not connect". It now says how much space is needed.

### How it was checked
- The attack was repeated against 1.1.1 with the app closed, open and rotated: it only opens the start screen.
- On the emulator: a tampered model file is deleted and the genuine Qwen3 4B file is accepted; an old plain-text key is converted; a full scan is read, saved and deleted without leaving images behind.
- `SecurityTest` covers the folder rule, malformed keys, spreadsheet formulas and the pinned downloads.
- Not checked: a real phone, a successful Gemini read, and a complete model download with 1.1.1 (the emulator has too little space; the addresses and resuming were checked from this computer).

### Checked, nothing to fix
- No keys or passwords in the project. No cleartext traffic, WebView, custom certificate handling or broadcast receivers of its own.
- SQL is parameterised. Files offered for import are renamed to safe names inside the app's folder.
- Every other library shipped in the app has no entry in the OSV database (2026-12-29). Native code inside Google's libraries cannot be checked this way.
- `gradle-wrapper.jar` is the official Gradle 8.9 wrapper. The Gradle 9.6.0 download is now pinned by checksum.
- Text on a receipt can mislead the AI, but its answer only fills in the form, which is reviewed before saving.

### Good to know
- Google may use receipts sent with a **free** Gemini key to improve its products, and people may read them ([terms](https://aistudio.google.com/docs/terms)). Settings says so.
- ML Kit sends usage statistics to Google (device model, app version, timing), never images or text ([source](https://developers.google.com/ml-kit/android-data-disclosure)).
- Exported CSV and JSON files and backups are not encrypted. A backup never contains the API key.
- The release APK is signed with `%USERPROFILE%\.android\debug.keystore`. Without that file, an update can only be installed after uninstalling the app, which deletes its receipts, so keep a copy. A backup (section 9) made before uninstalling brings them back.
- An imported `.litertlm` file cannot be verified. Only import from a source you trust.

---

## 9. Item Labels and Insights (v1.2.0)

### Data structure
Receipts keep exactly what was scanned. Labels are a separate layer, worked out from the text each time the data is read, so better rules also improve old receipts and nothing needs scanning again.

| Part | What it does |
| :--- | :--- |
| `StoreNames` | Joins spellings of one store ("ALDI", "ALDI STORES", "Aldi Stores") |
| `PrintedLine`, `PackSize` | Read the article number, weighed price and pack size from the printed line |
| `ProductKind` | About 75 types below the categories (cheese, yogurt, bread), found by keywords |
| `ProductCatalog` | Groups lines into products and gives each a name, category, type, size and unit price (per kg, litre or piece) |
| Table `product_labels` | Only the user's own corrections, links and pack sizes |

- The database is now version 3. `Migration(1, 2)` only adds `product_labels` and `Migration(2, 3)` only adds its `packSize` column; receipts are untouched.
- The new category *Home & Leisure* is not offered to the models (`GroceryCategory.readerChoices`), so scan requests are the same as before.
- Receipts whose items do not add up to the total still count as spending, but are not used for names, categories or prices.
- To improve the labels, extend the word lists in `ProductKind.kt`. `sure` words overrule the scanned category, `fits` words only apply when they agree with it.

### Insights
Forecast and optional monthly budget, receipts worth checking (saved twice, or not adding up), change per category, price changes, top items, a comparison of stores, and a page per item with its price history. An item's name, category and type can be corrected there, and two items can be joined.

### Comparing stores (v1.3.0)
- Products are compared when they share a `comparisonName`: a whole type where brands hardly differ (milk, pasta, one kind of fruit), otherwise a variety from `varieties` in `ProductKind.kt` (Grana Padano with Grana Padano, Cheddar with Cheddar). Without a recognised variety there is no comparison.
- Prices are compared per kg, litre or piece only. A product without a printed weight is left out and listed under *Pack size needed*; the user enters the size once on the item page.

### Backup and restore (v1.4.0)
Settings → Backup saves one ZIP file: `backup.json` and the receipt photos in `photos/`. `BackupFile.kt` holds the format and the rules for restoring (plain Kotlin, tested by `BackupTest`), `ReceiptBackup.kt` the database and files.
- **In it:** receipts exactly as scanned, photos, item corrections, links and pack sizes, default currency, budget and dismissed checks. **Not in it:** the API key, AI models and scanning choices.
- A saved backup is read back and compared before it is reported as saved.
- **Restoring only adds.** A receipt already on the phone (same content, or same moment of first saving) is left as it is, so restoring twice is harmless. For item corrections the newest one wins. Currency and budget are only filled in if never set. The database part is all or nothing.
- A receipt or correction deleted after the backup comes back when restoring.
- The format has its own classes and `version`. When changing it, keep reading version 1. New fields need a default value; raise the version only if older apps must refuse the file.
- A backup is treated as untrusted: size limits, no file names from the ZIP used as paths, and only JPEG photos.
- Checked on the emulator with a separate, empty copy of the app: back up, wipe, restore and back up again gave identical data and photos. Not checked: a real phone, Google Drive, and hundreds of photos.

### Export
CSV has four extra columns at the end: `store`, `product`, `product_type`, `pack_size`. JSON is `schemaVersion` 2 with the same information.

## 10. Design (v1.5.0, renewed in v1.6.0)

- **Shared parts:** `AppScaffold` (title bar over the gradient that `appBackdrop` draws behind the whole app), `AppCard`, `AppChip`, `SearchField`, and in `HeroCard.kt` the highlighted card (one per screen, light colours on teal in both modes), `SegmentedSwitch`, `Scene` and `EmptyState`. Colours are in `ui/theme/Color.kt`, with a separate set for dark mode.
- **Insights has three tabs:** `SpendingTab` (depends on the chosen period), `PricesTab` and `ItemsTab` (do not). Price changes now cover the last 6 months instead of the chosen period.
- **Typeface:** Figtree (SIL Open Font License, included in the APK as `assets/licenses/figtree-ofl.txt`), one variable file with all weights.
- **Pictures:** `Pictures.kt` picks one of 126 item pictures in `res/drawable-nodpi` by item type, and for fruit, vegetables, cheese and a few others also by name (`PicturesTest`). Receipts contain no photos of the goods, and nothing is fetched online.
- **Where they come from:** the owner made them with Gemini, as sheets on plain grey. The prompt and the sheets are in `design/`, the scripts that cut them out in `design/tools/` (Node with the package `sharp`). The grey is slightly blue, which tells it apart from white and silver packaging.
- **Stores:** `StoreBadge` and `StoreTile` show a picture of ALDI, Coles, Spudshed and Woolworths if the build has one (`store_*.webp`, looked up by name), and a shop front with a letter for every other store. The pictures contain the stores' logos, which are trademarks: fine for private use, so they and their sheet are gitignored and not in the public repository. Do not publish an APK built with them.
- **Items** are a shelf of two columns; one column with large text, more on wide screens.
- **"Likely needed", "Due soon", "Bought recently"** (`TrackedItems.kt`) are guesses from the usual gap between purchases. They need three different purchase dates and disappear after three missed gaps. Receipts say nothing about stock at home or expiry dates.
- **Chart colours** are fixed per category (`chartColors` in `CategoryVisuals.kt`) and checked for colour blindness in the order of the slices. Keep that order; everything that is not food shares one grey.
- **Launcher icon:** two bitmap layers in `res/drawable-xxxhdpi` and a one-colour vector for themed icons.
- **Faster labels:** `ProductKind.classify` looks terms up in an index by their first word, instead of trying all of them on every item.
- Checked on the emulator in light and dark mode and at 150% text size. How smoothly it scrolls could not be judged there: the emulator draws even the system's own Settings app slowly.
