# PRD Review — Android Offline Document Scanner

**Document ID:** `DOC-01`  
**Version:** 1.0  
**Status:** Draft for Product Owner Review — Not Authorization to Code  
**Review Date:** 2026-12-28  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (Arabic, 67 pages, dated 2026-12-28)  
**Secondary Reference:** `Android_Offline_Document_Scanner_PRD_v1.0_EN__1__c6c5aa6b.md` (truncated English draft, 407 lines, Sections 0–4.4 only)  
**Target Language for App & All Engineering Artifacts:** English (`en`)  
**Repository / Code Status:** Read-only inspection performed; **zero source, build, manifest, metadata, or dependency changes made.**

---

## 1. Document Completeness Verification

The complete Arabic PDF (`Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf`, 67 pages) was read page by page (pages 1–67), and all 35 embedded reference URLs (`[R01]`–`[R35]`) were extracted directly from the PDF bytes.

| Section | Title (Translated to English) | PDF Pages | Present | Notes |
|---:|---|---:|:---:|---|
| 0 | Document Control (0.1 Executive Summary, 0.2 Governing Decisions, 0.3 TOC) | 2–5 | Yes | TOC stops at Section 24; omits Sections 25–26 |
| 1 | Vision, Boundaries, and Scope (1.1–1.5) | 5–8 | Yes | Complete |
| 2 | Users and Use Cases (2.1–2.2) | 8–9 | Yes | Complete |
| 3 | Functional Requirements & Priorities (3.1–3.8) | 9–15 | Yes | 39 formal `FR-*` IDs; PDF Tools table unnumbered |
| 4 | Camera and Scanning Engine (4.1–4.4) | 15–16 | Yes | Complete |
| 5 | Document Detection, Geometry, and Correction (5.1–5.4) | 17–18 | Yes | Complete |
| 6 | ID Scan — Mandatory Engineering Specifications (6.1–6.8) | 18–22 | Yes | One inverted ratio typo in 6.1 (see §4) |
| 7 | Image Enhancement Engine (7.1–7.3) | 22–24 | Yes | Complete |
| 8 | OCR Engine and Document Layout (8.1–8.5) | 24–26 | Yes | BiDi-mirrored inequality glyphs in 8.5 |
| 9 | OCR Export — TXT / DOCX / Searchable PDF (9.1–9.5) | 26–27 | Yes | Complete |
| 10 | PDF Engine and PDF Utilities (10.1–10.5) | 28–30 | Yes | Complete |
| 11 | Annotation Engine (11.1–11.4) | 31–32 | Yes | Complete |
| 12 | Document Management and Local Storage (12.1–12.5) | 32–34 | Yes | Complete |
| 13 | Print Engine (13.1–13.4) | 34–35 | Yes | BiDi-mirrored tolerance glyph in 13.4 |
| 14 | Interoperability and Sharing | 35 | Yes | Complete |
| 15 | Overall Technical Architecture (15.1–15.4) | 35–37 | Yes | Complete |
| 16 | Security and Privacy (16.1–16.6) | 37–40 | Yes | Complete |
| 17 | Dependencies, Licenses, and Excluded Alternatives (17.1–17.4) | 40–45 | Yes | Verify Leptonica license separately |
| 18 | Performance and Resource Requirements (18.1–18.3) | 45–46 | Yes | Complete |
| 19 | QA Plan, Reference Datasets, and Benchmarks (19.1–19.6) | 47–52 | Yes | BiDi-mirrored glyphs in 19.2–19.3 |
| 20 | Phased Execution Plan and Gates (Phases 0–12) | 52–56 | Yes | Complete |
| 21 | Delivery, Release, and Maintenance (21.1–21.4) | 56–58 | Yes | Toolchain differs from starter repo (see §5) |
| 22 | Risk Register (`R-01`–`R-17`) and Open Decisions (22.1) | 58–60 | Yes | Complete |
| 23 | Final Acceptance Criteria & Definition of Done (23.1–23.2) | 60–61 | Yes | Complete |
| 24 | Engineering Appendices (24.1–24.5) | 61–63 | Yes | Complete |
| 25 | Technical References and Verification Sources (`[R01]`–`[R35]`) | 63–67 | Yes | Not listed in Section 0.3 TOC |
| 26 | Conclusion and Document Status | 67 | Yes | Not listed in Section 0.3 TOC |

