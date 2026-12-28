# Dependency, License & Provenance Audit

**Document ID:** `DOC-04`  
**Version:** 1.0  
**Status:** Draft for Product Owner Review — **No Dependencies Modified or Removed Yet**  
**Review Date:** 2026-12-28  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (§17, §21, §25 `[R01]`–`[R35]`) + Read-Only Inspection of Starter Repo (`gradle/libs.versions.toml`, `app/build.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `gradle/wrapper/gradle-wrapper.properties`, `.env.example`, `metadata.json`).

> **Classification Key:**  
> - `REQUIRED` — Needed for approved offline architecture (still verify exact version/license).  
> - `CONDITIONAL` — Candidate pending compatibility/license/benchmark gate.  
> - `UNNECESSARY` — Present in template or optional; not required for core v1 scope.  
> - `PROHIBITED` — Violates PRD §0.2 / §16.2 (paid, cloud, Firebase, analytics, ads, DCL, or unwanted network).  
> - `AWAITING VERIFICATION` — License, transitive graph, native `.so`, weights, dataset provenance, or AGP 9.x compatibility **not yet verified with artifact evidence**.

> **Audit Honesty Statement:** This environment did not download external Maven artifacts, model weights, or `.so` binaries. Exact transitive dependency graphs, SHA-256 checksums, bundled `NOTICE` files, and training-dataset licenses **remain `AWAITING VERIFICATION`** per PRD §17.4 before any dependency/model is admitted into a build.

---

## 1. Starter Repository Audit — Existing Plugins & Dependencies

Read-only `grep` across the workspace confirmed **zero Kotlin source files, test files, or `AndroidManifest.xml` entries** currently reference Firebase, Retrofit, OkHttp, Moshi, or `android.permission.INTERNET`.

### 1.1 Gradle Plugins & Platform Config Files

| Item | Version / Value | File & Line (Verified) | Classification | Network / External Service | Notes & Removal Impact |
|---|---|---|---|---|---|
| `com.android.application` | `9.1.1` | `gradle/libs.versions.toml:2`, `build.gradle.kts:3`, `app/build.gradle.kts:4` | `AWAITING VERIFICATION` | None at runtime | PRD §21.1 proposes `AGP 9.6.0` + `Gradle 9.9.3` + `JDK 17` (`OI-04`) |
| `org.jetbrains.kotlin.plugin.compose` | `2.4.21` | `libs.versions.toml:11`, `build.gradle.kts:4`, `app/build.gradle.kts:5` | `AWAITING VERIFICATION` | None at runtime | PRD §21.1 proposes `Kotlin 2.5.0` / built-in KGP; align with AGP |
| `com.google.devtools.ksp` | `2.3.14` | `libs.versions.toml:13`, `build.gradle.kts:5`, `app/build.gradle.kts:6` | `REQUIRED` | None at runtime | Required for Room compiler; **must align** with Kotlin/AGP |
| `com.google.gms.google-services` | `4.5.0` | `libs.versions.toml:40`, `build.gradle.kts:7`, `app/build.gradle.kts:8`, `gradle.properties:28` | `PROHIBITED` | Firebase config injection | Safe to remove (no `google-services.json` present; `passthrough=true`) |
| `secrets-gradle-plugin` | `2.0.1` | `libs.versions.toml:39`, `build.gradle.kts:6`, `app/build.gradle.kts:7,75` | `PROHIBITED` (unneeded cloud key injection) | Build-time `.env` injection | Only serves `GEMINI_API_KEY` in `.env.example`; no API keys allowed |
| `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` | flag | `metadata.json` | `PROHIBITED` (conflicts w/ offline policy) | AI Studio server-side Gemini flag | Template platform flag; verify platform impact before removing (`OI-07`) |
| `.env.example` | comment placeholder | `/.env.example:1–7` | `UNNECESSARY` / `PROHIBITED` | References `GEMINI_API_KEY` | Unused (commented out); remove only alongside `secrets` plugin if approved |
| `Gradle wrapper` | `9.3.1` | `gradle/wrapper/gradle-wrapper.properties:3` | `AWAITING VERIFICATION` | Build-time only | PRD §21.1 cites `9.9.3` (paired with `AGP 9.6.0`) |

### 1.2 Starter Repository Dependencies (`app/build.gradle.kts` & `libs.versions.toml`)

| Dependency | Version | Active? | Classification | License (Known / Status) | Network? | Safe Removal / Action |
|---|---|---|---|---|---|---|
| `firebase-bom` | `35.1.0` | Active (L87) | `PROHIBITED` | Apache 2.0 (verify) | Transitive | **Remove** (and TOML entry) |
| `firebase-ai` | via BOM | Active (L110) | `PROHIBITED` | Apache 2.0 (verify) | Yes (Gemini API) | **Remove** — violates `GOV-02/03/04/05` |
| `firebase-appcheck-recaptcha` | via BOM | Active (L120) | `PROHIBITED` | Apache 2.0 (verify) | Yes (reCAPTCHA/Google) | **Remove** — violates offline/no-tracking |
| `firebase-appcheck-debug` | via BOM | Active (L121) | `PROHIBITED` | Apache 2.0 (verify) | Yes | **Remove** |
| `firebase-firestore` | via BOM | Commented (L112) | `PROHIBITED` | Apache 2.0 (verify) | Yes (cloud DB) | Delete commented ref + TOML entry |
| `firebase-auth` | via BOM | Commented (L116) | `PROHIBITED` | Apache 2.0 (verify) | Yes (accounts) | Delete commented ref + TOML entry |
| `androidx.credentials` + `play-services` + `googleid` | `1.5.0` / `1.1.1` | Commented (L117–119) | `PROHIBITED` | Apache 2.0 | Yes (Google Sign-In) | Delete commented refs + TOML entries |
| `retrofit` | `2.12.0` | Active (L128) | `PROHIBITED` | Apache 2.0 | Yes (HTTP client) | **Remove** — no hypothetical retention |
| `converter-moshi` | `2.12.0` | Active (L109) | `PROHIBITED` | Apache 2.0 | Retrofit addon | **Remove** with Retrofit |
| `okhttp` | `4.10.0` | Active (L126) | `PROHIBITED` | Apache 2.0 | Yes (HTTP client) | **Remove** — violates §16.2 |
| `logging-interceptor` | `4.10.0` | Active (L124) | `PROHIBITED` | Apache 2.0 | Yes (HTTP logger) | **Remove** with OkHttp |
| `moshi-kotlin` & `moshi-kotlin-codegen` | `1.15.2` | Active (L125, L143) | `UNNECESSARY` | Apache 2.0 | None | Remove unless justified for local JSON (prefer `kotlinx.serialization` if needed) |
| `play-services-location` | `21.3.0` | Commented (L127) | `PROHIBITED` | Proprietary GMS | Location/GMS | Delete commented ref + TOML entry (§16.3) |
| `accompanist-permissions` | `0.37.3` | Commented (L88) | `UNNECESSARY` | Apache 2.0 | None | Prefer standard `ActivityResultContracts.RequestPermission` |
| `androidx.compose.*` (BOM `2026.06.01`) | BOM | Active | `CONDITIONAL` | Apache 2.0 | None | Keep if Compose confirmed (`OI-02`); audit unused icon-extended size later |
| `androidx.core:core-ktx` | `1.18.0` | Active | `REQUIRED` | Apache 2.0 | None | Retain |
| `androidx.activity:activity-compose` | `1.10.1` | Active | `CONDITIONAL` | Apache 2.0 | None | Retain if Compose confirmed |
| `androidx.lifecycle:*` | `2.8.7` | Active | `REQUIRED` | Apache 2.0 | None | Retain |
| `androidx.room:*` (`runtime`, `ktx`, `compiler`) | `2.7.0` | Active | `REQUIRED` | Apache 2.0 | None | Retain (§12.1); verify KSP compatibility |
| `kotlinx-coroutines-*` | `1.10.2` | Active | `REQUIRED` | Apache 2.0 | None | Retain |
| `androidx.camera:*` (`core`, `camera2`, `lifecycle`, `view`) | `1.5.0` | Commented | `REQUIRED` (P3) | Apache 2.0 | None | Uncomment when Phase 3 approved; pin stable |
| `androidx.navigation:navigation-compose` | `2.8.9` | Commented | `CONDITIONAL` | Apache 2.0 | None | Uncomment when Compose navigation approved |
| `androidx.datastore:datastore-preferences` | `1.1.7` | Commented | `CONDITIONAL` | Apache 2.0 | None | Optional for lightweight local settings only |
| `io.coil-kt:coil-compose` | `2.7.0` | Commented | `UNNECESSARY` | Apache 2.0 | Note: Coil pulls `okhttp` transitively by default! | **Flag:** Do **NOT** enable Coil default artifact without removing its transitive OkHttp dependency (use local Bitmap decoder/thumbnail cache instead) |
| Test libs (`junit`, `androidx.junit`, `espresso`, `compose-ui-test`, `robolectric 4.16.1`, `coroutines-test`, `core`, `runner`) | Various | Active (test only) | `REQUIRED` (dev/test) | Apache 2.0 / EPL | Note: Robolectric downloads runtime jars at **build/test** time only (not in APK) | Retain; note `robolectric.properties` pins `sdk=36` |

### 1.3 Safe Removal Plan for Prohibited Dependencies (Execute ONLY After Explicit Approval)

1. **Snapshot baseline:** Record `./gradlew :app:dependencies --configuration releaseRuntimeClasspath` and merged `AndroidManifest.xml` (before) to capture every direct and transitive dep currently pulled by Firebase/OkHttp/Retrofit.
2. **Edit `app/build.gradle.kts`:** Remove plugin aliases (`secrets`, `google.services`), remove `secrets { ... }` and `googleServices { ... }` blocks, and remove `firebase-bom`, `firebase-ai`, `firebase-appcheck-recaptcha`, `firebase-appcheck-debug`, `retrofit`, `converter-moshi`, `okhttp`, `logging-interceptor`, `moshi-kotlin`, `ksp(moshi-kotlin-codegen)`, plus commented prohibited lines (`firebase-firestore`, `firebase-auth`, `credentials*`, `googleid`, `play-services-location`).
3. **Edit root `build.gradle.kts`:** Remove `secrets` and `google.services` plugin declarations.
4. **Edit `gradle/libs.versions.toml`:** Remove unused version/library/plugin entries for the above items.
5. **Edit `gradle.properties`:** Remove `googleServices.missing.passthrough=true` (line 28).
6. **Review `.env.example` & `metadata.json`:** Confirm with AI Studio platform constraints before removing `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` or `.env.example` (do **not** break platform packaging silently — see `OI-07`).
7. **Rebuild & verify (after approval):** Run clean compile + unit tests + inspect `:app:dependencies --configuration releaseRuntimeClasspath` and merged `AndroidManifest.xml` to verify **zero** Firebase, GMS, OkHttp, Retrofit, or `INTERNET` permission entries remain.
8. **Potential build implications:** Removing `google-services` removes the `MissingGoogleServicesStrategy.WARN` task overhead; removing `firebase-bom`/`retrofit`/`okhttp`/`moshi` shrinks APK size, removes unused annotation processing (`moshi-kotlin-codegen`), and eliminates transitive `INTERNET`/`ACCESS_NETWORK_STATE` permissions merged from Firebase/AppCheck manifests. **No starter-template Kotlin UI depends on any removed item.**

---

## 2. PRD Candidate Libraries, Runtimes & Models (PRD §17.1, §17.4)

| Component | Candidate Version | Official Repo / Ref | Classification | License | Native / ABI | Weights / Training Data Risk | Network? | Status |
|---|---|---|---|---|---|---|---|---|
| **CameraX** | `1.5.0` (in TOML; verify latest stable) | AndroidX `[R03][R04]` | `REQUIRED` | Apache 2.0 | Standard Camera2 | N/A | None | `AWAITING VERIFICATION` (pin & test) |
| **OpenCV** | `4.13.0` | Maven Central `org.opencv:opencv:4.13.0` `[R05][R06]` | `REQUIRED` | Apache 2.0 (`4.5.0+`; excludes `opencv_contrib`!) | `.so` (`arm64-v8a`, etc.) | N/A — audit every `.so`/third-party lib inside AAR | None | `AWAITING VERIFICATION` |
| **NCNN** | TBD (pin at P6) | Tencent/ncnn `[R07][R08]` | `CONDITIONAL` (runtime candidate A) | BSD 3-Clause + third-party notices | `.so` (CPU first; Vulkan optional w/ fallback) | Check all bundled third-party components | None | `AWAITING VERIFICATION` |
| **ONNX Runtime** | TBD (pin at P6) | Microsoft ONNX Runtime (missing PRD ref) | `CONDITIONAL` (runtime candidate B) | MIT (verify exact mobile AAR & notices) | `.so` (binary size risk) | Check quantization/ABI & APK footprint | None | `AWAITING VERIFICATION` |
| **PaddleOCR PP-OCRv5 Latin** | TBD (pin files + SHA-256) | PaddleOCR `[R09][R10]` | `CONDITIONAL` (primary OCR candidate) | Repo Apache 2.0 (**does NOT auto-cover all weights/datasets!**) | Model + dict + config | **HIGH RISK (`R-02`):** Audit weights, export license, tokenizer/dict, dataset provenance | None (must bundle) | `AWAITING VERIFICATION` |
| **PP-OCRv6** | TBD (pin files + SHA-256) | PaddleOCR Android Deployment `[R11]` | `CONDITIONAL` (comparison candidate) | Same repo caveat as above | ONNX demo in docs; verify model format | **HIGH RISK (`R-02`):** Audit weights & runtime parity | None (must bundle) | `AWAITING VERIFICATION` |
| **Tesseract + `eng.traineddata`** | TBD (pin at P6) | Tesseract `[R12]`, `tessdata_fast` `[R13]` | `CONDITIONAL` (baseline comparator) | Apache 2.0 (Tesseract); **verify Leptonica** (`DEF-06`) & `tessdata_fast` license separately | `.so` (Tesseract + Leptonica) | Audit `traineddata` provenance separately | None (must bundle) | `AWAITING VERIFICATION` |
| **`PdfRenderer` / `PdfDocument`** | Android SDK API 21+/19+ | Android Developers `[R14][R15]` | `REQUIRED` | Android platform API | Platform native | N/A | None | Platform built-in |
| **`PdfBox-Android`** | `2.0.27.0` | TomRoush/PdfBox-Android `[R16][R17]` | `CONDITIONAL` | Apache 2.0 (port; verify transitive BouncyCastle/fontbox) | Java/Kotlin + assets | Older PDFBox 2.0.27 port; **no JPX** natively (JCenter addon prohibited!) | None | `AWAITING VERIFICATION` |
| **Room** | `2.7.0` (in TOML) | AndroidX `[R18]` | `REQUIRED` | Apache 2.0 | SQLite bundled/platform | N/A | None | `AWAITING VERIFICATION` (migrations/KSP) |
| **WorkManager** | TBD (not in TOML!) | AndroidX `[R20]` | `CONDITIONAL` (per job semantics) | Apache 2.0 | Pure Kotlin/Java | Requires API 34+ `foregroundServiceType` if FGS used | None | `AWAITING VERIFICATION` |
| **Direct OOXML Writer** | In-house (ECMA-376) | ECMA-376 `[R25]` | `CONDITIONAL` (recommended DOCX path) | Project-owned | None (Android `XmlSerializer` + `ZipOutputStream`) | Must validate Word/LibreOffice/Docs compat | None | `NOT STARTED` |
| **ML Kit Face Detection (bundled only)** | Optional deferred | Google ML Kit (not in PRD §25) | `UNNECESSARY` / Deferred | Proprietary GMS/ML Kit license | `.so` (large) | Audit bundled-only policy & non-Apache terms before considering | Must confirm no runtime download | `DEFERRED` |

> **Single Runtime Rule (PRD §8.3):** Do **NOT** integrate both `NCNN` and `ONNX Runtime` in the release build without measured justification.

---

## 3. Reference Repositories Studied (PRD §17.2) — Inspiration Only, Not Direct Dependencies

| Repository | Useful Reference Value | Constraints / Why Not Adopted Verbatim |
|---|---|---|
| **MakeACopy** (`egdels/makeacopy`) `[R30][R31]` | Architecture reference (CameraX/Camera2, NCNN CPU, DocQuadNet, PaddleOCR mobile, PDF import/export) | Do **not** copy full project; independently audit weights, training datasets (CORD, UVDoc, `DTD` — see `DEF-08`), and notices |
| **Calco Scan** | Kotlin/Compose/C++ + MNN CPU-only perspective/filter study | No OCR; models not bundled (violates offline bundling rule) |
| **LibreScan** | Flutter/Tesseract OCR UX workflow study | Not native Android; zero code/asset reuse |
| **ScanLens** | ID front/back & rounded-corner functional reference | **GPL-3.0-or-later** — barred unless project license model explicitly allows GPL |
| **Zynkware SDK** | Potential scanning option noted | Unclear/missing project license; **rejected** until license & distribution verified |
| **True Scanner** | Limited comparison only | Watermark-removal / paid model violates `GOV-02` |
| **Scanbot SDK** | Commercial benchmark only | Paid/commercial license — **excluded** |
| **CamScanner SDK** | Public integration reference only | Not standalone (requires CamScanner app + approval) — **excluded** |

---

## 4. Explicitly Rejected or Deferred Alternatives (PRD §17.3)

| Alternative | Decision | Reason |
|---|---|---|
| **ML Kit Document Scanner** `[R26]` | **REJECTED** | Downloads models/logic/UI dynamically via Google Play services — violates `GOV-03` |
| **Scanbot SDK** | **REJECTED** | Paid commercial license — violates `GOV-02` |
| **CamScanner SDK** | **REJECTED** | Not standalone; external app dependency |
| **MuPDF** | **REJECTED** | AGPL / commercial license incompatible with undecided/closed distribution |
| **JP2Android (JCenter PDFBox addon)** | **REJECTED** | Discontinued JCenter distribution; unvetted provenance |
| **Apache POI XWPF** | **DEFERRED / NOT DEFAULT** | `java.awt` / Java SE compatibility risks on Android (separate spike only if needed) |
| **docx4j** | **DEFERRED** | Unproven full compatibility with Android Runtime |
| **PDFium** | **DEFERRED** | Do not add unless `PdfRenderer` proves insufficient in a verified use case |
| **PP-StructureV3** | **DEFERRED** | Model/module suite inflates APK size, RAM, and complexity |
| **AndroidX PDF Editing APIs** | **DEFERRED** | Beta/Experimental & SDK Extension restrictions (`minSdk`/stability unresolved) |
| **ScanLens (GPL-3.0+)** | **DEFERRED / REJECTED** | Copyleft conflict until app license policy (`OI-12`) is decided |
| **Zynkware SDK / True Scanner** | **REJECTED** | Unclear license / paid watermark model |

---

## 5. Mandatory Pre-Admission Checklist Per Asset (PRD §17.4)

No dependency, native `.so`, or ML model enters `app/build.gradle.kts` or `assets/` without documenting all of:
1. Source code license
2. Compiled AAR/JAR license & provenance
3. Native `.so` license + included third-party source components (`NOTICE` files)
4. Model architecture license
5. Weights / inference-export license
6. Training dataset & derived-model rights
7. Tokenizer / dictionary / config / font licenses
8. Applicable patent notices
9. Commercial redistribution terms
10. Model checksum (`SHA-256`), exact source URL, version, date, and build inclusion path
11. Transitive dependencies, ABI coverage, APK size delta, network-behavior check, Android API 36/37 compatibility, and explicit approval entry in `DECISION_LOG.md`.

---

## 6. Pending Verification Items (Missing Exact Evidence)
- Exact Maven coordinates + transitive graphs + `NOTICE` files for `NCNN`, `ONNX Runtime`, `Tesseract`, `Leptonica`, `PdfBox-Android 2.0.27.0`, `WorkManager`, and `OpenCV 4.13.0` (`AGP 9.x` & 16 KB ELF page alignment!).
- Exact official download URLs, version tags, licenses, and `SHA-256` hashes for `PP-OCRv5 Latin`, `PP-OCRv6`, `tessdata_fast` English, and `DocQuadNet-256` weights.
- Verification of `MakeACopy` `[R31]` training dataset licenses (`CORD`, `UVDoc`, `DTD`).
- Confirmation whether `Coil` will stay excluded (to avoid pulling transitive `OkHttp`).

---

## 7. Authoritative Technical References (`[R01]`–`[R35]`, Extracted from PRD §25 PDF)

- `[R01]` Android API levels / `uses-sdk`: https://developer.android.com/guide/topics/manifest/uses-sdk-element
- `[R02]` Google Play Target API Level Policy: https://support.google.com/googleplay/android-developer/answer/16561298
- `[R03]` CameraX Image Analysis: https://developer.android.com/media/camera/camerax/analyze
- `[R04]` CameraX Capture an image: https://developer.android.com/media/camera/camerax/take-photo
- `[R05]` OpenCV License: https://opencv.org/license/
- `[R06]` OpenCV 4.13.0 Maven artifact: https://central.sonatype.com/artifact/org.opencv/opencv/4.13.0
- `[R07]` NCNN License: https://github.com/Tencent/ncnn/blob/master/LICENSE.txt
- `[R08]` NCNN README: https://github.com/Tencent/ncnn
- `[R09]` PaddleOCR repository: https://github.com/PaddlePaddle/PaddleOCR
- `[R10]` PP-OCRv5 multilingual/Latin models: https://github.com/PaddlePaddle/PaddleOCR/blob/main/docs/version3.x/algorithm/PP-OCRv5/PP-OCRv5_multi_languages.en.md
- `[R11]` PaddleOCR Android Deployment: https://www.paddleocr.ai/latest/en/version3.x/inference_deployment/cross_platform/android_deployment.html
- `[R12]` Tesseract OCR repository/license: https://github.com/tesseract-ocr/tesseract
- `[R13]` Tesseract `tessdata_fast` license: https://github.com/tesseract-ocr/tessdata_fast/blob/main/LICENSE
- `[R14]` `PdfRenderer` API: https://developer.android.com/reference/android/graphics/pdf/PdfRenderer
- `[R15]` `PdfDocument` API: https://developer.android.com/reference/android/graphics/pdf/PdfDocument
- `[R16]` `PdfBox-Android` README: https://github.com/TomRoush/PdfBox-Android/blob/master/README.md
- `[R17]` `PdfBox-Android` Releases: https://github.com/TomRoush/PdfBox-Android/releases
- `[R18]` Room persistence library: https://developer.android.com/training/data-storage/room
- `[R19]` Storage Access Framework: https://developer.android.com/training/data-storage/shared/documents-files
- `[R20]` Persistent background work (`WorkManager`): https://developer.android.com/develop/background-work/background-tasks/persistent
- `[R21]` Android Print API: https://developer.android.com/reference/android/print/package-summary
- `[R22]` `PrintDocumentAdapter` API: https://developer.android.com/reference/android/print/PrintDocumentAdapter
- `[R23]` Mopria Print from Android / Wi-Fi Direct: https://mopria.org/print-from-android
- `[R24]` Android Security Tips: https://developer.android.com/privacy-and-security/security-tips
- `[R25]` ECMA-376 Office Open XML: https://ecma-international.org/publications-and-standards/standards/ecma-376/
- `[R26]` ML Kit Document Scanner: https://developers.google.com/ml-kit/vision/doc-scanner/android
- `[R27]` Android Gradle Plugin 9.6.0 release notes: https://developer.android.com/build/releases/agp-9-6-0-release-notes
- `[R28]` Kotlin Gradle compatibility: https://kotlinlang.org/docs/gradle-configure-project.html
- `[R29]` Gradle compatibility matrix: https://docs.gradle.org/current/userguide/compatibility.html
- `[R30]` MakeACopy README & architecture: https://github.com/egdels/makeacopy
- `[R31]` MakeACopy DocQuadNet training README: https://github.com/egdels/makeacopy/blob/main/training/README.md
- `[R32]` Android Macrobenchmark overview: https://developer.android.com/topic/performance/benchmarking/macrobenchmark-overview
- `[R33]` Zain Scanner Android feature page: https://seniormohammed1995-hue.github.io/AboZainScanner-Releases/android.html
- `[R34]` Zain Scanner public releases repository: https://github.com/seniormohammed1995-hue/AboZainScanner-Releases
- `[R35]` Android NDK ABIs: https://developer.android.com/ndk/guides/abis
