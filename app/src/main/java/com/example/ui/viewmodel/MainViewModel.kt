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
import com.example.core.model.IdCardArrangement
import com.example.core.model.IdCardLayout
import com.example.core.model.IdCardMode
import com.example.core.model.IdCardPlacement
import com.example.core.model.IdCardSlotItem
import com.example.core.model.IdCardSpec
import com.example.core.model.IdVerticalAlign
import com.example.core.model.MultiCardSheetPlan
import com.example.core.model.PdfInspection
import com.example.core.model.PdfPageSize
import com.example.core.model.QualityMetrics
import com.example.core.model.SourceType
import com.example.core.model.VectorAnnotation
import com.example.core.repository.DocumentRepository
import com.example.core.util.JsonCodec
import com.example.core.util.OfflineAuditReport
import com.example.core.util.OfflineSecurityAuditor
import com.example.engine.export.DocxExporter
import com.example.engine.image.ImageEnhancer
import com.example.engine.ocr.OcrLanguage
import com.example.engine.ocr.OcrResult
import com.example.engine.ocr.OfflineOcrEngine
import com.example.engine.pdf.PdfToolkit
import com.example.engine.pdf.PrecisionPdfWriter
import com.example.engine.print.PrintHelper
import com.example.engine.scan.DocumentEdgeDetector
import com.example.ui.screens.EnhanceSource
import com.example.ui.screens.ExportAction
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

  private val _idSessionExported = MutableStateFlow(false)
  val idSessionExported: StateFlow<Boolean> = _idSessionExported.asStateFlow()

  private val _idPaperSize = MutableStateFlow(PdfPageSize.A4)
  val idPaperSize: StateFlow<PdfPageSize> = _idPaperSize.asStateFlow()

  private val _idIsLandscape = MutableStateFlow(false)
  val idIsLandscape: StateFlow<Boolean> = _idIsLandscape.asStateFlow()

  private val _idArrangement = MutableStateFlow(IdCardArrangement.STACKED)
  val idArrangement: StateFlow<IdCardArrangement> = _idArrangement.asStateFlow()

  private val _idVerticalAlign = MutableStateFlow(IdVerticalAlign.CENTER)
  val idVerticalAlign: StateFlow<IdVerticalAlign> = _idVerticalAlign.asStateFlow()

  private val _idCards = MutableStateFlow(listOf(IdCardSlotItem(id = "card_1", number = 1, includeBack = true)))
  val idCards: StateFlow<List<IdCardSlotItem>> = _idCards.asStateFlow()

  private val _idCardMode = MutableStateFlow(IdCardMode.DIFFERENT)
  val idCardMode: StateFlow<IdCardMode> = _idCardMode.asStateFlow()

  private val pendingCapturedQuads = java.util.concurrent.ConcurrentHashMap<String, DocumentQuad>()

  private val _idRepeatCount = MutableStateFlow(1)
  val idRepeatCount: StateFlow<Int> = _idRepeatCount.asStateFlow()

  private val _idFilter = MutableStateFlow(FilterType.ORIGINAL)
  val idFilter: StateFlow<FilterType> = _idFilter.asStateFlow()

  private val _idPaperColor = MutableStateFlow(1.0f)
  val idPaperColor: StateFlow<Float> = _idPaperColor.asStateFlow()

  private val _lastInspection = MutableStateFlow<PdfInspection?>(null)
  val lastInspection: StateFlow<PdfInspection?> = _lastInspection.asStateFlow()

  private val _storageStats = MutableStateFlow(StorageStats())
  val storageStats: StateFlow<StorageStats> = _storageStats.asStateFlow()

  private val _auditReport = MutableStateFlow<OfflineAuditReport?>(null)
  val auditReport: StateFlow<OfflineAuditReport?> = _auditReport.asStateFlow()

  private val _documentSizes = MutableStateFlow<Map<String, Long>>(emptyMap())
  val documentSizes: StateFlow<Map<String, Long>> = _documentSizes.asStateFlow()

  private fun resetIdUiDefaults() {
    _idSessionExported.value = false
    _idPaperSize.value = PdfPageSize.A4
    _idIsLandscape.value = false
    _idArrangement.value = IdCardArrangement.STACKED
    _idVerticalAlign.value = IdVerticalAlign.CENTER
    _idCards.value = listOf(IdCardSlotItem(id = "card_1", number = 1, includeBack = true))
    _idCardMode.value = IdCardMode.DIFFERENT
    _idRepeatCount.value = 1
    _idFilter.value = FilterType.ORIGINAL
    _idPaperColor.value = 1.0f
    pendingCapturedQuads.keys.removeAll { it.startsWith("id_") || it.startsWith("card_") }
  }

  init {
    viewModelScope.launch {
      _activeIdSession.value = repository.beginFreshIdCardSession()
      _idSessionExported.value = false
      refreshStorageStats()
    }
    viewModelScope.launch {
      documents.collect { docs ->
        _documentSizes.value = repository.computeDocumentSizesBytes(docs)
      }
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
      _documentSizes.value = repository.computeDocumentSizesBytes(documents.value)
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

  fun onImageCaptured(
    file: File,
    liveQuad: DocumentQuad? = null,
    onReady: (docId: String, pageId: String) -> Unit,
  ) {
    viewModelScope.launch {
      val result = runBusy("Saving scan securely…") {
        repository.createDocumentFromImageFile(file, SourceType.CAMERA)
      }
      if (result != null) {
        if (liveQuad != null && DocumentEdgeDetector.isValidConvexQuad(liveQuad)) {
          pendingCapturedQuads[result.second] = liveQuad
        } else {
          pendingCapturedQuads.remove(result.second)
        }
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

  suspend fun loadCropSource(pageId: String): Pair<Bitmap, DocumentQuad?>? = withContext(Dispatchers.IO) {
    val page = repository.getPage(pageId) ?: return@withContext null
    val raw = repository.storage.decodeSampledBitmap(page.originalPath, 1600) ?: return@withContext null
    val oriented = rotateBitmapIfNeeded(raw, page.rotationDegrees)
    val savedQuad = JsonCodec.decodeQuad(page.cropJson)
    if (savedQuad != null && savedQuad != DocumentQuad.FULL && DocumentEdgeDetector.isValidConvexQuad(savedQuad)) {
      return@withContext oriented to savedQuad
    }
    val liveSeed = pendingCapturedQuads[pageId]
    if (liveSeed != null) {
      val reconciled = withContext(Dispatchers.Default) {
        DocumentEdgeDetector.reconcileLiveQuad(oriented, liveSeed, DocumentEdgeDetector.DetectionMode.DOCUMENT)?.quad
      }
      return@withContext oriented to reconciled
    }
    oriented to savedQuad
  }

  private fun rotateBitmapIfNeeded(src: Bitmap, degrees: Int): Bitmap {
    val norm = ((degrees % 360) + 360) % 360
    if (norm == 0) return src
    val m = android.graphics.Matrix().apply { postRotate(norm.toFloat()) }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true).also {
      if (it !== src) src.recycle()
    }
  }

  fun applyCropAndPerspective(
    pageId: String,
    quad: DocumentQuad,
    rotationDegrees: Int = 0,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      val ok = runBusy("Correcting perspective…") {
        val page = repository.getPage(pageId) ?: error("Page not found")
        val totalRot = ((page.rotationDegrees + rotationDegrees) % 360 + 360) % 360
        val rawOrig = repository.storage.decodeSampledBitmap(page.originalPath, 3200)
          ?: error("Unable to read original image")
        val oriented = rotateBitmapIfNeeded(rawOrig, totalRot)
        val rectified = withContext(Dispatchers.Default) {
          DocumentEdgeDetector.rectifyPerspective(oriented, quad)
        }
        oriented.recycle()
        if (totalRot != page.rotationDegrees) {
          repository.rotatePage(pageId, rotationDegrees)
        }
        val filter = runCatching { FilterType.valueOf(page.filterType) }.getOrDefault(FilterType.ORIGINAL)
        val profile = runCatching { EnhanceProfile.valueOf(page.enhanceProfile) }.getOrDefault(EnhanceProfile.DOCUMENT)
        repository.saveProcessedPage(pageId, rectified, filter, profile, JsonCodec.encodeQuad(quad))
        rectified.recycle()
        true
      }
      if (ok == true) {
        pendingCapturedQuads.remove(pageId)
        onDone()
      }
    }
  }

  suspend fun previewEnhancement(
    pageId: String,
    filter: FilterType,
    profile: EnhanceProfile,
    paperColor: Float = 1.0f,
  ): Triple<Bitmap, Bitmap, QualityMetrics>? = previewEnhancementWithAdjustments(
    pageId = pageId,
    filter = filter,
    profile = profile,
    adjustments = com.example.engine.image.ImageAdjustments.fromLegacyPaperColor(filter, paperColor),
  )

  suspend fun previewEnhancementWithAdjustments(
    pageId: String,
    filter: FilterType,
    profile: EnhanceProfile,
    adjustments: com.example.engine.image.ImageAdjustments,
  ): Triple<Bitmap, Bitmap, QualityMetrics>? = withContext(Dispatchers.Default) {
    val page = repository.getPage(pageId) ?: return@withContext null
    val rawOrig = repository.storage.decodeSampledBitmap(page.originalPath, 2400) ?: return@withContext null
    val orig = rotateBitmapIfNeeded(rawOrig, page.rotationDegrees)
    val cropBase = if (page.cropJson != null) {
      val quad = JsonCodec.decodeQuad(page.cropJson) ?: DocumentQuad.FULL
      DocumentEdgeDetector.rectifyPerspective(orig, quad).also { if (it !== orig) orig.recycle() }
    } else orig
    val result = ImageEnhancer.applyFilter(cropBase, filter, profile, adjustments)
    Triple(cropBase, result.bitmap, result.quality)
  }

  suspend fun loadEnhanceSource(pageId: String): EnhanceSource? = withContext(Dispatchers.Default) {
    val page = repository.getPage(pageId) ?: return@withContext null
    val rawOrig = repository.storage.decodeSampledBitmap(page.originalPath, 2400) ?: return@withContext null
    val orig = rotateBitmapIfNeeded(rawOrig, page.rotationDegrees)
    val cropBase = if (page.cropJson != null) {
      val quad = JsonCodec.decodeQuad(page.cropJson) ?: DocumentQuad.FULL
      DocumentEdgeDetector.rectifyPerspective(orig, quad).also { if (it !== orig) orig.recycle() }
    } else orig
    val profile = runCatching { EnhanceProfile.valueOf(page.enhanceProfile) }.getOrDefault(EnhanceProfile.DOCUMENT)
    val filter = runCatching { FilterType.valueOf(page.filterType) }.getOrDefault(FilterType.ORIGINAL)
    val adjustments = JsonCodec.decodeAdjustments(page.adjustmentsJson)
    EnhanceSource(
      baseBitmap = cropBase,
      profile = profile,
      filter = filter,
      adjustments = adjustments,
    )
  }

  fun saveEnhancement(
    pageId: String,
    filter: FilterType,
    profile: EnhanceProfile,
    paperColor: Float = 1.0f,
    applyToAll: Boolean = false,
    onDone: () -> Unit,
  ) = saveEnhancementWithAdjustments(
    pageId = pageId,
    filter = filter,
    profile = profile,
    adjustments = com.example.engine.image.ImageAdjustments.fromLegacyPaperColor(filter, paperColor),
    applyToAll = applyToAll,
    onDone = onDone,
  )

  fun saveEnhancementWithAdjustments(
    pageId: String,
    filter: FilterType,
    profile: EnhanceProfile,
    adjustments: com.example.engine.image.ImageAdjustments,
    applyToAll: Boolean = false,
    onDone: () -> Unit,
  ) {
    viewModelScope.launch {
      val ok = runBusy(if (applyToAll) "Removing shadows & enhancing all pages…" else "Applying ${filter.displayName}…") {
        val anchor = repository.getPage(pageId) ?: error("Page not found")
        val targets = if (applyToAll) repository.getPages(anchor.documentId) else listOf(anchor)
        val adjJson = JsonCodec.encodeAdjustments(adjustments)
        for (page in targets) {
          val rawOrig = repository.storage.decodeSampledBitmap(page.originalPath, 3000) ?: continue
          val orig = rotateBitmapIfNeeded(rawOrig, page.rotationDegrees)
          val quad = JsonCodec.decodeQuad(page.cropJson)
          val base = withContext(Dispatchers.Default) {
            if (quad != null) DocumentEdgeDetector.rectifyPerspective(orig, quad) else orig
          }
          if (base !== orig) orig.recycle()
          val enhanced = withContext(Dispatchers.Default) {
            ImageEnhancer.applyFilter(base, filter, profile, adjustments)
          }
          if (enhanced.bitmap !== base) base.recycle()
          repository.saveProcessedPage(page.id, enhanced.bitmap, filter, profile, adjustmentsJson = adjJson)
          enhanced.bitmap.recycle()
        }
        true
      }
      if (ok == true) {
        refreshStorageStats()
        emit(if (applyToAll) "Enhanced all pages" else "Saved enhanced page")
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
    pendingCapturedQuads.remove(pageId)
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

  fun stageIdCardOriginal(
    isFront: Boolean,
    imageFile: File,
    liveQuad: DocumentQuad? = null,
    onReady: () -> Unit,
  ) {
    viewModelScope.launch {
      val updated = runBusy(if (isFront) "Preparing Front side…" else "Preparing Back side…") {
        val session = _activeIdSession.value ?: repository.getOrCreateActiveIdSession()
        // Persist immutable original immediately so cancelling crop never loses the capture!
        repository.saveIdCardFace(session.id, isFront, imageFile, rectifiedBitmap = null)
      }
      if (updated != null) {
        val key = if (isFront) "id_front" else "id_back"
        if (liveQuad != null && DocumentEdgeDetector.isValidConvexQuad(liveQuad)) {
          pendingCapturedQuads[key] = liveQuad
        } else {
          pendingCapturedQuads.remove(key)
        }
        _activeIdSession.value = updated
        _idSessionExported.value = false
        onReady()
      }
    }
  }

  suspend fun loadIdCardCropSource(isFront: Boolean): Pair<Bitmap, DocumentQuad?>? =
    withContext(Dispatchers.IO) {
      val session = _activeIdSession.value ?: repository.getOrCreateActiveIdSession()
      val path = if (isFront) session.frontOriginalPath else session.backOriginalPath
      if (path.isNullOrBlank()) return@withContext null
      val bmp = repository.storage.decodeSampledBitmap(path, 2800) ?: return@withContext null
      val key = if (isFront) "id_front" else "id_back"
      val liveSeed = pendingCapturedQuads[key]
      val seedQuad = if (liveSeed != null) {
        withContext(Dispatchers.Default) {
          DocumentEdgeDetector.reconcileLiveQuad(bmp, liveSeed, DocumentEdgeDetector.DetectionMode.ID_CARD)?.quad
        }
      } else null
      bmp to seedQuad
    }

  fun saveIdCardFace(
    isFront: Boolean,
    imageFile: File,
    quad: DocumentQuad? = null,
    rotationDegrees: Int = 0,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch {
      val updated = runBusy(if (isFront) "Saving Front side…" else "Saving Back side…") {
        val session = _activeIdSession.value ?: repository.getOrCreateActiveIdSession()
        val rawOrig = repository.storage.decodeSampledBitmap(imageFile.absolutePath, 3200)
          ?: error("Could not decode ID card capture")
        val orig = rotateBitmapIfNeeded(rawOrig, rotationDegrees)
        val targetRatio = session.customWidthMm / session.customHeightMm.coerceAtLeast(1.0)
        val radiusRatio = (session.customCornerRadiusMm / session.customWidthMm.coerceAtLeast(1.0)).toFloat()
        val useQuad = if (quad != null) {
          quad
        } else {
          DocumentEdgeDetector.detectQuadOrNull(orig, DocumentEdgeDetector.DetectionMode.ID_CARD)?.quad
            ?: DocumentQuad.FULL
        }
        val rectified = withContext(Dispatchers.Default) {
          DocumentEdgeDetector.rectifyPerspective(
            source = orig,
            quad = useQuad,
            forcedAspectRatio = targetRatio,
            roundedCornerRatioOfWidth = radiusRatio,
            targetWidthPx = if (session.profileType == CardProfileType.ID1.name) IdCardSpec.ID1_PX_300DPI_W * 2 else 1600,
          )
        }
        orig.recycle()
        val saved = repository.saveIdCardFace(session.id, isFront, imageFile, rectified)
        rectified.recycle()
        saved
      }
      if (updated != null) {
        pendingCapturedQuads.remove(if (isFront) "id_front" else "id_back")
        _activeIdSession.value = updated
        _idSessionExported.value = false
        refreshStorageStats()
        emit(if (isFront) "Front saved securely — ready for Back" else "Back saved — ready to preview or print")
        onDone()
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
      val updated = repository.updateIdSessionSettings(
        session.id, profileType, layout, customWidthMm, customHeightMm, customRadiusMm
      )
      _activeIdSession.value = updated
      reconcileIdLayoutState(session = updated)
    }
  }

  fun notifyIdMessage(message: String) {
    emit(message, isError = true)
  }

  private fun effectiveIdCards(
    cards: List<IdCardSlotItem> = _idCards.value,
    mode: IdCardMode = _idCardMode.value,
    repeatCount: Int = _idRepeatCount.value,
  ): List<IdCardSlotItem> = IdCardSpec.expandEffectiveCards(cards, mode, repeatCount)

  private fun currentMultiPlan(
    session: IdCardSessionEntity? = _activeIdSession.value,
    cards: List<IdCardSlotItem> = effectiveIdCards(),
    paperSize: PdfPageSize = _idPaperSize.value,
    isLandscape: Boolean = _idIsLandscape.value,
    arrangement: IdCardArrangement = _idArrangement.value,
    verticalAlign: IdVerticalAlign = _idVerticalAlign.value,
  ): MultiCardSheetPlan {
    return IdCardSpec.computeMultiCardPlan(
      cards = cards,
      pageSize = paperSize,
      isLandscape = isLandscape,
      arrangement = arrangement,
      verticalAlign = verticalAlign,
      cardW = session?.customWidthMm ?: IdCardSpec.ID1_WIDTH_MM,
      cardH = session?.customHeightMm ?: IdCardSpec.ID1_HEIGHT_MM,
      cornerR = session?.customCornerRadiusMm ?: IdCardSpec.ID1_CORNER_RADIUS_MM,
    )
  }

  private fun reconcileIdLayoutState(
    session: IdCardSessionEntity? = _activeIdSession.value,
    cards: List<IdCardSlotItem> = effectiveIdCards(),
    paperSize: PdfPageSize = _idPaperSize.value,
    isLandscape: Boolean = _idIsLandscape.value,
    arrangement: IdCardArrangement = _idArrangement.value,
  ) {
    val cardW = session?.customWidthMm ?: IdCardSpec.ID1_WIDTH_MM
    val cardH = session?.customHeightMm ?: IdCardSpec.ID1_HEIGHT_MM
    val cornerR = session?.customCornerRadiusMm ?: IdCardSpec.ID1_CORNER_RADIUS_MM

    val availability = IdCardSpec.computeDynamicAvailability(
      cards = cards,
      selectedPaperSize = paperSize,
      cardW = cardW,
      cardH = cardH,
      cornerR = cornerR,
    )

    var nextPaper = paperSize
    val changes = mutableListOf<String>()

    if (availability.availablePaperSizes.isNotEmpty() && nextPaper !in availability.availablePaperSizes) {
      nextPaper = availability.availablePaperSizes.first()
      _idPaperSize.value = nextPaper
      changes.add("paper → ${nextPaper.shortLabel}")
    }

    val updatedAvailability = IdCardSpec.computeDynamicAvailability(
      cards = cards,
      selectedPaperSize = nextPaper,
      cardW = cardW,
      cardH = cardH,
      cornerR = cornerR,
    )

    var nextLandscape = isLandscape
    if (updatedAvailability.availableOrientations.isNotEmpty() && nextLandscape !in updatedAvailability.availableOrientations) {
      nextLandscape = updatedAvailability.availableOrientations.first()
      _idIsLandscape.value = nextLandscape
      changes.add("orientation → ${if (nextLandscape) "Landscape" else "Portrait"}")
    }

    val plan = currentMultiPlan(
      session = session,
      cards = cards,
      paperSize = nextPaper,
      isLandscape = nextLandscape,
      arrangement = arrangement,
    )

    if (!plan.fits) {
      val fallback = when {
        plan.canStacked -> IdCardArrangement.STACKED
        plan.canSideBySide -> IdCardArrangement.SIDE_BY_SIDE
        plan.canTwoPages -> IdCardArrangement.TWO_PAGES
        else -> null
      }
      if (fallback != null && fallback != _idArrangement.value) {
        _idArrangement.value = fallback
        changes.add("layout → ${fallback.shortLabel}")
      } else if (fallback == null) {
        emit(plan.statusMessage, isError = true)
        return
      }
    }

    if (changes.isNotEmpty()) {
      emit("Adjusted automatically (${changes.joinToString(", ")}) to fit all cards")
    }
  }

  fun setIdPaperSize(size: PdfPageSize) {
    val session = _activeIdSession.value
    val effective = effectiveIdCards()
    val availability = IdCardSpec.computeDynamicAvailability(
      cards = effective,
      selectedPaperSize = size,
      cardW = session?.customWidthMm ?: IdCardSpec.ID1_WIDTH_MM,
      cardH = session?.customHeightMm ?: IdCardSpec.ID1_HEIGHT_MM,
      cornerR = session?.customCornerRadiusMm ?: IdCardSpec.ID1_CORNER_RADIUS_MM,
    )
    if (size !in availability.availablePaperSizes) {
      emit(availability.paperHiddenReasons[size] ?: "${size.shortLabel} cannot fit all current cards.", isError = true)
      return
    }
    _idPaperSize.value = size
    reconcileIdLayoutState(cards = effective, paperSize = size)
  }

  fun setIdOrientation(isLandscape: Boolean) {
    val session = _activeIdSession.value
    val effective = effectiveIdCards()
    val availability = IdCardSpec.computeDynamicAvailability(
      cards = effective,
      selectedPaperSize = _idPaperSize.value,
      cardW = session?.customWidthMm ?: IdCardSpec.ID1_WIDTH_MM,
      cardH = session?.customHeightMm ?: IdCardSpec.ID1_HEIGHT_MM,
      cornerR = session?.customCornerRadiusMm ?: IdCardSpec.ID1_CORNER_RADIUS_MM,
    )
    if (isLandscape !in availability.availableOrientations) {
      emit(availability.orientationHiddenReasons[isLandscape] ?: "Selected orientation cannot fit all current cards.", isError = true)
      return
    }
    _idIsLandscape.value = isLandscape
    reconcileIdLayoutState(cards = effective, isLandscape = isLandscape)
  }

  fun setIdArrangement(arrangement: IdCardArrangement) {
    val check = currentMultiPlan(arrangement = arrangement)
    if (!check.fits) {
      val reason = when (arrangement) {
        IdCardArrangement.STACKED -> check.stackedUnavailableReason
        IdCardArrangement.SIDE_BY_SIDE -> check.sideBySideUnavailableReason
        IdCardArrangement.TWO_PAGES -> check.twoPagesUnavailableReason
      } ?: "Paper size is not enough for this layout."
      emit(reason, isError = true)
      return
    }
    _idArrangement.value = arrangement
    val layout = if (arrangement == IdCardArrangement.TWO_PAGES) IdCardLayout.TWO_PAGES else IdCardLayout.ONE_PAGE
    val session = _activeIdSession.value ?: return
    viewModelScope.launch {
      _activeIdSession.value = repository.updateIdSessionSettings(
        session.id,
        runCatching { CardProfileType.valueOf(session.profileType) }.getOrDefault(CardProfileType.ID1),
        layout,
        session.customWidthMm,
        session.customHeightMm,
        session.customCornerRadiusMm,
      )
    }
  }

  fun setIdCardMode(mode: IdCardMode) {
    if (_idCardMode.value == mode) return
    _idCardMode.value = mode
    if (mode == IdCardMode.REPEAT) {
      val currentPlan = currentMultiPlan(cards = effectiveIdCards(mode = IdCardMode.REPEAT, repeatCount = 1))
      val safeMax = maxCopiesForCurrentSetup(currentPlan)
      _idRepeatCount.value = _idRepeatCount.value.coerceIn(1, safeMax.coerceAtLeast(1))
    }
    reconcileIdLayoutState(cards = effectiveIdCards(mode = mode))
  }

  fun setIdRepeatCount(count: Int) {
    val nextCount = count.coerceAtLeast(1)
    if (_idCardMode.value != IdCardMode.REPEAT) {
      _idRepeatCount.value = nextCount
      return
    }
    val candidateCards = effectiveIdCards(mode = IdCardMode.REPEAT, repeatCount = nextCount)
    val check = currentMultiPlan(cards = candidateCards)
    if (!check.fits) {
      emit(check.statusMessage, isError = true)
      return
    }
    _idRepeatCount.value = nextCount
    if (check.atCapacity) {
      emit("Repeat set to $nextCount copy/copies — paper reached max capacity")
    }
  }

  private fun maxCopiesForCurrentSetup(basePlan: MultiCardSheetPlan): Int {
    val source = _idCards.value.firstOrNull() ?: return 1
    val isA4Landscape = _idPaperSize.value == PdfPageSize.A4 && _idIsLandscape.value
    return when {
      _idArrangement.value == IdCardArrangement.TWO_PAGES -> basePlan.maxDuplexCards
      isA4Landscape && source.includeBack -> minOf(basePlan.maxFaceSlots / 2, 3)
      source.includeBack -> basePlan.maxFaceSlots / 2
      else -> basePlan.maxFaceSlots
    }.coerceAtLeast(1)
  }

  fun setIdVerticalAlign(align: IdVerticalAlign) {
    _idVerticalAlign.value = align
  }

  fun setIdFilter(filter: FilterType) {
    _idFilter.value = filter
  }

  fun setIdPaperColor(value: Float) {
    _idPaperColor.value = value.coerceIn(0f, 1f)
  }

  fun addIdCard() {
    if (_idCardMode.value == IdCardMode.REPEAT) {
      emit("Cannot add different cards while Repeat ID 1 mode is selected.", isError = true)
      return
    }
    val plan = currentMultiPlan()
    if (!plan.canAddFrontOnlyCard) {
      val msg = if (_idPaperSize.value == PdfPageSize.A4 && _idIsLandscape.value && _idArrangement.value != IdCardArrangement.TWO_PAGES && _idCards.value.any { it.includeBack }) {
        "A4 Landscape allows up to 3 Front & Back cards in Stacked/Side-by-Side mode."
      } else {
        "Paper reached maximum capacity (${plan.maxFaceSlots} slot(s)) for ${plan.pageSize.shortLabel} ${if (plan.isLandscape) "Landscape" else "Portrait"}."
      }
      emit(msg, isError = true)
      return
    }
    val nextNum = (_idCards.value.maxOfOrNull { it.number } ?: 0) + 1
    val isA4Landscape = _idPaperSize.value == PdfPageSize.A4 && _idIsLandscape.value
    val maxFacesHere = if (isA4Landscape && _idArrangement.value != IdCardArrangement.TWO_PAGES) {
      minOf(plan.maxFaceSlots, 6)
    } else {
      plan.maxFaceSlots
    }
    // Include back by default only if paper capacity allows both faces immediately
    val includeBack = if (_idArrangement.value == IdCardArrangement.TWO_PAGES) {
      true
    } else {
      plan.usedSlots + 2 <= maxFacesHere
    }
    val newCard = IdCardSlotItem(
      id = "card_${System.currentTimeMillis()}_$nextNum",
      number = nextNum,
      includeBack = includeBack,
    )
    val nextCards = _idCards.value + newCard
    _idCards.value = nextCards
    reconcileIdLayoutState(cards = nextCards)
    val updatedPlan = currentMultiPlan(cards = nextCards)
    if (updatedPlan.atCapacity) {
      emit("Added ${newCard.label}${if (!includeBack) " (Front only)" else ""} — paper reached max capacity (${updatedPlan.usedSlots}/${updatedPlan.maxFaceSlots})")
    }
  }

  fun removeIdCard(cardId: String) {
    if (_idCards.value.size <= 1) return
    val removed = _idCards.value.firstOrNull { it.id == cardId }
    if (removed != null) {
      listOfNotNull(
        removed.frontOriginalPath,
        removed.frontRectifiedPath,
        removed.backOriginalPath,
        removed.backRectifiedPath,
      ).forEach { runCatching { File(it).delete() } }
    }
    pendingCapturedQuads.remove("${cardId}_front")
    pendingCapturedQuads.remove("${cardId}_back")
    val remaining = _idCards.value.filterNot { it.id == cardId }
      .mapIndexed { idx, item -> item.copy(number = idx + 1) }
    _idCards.value = remaining
    _idSessionExported.value = false
    reconcileIdLayoutState(cards = effectiveIdCards(cards = remaining))
  }

  fun toggleIdCardIncludeBack(cardId: String) {
    val target = _idCards.value.firstOrNull { it.id == cardId } ?: return
    val enablingBack = !target.includeBack
    val nextCards = _idCards.value.map {
      if (it.id == cardId) it.copy(includeBack = enablingBack) else it
    }
    if (enablingBack) {
      val testEffective = effectiveIdCards(cards = nextCards)
      val testPlan = currentMultiPlan(cards = testEffective)
      if (!testPlan.fits) {
        emit(testPlan.statusMessage, isError = true)
        return
      }
    }
    _idCards.value = nextCards
    reconcileIdLayoutState(cards = effectiveIdCards(cards = nextCards))
  }

  fun stageIdCardSlotOriginal(
    cardId: String,
    isFront: Boolean,
    imageFile: File,
    liveQuad: DocumentQuad? = null,
    onReady: () -> Unit,
  ) {
    viewModelScope.launch {
      val savedOrigPath = runBusy(if (isFront) "Preparing Front side…" else "Preparing Back side…") {
        val session = _activeIdSession.value ?: repository.getOrCreateActiveIdSession()
        val dir = repository.storage.idSessionDir(session.id)
        val side = if (isFront) "front" else "back"
        val orig = File(dir, "${cardId}_${side}_orig.jpg")
        withContext(Dispatchers.IO) {
          if (imageFile.canonicalPath != orig.canonicalPath) {
            imageFile.copyTo(orig, overwrite = true)
          }
        }
        orig.absolutePath
      }
      if (savedOrigPath != null) {
        val key = "${cardId}_${if (isFront) "front" else "back"}"
        if (liveQuad != null && DocumentEdgeDetector.isValidConvexQuad(liveQuad)) {
          pendingCapturedQuads[key] = liveQuad
        } else {
          pendingCapturedQuads.remove(key)
        }
        _idCards.value = _idCards.value.map { slot ->
          if (slot.id != cardId) slot
          else if (isFront) slot.copy(frontOriginalPath = savedOrigPath)
          else slot.copy(backOriginalPath = savedOrigPath)
        }
        _idSessionExported.value = false
        onReady()
      }
    }
  }

  suspend fun loadIdCardSlotCropSource(cardId: String, isFront: Boolean): Pair<Bitmap, DocumentQuad?>? =
    withContext(Dispatchers.IO) {
      val slot = _idCards.value.firstOrNull { it.id == cardId } ?: return@withContext null
      val path = if (isFront) slot.frontOriginalPath else slot.backOriginalPath
      if (path.isNullOrBlank()) return@withContext null
      val bmp = repository.storage.decodeSampledBitmap(path, 2800) ?: return@withContext null
      val key = "${cardId}_${if (isFront) "front" else "back"}"
      val liveSeed = pendingCapturedQuads[key]
      val seedQuad = if (liveSeed != null) {
        withContext(Dispatchers.Default) {
          DocumentEdgeDetector.reconcileLiveQuad(bmp, liveSeed, DocumentEdgeDetector.DetectionMode.ID_CARD)?.quad
        }
      } else null
      bmp to seedQuad
    }

  fun saveIdCardSlotFace(
    cardId: String,
    isFront: Boolean,
    quad: DocumentQuad? = null,
    rotationDegrees: Int = 0,
    onDone: () -> Unit = {},
  ) {
    viewModelScope.launch {
      val resultPath = runBusy(if (isFront) "Processing Front side…" else "Processing Back side…") {
        val session = _activeIdSession.value ?: repository.getOrCreateActiveIdSession()
        val slot = _idCards.value.firstOrNull { it.id == cardId } ?: error("ID card slot not found")
        val origPath = (if (isFront) slot.frontOriginalPath else slot.backOriginalPath)
          ?: error("Original image missing")
        val rawOrig = repository.storage.decodeSampledBitmap(origPath, 3200)
          ?: error("Could not decode ID card capture")
        val orig = rotateBitmapIfNeeded(rawOrig, rotationDegrees)
        val targetRatio = session.customWidthMm / session.customHeightMm.coerceAtLeast(1.0)
        val radiusRatio = (session.customCornerRadiusMm / session.customWidthMm.coerceAtLeast(1.0)).toFloat()
        val useQuad = if (quad != null) {
          quad
        } else {
          DocumentEdgeDetector.detectQuadOrNull(orig, DocumentEdgeDetector.DetectionMode.ID_CARD)?.quad
            ?: DocumentQuad.FULL
        }
        val rectified = withContext(Dispatchers.Default) {
          DocumentEdgeDetector.rectifyPerspective(
            source = orig,
            quad = useQuad,
            forcedAspectRatio = targetRatio,
            roundedCornerRatioOfWidth = radiusRatio,
            targetWidthPx = if (session.profileType == CardProfileType.ID1.name) IdCardSpec.ID1_PX_300DPI_W * 2 else 1600,
          )
        }
        orig.recycle()
        val side = if (isFront) "front" else "back"
        val rectFile = File(repository.storage.idSessionDir(session.id), "${cardId}_${side}_rect.jpg")
        repository.storage.saveBitmapJpeg(rectified, rectFile, 98)
        rectified.recycle()
        rectFile.absolutePath
      }
      if (resultPath != null) {
        pendingCapturedQuads.remove("${cardId}_${if (isFront) "front" else "back"}")
        _idCards.value = _idCards.value.map { slot ->
          if (slot.id != cardId) slot
          else if (isFront) slot.copy(frontRectifiedPath = resultPath)
          else slot.copy(backRectifiedPath = resultPath)
        }
        _idSessionExported.value = false
        refreshStorageStats()
        emit(if (isFront) "Front saved securely" else "Back saved securely")
        onDone()
      }
    }
  }

  private fun applyIdCardFilterIfNeeded(
    raw: Bitmap?,
    filter: FilterType,
    paperColor: Float,
    cornerRadiusRatio: Float,
  ): Bitmap? {
    if (raw == null) return null
    if (filter == FilterType.ORIGINAL) return raw
    val filtered = ImageEnhancer.applyFilter(raw, filter, EnhanceProfile.ID_CARD, paperColor).bitmap
    if (filtered !== raw) raw.recycle()
    val masked = DocumentEdgeDetector.applyRoundedCornerMask(filtered, cornerRadiusRatio)
    if (masked !== filtered) filtered.recycle()
    return masked
  }

  private suspend fun buildBitmapsForPlan(
    plan: MultiCardSheetPlan,
    session: IdCardSessionEntity,
  ): Map<String, Bitmap> {
    val radiusRatio = (session.customCornerRadiusMm / session.customWidthMm.coerceAtLeast(1.0)).toFloat()
    val filter = _idFilter.value
    val paperColor = _idPaperColor.value
    val result = mutableMapOf<String, Bitmap>()
    val distinctPaths = plan.frames.mapNotNull { it.imagePath }.distinct()
    for (path in distinctPaths) {
      val raw = repository.storage.decodeSampledBitmap(path, 2400) ?: continue
      val processed = withContext(Dispatchers.Default) {
        applyIdCardFilterIfNeeded(raw, filter, paperColor, radiusRatio)
      }
      if (processed != null) result[path] = processed
    }
    return result
  }

  fun beginFreshIdCardSession() {
    viewModelScope.launch {
      _activeIdSession.value = repository.beginFreshIdCardSession()
      resetIdUiDefaults()
      refreshStorageStats()
    }
  }

  fun startNewIdCardSession() {
    viewModelScope.launch {
      _activeIdSession.value = repository.beginFreshIdCardSession()
      resetIdUiDefaults()
      refreshStorageStats()
      emit("Started new ID Card session")
    }
  }

  fun discardIdCardAndExit(onDone: () -> Unit) {
    viewModelScope.launch {
      val prevId = _activeIdSession.value?.id
      _activeIdSession.value = runBusy("Clearing captured ID photos…") {
        repository.resetIdCardSession(prevId)
      } ?: _activeIdSession.value
      resetIdUiDefaults()
      refreshStorageStats()
      emit("Exited without saving — captured photos deleted")
      onDone()
    }
  }

  fun saveIdCardPdfAndExit(onDone: () -> Unit) {
    viewModelScope.launch {
      val savedFile = runBusy("Saving ID PDF & cleaning temp files…") {
        val session = _activeIdSession.value ?: error("No active ID card session")
        val hasAnyImage = _idCards.value.any { !it.frontRectifiedPath.isNullOrBlank() || !it.backRectifiedPath.isNullOrBlank() }
        if (!hasAnyImage) error("Capture at least one card photo first")
        var plan = currentMultiPlan(session = session)
        if (!plan.fits) {
          val fallback = when {
            plan.canTwoPages -> IdCardArrangement.TWO_PAGES
            plan.canStacked -> IdCardArrangement.STACKED
            plan.canSideBySide -> IdCardArrangement.SIDE_BY_SIDE
            else -> error(plan.statusMessage)
          }
          plan = currentMultiPlan(session = session, arrangement = fallback)
        }
        val bitmaps = buildBitmapsForPlan(plan, session)
        if (bitmaps.isEmpty()) error("No captured images available to export")
        val file = File(
          repository.storage.exportsDir(),
          "ClearScan_ID_${plan.pageSize.shortLabel}_${_idCards.value.size}cards_${System.currentTimeMillis()}.pdf",
        )
        withContext(Dispatchers.IO) {
          PrecisionPdfWriter.writeMultiIdCardPdf(file, plan, bitmaps)
        }
        bitmaps.values.forEach { it.recycle() }
        val pages = PdfToolkit.validatePdfReadable(file)
        if (pages <= 0) error("Generated PDF failed reopen validation")
        repository.recordExportJob(null, "ID_CARD_PDF", "SUCCEEDED", file.absolutePath)
        _activeIdSession.value = repository.beginFreshIdCardSession()
        resetIdUiDefaults()
        file
      }
      if (savedFile != null) {
        refreshStorageStats()
        emit("Saved ${savedFile.name} & deleted temporary captured photos")
        onDone()
      }
    }
  }

  fun exportIdCardPdf(context: Context, share: Boolean, print: Boolean) {
    viewModelScope.launch {
      var usedPlan: MultiCardSheetPlan? = null
      val outFile = runBusy("Building exact-mm ${idPaperSize.value.shortLabel} PDF…") {
        val session = _activeIdSession.value ?: error("No active ID card session")
        val plan = currentMultiPlan(session = session)
        if (!plan.fits) error(plan.statusMessage)
        usedPlan = plan
        val bitmaps = buildBitmapsForPlan(plan, session)
        if (bitmaps.isEmpty()) error("Capture at least one card photo first")
        val file = File(
          repository.storage.exportsDir(),
          "ClearScan_ID_${plan.pageSize.shortLabel}_${_idCards.value.size}cards_${System.currentTimeMillis()}.pdf",
        )
        withContext(Dispatchers.IO) {
          PrecisionPdfWriter.writeMultiIdCardPdf(file, plan, bitmaps)
        }
        bitmaps.values.forEach { it.recycle() }
        val pages = PdfToolkit.validatePdfReadable(file)
        if (pages <= 0) error("Generated PDF failed reopen validation")
        repository.recordExportJob(null, "ID_CARD_PDF", "SUCCEEDED", file.absolutePath)
        _activeIdSession.value = repository.beginFreshIdCardSession()
        resetIdUiDefaults()
        file
      }
      if (outFile != null) {
        val p = usedPlan
        refreshStorageStats()
        when {
          print -> {
            val hasBackPage = p?.arrangement == IdCardArrangement.TWO_PAGES && p.frames.any { it.pageIndex == 1 }
            PrintHelper.printPdf(
              context = context,
              pdfFile = outFile,
              jobName = "ClearScan ID Card",
              pageSize = p?.pageSize ?: PdfPageSize.A4,
              isLandscape = p?.isLandscape ?: false,
              grayscale = false,
              forceDuplex = hasBackPage,
              pageCount = if (hasBackPage) 2 else 1,
            )
            emit(
              if (hasBackPage) {
                "Sent ${outFile.name} (Double Sided) to print — ID fields & temporary photos cleared"
              } else {
                "Sent ${outFile.name} to print — ID fields & temporary photos cleared"
              }
            )
          }
          share -> {
            repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share ID Card PDF")
            emit("Shared ${outFile.name} — ID fields & temporary photos cleared")
          }
          else -> emit("Saved ${outFile.name} — ID fields & temporary photos cleared")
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
    password: String? = null,
    share: Boolean = false,
    shareToWhatsApp: Boolean = false,
    print: Boolean = false,
    onSavedToSafRequest: ((File) -> Unit)? = null,
  ) {
    viewModelScope.launch {
      var exportedIsLandscape = options.forceLandscape
      val outFile = runBusy(if (!password.isNullOrBlank()) "Encrypting PDF (AES-256)…" else "Building PDF…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val rawOut = repository.storage.createTempJobFile("pdf_raw", "pdf")
        val finalName = "${safeFileBase(doc.title)}${if (!password.isNullOrBlank()) "_locked" else ""}.pdf"
        val out = File(repository.storage.exportsDir(), finalName)

        if (doc.originalPdfPath != null && File(doc.originalPdfPath).exists()) {
          val src = File(doc.originalPdfPath)
          if (options.addPageNumbers || !options.watermarkText.isNullOrBlank() || !options.headerText.isNullOrBlank() || !options.footerText.isNullOrBlank()) {
            // Real structural decoration via PdfBox-Android (no rasterization!)
            PdfToolkit.decoratePdfStructural(
              source = src,
              outputFile = rawOut,
              watermarkText = options.watermarkText,
              headerText = options.headerText,
              footerText = options.footerText,
              addPageNumbers = options.addPageNumbers,
            )
          } else {
            src.copyTo(rawOut, overwrite = true)
          }
        } else {
          val pages = repository.getPages(documentId)
          if (pages.isEmpty()) error("Document has no pages")
          val maxDim = when {
            options.jpegQuality >= 88 -> 3000
            options.jpegQuality >= 70 -> 1700
            else -> 1100
          }
          val imgs = pages.mapNotNull { p ->
            val hasProcessed = p.processedPath?.let { File(it).exists() } == true
            val path = if (hasProcessed) p.processedPath!! else p.originalPath
            val bmp = repository.storage.decodeSampledBitmap(path, maxDim) ?: return@mapNotNull null
            val rotated = if (!hasProcessed && p.rotationDegrees != 0) {
              rotateBitmapIfNeeded(bmp, p.rotationDegrees)
            } else bmp
            val lines = p.ocrTranscript?.lines()?.filter { it.isNotBlank() } ?: emptyList()
            val wPt = if (options.pageSize == PdfPageSize.ORIGINAL) rotated.width * 72.0 / 200.0 else options.pageSize.widthMm * IdCardSpec.MM_TO_PT
            val hPt = if (options.pageSize == PdfPageSize.ORIGINAL) rotated.height * 72.0 / 200.0 else options.pageSize.heightMm * IdCardSpec.MM_TO_PT
            PrecisionPdfWriter.PageImage(rotated, wPt, hPt, lines)
          }
          if (imgs.isNotEmpty() && options.orientationAuto) {
            exportedIsLandscape = imgs.first().bitmap.width > imgs.first().bitmap.height
          }
          val perPageLines = imgs.map { it.invisibleTextLines }
          val hasUnicodeText = options.includeSearchableText && perPageLines.any { PdfToolkit.hasNonAsciiText(it) }
          val writeImgs = if (hasUnicodeText) imgs.map { it.copy(invisibleTextLines = emptyList()) } else imgs
          withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(rawOut, writeImgs, options) }
          imgs.forEach { it.bitmap.recycle() }
          if (hasUnicodeText) {
            PdfToolkit.attachUnicodeSearchableTextLayer(getApplication(), rawOut, rawOut, perPageLines)
          }
        }

        if (!password.isNullOrBlank()) {
          // Real AES-256 encryption via PdfBox-Android StandardProtectionPolicy
          PdfToolkit.encryptPdfAes256(rawOut, out, userPassword = password, ownerPassword = password)
          rawOut.delete()
        } else {
          repository.storage.promoteTempFile(rawOut, out)
        }

        if (PdfToolkit.validatePdfReadable(out) <= 0 && password.isNullOrBlank()) {
          error("PDF verification failed")
        }
        repository.recordExportJob(doc.id, if (!password.isNullOrBlank()) "LOCK_PDF_AES256" else "EXPORT_PDF", "SUCCEEDED", out.absolutePath)
        out
      }
      if (outFile != null) {
        when {
          print -> PrintHelper.printPdf(
            context = context,
            pdfFile = outFile,
            jobName = outFile.nameWithoutExtension,
            pageSize = options.pageSize,
            isLandscape = exportedIsLandscape,
            grayscale = options.grayscale,
          )
          shareToWhatsApp -> repository.storage.shareFileToWhatsApp(outFile, "application/pdf", "Share via WhatsApp")
          share -> repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share PDF")
          onSavedToSafRequest != null -> onSavedToSafRequest(outFile)
          else -> emit("Saved ${outFile.name}")
        }
      }
    }
  }

  fun shareDocumentToWhatsApp(documentId: String, jpegQuality: Int = 72) {
    exportDocumentPdf(
      context = getApplication(),
      documentId = documentId,
      options = PrecisionPdfWriter.PdfExportOptions(jpegQuality = jpegQuality),
      shareToWhatsApp = true,
    )
  }

  fun splitDocumentPdf(documentId: String, pageRangeStart1Based: Int, pageRangeEnd1Based: Int) {
    viewModelScope.launch {
      val outFile = runBusy("Splitting PDF structurally…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val src = if (doc.originalPdfPath != null && File(doc.originalPdfPath).exists()) {
          File(doc.originalPdfPath)
        } else {
          val temp = repository.storage.createTempJobFile("split_src", "pdf")
          val pages = repository.getPages(documentId)
          val imgs = pages.mapNotNull { p ->
            val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
            val bmp = repository.storage.decodeSampledBitmap(path, 1600) ?: return@mapNotNull null
            PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT)
          }
          PrecisionPdfWriter.writeImagesPdf(temp, imgs)
          imgs.forEach { it.bitmap.recycle() }
          temp
        }
        val indices = ((pageRangeStart1Based - 1).coerceAtLeast(0) until pageRangeEnd1Based).toList()
        val out = File(repository.storage.exportsDir(), "${safeFileBase(doc.title)}_p${pageRangeStart1Based}-${pageRangeEnd1Based}.pdf")
        PdfToolkit.splitPdfStructural(src, indices, out)
        repository.recordExportJob(doc.id, "SPLIT_PDF", "SUCCEEDED", out.absolutePath)
        out
      }
      if (outFile != null) {
        emit("Split saved: ${outFile.name}")
        repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share Split PDF")
      }
    }
  }

  fun mergeDocumentsToPdf(context: Context, docIds: List<String>, share: Boolean = true) {
    if (docIds.size < 2) {
      emit("Select at least 2 documents to merge", isError = true)
      return
    }
    viewModelScope.launch {
      val outFile = runBusy("Merging ${docIds.size} documents (PdfBox-Android)…") {
        val tempPdfs = mutableListOf<File>()
        try {
          for (id in docIds) {
            val doc = repository.getDocument(id) ?: continue
            if (doc.originalPdfPath != null && File(doc.originalPdfPath).exists()) {
              tempPdfs.add(File(doc.originalPdfPath))
            } else {
              val temp = repository.storage.createTempJobFile("merge_part", "pdf")
              val imgs = repository.getPages(id).mapNotNull { p ->
                val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
                val bmp = repository.storage.decodeSampledBitmap(path, 1600) ?: return@mapNotNull null
                PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT)
              }
              if (imgs.isNotEmpty()) {
                withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(temp, imgs) }
                imgs.forEach { it.bitmap.recycle() }
                tempPdfs.add(temp)
              }
            }
          }
          if (tempPdfs.size < 2) error("Need at least 2 non-empty documents to merge")
          val out = File(repository.storage.exportsDir(), "ClearScan_Merged_${System.currentTimeMillis()}.pdf")
          // Real structural merge via PdfBox-Android PDFMergerUtility (preserves original vectors/fonts!)
          PdfToolkit.mergePdfsStructural(tempPdfs, out)
          if (PdfToolkit.validatePdfReadable(out) <= 0) error("Merged PDF failed validation")
          repository.recordExportJob(null, "MERGE_PDF_STRUCTURAL", "SUCCEEDED", out.absolutePath)
          out
        } finally {
          tempPdfs.filter { it.name.startsWith("merge_part_") }.forEach { it.delete() }
        }
      }
      if (outFile != null) {
        emit("Merged PDF created (${outFile.name})")
        if (share) repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share Merged PDF")
      }
    }
  }

  fun exportPdfToImages(
    documentId: String,
    action: ExportAction = ExportAction.SAVE_TO_FILES,
    onSavedToSafRequest: ((List<File>) -> Unit)? = null,
  ) {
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
            val rotated = if (p.processedPath == null && p.rotationDegrees != 0) {
              rotateBitmapIfNeeded(bmp, p.rotationDegrees)
            } else bmp
            PrecisionPdfWriter.PageImage(rotated, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT)
          }
          withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(temp, imgs) }
          imgs.forEach { it.bitmap.recycle() }
          temp
        }
        val dir = File(repository.storage.exportsDir(), "${safeFileBase(doc.title)}_images")
        PdfToolkit.exportPdfToImages(pdfFile, dir, repository.storage, dpiScale = 2.0f, asPng = false)
      }
      if (files != null) {
        if (files.isEmpty()) {
          emit("No images could be rendered from this document", isError = true)
          return@launch
        }
        when (action) {
          ExportAction.SHARE -> repository.storage.shareFilesViaSheets(files, "image/jpeg", "Share Images")
          ExportAction.WHATSAPP -> repository.storage.shareFilesToWhatsApp(files, "image/jpeg", "Share Images via WhatsApp")
          ExportAction.SAVE_TO_FILES -> {
            if (onSavedToSafRequest != null) onSavedToSafRequest(files)
            else emit("Exported ${files.size} image(s) to private exports/")
          }
        }
      }
    }
  }

  fun copyExportToSaf(source: File, destinationUri: Uri, label: String = source.name) {
    viewModelScope.launch {
      val ok = runBusy("Saving $label to Files…") {
        repository.storage.exportFileToSaf(source, destinationUri)
      }
      if (ok == true) emit("Saved $label to selected folder")
      else emit("Could not write $label to selected location", isError = true)
    }
  }

  fun copyExportsToSafTree(files: List<File>, treeUri: Uri, mimeType: String) {
    viewModelScope.launch {
      val savedCount = runBusy("Saving ${files.size} file(s) to folder…") {
        repository.storage.exportFilesToSafTree(files, treeUri, mimeType)
      } ?: 0
      if (savedCount > 0) emit("Saved $savedCount of ${files.size} image(s) to selected folder")
      else emit("Could not save images to selected folder", isError = true)
    }
  }

  // --- OCR Transcript & Export (TXT / ECMA-376 DOCX / Searchable PDF) ---

  fun saveTranscript(pageId: String, text: String) {
    viewModelScope.launch {
      repository.updatePageOcrTranscript(pageId, text)
      emit("Transcript saved locally")
    }
  }

  fun exportTranscript(
    documentId: String,
    format: String,
    share: Boolean = true,
    shareToWhatsApp: Boolean = false,
    onSavedToSafRequest: ((File, String) -> Unit)? = null,
  ) {
    viewModelScope.launch {
      val out = runBusy("Exporting $format…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val pages = repository.getPages(documentId)
        val originalPdf = doc.originalPdfPath?.let { File(it) }?.takeIf { it.exists() }
        val textPages = if (pages.isNotEmpty()) {
          pages.mapIndexed { idx, p ->
            DocxExporter.TextPage(
              title = if (pages.size > 1) "Page ${idx + 1}" else "",
              body = p.ocrTranscript.orEmpty(),
            )
          }
        } else if (originalPdf != null && (format == "TXT" || format == "DOCX")) {
          val extracted = PdfToolkit.extractEmbeddedTextByPage(originalPdf)
          if (extracted.isEmpty() || extracted.all { it.isBlank() }) {
            error("No embedded text found in this PDF to export as $format")
          }
          extracted.mapIndexed { idx, body ->
            DocxExporter.TextPage(
              title = if (extracted.size > 1) "Page ${idx + 1}" else "",
              body = body,
            )
          }
        } else {
          emptyList()
        }
        val base = safeFileBase(doc.title)
        when (format) {
          "TXT" -> {
            if (textPages.isEmpty()) error("No text available to export")
            val file = File(repository.storage.exportsDir(), "$base.txt")
            withContext(Dispatchers.IO) { DocxExporter.writePlainText(file, textPages) }
            Triple(file, "text/plain", "Share TXT")
          }
          "DOCX" -> {
            if (textPages.isEmpty()) error("No text available to export")
            val file = File(repository.storage.exportsDir(), "$base.docx")
            withContext(Dispatchers.IO) { DocxExporter.writeDocx(file, doc.title, textPages) }
            Triple(file, "application/vnd.openxmlformats-officedocument.wordprocessingml.document", "Share DOCX")
          }
          else -> {
            val file = File(repository.storage.exportsDir(), "${base}_searchable.pdf")
            if (pages.isEmpty() && originalPdf != null) {
              withContext(Dispatchers.IO) { originalPdf.copyTo(file, overwrite = true) }
            } else {
              val imgs = pages.mapNotNull { p ->
                val path = p.processedPath?.takeIf { File(it).exists() } ?: p.originalPath
                val bmp = repository.storage.decodeSampledBitmap(path, 1600) ?: return@mapNotNull null
                val lines = p.ocrTranscript?.lines()?.filter { it.isNotBlank() } ?: emptyList()
                PrecisionPdfWriter.PageImage(bmp, IdCardSpec.A4_WIDTH_PT, IdCardSpec.A4_HEIGHT_PT, lines)
              }
              if (imgs.isEmpty()) error("No pages available to export")
              val perPageLines = imgs.map { it.invisibleTextLines }
              val hasUnicodeText = perPageLines.any { PdfToolkit.hasNonAsciiText(it) }
              val writeImgs = if (hasUnicodeText) imgs.map { it.copy(invisibleTextLines = emptyList()) } else imgs
              withContext(Dispatchers.IO) { PrecisionPdfWriter.writeImagesPdf(file, writeImgs) }
              imgs.forEach { it.bitmap.recycle() }
              if (hasUnicodeText) {
                PdfToolkit.attachUnicodeSearchableTextLayer(getApplication(), file, file, perPageLines)
              }
            }
            if (PdfToolkit.validatePdfReadable(file) <= 0) error("Searchable PDF failed verification")
            Triple(file, "application/pdf", "Share Searchable PDF")
          }
        }
      }
      if (out != null) {
        when {
          shareToWhatsApp -> repository.storage.shareFileToWhatsApp(out.first, out.second, out.third)
          share -> repository.storage.shareFileViaSheets(out.first, out.second, out.third)
          onSavedToSafRequest != null -> onSavedToSafRequest(out.first, out.second)
          else -> emit("Exported ${out.first.name}")
        }
      }
    }
  }

  /** Extracts embedded selectable text per page from a digital PDF offline via PdfBox-Android. */
  fun extractEmbeddedPdfText(documentId: String, onDone: (List<String>) -> Unit) {
    viewModelScope.launch {
      val extracted = runBusy("Extracting embedded PDF text…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val pdfPath = doc.originalPdfPath ?: error("Text extraction works on imported digital PDFs")
        val pdfFile = File(pdfPath)
        if (!pdfFile.exists()) error("PDF file not found on device")
        val textPages = PdfToolkit.extractEmbeddedTextByPage(pdfFile)
        val dbPages = repository.getPages(documentId)
        dbPages.forEachIndexed { idx, p ->
          val t = textPages.getOrNull(idx).orEmpty()
          if (t.isNotBlank()) repository.updatePageOcrTranscript(p.id, t)
        }
        textPages
      }
      if (extracted != null) {
        val nonEmpty = extracted.count { it.isNotBlank() }
        emit(
          if (nonEmpty > 0) "Extracted text from $nonEmpty page(s) offline"
          else "No embedded text found — tap Recognize Text below to run offline OCR"
        )
        onDone(extracted)
      }
    }
  }

  /**
   * Runs real 100% offline Tesseract4Android OCR on a single scanned page and persists the
   * recognized text locally in Room so Copy, TXT, DOCX, and Searchable PDF use it immediately.
   */
  fun runPageOcr(
    pageId: String,
    language: OcrLanguage,
    autoDewarp: Boolean = true,
    onDone: (OcrResult) -> Unit = {},
  ) {
    viewModelScope.launch {
      val result = runBusy("Recognizing text (${language.displayName})…") {
        val page = repository.getPage(pageId) ?: error("Page not found")
        val path = page.processedPath?.takeIf { File(it).exists() } ?: page.originalPath
        val bmp = repository.storage.decodeSampledBitmap(path, 2200)
          ?: error("Could not read page image from device")
        try {
          val ocr = OfflineOcrEngine.recognizeBitmap(
            context = getApplication(),
            sourceBitmap = bmp,
            language = language,
            autoDewarp = autoDewarp,
          )
          repository.updatePageOcrTranscript(page.id, ocr.text)
          ocr
        } finally {
          if (!bmp.isRecycled) bmp.recycle()
        }
      }
      if (result != null) {
        val msg = if (result.text.isNotBlank()) {
          "OCR complete (${result.meanConfidence}% confidence) • saved locally"
        } else {
          "No readable text detected — try Magic Color or Flatten first"
        }
        emit(msg)
        onDone(result)
      }
    }
  }

  /** Runs real 100% offline OCR sequentially across every page in a document. */
  fun runDocumentOcr(
    documentId: String,
    language: OcrLanguage,
    autoDewarp: Boolean = true,
    onDone: (Map<String, OcrResult>) -> Unit = {},
  ) {
    viewModelScope.launch {
      val results = runBusy("Recognizing all pages (${language.displayName})…") {
        val pages = repository.getPages(documentId)
        if (pages.isEmpty()) error("No scanned pages found in this document")
        val map = LinkedHashMap<String, OcrResult>(pages.size)
        pages.forEachIndexed { idx, page ->
          _busyLabel.value = "OCR page ${idx + 1} of ${pages.size} (${language.displayName})…"
          val path = page.processedPath?.takeIf { File(it).exists() } ?: page.originalPath
          val bmp = repository.storage.decodeSampledBitmap(path, 2200) ?: return@forEachIndexed
          try {
            val ocr = OfflineOcrEngine.recognizeBitmap(
              context = getApplication(),
              sourceBitmap = bmp,
              language = language,
              autoDewarp = autoDewarp,
            )
            repository.updatePageOcrTranscript(page.id, ocr.text)
            map[page.id] = ocr
          } finally {
            if (!bmp.isRecycled) bmp.recycle()
          }
        }
        map
      }
      if (results != null) {
        val nonEmpty = results.values.count { it.text.isNotBlank() }
        emit("Recognized text on $nonEmpty of ${results.size} page(s) offline")
        onDone(results)
      }
    }
  }

  /** Unlocks an encrypted PDF using the provided password without ever saving the password. */
  fun decryptDocumentPdf(documentId: String, password: String) {
    viewModelScope.launch {
      val outFile = runBusy("Unlocking PDF (PdfBox-Android)…") {
        val doc = repository.getDocument(documentId) ?: error("Document not found")
        val srcPath = doc.originalPdfPath ?: error("Selected document is not an imported PDF")
        val out = File(repository.storage.exportsDir(), "${safeFileBase(doc.title)}_unlocked.pdf")
        PdfToolkit.decryptPdf(File(srcPath), out, password)
        if (PdfToolkit.validatePdfReadable(out) <= 0) error("Unlocked PDF failed verification")
        repository.recordExportJob(doc.id, "UNLOCK_PDF", "SUCCEEDED", out.absolutePath)
        out
      }
      if (outFile != null) {
        emit("Unlocked PDF saved: ${outFile.name}")
        repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share Unlocked PDF")
      }
    }
  }

  /** Phase 10 helper: generates exact-mm 100% ID-1 calibration + duplex mirror test sheet PDF. */
  fun exportCalibrationSheet(
    context: Context,
    pageSize: PdfPageSize = PdfPageSize.A4,
    print: Boolean = true,
  ) {
    viewModelScope.launch {
      val outFile = runBusy("Generating ${pageSize.shortLabel} calibration sheet…") {
        val file = File(
          repository.storage.exportsDir(),
          "ClearScan_Calibration_${pageSize.shortLabel}_ID1.pdf",
        )
        withContext(Dispatchers.IO) {
          PrecisionPdfWriter.writeCalibrationSheetPdf(file, pageSize)
        }
        val pages = PdfToolkit.validatePdfReadable(file)
        if (pages <= 0) error("Calibration PDF failed verification")
        repository.recordExportJob(null, "CALIBRATION_SHEET_PDF", "SUCCEEDED", file.absolutePath)
        file
      }
      if (outFile != null) {
        refreshStorageStats()
        if (print) {
          PrintHelper.printPdf(
            context = context,
            pdfFile = outFile,
            jobName = "ClearScan ID-1 Calibration",
            pageSize = pageSize,
            isLandscape = false,
            grayscale = false,
            forceDuplex = true,
            pageCount = 2,
          )
          emit("Calibration sheet ready — print at 100% Actual Size")
        } else {
          repository.storage.shareFileViaSheets(outFile, "application/pdf", "Share Calibration Sheet")
        }
      }
    }
  }

  /** Phase 11 helper: runs live on-device permission, backup, storage, and ELF 16 KB alignment checks. */
  fun runOfflineSecurityAudit() {
    viewModelScope.launch(Dispatchers.IO) {
      val report = OfflineSecurityAuditor.runAudit(
        context = getApplication(),
        storage = repository.storage,
        docCount = documentCount.value,
        pageCount = totalPageCount.value,
      )
      _auditReport.value = report
      refreshStorageStats()
    }
  }

  fun exportAuditReport() {
    viewModelScope.launch {
      val outFile = runBusy("Exporting offline audit report…") {
        val report = OfflineSecurityAuditor.runAudit(
          context = getApplication(),
          storage = repository.storage,
          docCount = documentCount.value,
          pageCount = totalPageCount.value,
        )
        _auditReport.value = report
        val file = File(repository.storage.exportsDir(), "ClearScan_Audit_${System.currentTimeMillis()}.txt")
        withContext(Dispatchers.IO) {
          file.writeText(report.toPlainText(), Charsets.UTF_8)
        }
        repository.recordExportJob(null, "OFFLINE_AUDIT_REPORT", "SUCCEEDED", file.absolutePath)
        file
      }
      if (outFile != null) {
        refreshStorageStats()
        repository.storage.shareFileViaSheets(outFile, "text/plain", "Share Offline Audit Report")
      }
    }
  }

  /** Exports full open-source licenses, copyright attributions, bundled font notices, and offline SBOM. */
  fun exportOpenSourceNotices() {
    viewModelScope.launch {
      val outFile = runBusy("Exporting open-source notices…") {
        val file = File(repository.storage.exportsDir(), "ClearScan_OpenSource_Notices.txt")
        withContext(Dispatchers.IO) {
          file.writeText(com.example.core.util.OpenSourceLicenses.toPlainTextNotices(), Charsets.UTF_8)
        }
        repository.recordExportJob(null, "OPEN_SOURCE_NOTICES", "SUCCEEDED", file.absolutePath)
        file
      }
      if (outFile != null) {
        refreshStorageStats()
        repository.storage.shareFileViaSheets(outFile, "text/plain", "Share Open-Source Notices")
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
