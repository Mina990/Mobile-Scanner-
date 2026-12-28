# Security, Privacy & Compliance Audit

**Document ID:** `DOC-05`  
**Version:** 1.0  
**Status:** Draft for Product Owner Review — **Zero Manifest/Config Changes Made**  
**Review Date:** 2026-12-28  
**Authoritative Source:** `Android_Offline_Document_Scanner_PRD_v1.0_cd419042.pdf` (§13.3, §14, §16, §21.3, §24.5) + Google Play Developer Program Policy Review  
**Cross-References:** `DEPENDENCY_AUDIT.md` (prohibited deps & removal plan), `REQUIREMENTS_TRACEABILITY.md` (`SEC-*`, `GOV-*`), `QA_BENCHMARK_PLAN.md` (security tests), `OPEN_ISSUES.md` (encryption & platform flags).

> **Security Assurance Boundary (PRD §16.5):** Absolute security cannot be guaranteed. The app cannot prevent photographing the screen with an external camera, leakage of a file after the user intentionally shares it with another app or external Print Service, or compromise of a rooted/malware-infected OS. Claims must remain bounded to auditable, verifiable controls.

---

## 1. Data Inventory & Retention Policy (PRD §16.1)

| Data Type | Storage Location | Retention / Policy |
|---|---|---|
| Original captures (docs & IDs) | App-private `filesDir/documents/{id}/originals/` | Immutable by default; never auto-uploaded |
| Processed / cropped pages | App-private `filesDir/.../revisions/{revId}/` | Linked to revision; original preserved |
| Imported PDF originals | App-private copy or explicit URI ref | Clear copy/storage policy; no silent rasterization |
| OCR extracted text & boxes | Room DB +/or private `ocr/` files | Local only; **zero logs, zero telemetry** |
| Thumbnails & render cache | `cacheDir/thumbnails-temp/`, `render-temp/` | Regenerable; bounded eviction/cleanup |
| Signatures & custom stamps | App-private `signatures/`, `stamps/` | Local only; explicit user consent to store/delete |
| Exported outputs | User-selected SAF / MediaStore URI | Clear disclosure of destination storage provider |
| Temporary job files | `cacheDir/jobs/{jobId}/` | Cleaned on completion/cancel/crash recovery |
| PDF Open / Permissions Passwords | **Memory only (transient)** | **NEVER persisted in Room, SharedPrefs, or logs** |

---

## 2. Network Isolation Policy (PRD §16.2)

- **Zero runtime network libraries:** No Firebase, Analytics, AdMob, crash telemetry, or HTTP clients (`OkHttp`/`Retrofit`) in Release (removal plan in `DEPENDENCY_AUDIT.md` §1.3).
- **`INTERNET` permission policy:** Omit `android.permission.INTERNET` from the merged `AndroidManifest.xml` once verified that zero retained dependencies require it. (If any future approved feature ever requires connectivity, add a strict `network_security_config.xml` forbidding cleartext traffic.)
- **Dynamic model / code ban:** All runtimes, `.so` libs, models, weights, and dictionaries must be bundled inside the signed APK/AAB. No on-demand downloads.
- **Verification requirement:** Must verify via **both** static merged-manifest/dependency audit **and** live packet capture on a real device with active internet (Airplane Mode alone is **not** sufficient proof). Status: **`UNEXECUTED`**.

---

## 3. Permissions & Google Play Policy Compliance (PRD §16.3)

| Permission | PRD Decision | Play Policy Alignment |
|---|---|---|
| `android.permission.CAMERA` | Required (runtime request before scan) | Compliant — handle granted/denied/permanently-denied states gracefully |
| `android.permission.VIBRATE` | Optional (haptic feedback) | Install-time normal permission; optional |
| `READ_MEDIA_IMAGES` / `READ_MEDIA_VIDEO` / `READ_EXTERNAL_STORAGE` | **Do NOT request** | Compliant — use zero-permission Android Photo Picker (`PickVisualMedia`) & SAF (`ACTION_OPEN_DOCUMENT`) |
| `MANAGE_EXTERNAL_STORAGE` | **Prohibited** | Restricted high-risk Play permission — rejected |
| `ACCESS_FINE_LOCATION` / `ACCESS_COARSE_LOCATION` | **Do NOT request** | Note: Mopria Print Service may request location for Wi-Fi Direct discovery; that belongs to the external Print Service, **not** this app (`[R23]`) |
| `INTERNET` / `ACCESS_NETWORK_STATE` | **Omit / Prohibited** | Zero offline need; verify merged manifest omits both |
| `QUERY_ALL_PACKAGES` | **Do NOT request** | Use standard Sharesheet / targeted `<queries>` only if genuinely required |
| `REQUEST_INSTALL_PACKAGES` / `SYSTEM_ALERT_WINDOW` | **Prohibited** | Out of scope |

### Additional Play Policy Checks
- **Dynamic Code Loading (DCL):** Zero runtime loading of downloaded `.dex`, `.jar`, `.apk`, or `.so` files — aligned with `GOV-03` and Play Policy.
- **Foreground Services (`API 34+`):** Any long-running `WorkManager` foreground execution (e.g., batch OCR or large PDF export) must declare a valid `android:foregroundServiceType` (verify API 36/37 allowed types at implementation time) and `android:exported="false"`.
- **App Title & Metadata:** When finalized (`OI-01`), title must be `≤ 30` chars, no emojis, no ALL CAPS, no promotional claims (`"Free"`, `"Best"`, `"#1"`), and no brand imitation of CamScanner or Zain Scanner (`GOV-08`, `GOV-09`).

