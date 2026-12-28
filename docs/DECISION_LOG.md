# Decision Log — Android Offline Document Scanner

**Document ID:** `DOC-09`  
**Version:** 1.0  
**Status:** Living Governance Record  
**Review Date:** 2026-12-28  
**Change-Control Rule (PRD §0):** Any modification to an approved decision must be appended here with rationale, impact, affected requirements/files, and explicit Product Owner approval.

---

## 1. Established & Confirmed Decisions

| Decision ID | Date | Decision | Source / Authority | Status | Impact / Affected Docs |
|---|---|---|---|---|---|
| `DEC-001` | 2026-12-28 | Standalone Android app only; no Windows/macOS/PC client or sync | PRD §0.2 (`GOV-01`) | **APPROVED** | Scope bounded to Android |
| `DEC-002` | 2026-12-28 | Zero paid APIs, subscriptions, quotas, Cloud OCR, Cloud PDF, analytics, ads, or user accounts in v1 | PRD §0.2 (`GOV-02`, `GOV-05`) | **APPROVED** | Prohibits Firebase, Scanbot, ML Kit Doc Scanner |
| `DEC-003` | 2026-12-28 | 100% offline core processing; all required runtimes, models, weights bundled in APK/AAB (no mandatory downloads) | PRD §0.2 (`GOV-03`) | **APPROVED** | Excludes ML Kit Doc Scanner & dynamic model fetch |
| `DEC-004` | 2026-12-28 | English & Latin-script OCR only; Arabic OCR/models/RTL OCR out of scope; Arabic UI not approved. **All app UI & engineering deliverables in English (`en`)** | PRD §0.2 (`GOV-06`), User instruction (2026-12-28) | **APPROVED** | `docs/*.md`, app strings, OCR corpus |
| `DEC-005` | 2026-12-28 | Immutable original documents; substantive edits/exports create new verifiable outputs via atomic safe-save | PRD §0.2 (`GOV-07`), §10.5 | **APPROVED** | `core/storage`, `engine/pdf` |
| `DEC-006` | 2026-12-28 | No unauthorized reverse engineering, copying, or unmeasured equivalence claims vs CamScanner / Zain Scanner | PRD §0.2 (`GOV-08`, `GOV-09`) | **APPROVED** | Docs, code, store listing |
| `DEC-007` | 2026-12-28 | ISO/IEC 7810 ID-1 card geometry (`85.60 × 53.98 mm`, `3.18 mm` corner radius) with mandatory A4 Layout A (1-page, `40 mm` top/bottom, `109.04 mm` gap, `X=105 mm`) and Layout B (2-page, `40 mm` top, `X=105 mm`) | PRD §6, Init prompt | **APPROVED** | `feature/idcard`, `QA_BENCHMARK_PLAN.md` |
| `DEC-008` | 2026-12-28 | Complete Arabic PRD PDF (`67 pages`) is authoritative; truncated English MD (`Sections 0–4.4`) superseded | User upload (2026-12-28) | **APPROVED** | Closes `FR-CAM-006` duplicate |
| `DEC-009` | 2026-12-28 | Engineering documentation lives canonically in `docs/` as 9 cross-referenced English Markdown files; creating docs does **not** authorize coding | User Q3 answer (2026-12-28) | **APPROVED** | `docs/*.md` |
| `DEC-010` | 2026-12-28 | Plan removal of all Firebase, App Check, Google Services, Secrets, Retrofit, OkHttp, and logging-interceptor deps from starter template; **no files modified or removed until explicit approval** | User Q2 answer (2026-12-28) | **APPROVED (Audit Only)** | `DEPENDENCY_AUDIT.md` §1.3 |
| `DEC-011` | 2026-12-28 | Retain starter placeholders `"My Application"` and `com.example` untouched until PRD/Architecture Freeze | User Q4 answer (2026-12-28) | **APPROVED (Interim)** | Logged as `OI-01` |
| `DEC-012` | 2026-12-28 | Secure Redaction (`FR-ANN-007`) excluded from v1 until underlying content/metadata removal is proven | PRD §1.3, §11.3 | **APPROVED (Deferred)** | No black-box "redaction" claims |
| `DEC-013` | 2026-12-28 | CameraX for capture; OpenCV classical pipeline as initial detection baseline (manual corner correction always available); Room for metadata + independent file storage; `PdfRenderer` / `PdfDocument`; manual DI initially; no unnecessary custom C++ | PRD §4–5, §10, §12, §15 | **APPROVED (Baseline)** | `ARCHITECTURE.md` |

