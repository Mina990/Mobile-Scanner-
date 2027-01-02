# Implementation Roadmap — Android Offline Document Scanner

**Document ID:** `DOC-07`  
**Version:** 1.0  
**Status:** Draft for Product Owner Review — **Implementation Has Not Started**  
**Review Date:** 2026-12-28  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (§20 Phases 0–12, §21 Delivery/Toolchain)  
**Cross-References:** `REQUIREMENTS_TRACEABILITY.md` (IDs per phase), `DEPENDENCY_AUDIT.md` (removal plan & assets), `QA_BENCHMARK_PLAN.md` (gates), `OPEN_ISSUES.md` (blockers).

---

## 1. Execution Governance Loop (PRD §20)

Work proceeds in short, gated increments — never as a single unbounded implementation pass. Every phase follows:

```text
Inspect → Plan → Approval → Implement → Test → Inspect Diff/Evidence → Approval to Push
```

- Zero automatic commits, pushes, GitHub edits, workflow changes, or secrets edits without explicit Product Owner approval.
- Zero programming starts until **Phase 0** exit gate is approved.
- Every phase ends with a real execution report citing changed files, exact commands run, measured results, and explicit limitations/unexecuted items.

---

## 2. Pre-Implementation Isolated Spikes (PRD §26)

Recommended short, disposable spikes in an isolated branch/sandbox **after Phase 0 approval**, before locking Architecture Freeze:
1. **Toolchain Spike:** Validate selected `AGP / Gradle / JDK / Kotlin / KSP / Compose` matrix with `Room`, `CameraX`, and `OpenCV 4.13.0` (resolve mismatch between PRD §21.1 and starter repo — see `OPEN_ISSUES.md` `OI-04`).
2. **ID-1 PDF Precision Spike:** Compare `PdfDocument` integer A4 (`595×842 pt`) vs `PdfBox-Android` float `MediaBox` (`595.2756×841.8898 pt`) and measure physical card accuracy (`DEF-10`).
3. **OCR Runtime Spike (Phase 6):** Same-device comparison of `NCNN` vs `ONNX Runtime` with identical `PP-OCRv5 Latin` / `PP-OCRv6` weights and `Tesseract` English baseline (CPU-only first).
4. **`PdfBox-Android 2.0.27.0` Spike:** Structural merge/split/reorder/forms/annotations/encryption + R8 test on the 140-PDF corpus; verify no JPX/JCenter dependency.
5. **Direct OOXML DOCX Spike:** Generate minimal ECMA-376 DOCX using Android `XmlSerializer` + `ZipOutputStream`; test opening without repair in Word, LibreOffice, and Google Docs.

---

## 3. Phased Delivery Plan (PRD §20.1–20.12)