---

## 4. Current Starter Repository Security Gaps (Verified on Disk)

| Finding | Location | Severity | Required Remediation (Pending Approval) |
|---|---|---|---|
| `android:allowBackup="true"` with empty/commented rules | `app/src/main/AndroidManifest.xml:6–8`, `res/xml/backup_rules.xml`, `res/xml/data_extraction_rules.xml` | **High** | Set `allowBackup="false"` **or** explicitly exclude all `filesDir`, `databases`, `sharedpref` domains for both `cloud-backup` and `device-transfer` (PRD §16.4, `R-12`). Verify via backup/restore test. |
| Active cloud/AI/network deps (`firebase-ai`, `appcheck`, `okhttp`, `retrofit`) | `app/build.gradle.kts`, `libs.versions.toml` | **High** | Remove per `DEPENDENCY_AUDIT.md` §1.3; verify merged manifest drops transitive `INTERNET`. |
| `MAJOR_CAPABILITY_SERVER_SIDE_GEMINI_API` metadata flag | `metadata.json` | **Medium** | Review platform requirement (`OI-07`); conflicts with stated offline/no-cloud policy. |
| `isMinifyEnabled = false` in `release` | `app/build.gradle.kts:47` | **Medium** | Enable & validate R8 shrinking/obfuscation with safe `proguard-rules.pro` and store `mapping.txt` per release (PRD §21.3). |
| Release signing reads env vars; `debug.keystore` present | `app/build.gradle.kts:26–40`, `debug.keystore.base64` | **Info / Platform Constraint** | Keep production upload signing keys strictly outside Git (`PRD §21.3`). **Do not touch AI Studio signingConfigs without platform approval** (`OI-08`). |
| `com.example` placeholder namespace/applicationId | `app/build.gradle.kts:12,16` | **Low (Pre-release)** | Replace only after Architecture Freeze approval (`OI-01`). |

---

## 5. Threat Model & Verification Controls (PRD §16.6)

| Threat | Mitigation Control | Verification Test | Status |
|---|---|---|---|
| **Unauthorized local app reads private docs** | App-private internal storage + `FileProvider` scoped URI (`ClipData`, `FLAG_GRANT_READ_URI_PERMISSION`, `exported="false"`, minimal `<paths>`) | Attacker-app URI grant & direct path access test | `UNEXECUTED` |
| **OCR text / passwords leak via logs or crashes** | Ban logging document text, OCR output, PDF passwords, file contents, or sensitive metadata; scrub crash fixtures | Static log grep + synthetic crash-fixture log scan | `UNEXECUTED` |
| **Unintended network upload** | Zero backend/analytics/ad/HTTP SDKs; omit `INTERNET` permission | Merged-manifest audit + live-device packet capture | `UNEXECUTED` |
| **Stale temporary/decrypted artifacts left behind** | `RecoveryManager` cleans `cacheDir/jobs/` + temp share outputs on finish/cancel/startup | Process-kill injection across every job state | `UNEXECUTED` |
| **Malicious / malformed PDF parser exploit** | Bounded parsing, malformed-PDF fuzzing corpus, evaluate worker-process isolation where practical (especially if `PdfBox-Android` used) | Malformed/corrupt/huge-PDF corpus + parser fuzz test | `UNEXECUTED` |
| **Unintended cloud backup leakage** | Explicit `allowBackup` / `backup_rules.xml` / `data_extraction_rules.xml` exclusions | Android backup & restore verification test | `UNEXECUTED` |
| **External share / SAF cloud provider leakage** | Explicit user action + copy-before-share + clear warning when SAF/Sharesheet target may sync to cloud | Intent test + URI scope test + UX disclosure review | `UNEXECUTED` |
| **False sense of security on annotations/redaction** | Explicitly label visible signature as *non-PKI*, watermark as *non-DRM*, and **exclude Secure Redaction (`FR-ANN-007`)** from v1 | UI copy review + negative test confirming black box is not marketed as redaction | `NOT STARTED` |

---

## 6. Encryption Decision Status (PRD §16.4, §22.1)

Android internal storage alone is **not** application-level encryption and does not protect against a compromised/rooted device. Whether to add **app-level encryption** (e.g., Android Keystore–backed envelope encryption / SQLCipher / Jetpack Security alternative — note: avoid writing custom cryptography) is an **explicit open decision (`OI-09`)** pending threat-model sign-off and performance benchmarking on low-RAM tiers.

---

## 7. Mandatory User Privacy Disclosures (PRD §13.3, §14, §16.5)

The English UI must clearly inform users at point of action:
1. **Printing:** Handing a document to Android Print Framework passes it to the selected external Print Service (OEM/Mopria/Wi-Fi Direct); the app does not control scaling or post-handoff storage/transmission.
2. **Sharing (e.g., WhatsApp / Email / Drive):** The user chooses the external app/recipient; external apps operate under their own privacy policies and may transmit/sync files online.
3. **SAF Export Destinations:** Document providers shown in Android SAF may belong to third-party cloud providers; the app never auto-selects cloud providers and warns clearly.
4. **Signatures & Watermarks:** Visible signatures are image/vector overlays (not PKI-certified digital signatures); watermarks are visual labels (not DRM).
