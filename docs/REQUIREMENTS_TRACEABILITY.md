# Requirements Traceability Matrix — Android Offline Document Scanner

**Document ID:** `DOC-02`  
**Version:** 1.0  
**Status:** Draft for Product Owner Review — Not Authorization to Code  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (Sections 0–26, 67 pages)  
**Cross-References:** `PRD_REVIEW.md` (defects), `ARCHITECTURE.md` (modules/engines), `QA_BENCHMARK_PLAN.md` (test details), `IMPLEMENTATION_ROADMAP.md` (phase gates), `OPEN_ISSUES.md` (unresolved items).

> **Verification Status Legend:**  
> - `NOT STARTED` — Implementation has not begun.  
> - `UNEXECUTED` — Test/audit requires implementation, real device, printer, or external dataset.  
> - `BLOCKED-PO` — Waiting on explicit Product Owner confirmation or open decision.  
> - `DEFERRED` — Explicitly out of v1.0 release scope pending future proof.  
> - `READ-ONLY VERIFIED` — Confirmed statically in starter repository inspection (2026-12-28).

> **ID Convention Note:** IDs `GOV-*`, `FR-CAM-*`, `FR-GEO-*`, `FR-IMG-*`, `FR-DOC-*`, `FR-OCR-*`, `FR-ANN-*`, `FR-PRN-*`, `FR-SHR-*` match the PRD verbatim. Because PRD §3.6/§10.3, §3.3/§7, §6, §12, §16, §18, and §23 define requirements without formal IDs, this matrix assigns **derived tracking IDs** (`FLT-*`, `ID1-*`, `PDF-*`, `NFR-*`, `SEC-*`, `RG-*`) explicitly tagged `[DERIVED]` for traceability.

---

## 1. Governing Constraints (PRD §0.2)

| ID | Summary | Source | Component / Boundary | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|
| `GOV-01` | Standalone Android app only; no Windows/macOS/PC client | §0.2, §1.3 | Project Scope / Release | P0 | Scope review & repo inspection | `NOT STARTED` |
| `GOV-02` | No paid APIs, subscriptions, per-op fees, quotas, Cloud OCR, or Cloud PDF | §0.2, §1.3 | All Modules / Deps | P0–P12 | Dependency & license audit (`DEPENDENCY_AUDIT.md`) | `BLOCKED-PO` (starter has Firebase/net deps) |
| `GOV-03` | Core processing local; models & runtimes bundled; no mandatory on-demand downloads | §0.2, §8.3, §16.2 | `engine/ocr`, Packaging | P6, P11 | Static APK/AAB inspection + live-network capture | `NOT STARTED` |
| `GOV-04` | No automatic upload of images, PDFs, OCR text, or metadata to project servers | §0.2, §16.2 | All Modules / Manifest | P1, P11 | Manifest audit + device packet capture | `NOT STARTED` |
| `GOV-05` | No user accounts, analytics, tracking, ads, or AdMob in v1 | §0.2, §1.3 | Build / Manifest / UI | P1, P11 | Dependency, manifest, and SBOM audit | `BLOCKED-PO` (starter has Firebase/AppCheck) |
| `GOV-06` | English & Latin OCR only; no Arabic OCR/models/RTL OCR; Arabic UI unapproved | §0.2, §1.3 | `engine/ocr`, `res/` | P0, P6 | Model inventory & resource review | `NOT STARTED` (app language = English) |
| `GOV-07` | Original document remains immutable; edits/exports produce new verifiable outputs | §0.2, §10.5, §12.4 | `core/storage`, `engine/pdf` | P2, P8 | Integration test + SHA-256 invariance check | `NOT STARTED` |
| `GOV-08` | No claim of algorithmic equivalence to CamScanner/Zain Scanner without reproducible measurement | §0.2, §1.4–1.5 | Docs / Store Listing | P0, P12 | Play metadata & docs review | `NOT STARTED` |
| `GOV-09` | No unauthorized reverse engineering, code/asset/trademark copying | §0.2, §1.4, §17.2 | All Code / Assets | P0–P12 | Provenance & license audit | `NOT STARTED` |
| `GOV-10` | No coding, repo creation, GitHub edits, or pushes before explicit approval | §0.2, §20 | Governance | P0 | Repo read-only status check | `READ-ONLY VERIFIED` |

---

