# QA, Corpus & Benchmark Plan — Android Offline Document Scanner

**Document ID:** `DOC-06`  
**Version:** 1.0  
**Status:** Draft for Product Owner Review — **ALL Benchmarks & Runtime Tests UNEXECUTED**  
**Review Date:** 2026-12-28  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (§6.8, §8.5, §9.5, §13.4, §18, §19, §23, §24)  
**Cross-References:** `REQUIREMENTS_TRACEABILITY.md` (IDs), `PRD_REVIEW.md` (`DEF-02`/`DEF-03` BiDi threshold notes), `OPEN_ISSUES.md` (PO sign-off items).

> **Evidence Integrity Rule:** Writing a test plan or unit test file is **never** proof of passing. No real-device, emulator, OCR accuracy, camera FPS, thermal, PDF compatibility, packet-capture, or physical-printer test has been executed in this environment. Every metric below is a **target threshold**, not a measured result.

---

## 1. BiDi Threshold Verification Notice

As documented in `PRD_REVIEW.md` (`DEF-02`, `DEF-03`), several inequality glyphs in the Arabic PDF rendered visually mirrored due to RTL BiDi layout. This plan records the **engineering-intended semantics** and marks them **`[CONFIRM-PO]`** until explicitly signed off (`OI-03`).

---

## 2. Reference Test Corpus Targets (PRD §19.1 & §24.2–24.3)

All fixtures must be **synthetic or properly licensed** with pinned version & SHA-256 hash — **no real private user documents**.

| Corpus | Target Volume | Required Coverage |
|---|---:|---|
| Document Scanning | 300 images | Diverse documents & hard lighting/angle cases |
| Detection | 250 images | Cluttered backgrounds, shadows, rotation, overlapping edges |
| Enhancement | 150 images | Illumination gradients, shadows, noise, color preservation |
| OCR Recognition | 300 pages | Printed English / Latin script, tables, multi-column |
| ID Scan | 120 synthetic cards | Front/back, multiple profiles, capture quality variance |
| PDF Engine | 140 files | Non-standard `MediaBox`≠`CropBox`, rotations (`0/90/180/270°`), embedded/subset/missing fonts, vector/scanned/mixed, bookmarks/annotations/links/AcroForms/XFA, encryption/permissions, JPEG/PNG/CMYK/transparency/masks/JPX, corrupt/truncated/huge pages |
| Annotation | 120 cases | Markup, shapes, signatures, stamps, Undo/Redo, save modes |
| DOCX / OCR Export | 300 docs | Split: 40 simple text, 40 headings/paragraphs, 40 multi-column, 40 simple tables, 30 complex tables, 30 images/charts, 30 invoices/receipts, 30 low-quality, 20 mixed (sum = 300 ✓) |
| Print | 100 cases | Media sizes, orientations, scaling modes, printers/services |

**Non-overlap rule (PRD §19.5):** Test suite counts (`PDF Utilities 160`, `Print 100`, `Annotation 120`, `PDF Engine 140`, `OCR Export 300`) **may overlap** and must not be summed as a single unique test count until individual Test Case IDs exist (each TC must carry ID, preconditions, steps, fixture/hash, build ID, expected result, pass/fail).

**OCR Dataset Protocol (PRD §24.2):**
- Normalized reference text with explicit whitespace/punctuation rules.
- Preserve word/line/block coordinates for detection recall.
- Strict **train / tune / test** split — no same-person or same-document leakage across splits.
- Pin preprocessing (resize, color conversion, thresholding, rotation).
- Report **mean, median, P90, and worst-case** (never mean alone).
- Report printed text separately from handwriting, low-quality scans, and per-language subsets.

---

## 3. Quantitative Target Thresholds (Targets Only — `UNEXECUTED`)

### 3.1 Document Detection (PRD §19.2)
| Metric | Intended Target | Status |
|---|---|---|
| Detection Recall | `≥ 97%` `[CONFIRM-PO]` | `UNEXECUTED` |
| False Positive Rate | `≤ 3%` `[CONFIRM-PO]` | `UNEXECUTED` |
| Mean Corner Error | `≤ 1.5%` of doc diagonal `[CONFIRM-PO]` | `UNEXECUTED` |
| Manual Correction | Always available (100%) | `UNEXECUTED` |
| Invalid Geometry | Zero silent exports | `UNEXECUTED` |