### Comparison With Earlier Truncated English Markdown
| Item | Truncated English MD | Complete Arabic PDF | Resolution |
|---|---|---|---|
| Coverage | Sections 0–4.4 only (407 lines) | Sections 0–26 (67 pages) | Arabic PDF is authoritative |
| `FR-CAM-006` | Duplicated heading (lines 185 & 188) | Appears once (p. 10) | Duplicate artifact closed |
| ID-1 math & PDF equations | Missing (Section 6 absent) | Present (pp. 18–22, 61–63) | Authoritative spec recovered |
| References `[R01]`–`[R35]` | Missing (Section 25 absent) | Present with live PDF URIs | All 35 URLs extracted |

---

## 2. Executive Verdict & Readiness

- **PRD Specification Status:** **Complete for engineering audit**, with minor editorial defects (see §4) and **12 explicit Product Owner open decisions** (PRD §22.1, tracked in `OPEN_ISSUES.md`).
- **Build & Implementation Readiness:** **NOT ready to code yet.** Several mandatory preconditions must be resolved and explicitly approved first:
  1. Removal approval for prohibited Firebase/network/AI dependencies present in the starter repository (`DEPENDENCY_AUDIT.md`).
  2. Confirmation of BiDi-mirrored benchmark inequalities and Section 6.1 aspect-ratio typo (`OPEN_ISSUES.md`).
  3. Resolution of toolchain mismatch between PRD §21.1 (`AGP 9.6.0 / Gradle 9.9.3 / JDK 17 / Kotlin 2.5.0 / targetSdk 36 / minSdk 26`) and the starter repo (`AGP 9.1.1 / Gradle 9.3.1 / Java 11 compileOptions / Kotlin 2.4.21 / targetSdk 37 / minSdk 24`).
  4. Architecture Freeze decisions on UI framework, app name/`applicationId`, distribution channel, license model, and database/file encryption (`DECISION_LOG.md`, `OPEN_ISSUES.md`).
  5. Clean-room verification spikes for OCR runtime (`NCNN` vs `ONNX Runtime` + `PP-OCRv5 Latin` / `PP-OCRv6` / `Tesseract`), `PdfBox-Android 2.0.27.0`, direct OOXML DOCX writer, and `ID-1` PDF coordinate precision.

---

## 3. Summary of Verified Scope & Non-Negotiable Constraints

Cross-referenced in full in `REQUIREMENTS_TRACEABILITY.md`:

- **10 Governing Decisions** (`GOV-01`–`GOV-10`, PRD §0.2) — Android standalone only; zero paid APIs/quotas/cloud dependencies; bundled offline runtimes/models; zero automatic uploads; zero accounts/analytics/ads; English & Latin OCR only (no Arabic OCR/RTL, no unapproved Arabic UI); immutable originals; no unmeasured equivalence claims; no reverse engineering/copying; no code or GitHub changes without explicit approval.
- **39 formal `FR-*` IDs** (23 P0, 15 P1, 1 P2 deferred).
- **6 Image Filter specifications** (PRD §3.3) + **3 Enhancement Profiles** (PRD §7.1).
- **7 PDF Tools groups** in PRD §3.6 expanded to **10 utility specs** in PRD §10.3 (assigned tracking IDs `PDF-001`–`PDF-010` in `REQUIREMENTS_TRACEABILITY.md`, noting they are unnumbered in the PRD).
- **6 Annotation tool groups** (PRD §11.1) and **2 save modes + 1 deferred mode** (PRD §11.2–11.3).
- **17 PRD Risks** (`R-01`–`R-17`, PRD §22) and **12 Open Decisions** (PRD §22.1).
- **13 Implementation Phases** (Phases 0–12, PRD §20) and **8 Final Release Gates** (PRD §23.2).

