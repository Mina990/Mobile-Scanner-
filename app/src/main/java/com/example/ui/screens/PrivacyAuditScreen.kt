package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CleaningServices
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Gavel
import androidx.compose.material.icons.rounded.Pending
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.core.data.ExportJobEntity
import com.example.core.util.OfflineAuditReport
import com.example.core.util.OpenSourceLicenses
import com.example.ui.components.MetricBadge
import com.example.ui.components.OfflineStatusPill
import com.example.ui.components.formatBytes
import com.example.ui.components.formatShortDate
import com.example.ui.viewmodel.StorageStats

@Composable
fun PrivacyAuditScreen(
  storageStats: StorageStats,
  recentJobs: List<ExportJobEntity>,
  darkThemeEnabled: Boolean,
  autoDetectEnabled: Boolean,
  auditReport: OfflineAuditReport? = null,
  onRunAudit: () -> Unit = {},
  onExportAuditReport: () -> Unit = {},
  onPrintCalibrationSheet: () -> Unit = {},
  onOpenLicenses: () -> Unit = {},
  onToggleDarkTheme: (Boolean) -> Unit,
  onToggleAutoDetect: (Boolean) -> Unit,
  onCleanTempCache: () -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  LaunchedEffect(Unit) {
    onRunAudit()
  }

  LazyColumn(
    modifier = Modifier
      .fillMaxSize()
      .statusBarsPadding(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(onClick = onBack, modifier = Modifier.testTag("privacy_back_button")) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Text("Privacy & Audit Center", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
        OfflineStatusPill()
      }
    }

    // Verified static controls
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Active Offline Protections", style = MaterialTheme.typography.titleSmall)
          AuditRow("Zero INTERNET Permission", "Declared out of AndroidManifest.xml — zero cloud SDKs", true)
          AuditRow("Zero Broad Storage Permissions", "Uses Android Photo Picker & SAF exclusively", true)
          AuditRow("Cloud Backup Disabled", "allowBackup=false + explicit backup_rules excludes", true)
          AuditRow("Device-to-Device Transfer Disabled", "Explicit data_extraction_rules excludes for all domains", true)
          AuditRow("Immutable Originals", "Edits, crops, and filters write separate derived files", true)
          AuditRow("Scoped FileProvider", "Shares temporary cache/shared copies only via URI grants", true)
        }
      }
    }

    // Preferences
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("App Preferences", style = MaterialTheme.typography.titleSmall)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Icon(Icons.Rounded.DarkMode, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Column {
                Text("Dark Theme", style = MaterialTheme.typography.bodyMedium)
                Text("Drafting Charcoal palette", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
            Switch(
              checked = darkThemeEnabled,
              onCheckedChange = onToggleDarkTheme,
              modifier = Modifier.testTag("privacy_dark_theme_switch"),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
              Icon(Icons.Rounded.DocumentScanner, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
              Column {
                Text("Live Edge Detection", style = MaterialTheme.typography.bodyMedium)
                Text("Highlight document corners in camera", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
            }
            Switch(
              checked = autoDetectEnabled,
              onCheckedChange = onToggleAutoDetect,
              modifier = Modifier.testTag("privacy_auto_detect_switch"),
            )
          }
        }
      }
    }

    // Storage telemetry
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Private Device Storage", style = MaterialTheme.typography.titleSmall)
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricBadge("Documents", formatBytes(storageStats.documentsBytes), Modifier.weight(1f))
            MetricBadge("Temp Cache", formatBytes(storageStats.cacheBytes), Modifier.weight(1f))
          }
          OutlinedButton(
            onClick = onCleanTempCache,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("privacy_clean_cache_button"),
          ) {
            Icon(Icons.Rounded.CleaningServices, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Clean Temporary Cache")
          }
        }
      }
    }

    // Live Phase 11 on-device security & 16 KB ELF self-audit
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Live On-Device Self-Audit", style = MaterialTheme.typography.titleSmall)
            IconButton(
              onClick = onRunAudit,
              modifier = Modifier.testTag("privacy_rerun_audit_button"),
            ) {
              Icon(Icons.Rounded.Refresh, contentDescription = "Re-run self-audit", tint = MaterialTheme.colorScheme.primary)
            }
          }
          if (auditReport == null) {
            Text("Running offline verification checks…", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          } else {
            auditReport.checks.forEach { check ->
              AuditRow(check.title, check.detail, check.passed)
            }
            if (auditReport.nativeLibs.isNotEmpty()) {
              Text(
                text = "Native .so inspected: ${auditReport.nativeLibs.size} (${auditReport.nativeLibs.count { it.aligned16Kb }} aligned ≥ 16 KB)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }
          Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
              onClick = onExportAuditReport,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("privacy_export_audit_button"),
            ) {
              Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("Export Report", maxLines = 1)
            }
            FilledTonalButton(
              onClick = onPrintCalibrationSheet,
              modifier = Modifier
                .weight(1f)
                .height(48.dp)
                .testTag("privacy_calibration_sheet_button"),
            ) {
              Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(16.dp))
              Spacer(modifier = Modifier.width(6.dp))
              Text("ID-1 Ruler", maxLines = 1)
            }
          }
        }
      }
    }

    // Bundled offline engines & remaining hardware release gates
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
      ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text("Free & Open-Source Attribution", style = MaterialTheme.typography.titleSmall)
          AuditRow("100% Free — Zero Paid Features", "No subscriptions, no ads, no trial limits, no watermarks", true)
          AuditRow("OpenCV 4.13.0 (Apache-2.0)", "Multi-strategy HSV/Otsu/Canny contour detector & warpPerspective", true)
          AuditRow("PdfBox-Android 2.0.27.0 (Apache-2.0)", "Merge, Split, Unlock, AES-256 encryption & digital PDF text extraction", true)
          AuditRow("Bouncy Castle 1.72 (MIT-style)", "Transitive local AES-256 PDF crypto engine (zero network)", true)
          AuditRow("ZXing Core 3.5.4 (Apache-2.0)", "100% offline QR & barcode scanner (CameraX + Gallery)", true)
          AuditRow("Tesseract4Android 4.9.0 + tessdata_fast (Apache-2.0)", "100% offline English & Arabic LSTM OCR (zero cloud)", true)
          AuditRow("Inter / Space Grotesk / JetBrains Mono", "Bundled typefaces licensed under SIL Open Font License 1.1", true)
          Button(
            onClick = onOpenLicenses,
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("privacy_open_licenses_button"),
          ) {
            Icon(Icons.Rounded.Gavel, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("View All ${OpenSourceLicenses.entries.size} Licenses & Notices")
          }
          AuditRow("Phase 6 • Offline OCR (English + Arabic)", "Active via Tesseract4Android 4.9.0 & bundled Apache-2.0 tessdata_fast models", true)
          AuditRow("Phase 10 • Physical ID-1 Caliper Check", "Calibration PDF (100 mm ruler + duplex mirror) ready — verify at 100% on real printers", false)
          AuditRow("Phase 11 • External Packet Capture", "On-device manifest/backup/ELF/license checks active — run network capture before store release", false)
        }
      }
    }

    if (recentJobs.isNotEmpty()) {
      item {
        Text("Recent Export Log", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 4.dp))
      }
      items(recentJobs.take(10), key = { it.id }) { job ->
        Card(
          shape = MaterialTheme.shapes.medium,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Column(modifier = Modifier.weight(1f)) {
              Text(job.operation.replace('_', ' '), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
              Text(formatShortDate(job.updatedAt), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
              job.state,
              style = MaterialTheme.typography.labelSmall,
              color = if (job.state == "SUCCEEDED") MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.error,
            )
          }
        }
      }
    }
  }
}

@Composable
private fun AuditRow(title: String, detail: String, verified: Boolean) {
  Row(
    modifier = Modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(10.dp),
    verticalAlignment = Alignment.Top,
  ) {
    Icon(
      imageVector = if (verified) Icons.Rounded.CheckCircle else Icons.Rounded.Pending,
      contentDescription = if (verified) "Verified" else "Pending gate",
      tint = if (verified) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.secondary,
      modifier = Modifier.size(18.dp).padding(top = 2.dp),
    )
    Column {
      Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
      Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
  }
}
