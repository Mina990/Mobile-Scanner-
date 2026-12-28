# Android Offline Document Scanner — Product Requirements and Engineering Document

**Document type:** Product Requirements Document (PRD) + Technical Architecture + Delivery Plan  
**Version:** 1.0 — Comprehensive draft for approval  
**Reference date:** December 28, 2026  
**Implementation status:** Software implementation has not started.  
**Audience:** Product Owner, Engineer, Claude Code implementer, QA.  
**Purpose:** Foundational document before Architecture Freeze and implementation.

> This document is not evidence of tests having been executed. Every result that has not been measured is explicitly identified as a target or a conditional decision.

---

## 0. Document Control

| Item | Value |
|---|---|
| Short name | Android Offline Document Scanner PRD |
| Document type | Product requirements + engineering specifications + implementation and test plan |
| Approval status | Draft for approval; it does not authorize programming or GitHub modifications |
| Requirements sources | User decisions, accumulated project context, and review of public official sources |
| External verification cutoff | December 28, 2026 |
| Intended audience | Product Owner / Android Engineering / QA / Security / Release |
| Change-control rule | Any change to an approved decision must be recorded in the Decision Log with its rationale, impact, and approval. |

**Terminology note:** The user wrote “RDP”; in this document it is interpreted as **PRD (Product Requirements Document)** based on the preceding Architecture Freeze and PRD context. Engineering specifications and a work plan are included because the request extends beyond a product description to implementation feasibility.

### 0.1 Executive Summary

The objective is to build a standalone Android application for scanning documents and identity cards, enhancing images, recognizing English and Latin-script text, managing and editing PDF files, annotating, exporting, and printing them. The product takes inspiration from the publicly advertised feature categories of Zain Scanner for Android, but it is an entirely independent project and does not copy code, assets, trademarks, or distinctive design from any other application.

The governing principle is that core functionality runs locally on the device, without a user account or uploading documents to a project-operated server. There must be no paid API, subscription, per-operation fee, or provider-imposed quota or usage limit. This does not mean phone resources are unlimited: memory, CPU, thermals, battery, storage capacity, and Android system restrictions are real constraints.

The preliminary architecture uses CameraX for capture, OpenCV for traditional image processing, Room for metadata, Android PdfRenderer for viewing, and PdfDocument for PDF creation, with conditional evaluation of PdfBox-Android for structural operations. PaddleOCR Latin is the primary OCR candidate, with Tesseract as a baseline. Exactly one model runtime must be selected after benchmarking on the same devices; NCNN and ONNX Runtime must not both be integrated without a demonstrated justification.

This document covers functional and non-functional requirements, engine details, data models, storage and privacy policy, dependencies and licenses, testing, implementation phases, acceptance criteria, risks, and pending decisions. At this stage, no real-device tests have been executed on the user's device and no performance results have been measured.

### 0.2 Governing Decisions — Must Not Be Violated Within Project Scope

- Android standalone application only; no Windows version or companion PC application is in scope.
- No paid services, subscriptions, per-operation fees, or usage quotas imposed by an external provider; no Cloud OCR or Cloud PDF.
- Core processing is local. Required models and runtimes must be bundled with the application; no mandatory on-demand downloads.
- No automatic upload of document images, PDF files, OCR output, or their metadata to any project-operated server.
- No user accounts, analytics, tracking, ads, or AdMob in the first release scope.
- No Arabic OCR, Arabic models, or Arabic OCR tests. The focus is English and Latin-script languages. An Arabic user interface has not been approved and is not automatically in scope.
- The original document remains immutable; any substantive edit or export creates a new, verifiable output.
- Do not claim algorithmic equivalence to CamScanner or Zain Scanner, or equivalent quality, without published and reproducible measurements.
- No unauthorized reverse engineering and no copying of code, assets, trademarks, or protected designs.
- No programming, repository creation, GitHub modification, or pushing changes before the user explicitly approves the PRD and implementation plan.

### 0.3 Table of Contents