---

## 4. Editorial Defects, Ambiguities & Contradictions Found in the PRD

Every defect below is verified directly against the rendered PDF pages. None have been silently reinterpreted; each requiring confirmation is logged in `OPEN_ISSUES.md`.

| ID | PRD Location | Observed Text / Defect | Verification / Impact | Severity |
|---|---|---|---|---|
| `DEF-01` | §6.1 (p. 18) | `Aspect Ratio: 1.5858 ≈ 53.98 / 85.60` | Math check: `85.60 / 53.98 = 1.58577 ≈ 1.5858`, whereas `53.98 / 85.60 = 0.6306`. Numerator/denominator are swapped in the label. Geometry specs (`85.60 × 53.98 mm`) remain unambiguous. | Low (Editorial) |
| `DEF-02` | §8.5 (p. 26), §19.2–19.3 (pp. 48–49) | Thresholds rendered with reversed comparison operators due to Arabic BiDi RTL layout: `CER ≥ 3%`, `WER ≥ 8%`, `Numeric exact ≤ 98%`, `Reading order ≤ 97%`, `Text detection recall ≤ 97%`, `Simple table ≤ 95%`, `Detection Recall ≤ 97%`, `False Positive Rate ≥ 3%`, `Mean corner error ≥ 1.5%` | Clearly reversed glyphs from RTL table rendering; intended semantics are `CER ≤ 3%`, `WER ≤ 8%`, `Numeric ≥ 98%`, `Reading order ≥ 97%`, `Recall ≥ 97%`, `Table ≥ 95%`, `FPR ≤ 3%`, `Corner error ≤ 1.5%`. **Requires explicit PO sign-off before coding acceptance tests.** | High (Acceptance Criteria) |
| `DEF-03` | §13.4 (p. 35) vs §6.8 (p. 21) | §13.4 prints `≥ ±0.5 mm`; §6.8 prints `≥ ±0.5 mm` in BiDi context | Intended physical print tolerance is `|error| ≤ 0.5 mm` (within `±0.5 mm`). Must confirm explicitly. | Medium (Acceptance Criteria) |
| `DEF-04` | §0.3 (pp. 4–5) vs pp. 63–67 | TOC ends at Section 24; body includes **Section 25** (References) and **Section 26** (Conclusion) | Editorial mismatch only; all sections are present. | Low |
| `DEF-05` | §3.6 (p. 13) vs §10.3 (pp. 29–30) | §3.6 lists 7 PDF Tool groups without formal `FR-PDF-*` IDs; §10.3 lists 10 detailed PDF utility rows (adds Headers/Footers/Background as separate row, splits PDF↔Image, separates Reorder/Delete/Rotate) | Traceability doc assigns tracking aliases `FR-PDF-001`–`FR-PDF-010` (marked as *derived tracking IDs*, not original PRD IDs) pending PRD update. | Medium (Traceability) |
| `DEF-06` | §17.1 (p. 40) & §25 `[R12]` (p. 64) | Notes read "Tesseract Apache 2.0 code with Leptonica" without explicitly calling out Leptonica's own license | Requires independent artifact-level license audit (BSD 2-Clause historical expectation — **must verify actual bundled version**). | Medium (Licensing) |
| `DEF-07` | §15.1 (p. 35) vs §22.1 (p. 59) | §15.1 favors single-Activity + Compose candidate after a small spike; §22.1 keeps `Views/Fragments` vs `Compose` formally open | Starter repository is already Jetpack Compose + Material 3. Needs formal decision confirmation. | Low–Medium |
| `DEF-08` | §17.2 (p. 43) | Mentions `MakeACopy DocQuadNet` dataset list including `"DTD"` | Likely reference to a dataset in MakeACopy training README `[R31]`; **unverified** in this environment without inspecting `[R31]`. Do not approve DocQuadNet weights without direct provenance audit. | High (Licensing/Legal) |
| `DEF-09` | §18.1 (p. 45), §19.1 (p. 47) | Minor spelling typos (`multipe pages`), and §19.5 explicitly warns test case counts (`160`, `100`, `120`, `140`, `300`) may overlap | Treated as non-additive targets until individual Test Case IDs are authored. | Low |
| `DEF-10` | §6.4 (p. 20) vs `PdfDocument` API | `PdfDocument.PageInfo.Builder` uses **integer points** (`595 × 842 pt` for A4); exact A4 is `595.2756 × 841.8898 pt` | Width error `-0.2756 pt ≈ -0.097 mm`, height error `+0.1102 pt ≈ +0.039 mm` — both **within** the `±0.2 mm` PDF geometry target for page size, assuming float `Canvas` placement coordinates. Requires empirical check against `PdfBox-Android` float `MediaBox`. | Medium (Technical Spike) |
| `DEF-11` | §10.2 (p. 29) & §21.1 (p. 56) | `PdfBox-Android 2.0.27.0` is an older PDFBox 2.x port with optional JPX addon on discontinued JCenter; §21.1 proposes `AGP 9.6.0 / Gradle 9.9.3 / JDK 17 / Kotlin 2.5.0` | Compatibility of `PdfBox-Android 2.0.27.0` with AGP 9.x / API 36–37 / R8 is **unverified**. Must be spiked before commitment. | High (Compatibility) |