## 2. Functional Requirements — Camera & Scanning (PRD §3.1, §4)

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `FR-CAM-001` | CameraX live preview with safe lifecycle binding/teardown | P0 | §3.1, §4.1 | `feature/scan` | P3 | Real-device UI + 100× open/close stress test | `NOT STARTED` |
| `FR-CAM-002` | `ImageAnalysis` with `STRATEGY_KEEP_ONLY_LATEST`; close `ImageProxy` in `finally` on all paths | P0 | §3.1, §4.1–4.3 | `feature/scan` | P3 | Unit test (fake frame exception path) + device leak check | `NOT STARTED` |
| `FR-CAM-003` | Lightweight analysis target (~480×640 or max side ≈640 px, 8–15 FPS initial target, not guarantee) | P0 | §3.1, §4.2 | `feature/scan` | P3 | Analyzer timing trace across device tiers | `UNEXECUTED` |
| `FR-CAM-004` | Separate `ImageCapture` use case; re-detect boundaries on full-res image after capture | P0 | §3.1, §4.1, §4.4 | `feature/scan`, `engine/opencv` | P3 | Integration + device capture test | `NOT STARTED` |
| `FR-CAM-005` | Autofocus, tap-to-focus, torch/flash per device capabilities | P1 | §3.1 | `feature/scan` | P3 | Real-device test (with/without flash) | `UNEXECUTED` |
| `FR-CAM-006` | Auto Capture only after boundary, area, displacement, sharpness, and glare stabilize across frames | P1 | §3.1, §4.4 | `feature/scan` | P3 | State-machine unit tests + 5-tier device benchmark | `NOT STARTED` |
| `FR-CAM-007` | Handle permission denial, camera-in-use, disconnect, rotation, background/foreground | P0 | §3.1, §4.3, §19.5.1 | `feature/scan` | P3 | Instrumentation + real-device fault-injection | `UNEXECUTED` |

*Note:* The earlier truncated English draft duplicated `FR-CAM-006`. Confirmed **unique** in the authoritative Arabic PDF (p. 10).

---

## 3. Functional Requirements — Geometry & Cropping (PRD §3.2, §5)

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `FR-GEO-001` | OpenCV Canny / Contours / `approxPolyDP` baseline with quality checks | P0 | §3.2, §5.1 | `engine/opencv` | P3 | Detection corpus (250 imgs); Recall / FPR / corner error | `NOT STARTED` |
| `FR-GEO-002` | Manual 4-corner editor preventing crossing edges or invalid polygons | P0 | §3.2, §5.2 | `feature/scan` | P3 | Geometry validator unit tests + Compose UI test | `NOT STARTED` |
| `FR-GEO-003` | `getPerspectiveTransform` and `warpPerspective` (no unneeded `findHomography`/RANSAC for 4 pts) | P0 | §3.2, §5.1–5.2 | `engine/opencv` | P3 | Unit test on synthetic quads + aspect ratio check | `NOT STARTED` |
| `FR-GEO-004` | Order corners around centroid; validate determinant, convexity, orientation, non-intersection | P0 | §3.2, §5.2 | `engine/opencv` | P3 | Unit tests (rotated, extreme skew, degenerate quads) | `NOT STARTED` |
| `FR-GEO-005` | Save original image before cropping/processing; allow revert | P0 | §3.2, §12.2 | `core/storage` | P2–P3 | Integration test + SHA-256 original check | `NOT STARTED` |
| `FR-GEO-006` | Warn on blur, glare, partial crop, or detection failure; never silently export distorted output | P0 | §3.2, §5.2 | `feature/scan`, `engine/opencv` | P3 | Quality-flag unit tests + UI warning check | `NOT STARTED` |

---