| Section | Subject |
|---:|---|
| 1 | Vision, boundaries, and scope |
| 2 | Users and use cases |
| 3 | Functional requirements and priority criteria |
| 4 | Camera and scanning engine details |
| 5 | Document detection, geometry, and correction |
| 6 | ID Scan, dimensions, and approved layouts |
| 7 | Image Enhancement and filters |
| 8 | OCR and document layout analysis |
| 9 | OCR Export, DOCX, and Searchable PDF |
| 10 | PDF Engine and PDF Utilities |
| 11 | Annotation Engine, signatures, and redaction |
| 12 | Document Management and storage |
| 13 | Print Engine and Android integration |
| 14 | Sharing and compatibility with external applications |
| 15 | Technical architecture and system components |
| 16 | Security, privacy, and data handling |
| 17 | Dependencies, licenses, and excluded alternatives |
| 18 | Performance, resources, and device limitations |
| 19 | QA plan, ground-truth datasets, and benchmarks |
| 20 | Phased implementation plan and gates |
| 21 | Delivery, release, and maintenance |
| 22 | Risk register and open decisions |
| 23 | Final acceptance criteria |
| 24 | Engineering appendices and references |

---

## 1. Vision, Boundaries, and Scope

### 1.1 Vision

Provide a practical Android tool for scanning documents and cards, converting them into usable digital files, organizing them locally, extracting their text, editing and annotating PDF files, and then exporting or printing them—while keeping users in control of their files and avoiding dependence of core functionality on a cloud service or external API.

### 1.2 Product Objectives

- Capture documents using the camera or import images and PDF files.
- Detect document boundaries and correct perspective, with a manual corner editor.
- Provide multiple filters that preserve visible information according to the document type.
- Create ID-1 cards at correct physical dimensions, with either a front-and-back layout on one page or a two-page layout.
- Recognize English and Latin-script text and reconstruct it in TXT, DOCX, and Searchable PDF formats.
- Provide basic and advanced PDF tools without unnecessary rasterization.
- Add annotations, visible signatures, and stamps, while distinguishing these from certified digital signatures.
- Organize files locally and recover safely after cancellation or a crash.
- Print through the Android Print Framework when a compatible print service is available.
- Make all core functions available without an account or a connection to project servers.

### 1.3 Out of Scope

- Windows, macOS, a PC client, or synchronization between phone and computer.
- Cloud OCR, PDF, or image-enhancement services, or paid APIs.
- Subscriptions, in-app purchases, advertisements, or AdMob.
- Arabic OCR or Arabic/RTL layout support in OCR within the defined release scope.
- Certified digital signatures backed by a PKI certificate or trusted identity.
- Treating text covered by a black rectangle as secure redaction; Secure Redaction is deferred until it can be proven.
- Guaranteeing physically identical printing on every printer or eliminating non-printable margins.
- Reproducing internal algorithms from CamScanner or Zain Scanner.

### 1.4 Functional Comparison Reference

The public Android page for Zain Scanner is used as a reference for feature categories advertised by the publisher, not as evidence of algorithm quality or internal implementation details. The advertised list includes scanning and cropping, filters, ID Card, OCR, PDF Tools, signatures and annotations, printing, handling WhatsApp files, and local processing. Published privacy or performance claims remain publisher statements unless independently verified [R33].

The public Zain Scanner repository is intended for distribution, publishing, the website, and build/release files; it is not the complete Android source repository. Previous access to the private repository returned HTTP 404, which does not prove that the repository does not exist; it only means read access was unavailable. Its libraries or internal algorithms must not be inferred from that result. This project does not use Zain's private source code and does not require access to it [R34].

### 1.5 Coverage Matrix Against the Public Android Feature Reference

| Published feature area | Target product decision | Limits / exceptions |
|---|---|---|
| Scan & Crop | Edge detection, automatic cropping, skew correction, and manual adjustment | Depends on test results; no claim of algorithmic equivalence |
| Filters | Natural, Magic Color, Sharp Text, B&W, Grayscale, and Ink Saver | Different profiles for documents and cards; Magic Color does not automatically reproduce a closed-source algorithm |
| ID Card | Capture both sides and output one page or two pages | Both layouts are geometrically specified in Section 6 |
| OCR | On-device text extraction and copying | English and Latin only; Arabic OCR is out of scope |
| OCR to Word | Export editable DOCX | Approximate structural reconstruction; no pixel-perfect guarantee |
| PDF Tools | Merge, split, compress, reorder, password protection, page numbering, and PDF-to-images | Structure-preserving operations are conditional on engine testing |
| Sign & Annotate | Visible signature, stamps, highlight, strikethrough, and shapes | No certificate-backed digital signature; Secure Redaction deferred |
| Print | Wi-Fi printing through a compatible Print Service | Direct connectivity to every printer is not guaranteed |
| WhatsApp | Sharing through Android Sharesheet/Intent | No WhatsApp API and no automatic sending |
| Local processing | Core processing is local | External print, storage, and sharing services selected by the user remain subject to their own policies |