---

## 5. Starter Repository Baseline vs. PRD Requirements (Verified Facts)

All facts below were verified by read-only inspection of the workspace files:

| Aspect | Starter Repository (Verified on Disk) | PRD Requirement / Proposal | Gap / Conflict |
|---|---|---|---|
| **App Name / Label** | `"My Application"` (`strings.xml`, `settings.gradle.kts`) | TBD until PRD freeze (§22.1) | Placeholder preserved per user decision |
| **Namespace / Application ID** | `com.example` (`app/build.gradle.kts`) | New unique package/applicationId (§20.2) | Placeholder preserved per user decision |
| **`metadata.json`** | Empty `name`/`description`; `majorCapabilities: ["MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API"]` | No cloud/Gemini API / no server dependency (§0.2, §16.2) | **Direct policy conflict** (platform metadata flag; requires platform review before removal) |
| **Cloud / AI / Network Deps** | Active: `firebase-bom:35.1.0`, `firebase-ai`, `firebase-appcheck-recaptcha`, `firebase-appcheck-debug`, `google-services:4.5.0`, `secrets:2.0.1`, `retrofit:2.12.0`, `converter-moshi:2.12.0`, `okhttp:4.10.0`, `logging-interceptor:4.10.0`, `moshi-kotlin:1.15.2`, `moshi-kotlin-codegen:1.15.2`. Commented: `firebase-firestore`, `firebase-auth`, `credentials*`, `googleid`, `play-services-location` | **Prohibited** (§0.2, §16.2) | **Critical conflict** — removal plan documented in `DEPENDENCY_AUDIT.md` |
| **Source Code References** | `grep` confirmed **0** Kotlin, XML, or test files reference Firebase, Retrofit, OkHttp, Moshi, or `INTERNET` | Offline-only codebase | Clean removal feasible once approved |
| **`AndroidManifest.xml`** | `android:allowBackup="true"`, commented template rules in `backup_rules.xml` & `data_extraction_rules.xml`, no `INTERNET` or `CAMERA` permissions yet | Explicit backup/extraction exclusions (§16.4); runtime `CAMERA` (§16.3) | **Privacy gap** — must disable/exclude backups before storing user documents |
| **Compile / Target / Min SDK** | `compileSdk = 37 (minor 0)`, `targetSdk = 37`, `minSdk = 24` | `compileSdk = 37 (stable)`, `targetSdk = 36` (Play min Aug 2026), `minSdk = 26` tentative (§21.1) | Needs alignment; Robolectric 4.16.1 pins `sdk=36` in `robolectric.properties` |
| **AGP / Gradle / Kotlin / JVM** | `AGP 9.1.1`, `Gradle 9.3.1`, `Kotlin 2.4.21`, `KSP 2.3.14`, `JavaVersion.VERSION_11` | `AGP 9.6.0`, `Gradle 9.9.3`, `Kotlin 2.5.0` (built-in KGP), `JDK 17` (§21.1) | **Toolchain mismatch** — verify compatibility in clean-room spike |
| **Release Shrinking / R8** | `isMinifyEnabled = false` in `release` (`app/build.gradle.kts`) | Minified Release + R8 validation required (§20.2, §20.11, §23.1) | Gap to resolve during Phase 1/11 |
| **Keystore / Signing** | `debugConfig` uses `${rootDir}/debug.keystore`; `release` reads env vars | Never commit signing keys/secrets (§21.3); **AI Studio constraint: do not alter signingConfigs** | Platform signing config conflict noted in `OPEN_ISSUES.md` |
| **Core Offline Deps Present** | Enabled: `Room 2.7.0` (+ KSP), Compose BOM `2026.06.01`, Coroutines `1.10.2`. Commented: `CameraX 1.5.0`, `navigation-compose 2.8.9`, `datastore-preferences 1.1.7`, `coil-compose 2.7.0`, `accompanist-permissions 0.37.3` | Needed (missing from catalog): `OpenCV 4.13.0`, OCR runtime (`NCNN` or `ONNX`), OCR models, `Tesseract`, `PdfBox-Android 2.0.27.0`, `WorkManager`, `kotlinx-serialization` | See full matrix in `DEPENDENCY_AUDIT.md` |

