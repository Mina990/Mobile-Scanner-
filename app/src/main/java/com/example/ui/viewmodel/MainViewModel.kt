package com.example.ui.viewmodel

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.ClearScanApp
import com.example.core.data.DocumentEntity
import com.example.core.data.ExportJobEntity
import com.example.core.data.IdCardSessionEntity
import com.example.core.data.PageEntity
import com.example.core.model.CardProfileType
import com.example.core.model.DocumentQuad
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.IdCardLayout
import com.example.core.model.IdCardSpec
import com.example.core.model.PdfInspection
import com.example.core.model.PdfPageSize
import com.example.core.model.QualityMetrics
import com.example.core.model.SourceType
import com.example.core.model.VectorAnnotation
import com.example.core.repository.DocumentRepository
import com.example.core.util.JsonCodec
import com.example.engine.export.DocxExporter
import com.example.engine.image.ImageEnhancer
import com.example.engine.pdf.PdfToolkit
import com.example.engine.pdf.PrecisionPdfWriter
import com.example.engine.print.PrintHelper
import com.example.engine.scan.DocumentEdgeDetector
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class UiEvent(val message: String, val isError: Boolean = false)

data class StorageStats(
  val documentsBytes: Long = 0L,
  val cacheBytes: Long = 0L,
  val cleanedCount: Int = 0,
)