---

## 2. Users and Use Cases

### 2.1 User Categories

| User category | Need | Critical requirements |
|---|---|---|
| Everyday document user | Scan papers and invoices and send PDFs | Fast capture, automatic cropping, clear PDF |
| Identity-card user | Photograph both sides at correct print dimensions | ID-1 geometry, centering, rounded corners, two layouts |
| PDF user | Merge, split, reorder, number, and password-protect files | Content integrity and reader compatibility |
| OCR user | Copy text and export it to Word / searchable PDF | Text accuracy and reading order |
| Signing and review user | Visible signature, highlighting, and notes | Precise alignment and Undo/Redo |
| Printing user | Print a document or identity card | Actual Size, paper selection, preview, and printer availability |

### 2.2 Primary Use Flows

1. **Document scan:** Open app → Camera → document detection → capture / Auto Capture → corner review → crop and perspective correction → select filter → save document.
2. **ID Scan:** Select ID Scan → choose ID-1 profile or custom dimensions → capture and save front side → capture back side → choose one-page or two-page layout → preview PDF and verify dimensions.
3. **PDF import and utilities:** Import PDF through Storage Access Framework → preview pages using PdfRenderer → choose a tool (reorder / merge / split / numbering / watermark) → create a new output copy → reopen and validate it.
4. **OCR export:** Run OCR on a page or document → extract blocks / lines / words / boxes / confidence → optionally correct text → export TXT, DOCX, or Searchable PDF.
5. **Annotation:** Open document → add signature, stamp, highlight, or shape → Undo/Redo → save as editable content or flattened export, depending on annotation type.
6. **Printing:** Select Print → choose page range and paper → Android Print UI → Print Service → printer. Explain that the app does not control data handling after the document is handed to the print service.

---

## 3. Functional Requirements

Priority definitions: **P0** = essential requirement for the first product release; **P1** = required product functionality, implemented after the foundation is stable; **P2** = advanced, conditional, or deferred feature. Dividing implementation into phases does not remove a feature from the final product scope.

### 3.1 Camera and Scanning

#### FR-CAM-001 — CameraX Preview | P0

Display a live preview with lifecycle binding and stop it safely when leaving the scanning screen.

#### FR-CAM-002 — Frame Analysis | P0

Use ImageAnalysis with `STRATEGY_KEEP_ONLY_LATEST`. Close `ImageProxy` in a `finally` block on every execution path.

#### FR-CAM-003 — Lightweight Analysis Limits | P0

Begin testing with an analysis frame whose maximum side is approximately 640 px, or approximately 480×640, and a target frame rate of 8–15 frames per second. This is an initial target, not a performance guarantee.

#### FR-CAM-004 — High-Quality Capture | P0

Use ImageCapture separately from frame analysis. After capture, redetect document boundaries on the full-resolution image.

#### FR-CAM-005 — Focus and Lighting | P1

Support autofocus, tap-to-focus, and torch/flash according to device capabilities.

#### FR-CAM-006 — Auto Capture | P1


#### FR-CAM-006 — Auto Capture | P1

Capture only after the detected boundaries, area, displacement, sharpness, and glare have stabilized across multiple frames. Every threshold requires benchmarking.

#### FR-CAM-007 — Camera Failure States | P0

Handle permission denial, camera-in-use conditions, disconnection, rotation, and background/foreground transitions.

### 3.2 Cropping and Perspective Correction

#### FR-GEO-001 — Paper Boundary Detection | P0

Use OpenCV Canny / Contours / ApproxPolyDP as the baseline, together with quality checks.

#### FR-GEO-002 — Manual Corner Editor | P0

Allow adjustment of all four corners while preventing crossing edges or an invalid polygon.

#### FR-GEO-003 — Perspective Correction | P0

