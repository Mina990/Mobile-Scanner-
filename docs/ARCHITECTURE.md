# Architecture Specification — Android Offline Document Scanner

**Document ID:** `DOC-03`  
**Version:** 1.0  
**Status:** Draft for Architecture Freeze — Not Authorization to Code  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (Sections 4–15, 18, 21)  
**Cross-References:** `REQUIREMENTS_TRACEABILITY.md` (IDs), `DEPENDENCY_AUDIT.md` (libraries & licenses), `SECURITY_PRIVACY.md` (privacy/storage controls), `OPEN_ISSUES.md` (open choices).

> **Placeholder Naming Notice:** Per Product Owner directive, starter identifiers `com.example` (namespace/applicationId) and `"My Application"` (app name) remain unchanged until PRD/Architecture Freeze (`OI-01`). All module/package examples below use abstract package roots rather than committing a final application ID.

---

## 1. Architectural Principles (PRD §15.1)

1. **Kotlin-first application layer:** All app, domain, data, and UI orchestration written in Kotlin.
2. **No custom C++ initially:** Avoid hand-written native C++ unless mandated by an approved inference runtime (e.g., NCNN JNI wrapper).
3. **Single-Activity + Jetpack Compose candidate:** PRD §15.1 recommends single-Activity with Compose (`PreviewView` hosted via `AndroidView` where needed) pending a small spike; starter repo already uses Compose + Material 3. Formal confirmation vs Views/Fragments remains open (`OI-02`).
4. **MVVM / UDF with `ViewModel` + `StateFlow`:** Zero image/PDF decoding or Room access inside Composables. Pure Kotlin Use Cases separate business rules from UI and Android `Context`.
5. **Repositories isolate persistence & engines:** Room, private files, SAF, and processing engines sit behind replaceable interfaces for deterministic JVM unit testing.
6. **Manual DI initially:** Constructor injection + manual `AppContainer` keeps plugin complexity low; Hilt is deferred until graph growth justifies annotation-processing overhead.
7. **Strict Offline Isolation:** Zero network clients, zero Firebase/analytics/ad SDKs, zero model downloaders in any layer.

---

## 2. Module & Package Map (PRD §15.2)

Modular packages keep boundaries independent without prematurely splitting into dozens of Gradle subprojects (final single-module package layout vs Gradle multi-module layout to be locked at Phase 1; default recommendation is clean package boundaries inside `:app` with optional engine Gradle modules only if build/test isolation demands it).

```text
app/                         Navigation, app lifecycle, permission orchestration, AppContainer (manual DI)
core/
  ├─ model/                  Pure Kotlin domain models, ID-1 profiles, OcrDocument, value objects
  ├─ data/                   Room database, DAOs, migrations, repositories
  ├─ storage/                Internal app-private files, SAF, Photo Picker, FileProvider, RecoveryManager
  └─ jobs/                   WorkManager workers, bounded queues, progress, cancellation, recovery
feature/
  ├─ scan/                   CameraX flow, Auto Capture FSM, manual corner editor, scan review
  ├─ idcard/                 IdCardSession, ID-1/custom profiles, Layout A/B composition, ID exports
  ├─ documents/              Library list, page manager (reorder/delete/rotate/add/replace), import
  ├─ image/                  Enhancement profiles (Document/ID/Photo), filters, Quality Guard, toggle
  ├─ ocr/                    OCR orchestration, layout reconstruction, user text correction
  ├─ export/                 TXT exporter, direct OOXML DOCX writer, Searchable PDF builder
  ├─ pdf/                    PDF tools UI/use-cases (view/merge/split/reorder/number/watermark/compress/password)
  ├─ annotation/             Visible signature, stamps, markup, shapes, vector Undo/Redo, save modes
  └─ print/                  PrintDocumentAdapter, PrintAttributes UI, external handoff disclosure
engine/
  ├─ opencv/                 Edge detection, quad validation, perspective warp, filter primitives
  ├─ ocr/                    Runtime adapter (single selected runtime), model loader, tokenizer, post-process
  └─ pdf/                    PdfRenderer adapter, PdfDocument adapter, conditional PdfBox-Android adapter
```

