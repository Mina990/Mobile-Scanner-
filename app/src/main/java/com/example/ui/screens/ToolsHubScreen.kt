package com.example.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.FindInPage
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.TextSnippet
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DocumentEntity
import com.example.core.model.PdfInspection
import com.example.engine.pdf.PrecisionPdfWriter
import com.example.ui.components.NoticeBanner
import com.example.ui.components.OfflineStatusPill
import com.example.ui.components.formatBytes
import java.util.Locale

@Composable
fun ToolsHubScreen(
  documents: List<DocumentEntity>,
  onInspectExternalPdf: () -> Unit,
  onMergeDocuments: (List<String>) -> Unit,
  onExportPdfWithOptions: (String, PrecisionPdfWriter.PdfExportOptions) -> Unit,
  onExportPdfToImages: (String) -> Unit,
  onOpenOcrExport: (String) -> Unit,
  onOpenPrivacyAudit: () -> Unit,
  modifier: Modifier = Modifier,
) {
  var showMergeDialog by remember { mutableStateOf(false) }
  var showWatermarkDialog by remember { mutableStateOf(false) }
  var showImagesPickDialog by remember { mutableStateOf(false) }
  var showOcrPickDialog by remember { mutableStateOf(false) }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
  ) {
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("PDF & Export Tools", style = MaterialTheme.typography.headlineMedium)
          Text(
            "Local processing only • Zero cloud services",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        OfflineStatusPill()
      }
    }

    item {
      Text(
        "PDF Toolkit",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    item {
      ToolRowCard(
        icon = Icons.Rounded.FindInPage,
        title = "Inspect External PDF",
        subtitle = "Check encryption, AcroForms, XFA, bookmarks, annotations, JPX, and SHA-256",
        testTag = "tool_inspect_pdf",
        onClick = onInspectExternalPdf,
      )
    }
    item {
      ToolRowCard(
        icon = Icons.AutoMirrored.Rounded.CallMerge,
        title = "Merge Documents to PDF",
        subtitle = "Combine 2 or more scanned documents or PDFs into a new A4 PDF",
        testTag = "tool_merge_pdf",
        onClick = { showMergeDialog = true },
      )
    }
    item {
      ToolRowCard(
        icon = Icons.Rounded.WaterDrop,
        title = "Watermark, Page Numbers & Compress",
        subtitle = "Export a derived PDF with headers, footers, numbering, and JPEG quality control",
        testTag = "tool_watermark_pdf",
        onClick = { showWatermarkDialog = true },
      )
    }
    item {
      ToolRowCard(
        icon = Icons.Rounded.Image,
        title = "Export PDF Pages to Images",
        subtitle = "Render each page sequentially via Android PdfRenderer to private storage",
        testTag = "tool_pdf_to_images",
        onClick = { showImagesPickDialog = true },
      )
    }

    item {
      NoticeBanner(
        text = stringResource(R.string.pdf_crypto_gate_notice),
        isWarning = true,
      )
    }

    item {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        "OCR & Document Export",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    item {
      ToolRowCard(
        icon = Icons.Rounded.TextSnippet,
        title = "Transcript & DOCX / Searchable PDF",
        subtitle = "Proofread locally and export TXT, ECMA-376 OOXML DOCX, or invisible-text PDF",
        testTag = "tool_ocr_export",
        onClick = { showOcrPickDialog = true },
      )
    }

    item {
      Spacer(modifier = Modifier.height(4.dp))
      Text(
        "Privacy & Security",
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
      )
    }

    item {
      ToolRowCard(
        icon = Icons.Rounded.Security,
        title = "Privacy & Audit Center",
        subtitle = "Inspect offline permissions, backup exclusions, cache usage, and export log",
        testTag = "tool_privacy_audit",
        onClick = onOpenPrivacyAudit,
      )
    }
  }

  if (showMergeDialog) {
    val selectedIds = remember { mutableStateListOf<String>() }
    AlertDialog(
      onDismissRequest = { showMergeDialog = false },
      title = { Text("Merge Documents") },
      text = {
        if (documents.isEmpty()) {
          Text("Scan or import documents first.")
        } else {
          LazyColumn(modifier = Modifier.height(260.dp)) {
            items(documents, key = { it.id }) { doc ->
              val checked = doc.id in selectedIds
              Row(
                modifier = Modifier
                  .fillMaxWidth()
                  .clickable {
                    if (checked) selectedIds.remove(doc.id) else selectedIds.add(doc.id)
                  }
                  .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Checkbox(
                  checked = checked,
                  onCheckedChange = {
                    if (it) selectedIds.add(doc.id) else selectedIds.remove(doc.id)
                  },
                )
                Column(modifier = Modifier.weight(1f)) {
                  Text(doc.title, style = MaterialTheme.typography.bodyMedium)
                  Text(
                    "${doc.pageCount} page(s)",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            onMergeDocuments(selectedIds.toList())
            showMergeDialog = false
          },
          enabled = selectedIds.size >= 2,
          modifier = Modifier.testTag("tool_merge_confirm"),
        ) {
          Text("Merge (${selectedIds.size})")
        }
      },
      dismissButton = { TextButton(onClick = { showMergeDialog = false }) { Text("Cancel") } },
    )
  }

  if (showWatermarkDialog) {
    var selectedDocId by remember { mutableStateOf(documents.firstOrNull()?.id.orEmpty()) }
    var watermark by remember { mutableStateOf("CONFIDENTIAL") }
    var header by remember { mutableStateOf("") }
    var footer by remember { mutableStateOf("") }
    var addNumbers by remember { mutableStateOf(true) }
    var jpegQ by remember { mutableFloatStateOf(88f) }

    AlertDialog(
      onDismissRequest = { showWatermarkDialog = false },
      title = { Text("Custom PDF Export") },
      text = {
        if (documents.isEmpty()) {
          Text("No documents available yet.")
        } else {
          Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
              "Target: ${documents.firstOrNull { it.id == selectedDocId }?.title ?: "None"}",
              style = MaterialTheme.typography.labelMedium,
              color = MaterialTheme.colorScheme.primary,
            )
            OutlinedTextField(
              value = watermark,
              onValueChange = { watermark = it },
              label = { Text("Watermark text (optional)") },
              singleLine = true,
            )
            OutlinedTextField(
              value = header,
              onValueChange = { header = it },
              label = { Text("Header text (optional)") },
              singleLine = true,
            )
            OutlinedTextField(
              value = footer,
              onValueChange = { footer = it },
              label = { Text("Footer text (optional)") },
              singleLine = true,
            )
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Page numbers (Page X of Y)", style = MaterialTheme.typography.bodySmall)
              Switch(checked = addNumbers, onCheckedChange = { addNumbers = it })
            }
            Text("JPEG Quality: ${jpegQ.toInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(value = jpegQ, onValueChange = { jpegQ = it }, valueRange = 50f..98f)
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = {
            if (selectedDocId.isNotBlank()) {
              onExportPdfWithOptions(
                selectedDocId,
                PrecisionPdfWriter.PdfExportOptions(
                  addPageNumbers = addNumbers,
                  watermarkText = watermark.trim().takeIf { it.isNotEmpty() },
                  headerText = header.trim().takeIf { it.isNotEmpty() },
                  footerText = footer.trim().takeIf { it.isNotEmpty() },
                  jpegQuality = jpegQ.toInt(),
                ),
              )
            }
            showWatermarkDialog = false
          },
          enabled = documents.isNotEmpty(),
          modifier = Modifier.testTag("tool_watermark_export_confirm"),
        ) { Text("Export PDF") }
      },
      dismissButton = { TextButton(onClick = { showWatermarkDialog = false }) { Text("Cancel") } },
    )
  }

  if (showImagesPickDialog) {
    PickDocumentDialog(
      title = "Select Document to Render",
      documents = documents,
      onPick = {
        showImagesPickDialog = false
        onExportPdfToImages(it)
      },
      onDismiss = { showImagesPickDialog = false },
    )
  }

  if (showOcrPickDialog) {
    PickDocumentDialog(
      title = "Select Document for Transcript",
      documents = documents,
      onPick = {
        showOcrPickDialog = false
        onOpenOcrExport(it)
      },
      onDismiss = { showOcrPickDialog = false },
    )
  }
}

@Composable
private fun ToolRowCard(
  icon: ImageVector,
  title: String,
  subtitle: String,
  testTag: String,
  onClick: () -> Unit,
) {
  Card(
    onClick = onClick,
    shape = MaterialTheme.shapes.medium,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    modifier = Modifier
      .fillMaxWidth()
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(14.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      Surface(
        shape = MaterialTheme.shapes.small,
        color = MaterialTheme.colorScheme.primaryContainer,
        modifier = Modifier.size(44.dp),
      ) {
        Icon(
          imageVector = icon,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.onPrimaryContainer,
          modifier = Modifier.padding(10.dp),
        )
      }
      Column(modifier = Modifier.weight(1f)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        Text(
          subtitle,
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Icon(
        Icons.Rounded.ChevronRight,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
      )
    }
  }
}

@Composable
private fun PickDocumentDialog(
  title: String,
  documents: List<DocumentEntity>,
  onPick: (String) -> Unit,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = {
      if (documents.isEmpty()) {
        Text("Scan or import a document first.")
      } else {
        LazyColumn(modifier = Modifier.height(260.dp)) {
          items(documents, key = { it.id }) { doc ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { onPick(doc.id) }
                .padding(vertical = 10.dp, horizontal = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(doc.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text(
                  "${doc.pageCount} page(s) • ${doc.sourceType}",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Icon(Icons.Rounded.ChevronRight, contentDescription = null)
            }
          }
        }
      }
    },
    confirmButton = {},
    dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } },
  )
}

@Composable
fun PdfInspectionDialog(
  inspection: PdfInspection,
  onDismiss: () -> Unit,
) {
  AlertDialog(
    onDismissRequest = onDismiss,
    title = {
      Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text("PDF Structural Inspection")
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InspectLine("File", inspection.fileName)
        InspectLine("Size", formatBytes(inspection.fileSizeBytes))
        InspectLine("Pages", inspection.pageCount.toString())
        InspectLine(
          "Page 1 (pt)",
          String.format(Locale.US, "%.1f × %.1f pt", inspection.firstPageWidthPt, inspection.firstPageHeightPt),
        )
        InspectLine("Encrypted", if (inspection.isEncrypted) "Yes (/Encrypt)" else "No")
        InspectLine("AcroForm / XFA", "${if (inspection.hasAcroForm) "Yes" else "No"} / ${if (inspection.hasXfa) "Yes" else "No"}")
        InspectLine("Bookmarks / Annots", "${if (inspection.hasOutlines) "Yes" else "No"} / ${if (inspection.hasAnnotations) "Yes" else "No"}")
        InspectLine("JPX / JPEG2000", if (inspection.hasJpx) "Detected (Unsupported)" else "None")
        InspectLine("SHA-256", inspection.sha256.take(20) + "…")
        if (inspection.warnings.isNotEmpty()) {
          Spacer(modifier = Modifier.height(4.dp))
          NoticeBanner(
            text = inspection.warnings.joinToString("\n• ", prefix = "• "),
            isWarning = true,
          )
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("pdf_inspect_close")) {
        Text("Close")
      }
    },
  )
}

@Composable
private fun InspectLine(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Spacer(modifier = Modifier.width(8.dp))
    Text(value, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
  }
}