| Phase | Name | Core Scope & Tasks | Required Deliverables | Exit Gate |
|---:|---|---|---|---|
| **P0** | PRD Approval & Pre-Implementation Decisions | Review all requirements & open decisions (`OPEN_ISSUES.md`); decide UI toolkit, app name/`applicationId`, `minSdk`/`targetSdk`, distribution channel, license policy, encryption policy; confirm dataset inventory & hashes; approve prohibited dependency removal plan | Approved PRD + `DECISION_LOG.md` + UI/platform note + license policy + dataset inventory | Explicit PO sign-off; zero unapproved assumptions |
| **P1** | Repository & Build Baseline | Create/configure approved repo baseline (do **not** touch Zain Scanner repos); remove prohibited Firebase/network deps per `DEPENDENCY_AUDIT.md` §1.3; configure Gradle wrapper, version catalog, dependency locking, verification metadata; set approved package/`applicationId` & signing (keeping secrets outside Git); CI (`compile`, unit test, lint, minified release check); document local build | Clean offline shell building Debug APK, Release AAB, verified empty manifest (zero cloud/analytics/network SDKs) | Clean build + zero prohibited deps in runtime classpath & merged manifest |
| **P2** | Core App & Storage | Room schema + migrations (no destructive migration in Release); asset SHA-256 + private storage repo; SAF/Photo Picker import (PDF/images); library listing, doc/page model, thumbnail pipeline; `RecoveryManager` & temp cleanup; tests (low storage, duplicate import, revoked URI) | Working local library & storage foundation (`FR-DOC-001`–`005`, `FR-GEO-005`) | Unit + Robolectric/integration pass; zero broad storage permissions |
| **P3** | Camera & Scan | CameraX `Preview`/`ImageAnalysis`/`ImageCapture`; bounded executor & `ImageProxy` close-in-`finally`; OpenCV baseline detection + geometry validators; manual 4-corner editor + `warpPerspective`; quality flags, retake, rotation/EXIF; Auto Capture FSM benchmarked across 5 device tiers | Functional capture & crop flow (`FR-CAM-001`–`007`, `FR-GEO-001`–`006`) | Real-device camera/lifecycle check + detection corpus benchmark |
| **P4** | ID Card Engine | ID-1 (`85.60×53.98 mm`, `3.18 mm` radius) + custom profile; front-first persisted `IdCardSession`; Layout A (1-page A4) & Layout B (2-page A4); rounded corners after warp; physical-dimension unit tests & PDF validation; multi-printer ruler test | Exact ID-1 scanning & PDF composition (`ID1-001`–`007`) | Coordinate error `≤ 0.2 mm`; ruler validation on real printers before claiming size accuracy |
| **P5** | Image Enhancement | Implement Natural, Magic Color, Sharp Text, B&W, Grayscale, Ink Saver; Document / ID Card / Photo profiles; Quality Guard + original restore; benchmark on 150+ images (tuning set only) | Non-destructive enhancement engine (`FR-IMG-001`–`003`, `FLT-001`–`006`) | Reject default filter if color/detail degrades; blind review pass |
| **P6** | OCR Runtime Spike & Selection | Isolated spike for `PP-OCRv5 Latin` / `PP-OCRv6` / `Tesseract`; compare `NCNN` vs `ONNX Runtime` on identical model where supported; bundle models in APK (verify zero network download); record URLs, licenses, hashes, sizes; run 300-page corpus on target devices; lock **one** runtime & model | Benchmark report + license dossier + ADR in `DECISION_LOG.md` | Single approved runtime, bundled weights, verified licenses & hashes |
| **P7** | OCR Layout & Export | `OcrDocument` tree (boxes, confidence, reading order); lightweight layout analyzer (columns, paragraphs, tables); TXT exporter; direct OOXML DOCX writer + compatibility fixtures; Searchable PDF invisible text layer mapped to PDF points | Editable DOCX, TXT, Searchable PDF (`FR-OCR-001`–`006`) | Verified openability in independent Office & PDF readers |
| **P8** | PDF Complete & Utilities | `PdfRenderer` viewer/thumbnails; `PdfDocument` image→PDF; evaluate/integrate `PdfBox-Android` for merge/split/reorder/delete/rotate; page numbering & text/image watermarks; PDF↔images & embedded extraction; compression modes w/ consent; password protection test & unsupported-feature report; safe atomic save + recovery | Full PDF engine & utility suite (`PDF-001`–`010`) | 140-PDF corpus + crash/recovery checks + zero silent rasterization |
| **P9** | Annotation & Signature | Shared `CoordinateMapper` (`MediaBox`/`CropBox`/rotation); pen, drawn/imported/typed visible signature; built-in & custom stamps; highlight/strikethrough/underline (text markup or scan overlay); shapes; vector Undo/Redo; separate Editable Save vs Flattened Export; keep Secure Redaction deferred | Annotation suite (`FR-ANN-001`–`006`) | 120-case suite + clear non-PKI disclosures |
| **P10** | Print & Sharing | `PrintManager` + `PrintDocumentAdapter` + `PrintAttributes` (`onLayout`/`onWrite` on media/orientation/DPI changes); Mopria/OEM service testing; physical ID-1 Actual Size ruler check; Sharesheet/WhatsApp handoff via `FileProvider` scoped URI; external service disclosures | Print & sharing (`FR-PRN-001`–`003`, `FR-SHR-001`–`002`) | Real printer & share-intent verification |
| **P11** | Security, Performance & Release Prep | Merged-manifest & permission audit; live-network packet capture; backup/data-extraction tests; dependency/license/SBOM/native audit; Release R8 build + smoke re-test; endurance/low-disk/cancel/thermal/battery tests; distribution channel & signing check; build provenance report | Hardened release candidate package + audit reports | All security/privacy/perf evidence collected |
| **P12** | Release Approval Gate | Review all 8 final gates (`RG-001`–`008` in `QA_BENCHMARK_PLAN.md` §7). Disable/defer any failing advanced feature explicitly — never market unverified features as supported | Signed RC artifact + SHA-256 + SBOM + notices + `mapping.txt` + known limitations | Explicit PO release approval |

---

## 4. Toolchain Snapshot vs. Starter Repo (PRD §21.1)

| Setting | PRD §21.1 Proposal (2026-12-28) | Starter Repo (Verified on Disk) | Action |
|---|---|---|---|
| `compileSdk` | `37` (when stable) | `37` (`minorApiLevel = 0`) | Verify stable SDK/AGP compat |
| `targetSdk` | `36` (Play min effective Aug 31, 2026) | `37` | Confirm Play policy & Robolectric `sdk=36` pin |
| `minSdk` | `26` (tentative) | `24` | Resolve at Phase 0 (`OI-05`) |
| AGP | `9.6.0` | `9.1.1` | Clean-room spike before upgrade (`OI-04`) |
| Gradle Wrapper | `9.9.3` | `9.3.1` | Align with AGP |
| JDK / Java Compat | `JDK 17` | `JavaVersion.VERSION_11` | Align with chosen AGP/Kotlin |
| Kotlin / KGP | `2.5.0` (built-in KGP w/ AGP 9.6) | `2.4.21` (Compose plugin) + `KSP 2.3.14` | Align KSP & Compose compiler plugin |
| Native ABI Priority | `arm64-v8a` primary; optional `armeabi-v7a` / `x86_64` (`PRD §21.2`) | Not configured yet (no native deps) | Set `ndk.abiFilters` only after Phase 6 runtime selection |