## 4. Functional Requirements — Image Enhancement & Filters (PRD §3.3, §7)

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `FR-IMG-001` | Separate Document Profile, ID Card Profile, and Photo Profile (§7.1) | P0 | §3.3, §7.1 | `feature/image`, `engine/opencv` | P5 | Profile output tests + color-shift check on ID fixtures | `NOT STARTED` |
| `FR-IMG-002` | Original / Processed toggle with Undo and non-destructive reprocessing | P0 | §3.3, §12.5 | `feature/image`, `core/storage` | P5 | Integration test + original hash check | `NOT STARTED` |
| `FR-IMG-003` | Quality Guard: detect color shift, detail loss, clipping, noise, halos; dial back strength | P1 | §3.3, §7.3 | `feature/image`, `engine/opencv` | P5 | 150-img enhancement corpus + blind human review | `NOT STARTED` |
| `FLT-001` `[DERIVED]` | Natural filter (light enhancement, natural color, no aggressive sharpening) | P0 | §3.3, §7.1 | `engine/opencv` | P5 | Enhancement benchmark + visual QA | `NOT STARTED` |
| `FLT-002` `[DERIVED]` | Magic Color filter (illumination balance, text clarity, color protection; no closed-source claim) | P0 | §3.3, §7.2 | `engine/opencv` | P5 | Enhancement benchmark + human review | `NOT STARTED` |
| `FLT-003` `[DERIVED]` | Sharp Text filter (restrained sharpening preventing halos/ringing) | P0 | §3.3, §7.2 | `engine/opencv` | P5 | Edge-halo metric + visual QA | `NOT STARTED` |
| `FLT-004` `[DERIVED]` | Black & White filter (grayscale + illumination + adaptive threshold; barred on color IDs) | P0 | §3.3, §7.1–7.2 | `engine/opencv` | P5 | Profile guard test + document legibility test | `NOT STARTED` |
| `FLT-005` `[DERIVED]` | Grayscale filter (preserve tonal gradations) | P0 | §3.3 | `engine/opencv` | P5 | Histogram/gradation unit test + visual QA | `NOT STARTED` |
| `FLT-006` `[DERIVED]` | Ink Saver filter (lighter background, protect thin lines/stamps/text) | P1 | §3.3, §7.2 | `engine/opencv` | P5 | Thin-line & stamp retention test | `NOT STARTED` |

---

## 5. ID Card Scan — Mandatory Geometric Specifications (PRD §6, §13.4, §24.4) `[DERIVED]`

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `ID1-001` | ISO/IEC 7810 ID-1 dimensions: `85.60 × 53.98 mm`, corner radius `3.18 mm`, ratio `85.60/53.98 ≈ 1.5858` (no stretch); support custom profile | P0 | §6.1, §24.4 | `feature/idcard` | P4 | Unit math tests (`pt = mm*72/25.4`) + PDF parser check | `NOT STARTED` |
| `ID1-002` | Layout A (One A4 Portrait page, `210 × 297 mm`): front `X=62.20, Y=40.00..93.98 mm`; back `X=62.20, Y=203.02..257.00 mm`; gap `109.04 mm`; center `X=105.00 mm` | P0 | §6.2, §24.4 | `feature/idcard`, `engine/pdf` | P4 | Coordinate unit test (target `≤ 0.2 mm`) + physical ruler print test (`±0.5 mm` target) | `NOT STARTED` |
| `ID1-003` | Layout B (Two A4 Portrait pages): Page 1 front & Page 2 back, both `X=62.20, Y=40.00 mm`, center `X=105.00 mm`, identical dims & radius | P0 | §6.3, §24.4 | `feature/idcard`, `engine/pdf` | P4 | Coordinate unit test + rendered PDF check + physical print test | `NOT STARTED` |
| `ID1-004` | Perspective rectify first, then anti-aliased rounded-corner mask (`3.18 mm` radius); no unwanted white border | P0 | §6.6 | `feature/idcard` | P4 | Edge/mask visual & corner-data-loss test | `NOT STARTED` |
| `ID1-005` | 300 DPI raster target: `1011 × 638 px` (last indices `1010, 637`; note rounding vs `1011.02 × 637.56`) | P0 | §6.5, §24.1 | `feature/idcard` | P4 | Homography index boundary unit test | `NOT STARTED` |
| `ID1-006` | Persist `IdCardSession` front side before prompting back; cancelling/killing back capture preserves front | P0 | §6.7, §19.5.1 | `feature/idcard`, `core/data` | P4 | Process-death instrumentation test | `UNEXECUTED` |
| `ID1-007` | Verify `PdfDocument` integer-point A4 (`595×842 pt`) vs `PdfBox-Android` float `MediaBox` (`595.2756×841.8898 pt`) | P0 | §6.4 | `engine/pdf` | P4 | PDF geometry spike & independent viewer check | `NOT STARTED` |

---