Use `getPerspectiveTransform` and `warpPerspective` when OpenCV is selected for this processing path.

#### FR-GEO-004 — Point Ordering | P0

Order points around the center and validate orientation and non-intersection of edges. Do not rely only on sums/differences.

#### FR-GEO-005 — Preserve Original | P0

Save the original image before cropping or processing and allow the user to return to it.

#### FR-GEO-006 — Quality Warning | P0

Show a warning for blur, glare, partial document cropping, or detection failure. Do not silently export a distorted result.

### 3.3 Filters and Image Enhancement

| Filter | Intended processing | Constraints |
|---|---|---|
| Natural | Light enhancement with natural colors | Must not alter the original or apply aggressive sharpening |
| Magic Color | Balance illumination and improve text clarity while protecting colors | Do not claim equivalence to SilverBullet or any closed-source algorithm |
| Sharp Text | Carefully strengthen text and edges | Prevent halos and edge ringing |
| Black & White | Grayscale + illumination correction + adaptive threshold | Preserve the ability to return to the original; do not use on color ID cards |
| Grayscale | Convert to grayscale while preserving tonal gradations | Do not assume grayscale is best for every invoice or card |
| Ink Saver | Lighter background and reduced ink-heavy regions while protecting text | Must not erase thin lines, stamps, or details |

#### FR-IMG-001 — Content-Type Profiles | P0

Provide separate Document Profile and ID Card Profile. The former may apply stronger text-oriented processing; the latter must preserve photo colors, stamps, and security marks.

#### FR-IMG-002 — Original / Processed Toggle | P0

Allow switching between the original and the result, with Undo and reprocessing that never destroys the original.

#### FR-IMG-003 — Quality Guard | P1

Measure color shift, detail loss, clipping, noise, and halos. Reduce processing strength if image quality deteriorates.

### 3.4 Document and Page Management

#### FR-DOC-001 — Document List | P0

Display the name, date, page count, status, and thumbnail locally.

#### FR-DOC-002 — Page Operations | P0

Reorder, delete, rotate, add, and replace document pages.

#### FR-DOC-003 — Import | P0

Select PDFs through `ACTION_OPEN_DOCUMENT` and images through Photo Picker / SAF, without broad storage permissions.

#### FR-DOC-004 — Avoid Rasterization | P0

Do not permanently convert an imported PDF into images merely to display or reorder it; retain the original.

#### FR-DOC-005 — Recovery | P0

Temporary operations must be resumable, cancellable, or cleanable after a crash.

### 3.5 OCR and Export

#### FR-OCR-001 — Local OCR | P0

Run OCR on the device without a network connection and without uploading images or text.

#### FR-OCR-002 — Languages | P0

English and the Latin-script language set for which model support is demonstrated. Arabic OCR is out of scope.

#### FR-OCR-003 — Structured Output | P0

Store text, Bounding Boxes, Confidence, Reading Order, and Page Geometry.

#### FR-OCR-004 — TXT Export | P0

Preserve paragraphs and lists, with optional page separators.

#### FR-OCR-005 — DOCX Export | P1

The default must be an editable OOXML document. Do not insert a full-page image instead of text except in a separate, explicitly optional mode.

#### FR-OCR-006 — Searchable PDF | P1

Add an invisible text layer and transform coordinates into PDF points.

### 3.6 PDF Tools

| Group | Requirements | Proposed priority |
|---|---|---:|
| Core | View, create, merge, split, delete, and reorder pages | P0 |
| Page formatting | Page numbering, text and image watermarks, headers/footers | P1 |
| Image conversion | PDF to PNG/JPEG/WebP; images to PDF; extract embedded images | P1 |
| Compression | JPEG re-encoding or downsampling with user consent; lossless compression where possible | P1 |
| Protection | Password to Open and Permissions Password, subject to compatibility testing | P1 |
| Numbering / backgrounds | Configure number position, font, color, background, and border | P1 |
| Advanced information | Forms / Annotations / Bookmarks / Fonts / JPEG2000 preservation | P2 / Conditional |

### 3.7 Annotation and Signature

#### FR-ANN-001 — Visible Signature | P1

Draw with a finger, import a PNG, or type text; store locally with the user's permission.

#### FR-ANN-002 — Stamp | P1