---

## 5. Planned Release Artifacts (PRD §21.3)

- Debug APK (internal testing)
- Signed Release APK (if direct distribution chosen) and/or signed AAB (if Google Play chosen — `OI-06`)
- R8 `mapping.txt` archived securely per release
- SBOM + third-party licenses + `NOTICE` files (incl. model/weight/dataset provenance)
- SHA-256 checksums for every artifact and bundled model
- Release notes + explicit known limitations
- **Zero signing keys or secrets inside Git.**

---

## 6. Current Execution Status Matrix (Updated 2027-01-02 — ClearScan v1.0.0)

| Phase | Status | Verified Implementation & Evidence | Remaining External / Hardware Gate |
|---:|---|---|---|
| **P0** | **Aligned** | ClearScan branding, Compose + M3, 100% offline-first, 100% free (zero paid features/ads/billing), permissive license policy (Apache-2.0 / MIT-style / BSD-3 / SIL OFL-1.1) | Formal PO sign-off on store channel (`OI-06`) & optional OCR weights (`OI-11`) |
| **P1** | **DONE & VERIFIED** | Zero Firebase / OkHttp / Retrofit / GMS / ML Kit / Billing / Ads in `releaseRuntimeClasspath`; zero `INTERNET` or broad storage perms in merged `AndroidManifest.xml`; `allowBackup=false`; ProGuard/R8 rules populated | External production signing outside AI Studio (`OI-08`) |
| **P2** | **DONE** | Room v1 (5 entities, no destructive migration), SHA-256 asset hashing, immutable originals, Photo Picker & SAF import, private storage telemetry & temp cache cleanup | Device low-storage stress testing |
| **P3** | **DONE (Code)** | CameraX Preview/Analysis/Capture, OpenCV 4.13.0 multi-strategy edge detection, manual 4-corner magnetic-snap crop editor, perspective warp, quality flags, retake/rotate | Real-device multi-tier camera benchmark |
| **P4** | **DONE & TESTED** | Exact-mm ISO/IEC 7810 ID-1 (`85.60×53.98 mm`, `R=3.18 mm`), multi-card & Repeat ID 1 mode, strict 1 cm margins, A4/A5/A6 dynamic availability, Double Sided duplex mirroring & forced duplex print, A4 Landscape 3-pair cap, live 7-filter strip, auto-clear/exit prompt (6 passing JVM unit tests) | Physical printer caliper verification (`≤ 0.2 mm`) |
| **P5** | **DONE** | All 7 OpenCV filters, Document / ID Card (color-shift guard) / Photo profile chips, Paper Color slider, Apply to All, Prev/Next page navigation, Retake/Delete with confirm, live filter thumbnails | Blind 150-image human grading dataset |
| **P6** | **PARTIAL (Honest Gate)** | Offline embedded PDF text extraction via PdfBox-Android is **LIVE**; manual transcript editor + copy + Room persistence is **LIVE**; Arabic OCR excluded (`OI-10`) | Bundled neural photo-OCR weights (`Tesseract tessdata_fast` / `PP-OCRv5 Latin`) require external download, SHA-256/license verification, and real-device benchmark |
| **P7** | **DONE & TESTED** | TXT, ECMA-376 OOXML `.docx` (`ZipOutputStream` + XML escaping), Searchable PDF (`3 Tr` invisible text layer), digital PDF → TXT/DOCX/PDF export, Copy to clipboard (unit-tested) | Openability test in desktop Word / LibreOffice / Google Docs |
| **P8** | **DONE** | Structural merge, split, inspect, AES-256 lock, unlock/decrypt, watermark/header/footer/page numbers, PDF→images, digital PDF text extraction, target-doc pickers | 140-PDF external compatibility corpus |
| **P9** | **DONE** | Vector pen, highlight, shapes, line/underline/strikethrough, note, signature, stamp, Undo/Redo/Clear, separate Editable Save vs Flattened PDF Export; Secure Redaction excluded (`R-16`) | 120-case human annotation QA matrix |
| **P10** | **DONE (Code & Test)** | `PrintManager` / `PrintDocumentAdapter`, forced duplex for Double Sided ID cards, Custom scale slider (`50–150%`) + Actual Size mode, 2-page exact-mm **100 mm ID-1 Calibration Sheet + Duplex Mirror Target** (unit-tested), `FileProvider` scoped URI sharing | Physical Mopria/OEM printer caliper verification |
| **P11** | **DONE (Code & Build)** | Live On-Device Self-Audit (`OfflineSecurityAuditor`), real ELF32/64 16 KB check (all 64-bit `.so` confirmed `16384`), merged-manifest & classpath audit, ProGuard/R8 rules, in-app **Open-Source Licenses & Third-Party Notices** screen (`18` verified free components incl. transitive libs & bundled SIL OFL fonts) + exportable `.txt` SBOM | External live packet capture on physical test device |
| **P12** | **Awaiting External Gates** | All offline code, tests, free-license attributions, and security checks pass cleanly | Real-device/printer QA, optional OCR weights decision, external packet capture, signed store RC |