## 6. Functional Requirements — Document Management & Storage (PRD §3.4, §12)

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `FR-DOC-001` | Local document list: name, date, page count, status, thumbnail | P0 | §3.4, §12.1 | `feature/documents`, `core/data` | P2 | Room DAO tests + Compose UI test | `NOT STARTED` |
| `FR-DOC-002` | Page operations: reorder, delete, rotate, add, replace (UUID page IDs + `position`, transactional) | P0 | §3.4, §12.4 | `feature/documents`, `core/data` | P2 | Room transaction + crash-consistency tests | `NOT STARTED` |
| `FR-DOC-003` | Import PDFs via `ACTION_OPEN_DOCUMENT` and images via Photo Picker / SAF (no broad storage perms) | P0 | §3.4, §12.3, §16.3 | `core/storage` | P2 | SAF/Photo Picker integration test + manifest audit | `NOT STARTED` |
| `FR-DOC-004` | Retain imported PDF original without permanently rasterizing pages to display or reorder | P0 | §3.4, §10.3 | `core/storage`, `engine/pdf` | P2, P8 | Storage directory inspection + original SHA-256 test | `NOT STARTED` |
| `FR-DOC-005` | Temporary operations resumable, cancellable, or safely cleaned after crash via `RecoveryManager` | P0 | §3.4, §12.5 | `core/storage`, `core/jobs` | P2 | Process-kill injection across job states | `UNEXECUTED` |

---

## 7. Functional Requirements — OCR & Export (PRD §3.5, §8, §9)

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `FR-OCR-001` | On-device offline OCR without network connection or upload | P0 | §3.5, §8.3 | `engine/ocr`, `feature/ocr` | P6 | Live-network capture + airplane-mode test | `UNEXECUTED` |
| `FR-OCR-002` | English + verified Latin-script model set; no Arabic OCR | P0 | §3.5, §8.2, §22.1 | `engine/ocr` | P6 | Model inventory + Latin corpus test | `BLOCKED-PO` (exact Latin language list open) |
| `FR-OCR-003` | Structured output: `OcrDocument` → pages, geometry, blocks, lines, words, bbox, confidence, readingOrder | P0 | §3.5, §8.1 | `core/model`, `core/data`, `engine/ocr` | P6–P7 | Schema unit tests + Room round-trip test | `NOT STARTED` |
| `FR-OCR-004` | TXT export preserving paragraphs, column separation, lists, optional page separators | P0 | §3.5, §9.2 | `feature/export` | P7 | Export fixture assertions | `NOT STARTED` |
| `FR-OCR-005` | Editable OOXML DOCX export (default editable text, NOT full-page image wrapper) via scoped writer (`ECMA-376`) | P1 | §3.5, §9.3, §9.5 | `feature/export` | P7 | 300-doc corpus; open without repair in Word & LibreOffice & Google Docs | `NOT STARTED` |
| `FR-OCR-006` | Searchable PDF with invisible text layer mapped to PDF points (`CropBox`/`MediaBox`/`rotation`) | P1 | §3.5, §9.4 | `feature/export`, `engine/pdf` | P7 | Independent reader search/select/copy test | `NOT STARTED` |

---

## 8. PDF Engine & Utilities (PRD §3.6, §10) `[DERIVED]`

