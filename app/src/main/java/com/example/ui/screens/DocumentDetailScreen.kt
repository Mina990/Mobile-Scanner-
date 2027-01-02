package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.Chat
import androidx.compose.material.icons.outlined.Description
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.data.DocumentEntity
import com.example.core.data.PageEntity
import com.example.engine.pdf.PrecisionPdfWriter
import com.example.ui.components.LocalBitmapThumbnail
import com.example.ui.components.formatBytes
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianElevated
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.OrangePrimary
import com.example.ui.theme.TileEmerald
import com.example.ui.theme.WhatsAppGreen
import java.io.File

enum class ExportAction {
  SAVE_TO_FILES,
  SHARE,
  WHATSAPP,
}

@Composable
fun DocumentDetailScreen(
  document: DocumentEntity?,
  pages: List<PageEntity>,
  onBack: () -> Unit,
  onRename: (String) -> Unit,
  onAddPage: () -> Unit,
  onCropPage: (String) -> Unit,
  onEnhancePage: (String) -> Unit,
  onAnnotatePage: (String) -> Unit,
  onOcrExport: () -> Unit,
  onRotatePage: (String) -> Unit,
  onMovePage: (String, Int) -> Unit,
  onDeletePage: (String) -> Unit,
  onExportPdf: (PrecisionPdfWriter.PdfExportOptions, String?, ExportAction) -> Unit,
  onExportImages: (ExportAction) -> Unit,
  onExportDocx: (ExportAction) -> Unit,
  onPrintStudio: () -> Unit,
  onInspectPdf: () -> Unit,
) {
  BackHandler(onBack = onBack)

  var showRenameDialog by remember { mutableStateOf(false) }
  var showMenu by remember { mutableStateOf(false) }
  var selectedPageIdx by remember { mutableStateOf(0) }
  var pageToDeleteId by remember { mutableStateOf<String?>(null) }
  val safeSelectedIdx = selectedPageIdx.coerceIn(0, (pages.size - 1).coerceAtLeast(0))
  val activePage = pages.getOrNull(safeSelectedIdx)

  // Save & Share panel state
  var exportTab by remember { mutableStateOf("PDF") } // PDF | Images | Word
  var sizeTier by remember { mutableStateOf("Original") } // Original | Medium | Small
  var searchablePdf by remember { mutableStateOf(true) }
  var lockWithPassword by remember { mutableStateOf(false) }
  var showPasswordDialog by remember { mutableStateOf(false) }
  var pdfPassword by remember { mutableStateOf("") }

  // Estimate realistic sizes from actual stored page files
  val baseBytes = remember(pages, document?.originalPdfPath) {
    val pdfSize = document?.originalPdfPath?.let { File(it).takeIf(File::exists)?.length() }
    if (pdfSize != null && pdfSize > 0L) pdfSize
    else pages.sumOf { p ->
      val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
      File(path).takeIf(File::exists)?.length() ?: 120_000L
    }.coerceAtLeast(48_000L)
  }
  val origEst = baseBytes
  val medEst = (baseBytes * 0.28).toLong().coerceAtLeast(24_000L)
  val smallEst = (baseBytes * 0.12).toLong().coerceAtLeast(12_000L)

  val selectedQuality = when (sizeTier) {
    "Original" -> 92
    "Medium" -> 74
    else -> 52
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianBg)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    // Top Header
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 6.dp, vertical = 6.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }
      Column(modifier = Modifier.weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Text(
            text = document?.title ?: "Document",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
          )
          IconButton(onClick = { showRenameDialog = true }, modifier = Modifier.testTag("detail_rename_button")) {
            Icon(Icons.Outlined.Edit, contentDescription = "Rename", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
          }
        }
        Text(
          text = "${pages.size.coerceAtLeast(document?.pageCount ?: 0)} ${if (pages.size == 1) "page" else "pages"}",
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      Box {
        IconButton(onClick = { showMenu = true }) {
          Icon(Icons.Rounded.MoreVert, contentDescription = "More options", tint = Color.White)
        }
        DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
          activePage?.let { p ->
            val num = safeSelectedIdx + 1
            DropdownMenuItem(text = { Text("Annotate / Sign page $num") }, onClick = { showMenu = false; onAnnotatePage(p.id) })
            DropdownMenuItem(text = { Text("Crop page $num") }, onClick = { showMenu = false; onCropPage(p.id) })
            DropdownMenuItem(text = { Text("Enhance page $num") }, onClick = { showMenu = false; onEnhancePage(p.id) })
            DropdownMenuItem(text = { Text("Rotate page $num") }, onClick = { showMenu = false; onRotatePage(p.id) })
          }
          DropdownMenuItem(text = { Text("Transcript / Extract Text") }, onClick = { showMenu = false; onOcrExport() })
          DropdownMenuItem(text = { Text("Inspect PDF structure") }, onClick = { showMenu = false; onInspectPdf() })
        }
      }
    }

    // Active Page Quick Actions Bar (Crop, Filter, Sign, Rotate, Reorder, Delete)
    if (activePage != null) {
      Surface(
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurface,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp),
      ) {
        LazyRow(
          contentPadding = PaddingValues(horizontal = 8.dp, vertical = 6.dp),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          item {
            PageToolPill("Crop", tag = "detail_action_crop") { onCropPage(activePage.id) }
          }
          item {
            PageToolPill("Filter", tag = "detail_action_enhance") { onEnhancePage(activePage.id) }
          }
          item {
            PageToolPill("Sign", tag = "detail_action_annotate") { onAnnotatePage(activePage.id) }
          }
          item {
            PageToolPill("Rotate", tag = "detail_action_rotate") { onRotatePage(activePage.id) }
          }
          if (pages.size > 1) {
            item {
              PageToolPill("← Move", enabled = safeSelectedIdx > 0, tag = "detail_action_move_left") {
                onMovePage(activePage.id, -1)
                selectedPageIdx = (safeSelectedIdx - 1).coerceAtLeast(0)
              }
            }
            item {
              PageToolPill("Move →", enabled = safeSelectedIdx < pages.lastIndex, tag = "detail_action_move_right") {
                onMovePage(activePage.id, 1)
                selectedPageIdx = (safeSelectedIdx + 1).coerceAtMost(pages.lastIndex)
              }
            }
            item {
              PageToolPill("Delete", isDanger = true, tag = "detail_action_delete") {
                pageToDeleteId = activePage.id
              }
            }
          }
        }
      }
    } else {
      Surface(
        onClick = onOcrExport,
        shape = RoundedCornerShape(14.dp),
        color = ObsidianSurface,
        modifier = Modifier
          .fillMaxWidth()
          .padding(horizontal = 16.dp, vertical = 4.dp)
          .testTag("detail_extract_pdf_text"),
      ) {
        Row(
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Icon(Icons.Outlined.Description, contentDescription = null, tint = OrangePrimary)
          Text(
            "Imported PDF — tap to extract embedded text or export",
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }

    Text(
      text = if (activePage != null) {
        "Page ${safeSelectedIdx + 1} selected • Tap to select, double-action above"
      } else {
        "PDF imported offline • Add scanned pages or share below"
      },
      style = MaterialTheme.typography.bodySmall,
      color = MaterialTheme.colorScheme.onSurfaceVariant,
      modifier = Modifier.align(Alignment.CenterHorizontally).padding(vertical = 6.dp),
    )

    // Horizontal numbered page thumbnails + "+ Page" tile
    LazyRow(
      contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
      horizontalArrangement = Arrangement.spacedBy(12.dp),
      modifier = Modifier.fillMaxWidth(),
    ) {
      itemsIndexed(pages, key = { _, p -> p.id }) { index, page ->
        val srcPath = page.processedPath?.takeIf { File(it).exists() } ?: page.originalPath
        val isSelected = index == safeSelectedIdx
        Box(
          modifier = Modifier
            .size(width = 122.dp, height = 164.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White)
            .border(
              width = if (isSelected) 2.5.dp else 0.dp,
              color = if (isSelected) OrangePrimary else Color.Transparent,
              shape = RoundedCornerShape(14.dp),
            )
            .clickable { selectedPageIdx = index }
            .testTag("detail_page_thumb_$index"),
        ) {
          LocalBitmapThumbnail(
            path = srcPath,
            contentDescription = "Page ${index + 1}",
            contentScale = ContentScale.Crop,
            modifier = Modifier
              .fillMaxSize()
              .graphicsLayer { rotationZ = page.rotationDegrees.toFloat() },
          )
          // Circular page number badge
          Box(
            modifier = Modifier
              .align(Alignment.BottomCenter)
              .padding(bottom = 6.dp)
              .size(26.dp)
              .clip(CircleShape)
              .background(if (isSelected) OrangePrimary else Color(0xFF283240)),
            contentAlignment = Alignment.Center,
          ) {
            Text(
              text = "${index + 1}",
              style = MaterialTheme.typography.labelSmall,
              fontWeight = FontWeight.Bold,
              color = Color.White,
            )
          }
        }
      }

      // "+ Page" dashed card matching Screenshot 5
      item {
        Box(
          modifier = Modifier
            .size(width = 122.dp, height = 164.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianSurface.copy(alpha = 0.6f))
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .clickable(onClick = onAddPage)
            .testTag("detail_add_page_card"),
          contentAlignment = Alignment.Center,
        ) {
          Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Add, contentDescription = "Add page", tint = OrangePrimary, modifier = Modifier.size(32.dp))
            Text("Page", style = MaterialTheme.typography.labelLarge, color = OrangePrimary, fontWeight = FontWeight.SemiBold)
          }
        }
      }
    }

    Spacer(modifier = Modifier.weight(1f))

    // Integrated Dark "Save & share" Bottom Sheet matching Screenshot 5
    Surface(
      shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
      color = ObsidianSurface,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier
          .fillMaxWidth()
          .verticalScroll(rememberScrollState())
          .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
      ) {
        // Drag handle bar
        Box(
          modifier = Modifier
            .width(42.dp)
            .height(4.dp)
            .clip(RoundedCornerShape(2.dp))
            .background(Color.White.copy(alpha = 0.25f))
            .align(Alignment.CenterHorizontally),
        )

        Text("Save & share", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

        // File name pill
        Surface(
          shape = RoundedCornerShape(14.dp),
          color = ObsidianElevated,
          modifier = Modifier.fillMaxWidth(),
        ) {
          Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Icon(Icons.Outlined.Description, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
              text = document?.title ?: "Document",
              style = MaterialTheme.typography.bodyMedium,
              fontWeight = FontWeight.Medium,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
              modifier = Modifier.weight(1f),
            )
            Text(
              text = when (exportTab) {
                "Images" -> ".jpg"
                "Word" -> ".docx"
                else -> ".pdf"
              },
              style = MaterialTheme.typography.bodySmall,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
          }
        }

        // Format Tabs: PDF | Images | Word
        Row(
          modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(ObsidianBg)
            .padding(4.dp),
        ) {
          listOf("PDF", "Images", "Word").forEach { tab ->
            val sel = exportTab == tab
            Surface(
              onClick = { exportTab = tab },
              shape = RoundedCornerShape(10.dp),
              color = if (sel) ObsidianElevated else Color.Transparent,
              modifier = Modifier.weight(1f).height(42.dp),
            ) {
              Box(contentAlignment = Alignment.Center) {
                Text(
                  text = tab,
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium,
                  color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }

        if (exportTab == "PDF") {
          Text("File size", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            SizeTierCard("Original", formatBytes(origEst), sizeTier == "Original", null, Modifier.weight(1f)) { sizeTier = "Original" }
            SizeTierCard("Medium", formatBytes(medEst), sizeTier == "Medium", "Fits WhatsApp", Modifier.weight(1f)) { sizeTier = "Medium" }
            SizeTierCard("Small", formatBytes(smallEst), sizeTier == "Small", null, Modifier.weight(1f)) { sizeTier = "Small" }
          }

          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Searchable PDF (text)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Switch(
              checked = searchablePdf,
              onCheckedChange = { searchablePdf = it },
              colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = OrangePrimary),
            )
          }
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Lock with password (AES-256)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Switch(
              checked = lockWithPassword,
              onCheckedChange = { checked ->
                if (checked) showPasswordDialog = true else {
                  lockWithPassword = false
                  pdfPassword = ""
                }
              },
              colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = OrangePrimary),
              modifier = Modifier.testTag("detail_lock_password_switch"),
            )
          }
        }

        // 4 Action Buttons: WhatsApp (green), Save, Print, Share
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          val exportOpts = PrecisionPdfWriter.PdfExportOptions(
            jpegQuality = selectedQuality,
            includeSearchableText = searchablePdf,
          )
          val activePwd = if (lockWithPassword && pdfPassword.length >= 4) pdfPassword else null

          SheetActionButton(
            icon = Icons.Outlined.Chat,
            label = "WhatsApp",
            bg = WhatsAppGreen,
            fg = Color.White,
            testTag = "detail_share_whatsapp",
            onClick = {
              when (exportTab) {
                "Images" -> onExportImages(ExportAction.WHATSAPP)
                "Word" -> onExportDocx(ExportAction.WHATSAPP)
                else -> onExportPdf(exportOpts, activePwd, ExportAction.WHATSAPP)
              }
            },
            modifier = Modifier.weight(1.1f),
          )
          SheetActionButton(
            icon = Icons.Rounded.Download,
            label = "Save",
            bg = ObsidianElevated,
            fg = Color.White,
            testTag = "detail_save_button",
            onClick = {
              when (exportTab) {
                "Images" -> onExportImages(ExportAction.SAVE_TO_FILES)
                "Word" -> onExportDocx(ExportAction.SAVE_TO_FILES)
                else -> onExportPdf(exportOpts, activePwd, ExportAction.SAVE_TO_FILES)
              }
            },
            modifier = Modifier.weight(1f),
          )
          SheetActionButton(
            icon = Icons.Rounded.Print,
            label = "Print",
            bg = ObsidianElevated,
            fg = Color.White,
            testTag = "detail_print_button",
            onClick = onPrintStudio,
            modifier = Modifier.weight(1f),
          )
          SheetActionButton(
            icon = Icons.Rounded.Share,
            label = "Share",
            bg = ObsidianElevated,
            fg = Color.White,
            testTag = "detail_share_button",
            onClick = {
              when (exportTab) {
                "Images" -> onExportImages(ExportAction.SHARE)
                "Word" -> onExportDocx(ExportAction.SHARE)
                else -> onExportPdf(exportOpts, activePwd, ExportAction.SHARE)
              }
            },
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }

  if (showRenameDialog) {
    var titleText by remember(document?.title) { mutableStateOf(document?.title.orEmpty()) }
    AlertDialog(
      onDismissRequest = { showRenameDialog = false },
      title = { Text("Rename Document") },
      text = {
        OutlinedTextField(value = titleText, onValueChange = { titleText = it }, singleLine = true, label = { Text("Title") })
      },
      confirmButton = {
        TextButton(onClick = { onRename(titleText); showRenameDialog = false }) { Text("Save") }
      },
      dismissButton = { TextButton(onClick = { showRenameDialog = false }) { Text("Cancel") } },
    )
  }

  if (showPasswordDialog) {
    var tmpPwd by remember { mutableStateOf(pdfPassword) }
    var confirmPwd by remember { mutableStateOf(pdfPassword) }
    val mismatch = confirmPwd.isNotEmpty() && tmpPwd != confirmPwd
    AlertDialog(
      onDismissRequest = { showPasswordDialog = false },
      title = { Text("Lock PDF with Password") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
          Text("Uses PdfBox-Android AES-256 encryption. Password is never saved to disk or logs.", style = MaterialTheme.typography.bodySmall)
          OutlinedTextField(
            value = tmpPwd,
            onValueChange = { tmpPwd = it },
            label = { Text("Password (min 4 chars)") },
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
          enabled = tmpPwd.length >= 4 && tmpPwd == confirmPwd,
          onClick = { pdfPassword = tmpPwd; lockWithPassword = true; showPasswordDialog = false },
        ) { Text("Enable Lock") }
      },
      dismissButton = {
        TextButton(onClick = { lockWithPassword = false; showPasswordDialog = false }) { Text("Cancel") }
      },
    )
  }

  pageToDeleteId?.let { targetId ->
    AlertDialog(
      onDismissRequest = { pageToDeleteId = null },
      title = { Text("Delete page?") },
      text = { Text("Removes page ${safeSelectedIdx + 1} from this document. Other pages remain unchanged.") },
      confirmButton = {
        TextButton(
          onClick = {
            onDeletePage(targetId)
            selectedPageIdx = (safeSelectedIdx - 1).coerceAtLeast(0)
            pageToDeleteId = null
          },
          modifier = Modifier.testTag("detail_confirm_delete_page"),
        ) { Text("Delete", color = MaterialTheme.colorScheme.error) }
      },
      dismissButton = {
        TextButton(onClick = { pageToDeleteId = null }) { Text("Cancel") }
      },
    )
  }
}

@Composable
private fun PageToolPill(
  label: String,
  enabled: Boolean = true,
  isDanger: Boolean = false,
  tag: String,
  onClick: () -> Unit,
) {
  Surface(
    onClick = onClick,
    enabled = enabled,
    shape = RoundedCornerShape(10.dp),
    color = when {
      !enabled -> ObsidianElevated.copy(alpha = 0.45f)
      isDanger -> Color(0xFF4A1F1F)
      else -> ObsidianElevated
    },
    modifier = Modifier
      .height(48.dp)
      .testTag(tag),
  ) {
    Box(
      contentAlignment = Alignment.Center,
      modifier = Modifier.padding(horizontal = 12.dp),
    ) {
      Text(
        text = label,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.SemiBold,
        color = when {
          !enabled -> Color.White.copy(alpha = 0.35f)
          isDanger -> Color(0xFFFF8A8A)
          else -> Color.White
        },
        maxLines = 1,
      )
    }
  }
}

@Composable
private fun SizeTierCard(
  label: String,
  sizeText: String,
  selected: Boolean,
  badge: String?,
  modifier: Modifier = Modifier,
  onClick: () -> Unit,
) {
  Box(modifier = modifier) {
    Surface(
      onClick = onClick,
      shape = RoundedCornerShape(14.dp),
      color = if (selected) OrangePrimary.copy(alpha = 0.14f) else ObsidianElevated,
      modifier = Modifier
        .fillMaxWidth()
        .border(
          width = if (selected) 1.8.dp else 1.dp,
          color = if (selected) OrangePrimary else MaterialTheme.colorScheme.outlineVariant,
          shape = RoundedCornerShape(14.dp),
        ),
    ) {
      Column(
        modifier = Modifier.padding(vertical = 12.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp),
      ) {
        Text(label, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
        Text(sizeText, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
      }
    }
    if (badge != null) {
      Surface(
        shape = RoundedCornerShape(999.dp),
        color = TileEmerald,
        modifier = Modifier
          .align(Alignment.BottomCenter)
          .graphicsLayer { translationY = 12f },
      ) {
        Text(
          text = badge,
          style = MaterialTheme.typography.labelSmall,
          fontWeight = FontWeight.Bold,
          color = Color(0xFF002116),
          modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
          maxLines = 1,
        )
      }
    }
  }
}

@Composable
private fun SheetActionButton(
  icon: ImageVector,
  label: String,
  bg: Color,
  fg: Color,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Surface(
    onClick = onClick,
    shape = RoundedCornerShape(16.dp),
    color = bg,
    modifier = modifier
      .height(66.dp)
      .testTag(testTag),
  ) {
    Column(
      modifier = Modifier.fillMaxSize(),
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
    ) {
      Icon(icon, contentDescription = label, tint = fg, modifier = Modifier.size(22.dp))
      Spacer(modifier = Modifier.height(4.dp))
      Text(label, style = MaterialTheme.typography.labelSmall, color = fg, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
  }
}