### Layer Dependency Rules (PRD §15.3)

| Layer | Allowed Responsibilities | Explicitly Forbidden |
|---|---|---|
| **UI (`feature/*/ui`)** | Render `StateFlow`, collect input, trigger Use Cases | Direct Room queries, heavy Bitmap decoding, engine calls |
| **ViewModel** | Coordinate UI state & async jobs | Holding long-lived `Camera`/`ImageProxy`/`PdfRenderer` references |
| **Domain / Use Cases** | Pure Kotlin rules, geometry math, state machines | `Activity` / `Context` dependencies |
| **Data (`core/data`, `core/storage`)** | Room, private files, SAF, atomic commits, hashes | Uploading data to any backend |
| **Engines (`engine/*`)** | Local offline algorithms behind interfaces | Network clients, dynamic model downloads |
| **Jobs (`core/jobs`)** | Bounded background scheduling, progress, recovery | Assuming unlimited OS execution time/resources |

---

## 3. Core System Diagram

```text
┌──────────────────────────────────────────────────────────────────────┐
│                     UI Layer (Compose / PreviewView)                 │
│  Scan │ ID Card │ Documents │ Image │ OCR │ PDF │ Annotate │ Print   │
└───────────────────────────────┬──────────────────────────────────────┘
                                │ StateFlow / Intents
┌───────────────────────────────▼──────────────────────────────────────┐
│                ViewModels & Pure-Kotlin Use Cases                    │
│   AutoCapture FSM │ CoordinateMapper │ QualityGuard │ Save Modes     │
└──────────┬────────────────────┬─────────────────────┬────────────────┘
           │                    │                     │
┌──────────▼─────────┐ ┌────────▼─────────┐ ┌─────────▼────────────────┐
│   core/data &      │ │   core/jobs      │ │      engine/* (local)    │
│   core/storage     │ │   (WorkManager / │ │  ┌────────────────────┐  │
│  • Room DB (meta)  │ │    Coroutines)   │ │  │ opencv (detect/    │  │
│  • Private filesDir│ │  • Page-by-page  │ │  │ warp/enhance)      │  │
│  • cacheDir/jobs/  │ │    bounded queue │ │  ├────────────────────┤  │
│  • SAF/PhotoPicker │ │  • Cancellation  │ │  │ ocr (single runtime│  │
│  • FileProvider    │ │  • RecoveryMgr   │ │  │ TBD: NCNN vs ONNX) │  │
│  • SHA-256 checks  │ └──────────────────┘ │  ├────────────────────┤  │
└────────────────────┘                      │  │ pdf (PdfRenderer/  │  │
                                            │  │ PdfDocument / cond │  │
                                            │  │ PdfBox-Android)    │  │
                                            │  └────────────────────┘  │
                                            └──────────────────────────┘
                                                       │
                                      [No Network / No Firebase / No Cloud]
```

---

## 4. Processing Pipelines

### 4.1 CameraX Capture & Auto Capture Pipeline (PRD §4.1–4.4)
- **Use cases:** `Preview` (`PreviewView`), `ImageAnalysis` (`YUV_420_888`, `STRATEGY_KEEP_ONLY_LATEST`, bounded single-thread/fixed executor, max side ≈ 640 px initial target, 8–15 FPS initial target — *not* a performance guarantee), and `ImageCapture` (candidate `CAPTURE_MODE_MAXIMIZE_QUALITY`, benchmarked against latency).
- **Lifecycle rule:** Always close `ImageProxy` inside `finally`, including on exceptions/cancellation. Never pass `ImageProxy` to unbounded Coroutines.
- **Coordinate spaces:** Maintain separate transforms for Preview, Analysis, and Capture surfaces across sensor rotations.
- **Auto Capture FSM:** `SEARCHING → CANDIDATE_FOUND → STABILIZING → QUALITY_CHECK → CAPTURE_REQUESTED` (resetting to `SEARCHING` on invalid/unstable frames). Multi-frame stability evaluates IoU (initial start point `> 0.85`), corner displacement, area, perspective change, blur, and glare.
- **Full-res step:** After capture, re-detect document boundaries on the full-resolution image instead of reusing low-res analysis coordinates blindly.