| ID | Group / Utility | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `PDF-001` | View & preview PDF pages via `PdfRenderer` (worker thread, seekable FD, serialized locking) | P0 | §3.6, §10.1 | `engine/pdf` | P8 | Render matrix test + 500-page / 100 MB stress test | `NOT STARTED` |
| `PDF-002` | Create PDF from content/images via `PdfDocument` (or precision adapter) with EXIF correction | P0 | §3.6, §10.1, §10.3 | `engine/pdf` | P8 | Page size/EXIF/DPI test + reopen smoke test | `NOT STARTED` |
| `PDF-003` | Merge / Split PDFs (preserve resources/links/forms where supported; conditional on `PdfBox-Android`) | P0 | §3.6, §10.2–10.3 | `engine/pdf`, `feature/pdf` | P8 | 140-PDF corpus + structure preservation check | `BLOCKED-PO` (`PdfBox-Android` conditional) |
| `PDF-004` | Reorder / Delete / Rotate without rasterizing; preserve `MediaBox`/`CropBox`/`Rotation` | P0 | §3.6, §10.3 | `engine/pdf`, `feature/pdf` | P8 | Object-preservation + viewer test | `BLOCKED-PO` (`PdfBox-Android` conditional) |
| `PDF-005` | Page numbering (format `Page X of Y`, start num, position, font, color, bg/border) | P1 | §3.6, §10.3 | `feature/pdf` | P8 | Geometry across rotated & mixed-box pages | `NOT STARTED` |
| `PDF-006` | Text & image watermarks (opacity, scale, rotation, page range; labeled non-DRM) | P1 | §3.6, §10.3 | `feature/pdf` | P8 | Reader render check + disclaimer check | `NOT STARTED` |
| `PDF-007` | Headers / Footers / Backgrounds without destroying original vector/text | P1 | §3.6, §10.3 | `feature/pdf` | P8 | Structural inspection + 2 independent readers | `NOT STARTED` |
| `PDF-008` | PDF ↔ Images (PDF to PNG/JPEG/WebP page-by-page; extract embedded XObjects; Images to PDF) | P1 | §3.6, §10.3 | `feature/pdf` | P8 | Memory profile (100-page) + output verification | `NOT STARTED` |
| `PDF-009` | Compression (lossless where possible; JPEG re-encode/downsample with consent; no guarantee every file shrinks) | P1 | §3.6, §10.3 | `feature/pdf` | P8 | Size/visual comparison + consent UI test | `NOT STARTED` |
| `PDF-010` | Password to Open & Permissions Password (never log/store passwords in DB); advanced forms/XFA/JPX conditional | P1 / P2 | §3.6, §10.2–10.3 | `feature/pdf` | P8 | Reader interoperability + log-leak scan | `BLOCKED-PO` (Forms/XFA/JPX scope open) |

---

## 9. Annotation & Signature Requirements (PRD §3.7, §11)

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `FR-ANN-001` | Visible signature (draw, PNG import, typed text); stored locally with user consent; explicitly non-PKI | P1 | §3.7, §11.1 | `feature/annotation` | P9 | 120-case annotation suite + UI disclosure check | `NOT STARTED` |
| `FR-ANN-002` | Built-in + custom imported stamps | P1 | §3.7, §11.1 | `feature/annotation` | P9 | Placement/coordinate mapper test | `NOT STARTED` |
| `FR-ANN-003` | Highlight, Strikethrough, Underline (text markup if text exists; freehand overlay on scans) | P1 | §3.7, §11.1 | `feature/annotation` | P9 | Multi-reader rendering test | `NOT STARTED` |
| `FR-ANN-004` | Pen, line, rectangle, circle, note/comment using `CoordinateMapper` | P1 | §3.7, §10.4, §11.1 | `feature/annotation` | P9 | Coordinate test across rotation/CropBox | `NOT STARTED` |
| `FR-ANN-005` | Vector operation-history Undo/Redo (not full Bitmap snapshots) | P1 | §3.7, §11.1, §12.5 | `feature/annotation` | P9 | Memory + multi-step undo/redo unit tests | `NOT STARTED` |
| `FR-ANN-006` | Explicit save mode distinction: Editable Save vs Flattened Export (never silently flatten only) | P1 | §3.7, §11.2 | `feature/annotation` | P9 | Output structure check + UI labeling test | `NOT STARTED` |
| `FR-ANN-007` | Secure Redaction (true content-stream/image/vector/metadata removal) | P2 | §3.7, §11.3 | Deferred | Deferred | Deferred until verified removal proof exists | `DEFERRED` |

---

## 10. Printing & Sharing Requirements (PRD §3.8, §13, §14)

