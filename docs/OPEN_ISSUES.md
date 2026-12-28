# Open Issues, Risks & Pending Decisions

**Document ID:** `DOC-08`  
**Version:** 1.0  
**Status:** Active Audit Register — **Zero Issues Resolved by Assumption**  
**Review Date:** 2026-12-28  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (§22 `R-01`–`R-17`, §22.1) + Starter Repo & Editorial Audits  
**Cross-References:** `PRD_REVIEW.md` (defects), `DEPENDENCY_AUDIT.md` (deps/licenses), `SECURITY_PRIVACY.md` (security gaps), `DECISION_LOG.md` (decision tracking).

---

## 1. Open Product Owner Decisions (PRD §22.1 + Audit Additions)

| Issue ID | Topic / Question | PRD Source | Options / Constraints | Blocking Phase | Status |
|---|---|---|---|---|---|
| `OI-01` | Final app name, branding, Android `namespace`, and unique `applicationId` (currently `"My Application"` and `com.example`) | §22.1, User Q4 | Keep placeholder until PRD freeze; Play title `≤ 30` chars, no buzzwords/imitation | P0 / P1 | `OPEN` |
| `OI-02` | Final UI toolkit & design system: Jetpack Compose + Material 3 vs Views/Fragments | §15.1, §22.1 | Starter repo is already Compose + M3; PRD §15.1 favors Compose after spike | P0 / P1 | `OPEN` |
| `OI-03` | Confirm intended inequality directions for BiDi-mirrored PRD thresholds (`DEF-02`, `DEF-03`) & fix ratio typo (`DEF-01`) | §6.1, §8.5, §13.4, §19.2–19.3 | Confirm `CER ≤ 3%`, `WER ≤ 8%`, `Numeric ≥ 98%`, `Reading order ≥ 97%`, `Recall ≥ 97%`, `Table ≥ 95%`, `FPR ≤ 3%`, `Corner err ≤ 1.5%`, `Print |err| ≤ 0.5 mm`, ratio `85.60/53.98` | P0 / P3 / P6 | `OPEN` |
| `OI-04` | Toolchain target: adopt PRD §21.1 (`AGP 9.6 / Gradle 9.9.3 / JDK 17 / Kotlin 2.5`) vs stay near starter (`AGP 9.1.1 / Gradle 9.3.1 / Kotlin 2.4.21`) + `targetSdk` (`36` vs `37`) | §21.1, `R-14` | Requires clean-room spike verifying KSP, Compose, OpenCV, `PdfBox-Android`, Robolectric (`sdk=36` pin) | P0 / P1 | `OPEN` |
| `OI-05` | Final `minSdk` (`24` in starter vs `26` tentative in PRD §21.1) | §21.1, §22.1, `R-13` | Confirm after market/device coverage & OCR/runtime requirement check | P0 / P1 | `OPEN` |
| `OI-06` | Distribution channel: Google Play vs direct APK distribution vs both | §21.4, §22.1 | Must not introduce paid dependency or violate independence; defines AAB/APK & update signing responsibility | P0 / P11 | `OPEN` |
| `OI-07` | Approval to remove prohibited starter deps (Firebase/AppCheck/Retrofit/OkHttp/GMS/Secrets/Moshi) AND how to handle `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` in `metadata.json` / `.env.example` | §0.2, §16.2, User Q2 | Full removal plan ready in `DEPENDENCY_AUDIT.md` §1.3; platform flag impact must be confirmed | P0 / P1 | `OPEN` |
| `OI-08` | Signing config governance: PRD requires externalizing release signing & keeping secrets out of Git; AI Studio platform restricts modifying starter `signingConfigs` in `app/build.gradle.kts` | §21.3, Env rules | Keep separate production release workflow/branch or confirm platform-compatible signing approach | P1 / P11 | `OPEN` |
| `OI-09` | App-level encryption policy: is OS internal sandbox sufficient, or is Keystore-backed DB/file encryption required? | §16.4, §22.1 | Evaluate threat model vs low-RAM CPU overhead & recovery complexity; zero custom crypto | P0 / P2 | `OPEN` |
| `OI-10` | Exact Latin-script OCR language list beyond English | §3.5, §8.2, §22.1 | Must match bundled verified model dict/support; Arabic strictly excluded | P0 / P6 | `OPEN` |
| `OI-11` | Final OCR model + single runtime (`PP-OCRv5 Latin` vs `PP-OCRv6` vs `Tesseract`; `NCNN` vs `ONNX Runtime`) with verified hashes & licenses | §8.2–8.3, §22.1, `R-01`, `R-02` | Decided only after Phase 6 same-device benchmark & legal provenance audit | P6 | `OPEN` |
| `OI-12` | Project app license policy (open-source vs closed-source / commercial) | §17.2–17.3, §22.1, `R-17` | Blocks any GPL/AGPL evaluation (`ScanLens`, `MuPDF`) & shapes redistribution terms | P0 | `OPEN` |
| `OI-13` | `PdfBox-Android 2.0.27.0` accept/reject after spike + scope of encrypted/Forms/Bookmarks/Annotations/XFA PDFs | §10.2, §22.1, `R-03`, `R-04` | If rejected, document alternative licensed engine or reduce structural editing scope (do NOT rasterize silently) | P8 | `OPEN` |
| `OI-14` | Custom card profile(s) beyond ISO/IEC 7810 ID-1 | §6.1, §22.1 | Confirm whether v1 ships ID-1 only + user custom mm inputs or named presets | P4 | `OPEN` |
| `OI-15` | Future Secure Redaction (`FR-ANN-007`) inclusion after v1 | §11.3, §22.1, `R-16` | Out of v1; requires provable removal of text/image/vector/metadata before entering roadmap | Post-v1 | `OPEN` |
| `OI-16` | Verify `MakeACopy` DocQuadNet training dataset provenance (`CORD`, `UVDoc`, `DTD`) & `Leptonica` license (`DEF-06`, `DEF-08`) | §17.1–17.2, `R-02` | Required before adopting DocQuadNet or Tesseract/Leptonica | P6 | `OPEN` |
| `OI-17` | Confirm `Coil` exclusion (default artifact pulls transitive `OkHttp`) & formal `FR-PDF-*` IDs in PRD §3.6 (`DEF-05`) | §3.6, §16.2 | Use local Bitmap decoder; optionally assign canonical `FR-PDF-001`–`010` in PRD v1.1 | P1 / P2 | `OPEN` |
| `OI-18` | Confirm `allowBackup="false"` vs explicit `backup_rules.xml` / `data_extraction_rules.xml` exclusions | §16.4, `R-12` | Current starter uses `allowBackup="true"` with empty commented rules | P1 / P2 | `OPEN` |
| `OI-19` | Real-device & printer test ownership | §19.6, §24.5 | This cloud environment has no emulator/ADB/device/printer; designate human QA devices covering PRD §24.5 matrix | P3–P12 | `OPEN` |