### 4.2 Document Detection & Perspective Correction (PRD §5.1–5.3)
- Classical OpenCV baseline: grayscale/optional denoise → Canny or adaptive edge → contour hierarchy → `approxPolyDP` (4-corner candidate) → convexity/area/edge-confidence checks → order corners around centroid → validate determinant, convexity, winding orientation, and non-self-intersection → `getPerspectiveTransform` → `warpPerspective`.
- **Do not** use `findHomography`/RANSAC for exactly 4 points (no point redundancy).
- **Output dimensions:** Derived from selected profile or document aspect ratio — never non-uniform stretch.
- **ML alternative (`DocQuadNet-256`):** Research-only candidate (PRD §5.4); excluded from v1 baseline until model/weight/dataset provenance and benchmarks are verified.

### 4.3 ID-1 Card Geometry & Composition Pipeline (PRD §6)
- **Physical Profile (ISO/IEC 7810 ID-1):** `85.60 mm × 53.98 mm`, corner radius `3.18 mm`, aspect ratio `85.60 / 53.98 ≈ 1.5858` (ratio fraction fixed from PRD typo `DEF-01`).
- **Conversion formulas (PRD §6.4, §24.1):**
  - `pt = mm × 72 / 25.4` → A4 `595.2756 × 841.8898 pt`; ID-1 `242.6457 × 153.0142 pt`; corner radius `9.0142 pt`.
  - `px = (mm / 25.4) × DPI` → At 300 DPI: ID-1 `1011 × 638 px` (indices `0..1010`, `0..637`); A4 `2480 × 3508 px`.
- **Layout A (One A4 Portrait, `210 × 297 mm`):**
  - Horizontal center `X = 105.00 mm` → `left = 62.20 mm`, `right = 147.80 mm`.
  - Front: `Y = 40.00..93.98 mm`.
  - Back: `Y = 203.02..257.00 mm`.
  - Inter-card gap: `109.04 mm`; top & bottom margins: `40.00 mm`.
- **Layout B (Two A4 Portrait pages):**
  - Page 1 (Front) & Page 2 (Back): both `X = 62.20 mm`, `Y = 40.00 mm`, center `X = 105.00 mm`, identical dims & `3.18 mm` radius.
- **Masking order:** Rectify perspective **first**, then apply anti-aliased rounded-corner clip/mask (`3.18 mm` radius), no unwanted white outline.
- **Precision gate:** Compare Android `PdfDocument` integer page size (`595 × 842 pt`, error `-0.097 mm` W / `+0.039 mm` H) against `PdfBox-Android` float `MediaBox` (`DEF-10`).
- **Session persistence:** Persist `IdCardSession` front capture immediately before prompting back capture; cancelling/killing back does not lose front.

### 4.4 Image Enhancement Pipeline (PRD §7)
- **Profiles:** `Document` (restrained illumination/contrast/denoise/sharpen), `ID Card` (preserve photo colors, portraits, stamps, security marks; no aggressive flattening or B&W), `Photo` (gentle tone/color; no adaptive threshold by default).
- **Candidate primitives:** Gaussian illumination estimate, morphological background estimation (conditional), Retinex/MSR (not default without measurement), shadow map/gain field (advanced), CLAHE (noise risk), bilateral denoise (costly/optional), unsharp mask (halo risk), adaptive Gaussian threshold (B&W documents only; e.g., `blockSize=11, C=2` as tuning start points only).
- **Quality Guard:** Evaluate color shift (skin/stamps/saturated regions), white/black clipping, fine-line/edge retention, halos/noise; reduce strength or revert if quality degrades. Combine objective metrics with blind human review (never rely on SSIM alone).