Provide a basic stamp set and allow importing a custom stamp.

#### FR-ANN-003 — Markup | P1

Support Highlight, Strikethrough, and Underline, with OCR selection or a freehand overlay for scanned pages.

#### FR-ANN-004 — Drawing / Shapes | P1

Pen, line, rectangle, circle, note, and comment.

#### FR-ANN-005 — Undo / Redo | P1

Use an operation history rather than full Bitmap snapshots.

#### FR-ANN-006 — Save Modes | P1

Distinguish Editable Save, Flattened Export, and Secure Redacted Export.

#### FR-ANN-007 — Secure Redaction | P2

Deferred until removal of underlying text, image, vector content, and metadata has been proven.

### 3.8 Printing and Sharing

#### FR-PRN-001 — Android Print Framework | P1

Use `PrintManager` + `PrintDocumentAdapter` + `PrintAttributes`.

#### FR-PRN-002 — Actual Size | P1

Expose/preserve PDF scale and dimensions; final scaling depends on the Print Service and printer.

#### FR-PRN-003 — Wi-Fi Printing | P1

Use a compatible Print Service or manufacturer driver. Do not build a custom printer protocol in the MVP.

#### FR-SHR-001 — Share Sheet | P0

Share an exported copy through `Content URI` / `FileProvider` with temporary read permission.

#### FR-SHR-002 — WhatsApp Handoff | P1

Allow sharing a file to WhatsApp through the Android Sharesheet if installed; the user chooses the recipient.

---

## 4. Camera and Scanning Engine — Technical Specifications

### 4.1 Capture Architecture

```text
CameraX Lifecycle
  ├─ Preview        -> PreviewView / camera preview surface
  ├─ ImageAnalysis  -> YUV_420_888 -> bounded analyzer executor
  │    ├─ resize / rotate / normalize
  │    ├─ document candidate detection
  │    ├─ quality metrics
  │    └─ always close ImageProxy in finally
  └─ ImageCapture   -> high-resolution file capture
       └─ full-resolution re-detection -> crop / perspective rectify
```

CameraX allows Preview, ImageAnalysis, and ImageCapture to be used as separate use cases. The proposed pipeline relies on `STRATEGY_KEEP_ONLY_LATEST` to prevent delayed frames from accumulating, and on closing `ImageProxy` so the stream can deliver the newest frame [R03][R04].

### 4.2 Initial Settings — Not Performance Guarantees

| Setting | Initial value | Rationale / caveat |
|---|---|---|
| Analysis resolution | 480×640 or maximum side ≈ 640 px | Balance detection speed and accuracy; review according to document aspect ratio and device |
| Analysis rate | Target 8–15 FPS | Not a promise of 30 or 60 FPS; thermals and ISP/load affect performance |
| Backpressure | `STRATEGY_KEEP_ONLY_LATEST` | Prevent frame accumulation |
| Pixel format | `YUV_420_888` | Avoid converting every frame to RGB unnecessarily |
| Capture mode | `CAPTURE_MODE_MAXIMIZE_QUALITY` as a candidate | Measure against capture latency |
| Auto-capture stability | Initially 3 frames; IoU + corner movement / area / blur | `IoU > 0.85` is only a starting point, not a final standard |

### 4.3 Frame Management

- Do not pass `ImageProxy` to an unbounded Coroutine or retain it after closing it.
- Convert to Bitmap or Mat only when needed, and reuse buffers in a controlled manner.
- Use a bounded analysis Executor; do not create a Thread for every frame.
- Close `ImageProxy` in `finally`, including on exceptions or cancellation.
- Stop analysis when the screen is hidden or its lifecycle owner is lost.
- Handle orientation changes, sensor rotation, and the Preview / Analysis / Capture coordinate matrices in their respective coordinate spaces.

### 4.4 Auto Capture State Machine

```text
SEARCHING -> CANDIDATE_FOUND -> STABILIZING -> QUALITY_CHECK -> CAPTURE_REQUESTED
     ^              |                 |               |
     |              └── invalid ──────┴── unstable ────┘
     └──────────────────── RETAKE / RESET ─────────────
```

Auto Capture must not rely on IoU alone. Corner-point stability, polygon area, perspective change, image sharpness, and glare must also be measured.