---

## 2. PRD Risk Register (`R-01`–`R-17`, PRD §22)

| Risk ID | Risk Description | Impact | Required Action Before Closure |
|---|---|---|---|
| `R-01` | `NCNN` vs `ONNX Runtime` selection | OCR APK size, speed, stability | Same-device benchmark; choose one |
| `R-02` | Model license / training-data provenance | Redistribution / legal exposure | Model-specific legal review + SHA-256 hashes |
| `R-03` | `PdfBox-Android 2.0.27.0` age/port limits | Complex PDF compat & security | Fixture matrix + security scan + fallback |
| `R-04` | JPX / JPEG2000 PDF images | Missing images in affected PDFs | No JCenter addon; detect & warn unsupported |
| `R-05` | ID-1 PDF integer-point rounding & printer scaling | Physical dimension drift | Float-precision check + physical ruler print test |
| `R-06` | Auto Capture false positives | Blurry or partial captures | Quality gates + manual capture always available |
| `R-07` | Shadow removal distorting ID card colors | Corrupted portrait/stamp/security marks | Dedicated ID profile + color-shift tests |
| `R-08` | DOCX layout reconstruction fidelity | Inaccurate structure in complex docs | Scoped editable default + multi-reader testing |
| `R-09` | Android background execution limits | Killed long OCR/PDF jobs | Foreground job UX, WorkManager, cancel & recovery |
| `R-10` | External Print Service data handling | Third-party transmission/scaling | Explicit user handoff & disclosure |
| `R-11` | SAF cloud document providers | User file synced externally | Clear destination warning; never auto-pick cloud |
| `R-12` | Android Auto Backup leakage | Sensitive docs backed up to cloud | Explicit backup/data-extraction exclusions + test |
| `R-13` | Minimum Android API version (`minSdk`) | Lost device reach or API incompat | Market/device decision + API 26 test |
| `R-14` | 2026 Android toolchain plugin compatibility | Build / Compose / KSP failure | Clean-room toolchain spike before locking |
| `R-15` | Feature-parity scope creep | Bloated v1 timeline & quality drop | Phased delivery with explicit P0/P1/P2 gates |
| `R-16` | Incomplete redaction ("black box") | False security / data leakage | Exclude Secure Redaction until proven |
| `R-17` | Proprietary vs open-source license conflict | Disallowed GPL/AGPL deps | PO license decision (`OI-12`) before any GPL dep |

---

## 3. Environment Blockers (Non-Code)
- **No Android Emulator / ADB / Physical Device** in this environment → blocks runtime execution of CameraX, native OCR, PdfRenderer/PdfBox real PDFs, memory/thermal profiling, live packet capture, and backup/restore tests.
- **No Physical Printer / Mopria Service** → blocks `FR-PRN-001`–`003` and `ID1-002`/`ID1-003` physical ruler measurements.
- **No External Maven/Weight Download Audit Executed** → blocks artifact-level transitive graph, `.so` ELF 16 KB alignment, `NOTICE`, and SHA-256 verification.