---

## 2. Conditional / Candidate Decisions (Require Spike & Approval)

| Decision ID | Candidate | Condition / Gate Before Finalizing | Tracked Issue |
|---|---|---|---|
| `CAND-001` | `PaddleOCR PP-OCRv5 Latin` vs `PP-OCRv6` (with `Tesseract` English baseline) | Same-device 300-page benchmark + independent weight/dataset license audit + SHA-256 hashes | `OI-11`, `OI-16` |
| `CAND-002` | `NCNN` vs `ONNX Runtime` (**choose exactly one** for Release) | Same-device latency, RAM, APK size, ABI, stability, CPU-only baseline test | `OI-11`, `R-01` |
| `CAND-003` | `PdfBox-Android 2.0.27.0` (no JCenter JPX addon) | 140-PDF fixture compat, security scan, AGP 9.x & R8 build spike | `OI-13`, `R-03`, `R-04` |
| `CAND-004` | Direct minimal ECMA-376 OOXML DOCX writer (`XmlSerializer` + `ZipOutputStream`) | Clean open in Word, LibreOffice, and Google Docs on 300-doc corpus | `R-08` |
| `CAND-005` | `DocQuadNet-256` ML detector fallback | Legal/dataset provenance audit (`CORD`, `UVDoc`, `DTD`) + superiority over OpenCV baseline | `OI-16` |
| `CAND-006` | `WorkManager` (+ FGS type for API 34+) for long jobs | Confirm per-job persistence/cancellation/thermal requirements | `ARCHITECTURE.md` §6 |
| `CAND-007` | `Room FTS4` local text search index | Measure DB growth & write overhead first | `PRD §12.4` |
| `CAND-008` | `ML Kit Face Detection` (bundled only) for ID photo check | Independent proof of value + bundled-only & license audit | `DEPENDENCY_AUDIT.md` §2 |
| `CAND-009` | `PdfDocument` integer A4 (`595×842 pt`) vs `PdfBox-Android` float `MediaBox` for ID-1 PDFs | Precision & multi-printer physical ruler test (`DEF-10`) | `R-05` |

---

## 3. Explicitly Rejected Decisions

| Decision ID | Rejected Option | Reason |
|---|---|---|
| `REJ-001` | ML Kit Document Scanner | Dynamic Google Play services download violates `GOV-03` |
| `REJ-002` | Scanbot SDK / CamScanner SDK / True Scanner | Paid / non-standalone / watermark monetization violates `GOV-01`/`GOV-02` |
| `REJ-003` | MuPDF | AGPL / commercial licensing incompatible pending `OI-12` |
| `REJ-004` | JP2Android (JCenter) | Discontinued JCenter source & unverified provenance |
| `REJ-005` | Retaining Retrofit / OkHttp / Firebase for hypothetical future use | Explicitly forbidden by `DEC-002`/`DEC-010` |
| `REJ-006` | Dual OCR runtimes in Release without evidence | Prohibited by PRD §8.3 |
| `REJ-007` | Broad storage perms (`READ_MEDIA_IMAGES`, `READ_EXTERNAL_STORAGE`, `MANAGE_EXTERNAL_STORAGE`) | Violates Play Policy & PRD §16.3 |

---

## 4. Decisions Pending Explicit Product Owner Sign-Off

All pending items are tracked in `OPEN_ISSUES.md` §1 (`OI-01` through `OI-19`). No item above may be transitioned to `APPROVED` without explicit user confirmation recorded with date and rationale.
