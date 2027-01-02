package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CallMerge
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Image
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Approval
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.Draw
import androidx.compose.material.icons.rounded.FormatListNumbered
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pageview
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Reorder
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.DocumentEntity
import com.example.core.model.PdfInspection
import com.example.engine.pdf.PrecisionPdfWriter
import com.example.ui.components.NoticeBanner
import com.example.ui.components.formatBytes
import com.example.ui.theme.TileCoral
import com.example.ui.theme.TileCoralBg
import com.example.ui.theme.TilePurple
import com.example.ui.theme.TilePurpleBg
import java.util.Locale

private data class ToolTileDef(
  val id: String,
  val label: String,
  val icon: ImageVector,
  val isPdf: Boolean,
  val onClick: () -> Unit,
)

@Composable
fun ToolsHubScreen(
  documents: List<DocumentEntity>,
  onInspectExternalPdf: () -> Unit,
  onMergeDocuments: (List<String>) -> Unit,
  onSplitDocument: (String, Int, Int) -> Unit,
  onExportPdfWithOptions: (String, PrecisionPdfWriter.PdfExportOptions, String?) -> Unit,
  onExportPdfToImages: (String) -> Unit,
  onOpenOcrExport: (String) -> Unit,
  onOpenDocument: (String) -> Unit,
  onOpenCropDoc: (String) -> Unit,
  onOpenAnnotateDoc: (String) -> Unit,
  onOpenPrintDoc: (String) -> Unit,
  onOpenIdCard: () -> Unit,
  onOpenQrReader: () -> Unit,
  onImportImages: () -> Unit,
  onUnlockPdf: (String, String) -> Unit = { _, _ -> },
  onCalibrationSheet: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  var searchQuery by remember { mutableStateOf("") }
  var showMergeDialog by remember { mutableStateOf(false) }
  var showSplitDialog by remember { mutableStateOf(false) }
  var decorateDialogMode by remember { mutableStateOf<String?>(null) }
  var showPasswordDialog by remember { mutableStateOf(false) }
  var showUnlockDialog by remember { mutableStateOf(false) }
  var docPickerTitle by remember { mutableStateOf<String?>(null) }
  var docPickerAction by remember { mutableStateOf<(String) -> Unit>({}) }

  fun pickDoc(title: String, action: (String) -> Unit) {
    docPickerTitle = title
    docPickerAction = action
  }

  val pdfTools = listOf(
    ToolTileDef("merge", "Merge", Icons.AutoMirrored.Rounded.CallMerge, true) { showMergeDialog = true },
    ToolTileDef("split", "Split", Icons.Rounded.ContentCut, true) { showSplitDialog = true },
    ToolTileDef("compress", "Compress", Icons.Rounded.Compress, true) { decorateDialogMode = "Compress PDF" },
    ToolTileDef("reorder", "Reorder", Icons.Rounded.Reorder, true) { pickDoc("Reorder Pages") { onOpenDocument(it) } },
    ToolTileDef("password", "Password", Icons.Rounded.Lock, true) { showPasswordDialog = true },
    ToolTileDef("unlock", "Unlock PDF", Icons.Rounded.LockOpen, true) { showUnlockDialog = true },
    ToolTileDef("highlight", "Highlight & pen", Icons.Rounded.Draw, true) { pickDoc("Highlight & Draw") { onOpenAnnotateDoc(it) } },
    ToolTileDef("crop", "Crop pages", Icons.Rounded.Crop, true) { pickDoc("Crop Pages") { onOpenCropDoc(it) } },
    ToolTileDef("sign", "Sign", Icons.Rounded.Gesture, true) { pickDoc("Sign Document") { onOpenAnnotateDoc(it) } },
    ToolTileDef("stamp", "Stamp", Icons.Rounded.Approval, true) { pickDoc("Stamp Document") { onOpenAnnotateDoc(it) } },
    ToolTileDef("header", "Header & footer", Icons.Rounded.Subtitles, true) { decorateDialogMode = "Header & Footer" },
    ToolTileDef("numbers", "Page numbers", Icons.Rounded.FormatListNumbered, true) { decorateDialogMode = "Page Numbers" },
    ToolTileDef("inspect", "Inspect PDF", Icons.Rounded.Pageview, true) { onInspectExternalPdf() },
  )

  val imageTextTools = listOf(
    ToolTileDef("img2pdf", "Images → PDF", Icons.Outlined.PhotoLibrary, false) { onImportImages() },
    ToolTileDef("pdf2img", "PDF → Images", Icons.Outlined.Image, false) { pickDoc("PDF → Images") { onExportPdfToImages(it) } },
    ToolTileDef("ocr", "Image to text", Icons.Rounded.DocumentScanner, false) { pickDoc("Image to text") { onOpenOcrExport(it) } },
    ToolTileDef("word", "PDF to Word", Icons.Outlined.Description, false) { pickDoc("Export DOCX") { onOpenOcrExport(it) } },
    ToolTileDef("searchable", "Searchable PDF", Icons.Rounded.Pageview, false) { pickDoc("Searchable PDF") { onOpenOcrExport(it) } },
    ToolTileDef("qr", "QR reader", Icons.Rounded.QrCodeScanner, false) { onOpenQrReader() },
    ToolTileDef("idcard", "ID card", Icons.Rounded.Badge, false) { onOpenIdCard() },
    ToolTileDef("print", "Print", Icons.Rounded.Print, false) { pickDoc("Print Document") { onOpenPrintDoc(it) } },
    ToolTileDef("calibration", "ID-1 Ruler", Icons.Rounded.Straighten, false) { onCalibrationSheet() },
  )

  val filteredPdf = remember(searchQuery) {
    if (searchQuery.isBlank()) pdfTools else pdfTools.filter { it.label.contains(searchQuery, ignoreCase = true) }
  }
  val filteredImg = remember(searchQuery) {
    if (searchQuery.isBlank()) imageTextTools else imageTextTools.filter { it.label.contains(searchQuery, ignoreCase = true) }
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
    verticalArrangement = Arrangement.spacedBy(16.dp),
  ) {
    item {
      Text(
        text = "Tools",
        style = MaterialTheme.typography.headlineMedium,
        fontWeight = FontWeight.ExtraBold,
      )
    }

    item {
      OutlinedTextField(
        value = searchQuery,
        onValueChange = { searchQuery = it },
        placeholder = { Text("Search tools...") },
        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
        trailingIcon = {
          if (searchQuery.isNotEmpty()) {
            IconButton(onClick = { searchQuery = "" }) {
              Icon(Icons.Rounded.Close, contentDescription = "Clear search")
            }
          }
        },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
          unfocusedContainerColor = MaterialTheme.colorScheme.surface,
          focusedContainerColor = MaterialTheme.colorScheme.surface,
          unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier.fillMaxWidth().testTag("tools_search_input"),
      )
    }

    if (filteredPdf.isNotEmpty()) {
      item {
        Text(
          text = "PDF files",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
      }
      items(filteredPdf.chunked(4)) { rowItems ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          rowItems.forEach { tool ->
            ToolGridCard(tool = tool, modifier = Modifier.weight(1f))
          }
          repeat(4 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
        }
      }
    }

    if (filteredImg.isNotEmpty()) {
      item {
        Spacer(modifier = Modifier.height(2.dp))
        Text(
          text = "Images & text",
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
      }
      items(filteredImg.chunked(4)) { rowItems ->
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          rowItems.forEach { tool ->
            ToolGridCard(tool = tool, modifier = Modifier.weight(1f))
          }
          repeat(4 - rowItems.size) { Spacer(modifier = Modifier.weight(1f)) }
        }
      }
    }

    if (filteredPdf.isEmpty() && filteredImg.isEmpty()) {
      item {
        Column(
          modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 36.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Icon(
            Icons.Rounded.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp),
          )
          Text(
            text = "No tools match \"$searchQuery\"",
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.testTag("tools_empty_search_state"),
          )
          TextButton(onClick = { searchQuery = "" }) {
            Text("Clear search")
          }
        }
      }
    }
  }

  // Merge Dialog (Real PdfBox-Android structural merge with order numbers!)
  if (showMergeDialog) {
    val selectedIds = remember { mutableStateListOf<String>() }
    AlertDialog(
      onDismissRequest = { showMergeDialog = false },
      title = { Text("Merge PDFs (Order = Selection)") },
      text = {
        if (documents.isEmpty()) Text("Scan or import documents first.")
        else LazyColumn(modifier = Modifier.height(260.dp)) {
          items(documents, key = { it.id }) { doc ->
            val orderIdx = selectedIds.indexOf(doc.id)
            val checked = orderIdx >= 0
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
                .clickable { if (checked) selectedIds.remove(doc.id) else selectedIds.add(doc.id) }
                .padding(horizontal = 4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Checkbox(checked = checked, onCheckedChange = { if (it) selectedIds.add(doc.id) else selectedIds.remove(doc.id) })
              Column(modifier = Modifier.weight(1f)) {
                Text(doc.title, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${doc.pageCount} page(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              if (checked) {
                Box(
                  modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                  contentAlignment = Alignment.Center,
                ) {
                  Text(
                    text = "${orderIdx + 1}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onPrimary,
                  )
                }
              }
            }
          }
        }
      },
      confirmButton = {
        TextButton(
          onClick = { onMergeDocuments(selectedIds.toList()); showMergeDialog = false },
          enabled = selectedIds.size >= 2,
          modifier = Modifier.testTag("tool_merge_confirm"),
        ) { Text("Merge (${selectedIds.size})") }
      },
      dismissButton = { TextButton(onClick = { showMergeDialog = false }) { Text("Cancel") } },
    )
  }

  // Split Dialog (Real PdfBox-Android structural split with live range validation!)
  if (showSplitDialog) {
    var selectedDoc by remember { mutableStateOf(documents.firstOrNull()) }
    var startPage by remember { mutableStateOf("1") }
    var endPage by remember(selectedDoc?.id) { mutableStateOf(selectedDoc?.pageCount?.coerceAtLeast(1)?.toString() ?: "1") }
    val maxPages = selectedDoc?.pageCount?.coerceAtLeast(1) ?: 1
    val sNum = startPage.toIntOrNull()
    val eNum = endPage.toIntOrNull()
    val rangeError = when {
      selectedDoc == null -> null
      sNum == null || eNum == null -> "Enter valid page numbers"
      sNum < 1 || eNum > maxPages -> "Range must be within 1–$maxPages"
      sNum > eNum -> "Start page cannot exceed end page"
      else -> null
    }
    AlertDialog(
      onDismissRequest = { showSplitDialog = false },
      title = { Text("Split PDF Pages") },
      text = {
        if (documents.isEmpty()) Text("No documents available.")
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          TargetDocSelector(documents = documents, selectedDoc = selectedDoc, onSelect = { selectedDoc = it })
          Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
              value = startPage,
              onValueChange = { startPage = it.filter(Char::isDigit) },
              label = { Text("From") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              isError = rangeError != null,
              modifier = Modifier.weight(1f),
              singleLine = true,
            )
            OutlinedTextField(
              value = endPage,
              onValueChange = { endPage = it.filter(Char::isDigit) },
              label = { Text("To (max $maxPages)") },
              keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
              isError = rangeError != null,
              modifier = Modifier.weight(1f),
              singleLine = true,
            )
          }
          if (rangeError != null) {
            Text(rangeError, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
          }
        }
      },
      confirmButton = {
        TextButton(
          enabled = selectedDoc != null && rangeError == null && sNum != null && eNum != null,
          onClick = {
            val doc = selectedDoc ?: return@TextButton
            onSplitDocument(doc.id, sNum ?: 1, eNum ?: 1)
            showSplitDialog = false
          },
          modifier = Modifier.testTag("tool_split_confirm"),
        ) { Text("Split") }
      },
      dismissButton = { TextButton(onClick = { showSplitDialog = false }) { Text("Cancel") } },
    )
  }

  // Dedicated Compress vs Decorate (Header/Footer/Page Numbers/Watermark) Dialog
  decorateDialogMode?.let { modeTitle ->
    val isCompressOnly = modeTitle == "Compress PDF"
    var selectedDoc by remember { mutableStateOf(documents.firstOrNull()) }
    var watermark by remember { mutableStateOf("") }
    var header by remember { mutableStateOf("") }
    var footer by remember { mutableStateOf("") }
    var addNumbers by remember(modeTitle) { mutableStateOf(!isCompressOnly) }
    var grayscale by remember(modeTitle) { mutableStateOf(false) }
    var jpegQ by remember(modeTitle) { mutableFloatStateOf(if (isCompressOnly) 62f else 85f) }
    AlertDialog(
      onDismissRequest = { decorateDialogMode = null },
      title = { Text(modeTitle) },
      text = {
        if (selectedDoc == null) Text("No documents available yet.")
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          TargetDocSelector(documents = documents, selectedDoc = selectedDoc, onSelect = { selectedDoc = it })
          if (isCompressOnly) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
              listOf("Max" to 48f, "Balanced" to 65f, "Light" to 82f).forEach { (lbl, q) ->
                FilterChip(
                  selected = kotlin.math.abs(jpegQ - q) < 4f,
                  onClick = { jpegQ = q },
                  label = { Text(lbl) },
                )
              }
            }
            Text("JPEG quality: ${jpegQ.toInt()}% (lower = smaller file)", style = MaterialTheme.typography.labelSmall)
            Slider(value = jpegQ, onValueChange = { jpegQ = it }, valueRange = 45f..92f)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("Convert to grayscale (smaller)", style = MaterialTheme.typography.bodySmall)
              Switch(checked = grayscale, onCheckedChange = { grayscale = it })
            }
          } else {
            OutlinedTextField(value = watermark, onValueChange = { watermark = it }, label = { Text("Watermark (optional)") }, singleLine = true)
            OutlinedTextField(value = header, onValueChange = { header = it }, label = { Text("Header (optional)") }, singleLine = true)
            OutlinedTextField(value = footer, onValueChange = { footer = it }, label = { Text("Footer (optional)") }, singleLine = true)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
              Text("Page numbers (X of Y)", style = MaterialTheme.typography.bodySmall)
              Switch(checked = addNumbers, onCheckedChange = { addNumbers = it })
            }
            Text("Image quality: ${jpegQ.toInt()}%", style = MaterialTheme.typography.labelSmall)
            Slider(value = jpegQ, onValueChange = { jpegQ = it }, valueRange = 45f..96f)
          }
        }
      },
      confirmButton = {
        TextButton(
          enabled = selectedDoc != null,
          onClick = {
            selectedDoc?.let { doc ->
              onExportPdfWithOptions(
                doc.id,
                PrecisionPdfWriter.PdfExportOptions(
                  addPageNumbers = if (isCompressOnly) false else addNumbers,
                  watermarkText = if (isCompressOnly) null else watermark.trim().takeIf { it.isNotEmpty() },
                  headerText = if (isCompressOnly) null else header.trim().takeIf { it.isNotEmpty() },
                  footerText = if (isCompressOnly) null else footer.trim().takeIf { it.isNotEmpty() },
                  jpegQuality = jpegQ.toInt(),
                  grayscale = if (isCompressOnly) grayscale else false,
                ),
                null,
              )
            }
            decorateDialogMode = null
          },
          modifier = Modifier.testTag("tool_decorate_confirm"),
        ) { Text(if (isCompressOnly) "Compress & Share" else "Export") }
      },
      dismissButton = { TextButton(onClick = { decorateDialogMode = null }) { Text("Cancel") } },
    )
  }

  // Real AES-256 Password Protection Dialog with confirmation check!
  if (showPasswordDialog) {
    var selectedDoc by remember { mutableStateOf(documents.firstOrNull()) }
    var pwd by remember { mutableStateOf("") }
    var confirmPwd by remember { mutableStateOf("") }
    val mismatch = confirmPwd.isNotEmpty() && pwd != confirmPwd
    AlertDialog(
      onDismissRequest = { showPasswordDialog = false },
      title = { Text("Lock PDF (AES-256)") },
      text = {
        if (documents.isEmpty()) Text("Scan or import a document first.")
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          TargetDocSelector(documents = documents, selectedDoc = selectedDoc, onSelect = { selectedDoc = it })
          Text("Uses PdfBox-Android AES-256 (password is never saved locally).", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          OutlinedTextField(
            value = pwd,
            onValueChange = { pwd = it },
            label = { Text("Open password (min 4 chars)") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
          )
          OutlinedTextField(
            value = confirmPwd,
            onValueChange = { confirmPwd = it },
            label = { Text("Confirm password") },
            visualTransformation = PasswordVisualTransformation(),
            isError = mismatch,
            supportingText = if (mismatch) { { Text("Passwords do not match") } } else null,
            singleLine = true,
          )
        }
      },
      confirmButton = {
        TextButton(
          enabled = selectedDoc != null && pwd.length >= 4 && pwd == confirmPwd,
          onClick = {
            selectedDoc?.let { doc ->
              onExportPdfWithOptions(doc.id, PrecisionPdfWriter.PdfExportOptions(), pwd)
            }
            showPasswordDialog = false
          },
          modifier = Modifier.testTag("tool_lock_confirm"),
        ) { Text("Encrypt & Share") }
      },
      dismissButton = { TextButton(onClick = { showPasswordDialog = false }) { Text("Cancel") } },
    )
  }

  // Unlock Encrypted PDF Dialog (PdfBox-Android decrypt)
  if (showUnlockDialog) {
    val pdfDocs = remember(documents) { documents.filter { it.originalPdfPath != null } }
    var selectedDoc by remember { mutableStateOf(pdfDocs.firstOrNull()) }
    var pwd by remember { mutableStateOf("") }
    AlertDialog(
      onDismissRequest = { showUnlockDialog = false },
      title = { Text("Unlock Encrypted PDF") },
      text = {
        if (pdfDocs.isEmpty()) Text("Import an encrypted PDF first via Open PDF.")
        else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          TargetDocSelector(documents = pdfDocs, selectedDoc = selectedDoc, onSelect = { selectedDoc = it })
          Text("Writes an unlocked copy locally without saving or logging the password.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          OutlinedTextField(
            value = pwd,
            onValueChange = { pwd = it },
            label = { Text("PDF password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
          )
        }
      },
      confirmButton = {
        TextButton(
          enabled = selectedDoc != null && pwd.isNotEmpty(),
          onClick = {
            selectedDoc?.let { doc -> onUnlockPdf(doc.id, pwd) }
            showUnlockDialog = false
          },
          modifier = Modifier.testTag("tool_unlock_confirm"),
        ) { Text("Unlock & Share") }
      },
      dismissButton = { TextButton(onClick = { showUnlockDialog = false }) { Text("Cancel") } },
    )
  }

  docPickerTitle?.let { title ->
    AlertDialog(
      onDismissRequest = { docPickerTitle = null },
      title = { Text(title) },
      text = {
        if (documents.isEmpty()) Text("Scan or import a document first.")
        else LazyColumn(modifier = Modifier.height(260.dp)) {
          items(documents, key = { it.id }) { doc ->
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .clickable { docPickerTitle = null; docPickerAction(doc.id) }
                .padding(vertical = 10.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text(doc.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                Text("${doc.pageCount} page(s)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
              }
              Icon(Icons.Rounded.ChevronRight, contentDescription = null)
            }
          }
        }
      },
      confirmButton = {},
      dismissButton = { TextButton(onClick = { docPickerTitle = null }) { Text("Close") } },
    )
  }
}

@Composable
private fun ToolGridCard(tool: ToolTileDef, modifier: Modifier = Modifier) {
  val iconTint = if (tool.isPdf) TileCoral else TilePurple
  val iconBg = if (tool.isPdf) TileCoralBg else TilePurpleBg

  Surface(
    onClick = tool.onClick,
    shape = RoundedCornerShape(16.dp),
    color = MaterialTheme.colorScheme.surface,
    modifier = modifier
      .aspectRatio(0.84f)
      .testTag("tool_tile_${tool.id}"),
  ) {
    Column(
      modifier = Modifier
        .fillMaxSize()
        .padding(horizontal = 6.dp, vertical = 10.dp),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Box(
        modifier = Modifier
          .size(44.dp)
          .clip(RoundedCornerShape(13.dp))
          .background(iconBg),
        contentAlignment = Alignment.Center,
      ) {
        Icon(tool.icon, contentDescription = tool.label, tint = iconTint, modifier = Modifier.size(22.dp))
      }
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = tool.label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Medium,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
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
        Text("PDF Inspection")
      }
    },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        InspectLine("File", inspection.fileName)
        InspectLine("Size", formatBytes(inspection.fileSizeBytes))
        InspectLine("Pages", inspection.pageCount.toString())
        InspectLine("Page 1 (pt)", String.format(Locale.US, "%.1f × %.1f pt", inspection.firstPageWidthPt, inspection.firstPageHeightPt))
        InspectLine("Encrypted", if (inspection.isEncrypted) "Yes (Protected)" else "No")
        InspectLine("AcroForm / XFA", "${if (inspection.hasAcroForm) "Yes" else "No"} / ${if (inspection.hasXfa) "Yes" else "No"}")
        InspectLine("Bookmarks / Annots", "${if (inspection.hasOutlines) "Yes" else "No"} / ${if (inspection.hasAnnotations) "Yes" else "No"}")
        InspectLine("JPX / JPEG2000", if (inspection.hasJpx) "Detected" else "None")
        InspectLine("SHA-256", inspection.sha256.take(20) + "…")
        if (inspection.warnings.isNotEmpty()) {
          Spacer(modifier = Modifier.height(4.dp))
          NoticeBanner(text = inspection.warnings.joinToString("\n• ", prefix = "• "), isWarning = true)
        }
      }
    },
    confirmButton = {
      TextButton(onClick = onDismiss, modifier = Modifier.testTag("pdf_inspect_close")) { Text("Close") }
    },
  )
}

