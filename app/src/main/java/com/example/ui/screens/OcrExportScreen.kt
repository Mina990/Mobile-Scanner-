package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.DocumentEntity
import com.example.core.data.PageEntity
import com.example.engine.ocr.OcrLanguage
import com.example.engine.ocr.OcrResult
import com.example.ui.components.LocalBitmapThumbnail
import com.example.ui.components.NoticeBanner
import java.io.File
import java.util.Locale

@Composable
fun OcrExportScreen(
  document: DocumentEntity?,
  pages: List<PageEntity>,
  onSaveTranscript: (String, String) -> Unit,
  onExportFormat: (String) -> Unit,
  onExtractPdfText: ((List<String>) -> Unit) -> Unit = {},
  onRunPageOcr: (String, OcrLanguage, Boolean, (OcrResult) -> Unit) -> Unit = { _, _, _, _ -> },
  onRunAllOcr: (OcrLanguage, Boolean, (Map<String, OcrResult>) -> Unit) -> Unit = { _, _, _ -> },
  onCopied: () -> Unit = {},
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)
  val context = LocalContext.current

  var selectedIdx by remember { mutableIntStateOf(0) }
  var selectedLang by remember { mutableStateOf(OcrLanguage.ARABIC_ENGLISH) }
  var autoDewarp by remember { mutableStateOf(true) }
  val activePage = pages.getOrNull(selectedIdx)
  var extractedPdfPages by remember(document?.id) { mutableStateOf<List<String>>(emptyList()) }
  val ocrMetaByPage = remember(document?.id) { mutableStateMapOf<String, OcrResult>() }
  var transcriptText by remember(activePage?.id, extractedPdfPages) {
    mutableStateOf(
      activePage?.ocrTranscript.orEmpty()
        .ifBlank { extractedPdfPages.getOrNull(selectedIdx).orEmpty() }
    )
  }

  LaunchedEffect(pages.size) {
    if (selectedIdx >= pages.size && pages.isNotEmpty()) selectedIdx = pages.lastIndex
  }

  LaunchedEffect(activePage?.id, activePage?.ocrTranscript) {
    val dbText = activePage?.ocrTranscript.orEmpty()
    if (dbText.isNotBlank() && transcriptText.isBlank()) {
      transcriptText = dbText
    }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(horizontal = 4.dp, vertical = 4.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("ocr_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("Offline OCR & Export", style = MaterialTheme.typography.titleMedium)
        document?.let {
          Text(
            it.title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
    }

    Column(
      modifier = Modifier
        .weight(1f)
        .verticalScroll(rememberScrollState())
        .padding(horizontal = 16.dp, vertical = 8.dp),
      verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
      NoticeBanner(
        text = stringResource(R.string.ocr_gate_notice),
        isWarning = false,
      )

      if (pages.isNotEmpty()) {
        Card(
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
          Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
          ) {
            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                Icons.Rounded.DocumentScanner,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp),
              )
              Text(
                "Tesseract Offline OCR (Arabic + English)",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
              )
            }

            LazyRow(
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(OcrLanguage.entries) { lang ->
                FilterChip(
                  selected = selectedLang == lang,
                  onClick = { selectedLang = lang },
                  label = { Text(lang.displayName) },
                  modifier = Modifier.testTag("ocr_lang_${lang.name.lowercase()}"),
                )
              }
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Column(modifier = Modifier.weight(1f)) {
                Text("Flatten curves & creases before OCR", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                Text(
                  "Improves accuracy on bowed book pages & shadows",
                  style = MaterialTheme.typography.labelSmall,
                  color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
              Switch(
                checked = autoDewarp,
                onCheckedChange = { autoDewarp = it },
                modifier = Modifier.testTag("ocr_auto_dewarp_switch"),
              )
            }

            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Button(
                onClick = {
                  activePage?.let { p ->
                    onRunPageOcr(p.id, selectedLang, autoDewarp) { res ->
                      ocrMetaByPage[p.id] = res
                      transcriptText = res.text
                    }
                  }
                },
                enabled = activePage != null,
                modifier = Modifier
                  .weight(1.2f)
                  .height(48.dp)
                  .testTag("ocr_run_page_button"),
              ) {
                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (pages.size > 1) "Scan Page ${selectedIdx + 1}" else "Recognize Text")
              }
              if (pages.size > 1) {
                FilledTonalButton(
                  onClick = {
                    onRunAllOcr(selectedLang, autoDewarp) { results ->
                      ocrMetaByPage.putAll(results)
                      activePage?.id?.let { id ->
                        results[id]?.let { transcriptText = it.text }
                      }
                    }
                  },
                  modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
                    .testTag("ocr_run_all_button"),
                ) {
                  Text("All (${pages.size})")
                }
              }
            }
          }
        }
      }

      if (!document?.originalPdfPath.isNullOrBlank()) {
        FilledTonalButton(
          onClick = {
            onExtractPdfText { extracted ->
              extractedPdfPages = extracted
              if (extracted.isNotEmpty()) {
                selectedIdx = selectedIdx.coerceIn(0, extracted.lastIndex)
                transcriptText = extracted.getOrNull(selectedIdx).orEmpty()
              }
            }
          },
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("ocr_extract_pdf_text_button"),
        ) {
          Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Extract Embedded PDF Text (Offline)")
        }
      }

      if (pages.size > 1) {
        LazyRow(
          contentPadding = PaddingValues(vertical = 2.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          itemsIndexed(pages) { index, _ ->
            FilterChip(
              selected = index == selectedIdx,
              onClick = { selectedIdx = index },
              label = { Text("Page ${index + 1}") },
              modifier = Modifier.testTag("ocr_page_chip_$index"),
            )
          }
        }
      }

      activePage?.let { p ->
        val src = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
        LocalBitmapThumbnail(
          path = src,
          contentDescription = "Page ${selectedIdx + 1} preview",
          contentScale = ContentScale.Fit,
          maxDim = 800,
          modifier = Modifier
            .fillMaxWidth()
            .height(210.dp)
            .clip(MaterialTheme.shapes.medium)
            .background(MaterialTheme.colorScheme.surfaceContainer),
        )

        ocrMetaByPage[p.id]?.let { meta ->
          Text(
            "Recognized offline • ${meta.language.displayName} • ${meta.meanConfidence}% confidence • ${String.format(Locale.US, "%.1f", meta.durationMs / 1000f)}s",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.testTag("ocr_confidence_label"),
          )
        }

        OutlinedTextField(
          value = transcriptText,
          onValueChange = { transcriptText = it },
          label = { Text("Page ${selectedIdx + 1} Text (${selectedLang.displayName})") },
          placeholder = { Text("Tap Recognize Text above or edit/proofread text locally…") },
          minLines = 6,
          maxLines = 14,
          modifier = Modifier
            .fillMaxWidth()
            .testTag("ocr_transcript_input"),
        )

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          OutlinedButton(
            onClick = {
              val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              cm.setPrimaryClip(ClipData.newPlainText("ClearScan Transcript", transcriptText))
              onCopied()
            },
            enabled = transcriptText.isNotBlank(),
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("ocr_copy_text_button"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Copy")
          }
          Button(
            onClick = { onSaveTranscript(p.id, transcriptText) },
            modifier = Modifier
              .weight(1.4f)
              .height(48.dp)
              .testTag("ocr_save_transcript_button"),
          ) {
            Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Save Locally")
          }
        }
      } ?: if (extractedPdfPages.isNotEmpty()) {
        LazyRow(
          contentPadding = PaddingValues(vertical = 2.dp),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          itemsIndexed(extractedPdfPages) { index, _ ->
            FilterChip(
              selected = index == selectedIdx,
              onClick = {
                selectedIdx = index
                transcriptText = extractedPdfPages[index]
              },
              label = { Text("Page ${index + 1}") },
            )
          }
        }
        OutlinedTextField(
          value = transcriptText,
          onValueChange = { transcriptText = it },
          label = { Text("Extracted PDF Text — Page ${selectedIdx + 1}") },
          minLines = 8,
          maxLines = 16,
          readOnly = true,
          modifier = Modifier.fillMaxWidth().testTag("ocr_extracted_pdf_output"),
        )
        OutlinedButton(
          onClick = {
            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("ClearScan Extracted PDF Text", transcriptText))
            onCopied()
          },
          enabled = transcriptText.isNotBlank(),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag("ocr_copy_extracted_pdf_button"),
        ) {
          Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Copy Extracted Page Text")
        }
      } else Text(
        "No raster pages are available. For digital PDFs, tap Extract Embedded PDF Text above.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
      )

      Text(
        "Export Formats (Active Offline)",
        style = MaterialTheme.typography.titleSmall,
        modifier = Modifier.padding(top = 6.dp),
      )

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        OutlinedButton(
          onClick = { onExportFormat("TXT") },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("ocr_export_txt"),
        ) {
          Icon(Icons.Rounded.TextFields, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("TXT")
        }
        FilledTonalButton(
          onClick = { onExportFormat("DOCX") },
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag("ocr_export_docx"),
        ) {
          Icon(Icons.Rounded.Description, contentDescription = null, modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("DOCX")
        }
      }

      Button(
        onClick = { onExportFormat("SEARCHABLE_PDF") },
        modifier = Modifier
          .fillMaxWidth()
          .height(50.dp)
          .testTag("ocr_export_searchable_pdf"),
      ) {
        Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(modifier = Modifier.width(8.dp))
        Text("Export Searchable PDF (3 Tr Layer)")
      }
    }
  }
}