---

## 6. Environmental Constraints Affecting Verification

This cloud build environment **does not provide**:
- An Android Emulator or physical Android test devices.
- ADB (`adb`) access or instrumentation test execution.
- Physical printers or Wi-Fi Direct / Mopria Print Service hardware.
- Network packet capture on a live device with active internet.

Therefore, **no runtime benchmark, camera FPS measurement, OCR accuracy score, thermal profile, physical ID-1 ruler measurement, or live-device packet capture has been executed or claimed as passed.** Every such verification item is explicitly marked **`UNEXECUTED / REQUIRES REAL DEVICE`** in `QA_BENCHMARK_PLAN.md` and `REQUIREMENTS_TRACEABILITY.md`.

---

## 7. Cross-Document Index

| Document | Authority Scope |
|---|---|
| `PRD_REVIEW.md` (this file) | Completeness, defects, starter-repo comparison |
| `REQUIREMENTS_TRACEABILITY.md` | Single authoritative matrix mapping every requirement → component → phase → verification |
| `ARCHITECTURE.md` | Module/package boundaries, data models, pipelines, threading, DI, storage |
| `DEPENDENCY_AUDIT.md` | Every starter + candidate dependency, licenses, provenance, safe removal plan |
| `SECURITY_PRIVACY.md` | Threat model, permissions, backup rules, network policy, Play policy compliance |
| `QA_BENCHMARK_PLAN.md` | Corpus specs, benchmark protocols, acceptance gates, test layers |
| `IMPLEMENTATION_ROADMAP.md` | Phases 0–12, entry/exit gates, governance cadence, spike plan |
| `OPEN_ISSUES.md` | Unresolved PO decisions, PRD defects, environment blockers |
| `DECISION_LOG.md` | Established decisions, conditional candidates, pending approvals |

---

## 8. Key PRD Reference Links

All 35 exact URLs from PRD Section 25 (`[R01]`–`[R35]`) are preserved canonically in `DEPENDENCY_AUDIT.md` §7 so they are not duplicated across documents.