@Composable
private fun InspectLine(label: String, value: String) {
  Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold)
  }
}

@Composable
private fun TargetDocSelector(
  documents: List<DocumentEntity>,
  selectedDoc: DocumentEntity?,
  onSelect: (DocumentEntity) -> Unit,
) {
  var expanded by remember { mutableStateOf(false) }
  Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
    Surface(
      onClick = { if (documents.size > 1) expanded = !expanded },
      shape = RoundedCornerShape(10.dp),
      color = MaterialTheme.colorScheme.surfaceContainer,
      modifier = Modifier.fillMaxWidth().testTag("tool_target_doc_selector"),
    ) {
      Row(
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Text("Target document", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Text(
            text = selectedDoc?.let { "${it.title} (${it.pageCount} p)" } ?: "None",
            style = MaterialTheme.typography.bodySmall,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
          )
        }
        if (documents.size > 1) {
          Text(
            text = if (expanded) "Hide" else "Change",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Bold,
          )
        }
      }
    }
    if (expanded) {
      LazyColumn(modifier = Modifier.height(140.dp)) {
        items(documents, key = { it.id }) { doc ->
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clickable {
                onSelect(doc)
                expanded = false
              }
              .padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text(
              text = doc.title,
              style = MaterialTheme.typography.bodySmall,
              fontWeight = if (doc.id == selectedDoc?.id) FontWeight.Bold else FontWeight.Normal,
              color = if (doc.id == selectedDoc?.id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Text("${doc.pageCount} p", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
          }
        }
      }
    }
  }
}