| ID | Requirement | Priority | PRD Ref | Module | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|---|
| `FR-PRN-001` | Android Print Framework (`PrintManager`, `PrintDocumentAdapter`, `PrintAttributes`) | P1 | §3.8, §13.1–13.2 | `feature/print` | P10 | Layout/write lifecycle tests + Mopria/OEM service test | `UNEXECUTED` |
| `FR-PRN-002` | Actual Size vs Fit to Page handling; disclose Print Service controls final scaling | P1 | §3.8, §13.2, §13.4 | `feature/print` | P10 | Physical ID-1 A4 ruler measurement (`±0.5 mm` target) | `UNEXECUTED` |
| `FR-PRN-003` | Wi-Fi printing via compatible Print Service (no custom printer protocol in MVP); disclose external handoff | P1 | §3.8, §13.1, §13.3 | `feature/print` | P10 | Real-device Mopria/OEM printer test + disclosure check | `UNEXECUTED` |
| `FR-SHR-001` | Share exported copy via `FileProvider` `Content URI` + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION`; cleanup temp share files | P0 | §3.8, §14 | `core/storage` | P10 | Attacker-app URI grant test + Intent test | `NOT STARTED` |
| `FR-SHR-002` | WhatsApp handoff via standard Android Sharesheet (no WhatsApp API/SDK, no auto-send) + external sync warning | P1 | §3.8, §14 | `core/storage` | P10 | Real-device share test (if WhatsApp installed) | `UNEXECUTED` |

---

## 11. Non-Functional, Security & Release-Gate Traceability `[DERIVED]`

| ID | Category / Requirement | PRD Ref | Responsible | Phase | Verification Method | Status |
|---|---|---|---|---|---|---|
| `SEC-001` | No Firebase, analytics, ads, HTTP clients, or `INTERNET` permission unless explicitly justified | §16.2 | Build / Manifest | P1, P11 | Gradle/dependency/manifest audit + live packet capture | `BLOCKED-PO` (starter deps) |
| `SEC-002` | Minimal permissions: `CAMERA` runtime, optional `VIBRATE`; no `READ_MEDIA_IMAGES`, `READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`, `ACCESS_FINE_LOCATION` | §16.3 | Manifest / `feature/scan` | P1, P3, P11 | Merged-manifest audit + Play policy check | `NOT STARTED` |
| `SEC-003` | Exclude user documents, images, OCR, DB from Android Auto Backup & Data Extraction Rules | §16.4 | Manifest / `res/xml/` | P2, P11 | Backup/restore test on device | `BLOCKED-PO` (starter `allowBackup="true"`) |
| `SEC-004` | Never log OCR text, PDF passwords, file contents, or document metadata; sanitize crash reports | §16.4, §16.6 | All Modules | P1–P11 | Static log scan + crash-fixture test | `NOT STARTED` |
| `SEC-005` | Safe atomic save: temp file in private storage → flush/close → reopen & validate → atomic rename → Room tx → cleanup | §10.5, §12.4 | `core/storage`, `engine/pdf` | P2, P8 | Low-disk + crash-during-write test | `NOT STARTED` |
| `SEC-006` | Evaluate app-level encryption (Android Keystore) for DB/files vs OS sandbox | §16.4, §22.1 | Security / `core/data` | P0, P11 | Threat model review | `BLOCKED-PO` (open decision) |
| `NFR-001` | Bounded memory: never decode all PDF bitmaps at once (`2480×3508 ARGB_8888 ≈ 33.2 MiB`/page); monitor native heap | §18.2 | `engine/pdf`, `engine/ocr` | P6–P11 | Profiler + dumpsys + 100-page stress test | `UNEXECUTED` |
| `NFR-002` | OCR/processing runs page-by-page with bounded queue via Coroutines (`IO`/`Default`) or `WorkManager` | §15.4, §18.2 | `core/jobs` | P2, P6 | WorkManager/cancel/thermal test | `UNEXECUTED` |
| `NFR-003` | Cold/warm start, frame analysis, warp, OCR latency, PDF render, peak RAM, CPU/thermal, battery, ANR/crash | §18.3 | All Engines | P11 | Macrobenchmark + Microbenchmark + Perfetto | `UNEXECUTED` |
| `NFR-004` | Native ABI strategy: `arm64-v8a` priority; optional `armeabi-v7a` / `x86_64` based on justified base & size | §21.2 | Build Config | P6, P11 | APK analyzer + device ABI test | `NOT STARTED` |
| `RG-001`–`008` | Final release gates: Functional, Image/OCR, PDF/DOCX, Performance, Privacy, Licensing, Device, Release | §23.2 | Release / QA | P12 | Gate checklist in `QA_BENCHMARK_PLAN.md` §7 | `UNEXECUTED` |

---

## 12. Requirement Counts Summary

- **Governing Decisions (`GOV-*`):** 10
- **Formal PRD `FR-*` IDs:** 39 (**23 P0**, **15 P1**, **1 P2 deferred**)
- **Derived Tracking IDs:** 6 Filters (`FLT-*`), 7 ID-1 (`ID1-*`), 10 PDF (`PDF-*`), 6 Security (`SEC-*`), 4 NFR (`NFR-*`), 8 Release Gates (`RG-*`) = 41 derived tracking rows
- **Verified Code/Test Passes Completed:** **0** (documentation phase only; zero coding started)