### 4.5 OCR & Layout Reconstruction Pipeline (PRD §8–9)
- **Strict separation:** *Recognition* extracts text/bbox/confidence → *Reconstruction* computes reading order, columns, paragraphs, headings, lists, and tables. Persist raw OCR results so user corrections/re-exports never force re-running OCR.
- **Single Runtime Gate (PRD §8.3):** Compare `NCNN` vs `ONNX Runtime` (same model weights, preprocessing, postprocessing, same device/OS/thermals) — CPU-only baseline first (Vulkan only with fallback). Ship **exactly one** runtime in Release unless justified by measured evidence.
- **Layout reconstruction (PRD §8.4):** Column detection → sort within columns → group lines into paragraphs → headings/lists → bordered tables via morphology + whitespace/alignment heuristics for borderless tables. `PP-StructureV3` deferred out of v1.
- **Exports:**
  - **TXT:** Paragraphs, lists, optional page breaks, no cross-column word merging.
  - **DOCX (OOXML, ECMA-376):** Direct minimal writer using Android `XmlSerializer` + `ZipOutputStream` (`[Content_Types].xml`, `_rels/.rels`, `word/document.xml`, `word/_rels/document.xml.rels`, `word/styles.xml`, `word/numbering.xml`, `word/settings.xml`, `word/media/*` if needed). Editable Word default — never wrap a full-page image as "editable DOCX".
  - **Searchable PDF:** Original page preserved + invisible text layer mapped into PDF points using `CoordinateMapper`.

### 4.6 PDF Engine & `CoordinateMapper` (PRD §10)
- **Engine separation:**
  - `PdfRenderer` (API 21+): viewing, preview, PDF-to-image on worker thread; seekable FD; internally locked (serialized, not truly parallel).
  - `PdfDocument` (API 19+): creating new PDFs page-by-page (not a structural editor for imported PDFs).
  - `PdfBox-Android` (conditional): structural merge/split/reorder/delete/rotate/annotations/forms/bookmarks/password/watermark/numbering without rasterizing.
- **`CoordinateMapper` (PRD §10.4):** Single shared component converting image/screen coordinates ↔ PDF points (`1/72 in`), handling `MediaBox`, `CropBox`, and page rotation (`0/90/180/270°`). Never assume A4 or screen dims alone.

### 4.7 Annotation & Undo/Redo Pipeline (PRD §11)
- Vector operation history (`OperationEntity` / in-memory stack) instead of full Bitmap snapshots.
- Save modes explicitly separated and labeled in UI: **Editable Save** vs **Flattened Export**. **Secure Redaction** deferred (`FR-ANN-007`).

### 4.8 Print & Sharing Pipeline (PRD §13–14)
- **Print:** `PrintManager` + `PrintDocumentAdapter` (`onLayout` / `onWrite` responding to `PrintAttributes`) → Android Print UI → external Print Service (OEM/Mopria/Wi-Fi Direct). Display clear disclosure that external Print Service controls scaling and post-handoff data handling.
- **Share:** Generate separate export copy → share via `FileProvider` `Content URI` + `ClipData` + `FLAG_GRANT_READ_URI_PERMISSION` → standard Android Sharesheet. Warn user when selecting cloud-syncing destinations; clean up temporary share files after expiry/session cleanup.

---

## 5. Data Model & Local Storage Strategy (PRD §12)

### 5.1 Room Entities (Metadata & Indexes Only — Zero Blobs)
- `DocumentEntity`: `id (UUID PK)`, `title`, `createdAt`, `updatedAt`, `sourceType`, `mimeType`, `pageCount`, `originalAssetId`, `currentRevisionId`, `favorite`, `sortIndex`, `deletedAt?`
- `PageEntity`: `id (UUID PK)`, `documentId (FK)`, `position`, `rotation`, `width`, `height`, `originalPath`, `processedPath`, `thumbnailPath`, `enhancementProfile`, `createdAt`
- `AssetEntity`: `id (UUID PK)`, `relativePath`, `mimeType`, `byteSize`, `sha256`, `role`
- `OcrPageEntity` / `OcrBlockEntity` / `OcrLineEntity` / `OcrWordEntity` (structured `OcrDocument` hierarchy incl. bbox, confidence, readingOrder, pageGeometry)
- `OperationEntity`: `id`, `documentId`, `operationType`, `paramsJson`, `beforeRevision`, `afterRevision`, `timestamp`
- `ExportJobEntity`: `id`, `sourceId`, `operation`, `state`, `progress`, `tempPath`, `outputUri`, `errorCode`
- *(ID Scan session)* `IdCardSession` (`sessionId`, `profile: ID1|CUSTOM`, `front`, `back`, `layout: ONE_PAGE|TWO_PAGES`, `enhancementProfile: ID_CARD`, `output: PDF|JPEG`, timestamps) — persisted in Room.