### 3.2 OCR & Layout Reconstruction — Clear Printed Text (PRD §8.5, §19.3)
| Metric | Intended Target | Status |
|---|---|---|
| CER (Character Error Rate) | `≤ 3%` `[CONFIRM-PO]` | `UNEXECUTED` |
| WER (Word Error Rate) | `≤ 8%` `[CONFIRM-PO]` | `UNEXECUTED` |
| Numeric Exact Match | `≥ 98%` `[CONFIRM-PO]` | `UNEXECUTED` |
| Reading Order Accuracy | `≥ 97%` `[CONFIRM-PO]` | `UNEXECUTED` |
| Text Detection Recall | `≥ 97%` `[CONFIRM-PO]` | `UNEXECUTED` |
| Simple Table Structure | `≥ 95%` `[CONFIRM-PO]` | `UNEXECUTED` |
| DOCX Clean Open (no repair prompt) | `100%` on corpus in Word, LibreOffice, Google Docs | `UNEXECUTED` |

*Caveat:* Targets apply to the defined clear-print English/Latin corpus only — handwriting is **not** a guaranteed capability.

### 3.3 ID-1 Card Geometry & Physical Print (PRD §6.8, §13.4, §24.4)
| Check | Expected Value / Target | Status |
|---|---|---|
| Card dimensions | `85.60 × 53.98 mm` (`242.6457 × 153.0142 pt`), no stretch | `UNEXECUTED` |
| Corner radius | `3.18 mm` (`9.0142 pt`), no data loss near corners | `UNEXECUTED` |
| Layout A (1 A4 page) | Front `Y=40.00..93.98 mm`, Back `Y=203.02..257.00 mm`, Gap `109.04 mm`, Center `X=105.00 mm` | `UNEXECUTED` |
| Layout B (2 A4 pages) | Page 1 & Page 2 top `Y=40.00 mm`, Center `X=105.00 mm`, identical dims | `UNEXECUTED` |
| PDF coordinate error | `≤ 0.2 mm` centering/placement target | `UNEXECUTED` |
| Physical ruler print error | `|error| ≤ 0.5 mm` `[CONFIRM-PO]` at 100% / Actual Size on tested printers (not universal guarantee) | `UNEXECUTED` |
| Session recovery | Front persisted even if back capture cancelled or process killed | `UNEXECUTED` |

### 3.4 PDF & Export Quality Gates (PRD §9.5, §19.4)
- Every generated PDF reopens cleanly in engine + renders smoke-test thumbnail.
- Validate final outputs in **at least 2 independent PDF readers**.
- Verify fonts/links/annotations/forms are preserved on operations claiming preservation.
- Searchable PDF text is searchable, selectable, and copyable with accurate alignment (not merely visually placed).
- Cancel / low-disk / crash never corrupts the immutable source.
- DOCX contains no overlapping images or broken OOXML relationships.

---

## 4. Stress & Fault-Injection Scenarios (PRD §19.5.1)

| Engine | Mandatory Stress Scenarios | Status |
|---|---|---|
| **CameraX** | 100× open/close camera session; 10-minute continuous session; low-light; orientation changes; camera-busy/disconnect | `UNEXECUTED` |
| **Document Mgmt** | 500-page document; crash during save; Room migrations; duplicate imports; low-disk; revoked SAF URI permission | `UNEXECUTED` |
| **PDF** | 500-page / 100 MB file; 100 sequential edits; 30 crash/recovery injections; corrupt & encrypted PDFs | `UNEXECUTED` |
| **OCR** | Cancel mid-detection/recognition; huge-resolution page; batch OCR under rising thermals; numeric-sensitive docs | `UNEXECUTED` |
| **ID Scan** | Capture front → `kill process` before back; rotate/crop/mirror/EXIF; save both sides in Layout A & B | `UNEXECUTED` |
| **Memory** | Track JVM heap, **native heap**, Bitmap allocations, and GC churn across 100-page processing | `UNEXECUTED` |

---

## 5. Device Tiers & Performance Metrics (PRD §18.1, §18.3, §24.5)