class MainViewModel(
  application: Application,
  val repository: DocumentRepository,
) : AndroidViewModel(application) {

  val documents: StateFlow<List<DocumentEntity>> = repository.documents
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val documentCount: StateFlow<Int> = repository.documentCount
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  val totalPageCount: StateFlow<Int> = repository.totalPageCount
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

  val recentJobs: StateFlow<List<ExportJobEntity>> = repository.recentJobs
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

  val autoDetectEnabled: StateFlow<Boolean> = repository.storage.autoDetectFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), true)

  val darkThemeEnabled: StateFlow<Boolean> = repository.storage.darkThemeFlow
    .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

  private val _isBusy = MutableStateFlow(false)
  val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

  private val _busyLabel = MutableStateFlow("")
  val busyLabel: StateFlow<String> = _busyLabel.asStateFlow()

  private val _events = MutableSharedFlow<UiEvent>(extraBufferCapacity = 8)
  val events = _events.asSharedFlow()

  private val _activeIdSession = MutableStateFlow<IdCardSessionEntity?>(null)
  val activeIdSession: StateFlow<IdCardSessionEntity?> = _activeIdSession.asStateFlow()

  private val _lastInspection = MutableStateFlow<PdfInspection?>(null)
  val lastInspection: StateFlow<PdfInspection?> = _lastInspection.asStateFlow()

  private val _storageStats = MutableStateFlow(StorageStats())
  val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

  init {
    viewModelScope.launch {
      _activeIdSession.value = repository.getOrCreateActiveIdSession()
      refreshStorageStats()
    }
  }

  private fun emit(message: String, isError: Boolean = false) {
    _events.tryEmit(UiEvent(message, isError))
  }

  private suspend fun <T> runBusy(label: String, block: suspend () -> T): T? {
    _busyLabel.value = label
    _isBusy.value = true
    return try {
      block()
    } catch (e: Exception) {
      emit(e.message ?: "Operation failed", isError = true)
      null
    } finally {
      _isBusy.value = false
      _busyLabel.value = ""
    }
  }

  fun setAutoDetect(enabled: Boolean) {
    viewModelScope.launch { repository.storage.setAutoDetect(enabled) }
  }

  fun setDarkTheme(enabled: Boolean) {
    viewModelScope.launch { repository.storage.setDarkTheme(enabled) }
  }

  fun refreshStorageStats() {
    viewModelScope.launch(Dispatchers.IO) {
      _storageStats.value = _storageStats.value.copy(
        documentsBytes = repository.storage.getStorageUsageBytes(),
        cacheBytes = repository.storage.getCacheUsageBytes(),
      )
    }
  }

  fun clearTempCaches() {
    viewModelScope.launch(Dispatchers.IO) {
      val count = repository.storage.cleanupTempCaches()
      _storageStats.value = StorageStats(
        documentsBytes = repository.storage.getStorageUsageBytes(),
        cacheBytes = repository.storage.getCacheUsageBytes(),
        cleanedCount = count,
      )
      emit("Cleaned $count temporary cache item(s). Immutable originals untouched.")
    }
  }

  // --- Capture & Import ---

  fun onImageCaptured(file: File, onReady: (docId: String, pageId: String) -> Unit) {
    viewModelScope.launch {
      val result = runBusy("Saving scan securely…") {
        repository.createDocumentFromImageFile(file, SourceType.CAMERA)
      }
      if (result != null) {
        refreshStorageStats()
        onReady(result.first, result.second)
      }
    }
  }

  fun importImages(uris: List<Uri>, onDone: (docId: String) -> Unit) {
    if (uris.isEmpty()) return
    viewModelScope.launch {
      val docId = runBusy("Importing ${uris.size} image(s)…") {
        repository.importImagesAsDocument(uris)
      }
      if (docId != null) {
        refreshStorageStats()
        emit("Imported ${uris.size} page(s) offline")
        onDone(docId)
      }
    }
  }

  fun importPdf(context: Context, uri: Uri, onDone: (docId: String) -> Unit) {
    viewModelScope.launch {
      val result = runBusy("Inspecting PDF offline…") {
        val name = queryDisplayName(context, uri) ?: "Imported Document.pdf"
        val temp = repository.storage.createTempJobFile("pdf_in", "pdf")
        repository.storage.copyUriToFile(uri, temp)
        val inspection = PdfToolkit.inspectPdf(temp, repository.storage)
        _lastInspection.value = inspection
        val thumb = if (!inspection.isEncrypted && inspection.pageCount > 0) {
          PdfToolkit.renderPdfPage(temp, 0, 420)
        } else null
        val docId = repository.importPdfDocument(uri, name, inspection.pageCount.coerceAtLeast(1), thumb)
        thumb?.recycle()
        temp.delete()
        docId to inspection
      }
      if (result != null) {
        refreshStorageStats()
        val warningSuffix = if (result.second.warnings.isNotEmpty()) " (${result.second.warnings.size} warning)" else ""
        emit("PDF imported$warningSuffix")
        onDone(result.first)
      }
    }
  }

  fun inspectPdfUri(context: Context, uri: Uri, onDone: (PdfInspection) -> Unit) {
    viewModelScope.launch {
      val inspection = runBusy("Inspecting PDF structure…") {
        val temp = repository.storage.createTempJobFile("inspect", "pdf")
        try {
          repository.storage.copyUriToFile(uri, temp)
          PdfToolkit.inspectPdf(temp, repository.storage)
        } finally {
          temp.delete()
        }
      }
      if (inspection != null) {
        _lastInspection.value = inspection
        onDone(inspection)
      }
    }
  }

  fun inspectDocumentPdf(documentId: String, onDone: (PdfInspection) -> Unit) {
    viewModelScope.launch {
      val doc = repository.getDocument(documentId) ?: return@launch
      val pdfPath = doc.originalPdfPath ?: return@launch
      val inspection = runBusy("Inspecting PDF…") {
        PdfToolkit.inspectPdf(File(pdfPath), repository.storage)
      }
      if (inspection != null) {
        _lastInspection.value = inspection
        onDone(inspection)
      }
    }
  }

  // --- Crop, Perspective & Enhancement ---

  suspend fun loadCropSource(pageId: String): Pair<Bitmap, DocumentQuad>? = withContext(Dispatchers.IO) {
    val page = repository.getPage(pageId) ?: return@withContext null
    val bmp = repository.storage.decodeSampledBitmap(page.originalPath, 1600) ?: return@withContext null
    val quad = JsonCodec.decodeQuad(page.cropJson) ?: DocumentEdgeDetector.detectQuad(bmp)
    bmp to quad
  }

  fun applyCropAndPerspective(
    pageId: String,
    quad: DocumentQuad,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      val ok = runBusy("Correcting perspective…") {
        val page = repository.getPage(pageId) ?: error("Page not found")
        val orig = repository.storage.decodeSampledBitmap(page.originalPath, 2200)
          ?: error("Unable to read original image")
        val rectified = withContext(Dispatchers.Default) {
          DocumentEdgeDetector.rectifyPerspective(orig, quad)
        }
        orig.recycle()
        val filter = runCatching { FilterType.valueOf(page.filterType) }.getOrDefault(FilterType.NATURAL)
        val profile = runCatching { EnhanceProfile.valueOf(page.enhanceProfile) }.getOrDefault(EnhanceProfile.DOCUMENT)
        repository.saveProcessedPage(pageId, rectified, filter, profile, JsonCodec.encodeQuad(quad))
        rectified.recycle()
        true
      }
      if (ok == true) onDone()
    }
  }

  suspend fun previewEnhancement(
    pageId: String,
    filter: FilterType,
    profile: EnhanceProfile,
  ): Triple<Bitmap, Bitmap, QualityMetrics>? = withContext(Dispatchers.Default) {
    val page = repository.getPage(pageId) ?: return@withContext null
    val basePath = page.processedPath?.takeIf { File(it).exists() } ?: page.originalPath
    val base = repository.storage.decodeSampledBitmap(basePath, 1100) ?: return@withContext null
    val cropBase = if (page.cropJson != null && page.processedPath == null) {
      val quad = JsonCodec.decodeQuad(page.cropJson) ?: DocumentQuad.FULL
      DocumentEdgeDetector.rectifyPerspective(base, quad).also { if (it !== base) base.recycle() }
    } else base
    val result = ImageEnhancer.applyFilter(cropBase, filter, profile)
    Triple(cropBase, result.bitmap, result.quality)
  }

  fun saveEnhancement(
    pageId: String,
    filter: FilterType,
    profile: EnhanceProfile,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      val ok = runBusy("Applying ${filter.displayName} filter…") {
        val page = repository.getPage(pageId) ?: error("Page not found")
        val orig = repository.storage.decodeSampledBitmap(page.originalPath, 2000)
          ?: error("Original image missing")
        val quad = JsonCodec.decodeQuad(page.cropJson)
        val base = withContext(Dispatchers.Default) {
          if (quad != null) DocumentEdgeDetector.rectifyPerspective(orig, quad) else orig
        }
        if (base !== orig) orig.recycle()
        val enhanced = withContext(Dispatchers.Default) {
          ImageEnhancer.applyFilter(base, filter, profile)
        }
        if (enhanced.bitmap !== base) base.recycle()
        repository.saveProcessedPage(pageId, enhanced.bitmap, filter, profile)
        enhanced.bitmap.recycle()
        true
      }
      if (ok == true) {
        emit("Saved with ${filter.displayName} (original preserved)")
        onDone()
      }
    }
  }

  // --- Page & Document Ops ---

  fun addPageToDocument(docId: String, imageFile: File) {
    viewModelScope.launch {
      runBusy("Adding page…") {
        repository.addPageFromFile(docId, imageFile)
      }
      refreshStorageStats()
      emit("Page added")
    }
  }

  fun rotatePage(pageId: String, degrees: Int) {
    viewModelScope.launch { repository.rotatePage(pageId, degrees) }
  }

  fun movePage(documentId: String, pageId: String, direction: Int) {
    viewModelScope.launch { repository.movePage(documentId, pageId, direction) }
  }

  fun deletePage(pageId: String) {
    viewModelScope.launch {
      repository.deletePage(pageId)
      emit("Page removed")
    }
  }

  fun renameDocument(documentId: String, newTitle: String) {
    viewModelScope.launch {
      repository.renameDocument(documentId, newTitle)
      emit("Renamed document")
    }
  }

  fun toggleFavorite(documentId: String) {
    viewModelScope.launch { repository.toggleFavorite(documentId) }
  }

  fun deleteDocument(documentId: String, onDone: () -> Unit = {}) {
    viewModelScope.launch {
      repository.deleteDocument(documentId)
      refreshStorageStats()
      emit("Document deleted from device")
      onDone()
    }
  }

  // --- ID Card Studio (Frozen ISO/IEC 7810 ID-1) ---

  fun saveIdCardFace(isFront: Boolean, imageFile: File, quad: DocumentQuad? = null) {
    viewModelScope.launch {
      val updated = runBusy(if (isFront) "Saving Front side…" else "Saving Back side…") {
        val session = _activeIdSession.value ?: repository.getOrCreateActiveIdSession()
        val orig = repository.storage.decodeSampledBitmap(imageFile.absolutePath, 1800)
          ?: error("Could not decode ID card capture")
        val targetRatio = session.customWidthMm / session.customHeightMm.coerceAtLeast(1.0)
        val radiusRatio = (session.customCornerRadiusMm / session.customWidthMm.coerceAtLeast(1.0)).toFloat()
        val useQuad = quad ?: DocumentEdgeDetector.detectQuad(orig)
        val rectified = withContext(Dispatchers.Default) {
          DocumentEdgeDetector.rectifyPerspective(
            source = orig,
            quad = useQuad,
            forcedAspectRatio = targetRatio,
            roundedCornerRatioOfWidth = radiusRatio,
            targetWidthPx = if (session.profileType == CardProfileType.ID1.name) IdCardSpec.ID1_PX_300DPI_W else 1100,
          )
        }
        orig.recycle()
        val saved = repository.saveIdCardFace(session.id, isFront, imageFile, rectified)
        rectified.recycle()
        saved
      }
      if (updated != null) {
        _activeIdSession.value = updated
        refreshStorageStats()
        emit(if (isFront) "Front saved securely — ready for Back" else "Back saved — ready to preview or print")
      }
    }
  }

  fun updateIdCardSettings(
    profileType: CardProfileType,
    layout: IdCardLayout,
    customWidthMm: Double,
    customHeightMm: Double,
    customRadiusMm: Double,
  ) {
    viewModelScope.launch {
      val session = _activeIdSession.value ?: repository.getOrCreateActiveIdSession()
      _activeIdSession.value = repository.updateIdSessionSettings(
        session.id, profileType, layout, customWidthMm, customHeightMm, customRadiusMm
      )
    }
  }

  fun startNewIdCardSession() {
    viewModelScope.launch {
      _activeIdSession.value = repository.resetIdCardSession()
      emit("Started new ID Card session")
    }
  }

  fun exportIdCardPdf(context: Context, share: Boolean, print: Boolean) {
    viewModelScope.launch {
      val outFile = runBusy("Building exact-mm A4 PDF…") {
        val session = _activeIdSession.value ?: error("No active ID card session")
        val front = session.frontRectifiedPath?.let { repository.storage.decodeSampledBitmap(it, 1600) }
        val back = session.backRectifiedPath?.let { repository.storage.decodeSampledBitmap(it, 1600) }
        if (front == null && back == null) error("Capture at least one side first")
        val layout = runCatching { IdCardLayout.valueOf(session.layout) }.getOrDefault(IdCardLayout.ONE_PAGE)
        val file = File(repository.storage.exportsDir(), "ClearScan_ID_${layout.name}_${System.currentTimeMillis()}.pdf")
        withContext(Dispatchers.IO) {
          PrecisionPdfWriter.writeIdCardPdf(
            outputFile = file,
            frontBitmap = front,
            backBitmap = back,
            layout = layout,
            cardWidthMm = session.customWidthMm,
            cardHeightMm = session.customHeightMm,
            cornerRadiusMm = session.customCornerRadiusMm,
          )
        }
        front?.recycle()
        back?.recycle()
        val pages = PdfToolkit.validatePdfReadable(file)
        if (pages <= 0) error("Generated PDF failed reopen validation")
        repository.recordExportJob(null, "ID_CARD_PDF", "SUCCEEDED", file.absolutePath)
        file
      }
      if (outFile != null) {
        when {
          print -> PrintHelper.printPdf(context, outFile, "ClearScan ID Card")
          share -> repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share ID Card PDF")
          else -> emit("Saved A4 PDF (${outFile.name}) — exact float MediaBox verified")
        }
      }
    }
  }

  // --- Annotations ---

  fun saveAnnotationsEditable(pageId: String, annotations: List<VectorAnnotation>) {
    viewModelScope.launch {
      repository.updatePageAnnotations(pageId, JsonCodec.encodeAnnotations(annotations))
      emit("Saved editable annotations")
    }
  }

  fun exportFlattenedAnnotatedPdf(
    context: Context,
    documentId: String,
    pageId: String,
    annotations: List<VectorAnnotation>,
    share: Boolean,
  ) {
    viewModelScope.launch {
      val outFile = runBusy("Flattening annotations into new PDF…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val page = repository.getPage(pageId) ?: error("Page not found")
        repository.updatePageAnnotations(pageId, JsonCodec.encodeAnnotations(annotations))
        val srcPath = page.processedPath?.takeIf { File(it).exists() } ?: page.originalPath
        val base = repository.storage.decodeSampledBitmap(srcPath, 2000) ?: error("Image missing")
        val flat = withContext(Dispatchers.Default) { PrecisionPdfWriter.flattenAnnotations(base, annotations) }
        base.recycle()
        val out = File(repository.storage.exportsDir(), "${safeFileBase(doc.title)}_annotated.pdf")
        withContext(Dispatchers.IO) {
          PrecisionPdfWriter.writeImagesPdf(
            out,
            listOf(PrecisionPdfWriter.PageImage(flat, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT)),
          )
        }
        flat.recycle()
        if (PdfToolkit.validatePdfReadable(out) <= 0) error("Export verification failed")
        repository.recordExportJob(doc.id, "ANNOTATED_FLATTENED_PDF", "SUCCEEDED", out.absolutePath)
        out
      }
      if (outFile != null) {
        if (share) repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share Annotated PDF")
        else emit("Flattened PDF saved: ${outFile.name}")
      }
    }
  }

  // --- PDF Export / Merge / Toolkit ---

  fun exportDocumentPdf(
    context: Context,
    documentId: String,
    options: PrecisionPdfWriter.PdfExportOptions = PrecisionPdfWriter.PdfExportOptions(),
    share: Boolean = false,
    print: Boolean = false,
  ) {
    viewModelScope.launch {
      val outFile = runBusy("Building PDF…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val out = File(repository.storage.exportsDir(), "${safeFileBase(doc.title)}.pdf")
        if (doc.originalPdfPath != null && File(doc.originalPdfPath).exists() && !options.addPageNumbers && options.watermarkText.isNullOrBlank()) {
          File(doc.originalPdfPath).copyTo(out, overwrite = true)
        } else if (doc.originalPdfPath != null && File(doc.originalPdfPath).exists()) {
          val count = PdfToolkit.validatePdfReadable(File(doc.originalPdfPath))
          val imgs = mutableListOf<PrecisionPdfWriter.PageImage>()
          for (i in 0 until count) {
            val bmp = PdfToolkit.renderPdfPage(File(doc.originalPdfPath), i, 1700) ?: continue
            imgs.add(PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT))
          }
          if (imgs.isEmpty()) error("Unable to render PDF pages")
          withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(out, imgs, options) }
          imgs.forEach { it.bitmap.recycle() }
        } else {
          val pages = repository.getPages(documentId)
          if (pages.isEmpty()) error("Document has no pages")
          val imgs = pages.mapNotNull { p ->
            val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
            val bmp = repository.storage.decodeSampledBitmap(path, 1800) ?: return@mapNotNull null
            val rotated = if (p.rotationDegrees != 0) {
              val m = android.graphics.Matrix().apply { postRotate(p.rotationDegrees.toFloat()) }
              Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true).also { if (it !== bmp) bmp.recycle() }
            } else bmp
            val lines = p.ocrTranscript?.lines()?.filter { it.isNotBlank() } ?: emptyList()
            val wPt = if (options.pageSize == PdfPageSize.ORIGINAL) rotated.width * 72.0 / 200.0 else options.pageSize.widthMm * IdCardSpec.MM_TO_PT
            val hPt = if (options.pageSize == PdfPageSize.ORIGINAL) rotated.height * 72.0 / 200.0 else options.pageSize.heightMm * IdCardSpec.MM_TO_PT
            PrecisionPdfWriter.PageImage(rotated, wPt, hPt, lines)
          }
          withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(out, imgs, options) }
          imgs.forEach { it.bitmap.recycle() }
        }
        if (PdfToolkit.validatePdfReadable(out) <= 0) error("PDF verification failed")
        repository.recordExportJob(doc.id, "EXPORT_PDF", "SUCCEEDED", out.absolutePath)
        out
      }
      if (outFile != null) {
        when {
          print -> PrintHelper.printPdf(context, outFile, outFile.nameWithoutExtension)
          share -> repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share PDF")
          else -> emit("Saved ${outFile.name}")
        }
      }
    }
  }

  fun mergeDocumentsToPdf(context: Context, docIds: List<String>, share: Boolean = true) {
    if (docIds.size < 2) {
      emit("Select at least 2 documents to merge", isError = true)
      return
    }
    viewModelScope.launch {
      val outFile = runBusy("Merging ${docIds.size} documents…") {
        val allPages = mutableListOf<PrecisionPdfWriter.PageImage>()
        docIds.forEach { id ->
          val doc = repository.getDocument(id) ?: return@forEach
          if (doc.originalPdfPath != null && File(doc.originalPdfPath).exists()) {
            val count = PdfToolkit.validatePdfReadable(File(doc.originalPdfPath))
            for (i in 0 until count) {
              val bmp = PdfToolkit.renderPdfPage(File(doc.originalPdfPath), i, 1500) ?: continue
              allPages.add(PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT))
            }
          } else {
            repository.getPages(id).forEach { p ->
              val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
              val bmp = repository.storage.decodeSampledBitmap(path, 1600) ?: return@forEach
              allPages.add(PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT))
            }
          }
        }
        if (allPages.isEmpty()) error("No pages available to merge")
        val out = File(repository.storage.exportsDir(), "ClearScan_Merged_${System.currentTimeMillis()}.pdf")
        withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(out, allPages) }
        allPages.forEach { it.bitmap.recycle() }
        if (PdfToolkit.validatePdfReadable(out) <= 0) error("Merged PDF failed validation")
        repository.recordExportJob(null, "MERGE_PDF", "SUCCEEDED", out.absolutePath)
        out
      }
      if (outFile != null) {
        emit("Merged PDF created (${outFile.name})")
        if (share) repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share Merged PDF")
      }
    }
  }

  fun exportPdfToImages(documentId: String) {
    viewModelScope.launch {
      val files = runBusy("Rendering pages to images…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val pdfFile = if (doc.originalPdfPath != null && File(doc.originalPdfPath).exists()) {
          File(doc.originalPdfPath)
        } else {
          val temp = repository.storage.createTempJobFile("src", "pdf")
          val pages = repository.getPages(documentId)
          val imgs = pages.mapNotNull { p ->
            val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
            val bmp = repository.storage.decodeSampledBitmap(path, 1600) ?: return@mapNotNull null
            PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT)
          }
          withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(temp, imgs) }
          imgs.forEach { it.bitmap.recycle() }
          temp
        }
        val dir = File(repository.storage.exportsDir(), "${safeFileBase(doc.title)}_images")
        PdfToolkit.exportPdfToImages(pdfFile, dir, repository.storage, dpiScale = 2.0f, asPng = false)
      }
      if (files != null) {
        emit("Exported ${files.size} image(s) to private exports/")
      }
    }
  }

  // --- OCR Transcript & Export (TXT / ECMA-376 DOCX / Searchable PDF) ---

  fun saveTranscript(pageId: String, text: String) {
    viewModelScope.launch {
      repository.updatePageOcrTranscript(pageId, text)
      emit("Transcript saved locally")
    }
  }

  fun exportTranscript(documentId: String, format: String, share: Boolean = true) {
    viewModelScope.launch {
      val out = runBusy("Exporting $format…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val pages = repository.getPages(documentId)
        val textPages = pages.mapIndexed { idx, p ->
          DocxExporter.TextPage(
            title = if (pages.size > 1) "Page ${idx + 1}" else "",
            body = p.ocrTranscript.orEmpty(),
          )
        }
        val base = safeFileBase(doc.title)
        when (format) {
          "TXT" -> {
            val file = File(repository.storage.exportsDir(), "$base.txt")
            withContext(Dispatchers.IO) { DocxExporter.writePlainText(file, textPages) }
            Triple(file, "text/plain", "Share TXT")
          }
          "DOCX" -> {
            val file = File(repository.storage.exportsDir(), "$base.docx")
            withContext(Dispatchers.IO) { DocxExporter.writeDocx(file, doc.title, textPages) }
            Triple(file, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Share DOCX")
          }
          else -> {
            val imgs = pages.mapNotNull { p ->
              val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
              val bmp = repository.storage.decodeSampledBitmap(path, 1600) ?: return@mapNotNull null
              val lines = p.ocrTranscript?.lines()?.filter { it.isNotBlank() } ?: emptyList()
              PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT, lines)
            }
            val file = File(repository.storage.exportsDir(), "${base}_searchable.pdf")
            withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(file, imgs) }
            imgs.forEach { it.bitmap.recycle() }
            if (PdfToolkit.validatePdfReadable(file) <= 0) error("Searchable PDF failed verification")
            Triple(file, "application/pdf", "Share Searchable PDF")
          }
        }
      }
      if (out != null) {
        emit("Exported ${out.first.name}")
        if (share) repository.storage.shareFileViaSheets(out.first, out.second, out.third)
      }
    }
  }

  private fun safeFileBase(raw: String): String =
    raw.replace(Regex("[^a-zA-Z0-9_-]+"), "_").trim('_').ifBlank { "ClearScan" }.take(40)

  private fun queryDisplayName(context: Context, uri: Uri): String? {
    return runCatching {
      context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
        if (c.moveToFirst()) c.getString(0) else null
      }
    }.getOrNull()
  }

  class Factory(private val app: ClearScanApp) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
      return MainViewModel(app, app.container.repository) as T
    }
  }
}