**Consistency Rules (PRD §12.4):**
- Always use UUIDs (never rely on list index as page identity).
- Update page order and file refs inside Room transactions.
- Compute SHA-256 on key assets to detect corruption/duplication (not a substitute for structural validation).
- Mandatory migration test for every schema version; **no destructive migration in Release**.
- `Room FTS4` optional later only after measuring DB size and write overhead.

### 5.2 Private Directory Layout (PRD §12.2)
```text
filesDir/
  documents/{documentId}/
    originals/             # Immutable originals
    pages/
    revisions/{revisionId}/
    previews/
    ocr/
    signatures/
    stamps/
    db/                    # Note: verify Room DB path stays in getDatabasePath() & excluded from backup
cacheDir/
  jobs/{jobId}/            # Ephemeral work files (resumable / cleanable on crash)
  thumbnails-temp/
  render-temp/
```
*Note:* `cacheDir` holds only regenerable/temporary artifacts. Permanent exports go to user-selected SAF (`ACTION_CREATE_DOCUMENT`) / MediaStore destinations; never auto-pick cloud providers.

### 5.3 Safe Atomic Save Protocol (PRD §10.5)
```text
Immutable source
  → create temp output in app-private storage (same filesystem)
  → write complete file → flush / close
  → reopen & validate (parser + page count + expected metadata + optional render smoke test)
  → atomic rename/promotion within same filesystem
  → update Room reference inside transaction
  → cleanup temp artifacts
```
For SAF export targets (where atomic rename is not guaranteed across document providers), use `copy + verify + finalize`, never deleting/overwriting the internal source.

---

## 6. Threading, Background Jobs & Memory Policy (PRD §15.4, §18.2)

- **Short interactive tasks:** Kotlin Coroutines with `Dispatchers.IO` (file/DB/PdfRenderer) and `Dispatchers.Default` (image/geometry/OOXML).
- **Deferrable / restart-surviving tasks:** `WorkManager` with bounded concurrency, cancellation tokens, and progress tracking. Long-running OCR/PDF jobs requiring foreground execution must declare compliant `android:foregroundServiceType` (API 34+ / Play Policy; see `SECURITY_PRIVACY.md` §5).
- **Memory guards:** Never hold full Bitmaps for all PDF pages simultaneously (1 A4 page at 300 DPI `2480×3508 ARGB_8888 ≈ 33.2 MiB` raw; temp copies can double this). Use low-res preview thumbnails; process OCR page-by-page on a bounded queue; monitor both **native heap** (OpenCV/NCNN/PdfRenderer) and JVM heap.
- **Recovery (`RecoveryManager`):** On app launch and worker start, reconcile `ExportJobEntity` states, orphaned temp files in `cacheDir/jobs/`, and incomplete DB references without ever deleting originals.

---

## 7. Testing Boundaries

- **Pure JVM Unit Tests:** Corner ordering, quad validation, `ID-1` mm/pt/px math, `CoordinateMapper`, Auto Capture FSM, `OperationHistory` Undo/Redo, OOXML XML builder structure, OCR layout grouping heuristics.
- **Robolectric / Local Integration Tests:** Room DAOs + migrations, `FileProvider` URI config, safe save failure paths (note starter `robolectric.properties` pins `sdk=36`).
- **Instrumentation / Real-Device Tests (`UNEXECUTED` here):** CameraX lifecycle/faults, OpenCV native warp, OCR runtime latency/RAM/thermals, `PdfRenderer`/`PdfBox-Android` real PDF corpus, `PrintDocumentAdapter` + physical printer ruler test, backup/restore, packet capture.