### 5.1 Device Tier Matrix (Provisional — Official Min Spec Set After Measurement)
- **Entry (3–4 GB RAM):** Camera + single image + small PDF + bounded OCR
- **Lower-mid (4–6 GB RAM):** Multi-page / OCR / 50–100-page PDF
- **Mid (6–8 GB RAM):** Long sessions + concurrent export
- **High (8–12 GB RAM):** Large files + advanced PDF + runtime profiling
- **High-end (12+ GB RAM):** Upper bound & thermal throttling behavior

### 5.2 Real-Device Matrix (PRD §24.5)
- Low-RAM physical device (`camera`, `crop`, `page-by-page OCR`, `100-page PDF`)
- Midrange Android 14/15 (`full scan/OCR/PDF/annotation/export`)
- Android 16 / API 36 (`target behavior & runtime regression`)
- Android 17 / API 37 (`edge-to-edge/adaptive/security/API compat`)
- Tablet / foldable (`resizable layout`, `camera preview`, `split layout`)
- Printer-enabled device (`Mopria/OEM print service`, `A4 Actual-Size ID print`)

### 5.3 Performance Metrics & Tools (PRD §18.3 `[R32]`)
Cold/warm start (`Macrobenchmark`), camera frame analysis (`trace + analyzer timings`), detection/warp (`Microbenchmark` on real device), OCR page latency (`detector/recognizer/total`), PDF rendering (`page-size/DPI matrix`), peak RAM (`Profiler + dumpsys`), CPU/thermal (`Perfetto + thermal status`), battery (fixed-duration repeatable runs), ANR/crash (scrubbed logs). Record device model, OS version, ambient/device temperature, battery %, and config with every run.

---

## 6. Test Execution Layers (CI vs Real Device — PRD §19.6)

| Layer | CI Capable? | Real Device? | Available in This Cloud Env? |
|---|:---:|:---:|:---:|
| Unit / pure logic tests | Yes | As needed | Yes (JVM only) |
| Integration tests (Room/Storage/Robolectric) | Partial | Yes (system paths) | Partial (JVM/Robolectric, `sdk=36`) |
| Build / R8 / Lint | Yes | Install/runtime smoke | Build/Lint yes; install smoke **No** |
| Macrobenchmark | Emulator/connected runner (stability varies) | **Yes (final)** | **No** |
| Camera / Thermal / Battery | Insufficient | **Mandatory** | **No** |
| Physical ID-1 Print | **No** | **Mandatory** | **No** |
| Network Audit (manifest + live packet capture) | Static/manifest only | **Mandatory (live capture)** | Static only |
| License / SBOM Audit | Automated inventory | Legal/human review | Partial (needs downloaded artifacts) |

---

## 7. Final Release Gates & Feature DoD (PRD §23.1–23.2)

### Per-Feature Definition of Done (`DoD`)
1. Documented requirement ID & Acceptance Criteria (`REQUIREMENTS_TRACEABILITY.md`).
2. Documented API/model/flow & error states.
3. Unit tests for logic & boundary conditions.
4. Integration tests for linked storage/engine.
5. Real-device test when camera, memory, printer, or native runtime involved.
6. No high-severity warnings or untracked `TODO`s.
7. Release R8 check when code/dependencies change.
8. License/network/privacy audit when dependency/model changes.
9. Focused, minimal diff (no unrelated refactoring).
10. Execution report listing changed files, exact commands run, real results, and limitations.

### Final Release Gates (`RG-001`–`RG-008`)
| Gate | Area | Closure Criteria | Status |
|---|---|---|---|
| `RG-001` | Functional | All P0 pass; each P1 passes or is explicitly declared deferred | `UNEXECUTED` |
| `RG-002` | Image / OCR | Metrics meet agreed targets on versioned corpus | `UNEXECUTED` |
| `RG-003` | PDF / DOCX | Openability, multi-reader compat, and content integrity verified | `UNEXECUTED` |
| `RG-004` | Performance | No recurring crash/ANR; RAM/thermal within device-tier budget | `UNEXECUTED` |
| `RG-005` | Privacy | Zero unauthorized traffic; zero auto-upload; backup rules verified | `UNEXECUTED` |
| `RG-006` | Licensing | Every dependency/model/native asset audited & approved | `UNEXECUTED` |
| `RG-007` | Device | Real-device camera, ID print, and Release install verified | `UNEXECUTED` |
| `RG-008` | Release | Signed artifact + SHA-256 + SBOM + licenses + known limitations | `UNEXECUTED` |
