package com.example.core.repository

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.example.core.data.AppDatabase
import com.example.core.data.AssetEntity
import com.example.core.data.DocumentEntity
import com.example.core.data.ExportJobEntity
import com.example.core.data.IdCardSessionEntity
import com.example.core.data.PageEntity
import com.example.core.model.CardProfileType
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.IdCardLayout
import com.example.core.model.IdCardSpec
import com.example.core.model.SourceType
import com.example.core.storage.StorageManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

class DocumentRepository(
  private val context: Context,
  private val database: AppDatabase,
  val storage: StorageManager,
) {
  private val docDao = database.documentDao()
  private val pageDao = database.pageDao()
  private val assetDao = database.assetDao()
  private val idDao = database.idCardDao()
  private val jobDao = database.exportJobDao()

  val documents: Flow<List<DocumentEntity>> = docDao.observeDocuments()
  val documentCount: Flow<Int> = docDao.observeDocumentCount()
  val totalPageCount: Flow<Int> = pageDao.observeTotalPageCount()
  val idCardSessions: Flow<List<IdCardSessionEntity>> = idDao.observeSessions()
  val recentJobs: Flow<List<ExportJobEntity>> = jobDao.observeRecentJobs()

  fun observeDocument(id: String): Flow<DocumentEntity?> = docDao.observeDocumentById(id)
  fun observePages(documentId: String): Flow<List<PageEntity>> = pageDao.observePages(documentId)
  suspend fun getPages(documentId: String): List<PageEntity> = pageDao.getPages(documentId)
  suspend fun getDocument(id: String): DocumentEntity? = docDao.getDocumentById(id)
  suspend fun getPage(pageId: String): PageEntity? = pageDao.getPageById(pageId)

  suspend fun runStartupRecovery() = withContext(Dispatchers.IO) {
    storage.cleanupTempCaches()
    jobDao.markInterruptedJobsFailed(System.currentTimeMillis())
  }

  /** Computes exact on-disk file sizes in bytes for every active document. */
  suspend fun computeDocumentSizesBytes(docs: List<DocumentEntity>): Map<String, Long> =
    withContext(Dispatchers.IO) {
      val map = HashMap<String, Long>(docs.size)
      for (doc in docs) {
        val pdfBytes = doc.originalPdfPath?.let { File(it).takeIf(File::exists)?.length() }
        val total = if (pdfBytes != null && pdfBytes > 0L) {
          pdfBytes
        } else {
          pageDao.getPages(doc.id).sumOf { page ->
            val activePath = page.processedPath?.takeIf { File(it).exists() } ?: page.originalPath
            File(activePath).takeIf(File::exists)?.length() ?: 0L
          }
        }
        map[doc.id] = total
      }
      map
    }

  private fun defaultScanTitle(prefix: String = "Scan"): String {
    val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date())
    return "$prefix $stamp"
  }

  /** Creates a new document from an immutable captured image file (returns documentId + pageId). */
  suspend fun createDocumentFromImageFile(
    sourceFile: File,
    sourceType: SourceType = SourceType.CAMERA,
    title: String = defaultScanTitle("Scan"),
    enhanceProfile: EnhanceProfile = EnhanceProfile.DOCUMENT,
  ): Pair<String, String> = withContext(Dispatchers.IO) {
    val now = System.currentTimeMillis()
    val docId = UUID.randomUUID().toString()
    val pageId = UUID.randomUUID().toString()

    val origFile = File(storage.originalsDir(docId), "$pageId.jpg")
    sourceFile.copyTo(origFile, overwrite = true)

    val bitmap = storage.decodeSampledBitmap(origFile.absolutePath, 3000)
    val thumbFile = File(storage.previewsDir(docId), "${pageId}_thumb.jpg")
    if (bitmap != null) {
      val thumb = scaleToMax(bitmap, 420)
      storage.saveBitmapJpeg(thumb, thumbFile, 84)
      if (thumb !== bitmap) thumb.recycle()
    }
    val hash = storage.sha256Of(origFile)

    docDao.upsertDocument(
      DocumentEntity(
        id = docId,
        title = title,
        createdAt = now,
        updatedAt = now,
        sourceType = sourceType.name,
        mimeType = "image/jpeg",
        pageCount = 1,
        coverThumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
      )
    )
    pageDao.upsertPage(
      PageEntity(
        id = pageId,
        documentId = docId,
        position = 0,
        widthPx = bitmap?.width ?: 0,
        heightPx = bitmap?.height ?: 0,
        originalPath = origFile.absolutePath,
        processedPath = null,
        thumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
        filterType = FilterType.ORIGINAL.name,
        enhanceProfile = enhanceProfile.name,
        createdAt = now,
      )
    )
    bitmap?.recycle()
    assetDao.upsertAsset(
      AssetEntity(
        id = UUID.randomUUID().toString(),
        documentId = docId,
        relativePath = "documents/$docId/originals/$pageId.jpg",
        mimeType = "image/jpeg",
        byteSize = origFile.length(),
        sha256 = hash,
        role = "ORIGINAL_PAGE",
        createdAt = now,
      )
    )
    docId to pageId
  }

  /** Imports one or more image URIs via zero-permission Android Photo Picker into a single document. */
  suspend fun importImagesAsDocument(uris: List<Uri>, title: String = defaultScanTitle("Import")): String =
    withContext(Dispatchers.IO) {
      require(uris.isNotEmpty()) { "No images selected" }
      val now = System.currentTimeMillis()
      val docId = UUID.randomUUID().toString()
      var coverThumb: String? = null

      docDao.upsertDocument(
        DocumentEntity(
          id = docId,
          title = title,
          createdAt = now,
          updatedAt = now,
          sourceType = SourceType.IMAGE_IMPORT.name,
          mimeType = "image/jpeg",
          pageCount = uris.size,
          coverThumbnailPath = null,
        )
      )

      uris.forEachIndexed { idx, uri ->
        val pageId = UUID.randomUUID().toString()
        val origFile = File(storage.originalsDir(docId), "$pageId.jpg")
        storage.copyUriToFile(uri, origFile)
        val bitmap = storage.decodeSampledBitmap(origFile.absolutePath, 3000)
        val thumbFile = File(storage.previewsDir(docId), "${pageId}_thumb.jpg")
        if (bitmap != null) {
          val thumb = scaleToMax(bitmap, 420)
          storage.saveBitmapJpeg(thumb, thumbFile, 84)
          if (thumb !== bitmap) thumb.recycle()
        }
        if (idx == 0 && thumbFile.exists()) coverThumb = thumbFile.absolutePath
        pageDao.upsertPage(
          PageEntity(
            id = pageId,
            documentId = docId,
            position = idx,
            widthPx = bitmap?.width ?: 0,
            heightPx = bitmap?.height ?: 0,
            originalPath = origFile.absolutePath,
            processedPath = null,
            thumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
            filterType = FilterType.ORIGINAL.name,
            enhanceProfile = EnhanceProfile.DOCUMENT.name,
            createdAt = now + idx,
          )
        )
        bitmap?.recycle()
        assetDao.upsertAsset(
          AssetEntity(
            id = UUID.randomUUID().toString(),
            documentId = docId,
            relativePath = "documents/$docId/originals/$pageId.jpg",
            mimeType = "image/jpeg",
            byteSize = origFile.length(),
            sha256 = storage.sha256Of(origFile),
            role = "ORIGINAL_PAGE",
            createdAt = now,
          )
        )
      }
      docDao.getDocumentById(docId)?.let {
        docDao.updateDocument(it.copy(coverThumbnailPath = coverThumb, updatedAt = System.currentTimeMillis()))
      }
      docId
    }

  /** Imports a PDF via SAF without rasterizing it just to view or store (immutable original kept). */
  suspend fun importPdfDocument(uri: Uri, displayName: String, pageCount: Int, thumbBitmap: Bitmap?): String =
    withContext(Dispatchers.IO) {
      val now = System.currentTimeMillis()
      val docId = UUID.randomUUID().toString()
      val pdfFile = File(storage.originalsDir(docId), "source.pdf")
      storage.copyUriToFile(uri, pdfFile)
      val thumbFile = File(storage.previewsDir(docId), "cover_thumb.jpg")
      if (thumbBitmap != null) {
        storage.saveBitmapJpeg(thumbBitmap, thumbFile, 82)
      }
      docDao.upsertDocument(
        DocumentEntity(
          id = docId,
          title = displayName.removeSuffix(".pdf").removeSuffix(".PDF").ifBlank { defaultScanTitle("PDF") },
          createdAt = now,
          updatedAt = now,
          sourceType = SourceType.PDF_IMPORT.name,
          mimeType = "application/pdf",
          pageCount = pageCount,
          coverThumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
          originalPdfPath = pdfFile.absolutePath,
        )
      )
      assetDao.upsertAsset(
        AssetEntity(
          id = UUID.randomUUID().toString(),
          documentId = docId,
          relativePath = "documents/$docId/originals/source.pdf",
          mimeType = "application/pdf",
          byteSize = pdfFile.length(),
          sha256 = storage.sha256Of(pdfFile),
          role = "ORIGINAL_PDF",
          createdAt = now,
        )
      )
      docId
    }

  suspend fun saveProcessedPage(
    pageId: String,
    bitmap: Bitmap,
    filterType: FilterType,
    profile: EnhanceProfile,
    cropJson: String? = null,
    adjustmentsJson: String? = null,
  ) = withContext(Dispatchers.IO) {
    val page = pageDao.getPageById(pageId) ?: return@withContext
    val outFile = File(storage.processedDir(page.documentId), "${pageId}_proc.jpg")
    storage.saveBitmapJpeg(bitmap, outFile, 97)
    val thumbFile = File(storage.previewsDir(page.documentId), "${pageId}_thumb.jpg")
    val thumb = scaleToMax(bitmap, 420)
    storage.saveBitmapJpeg(thumb, thumbFile, 82)
    if (thumb !== bitmap) thumb.recycle()

    val updated = page.copy(
      processedPath = outFile.absolutePath,
      thumbnailPath = thumbFile.absolutePath,
      widthPx = bitmap.width,
      heightPx = bitmap.height,
      filterType = filterType.name,
      enhanceProfile = profile.name,
      adjustmentsJson = adjustmentsJson ?: page.adjustmentsJson,
      cropJson = cropJson ?: page.cropJson,
    )
    pageDao.upsertPage(updated)
    val doc = docDao.getDocumentById(page.documentId)
    if (doc != null) {
      val cover = if (page.position == 0) thumbFile.absolutePath else doc.coverThumbnailPath
      docDao.updateDocument(doc.copy(coverThumbnailPath = cover, updatedAt = System.currentTimeMillis()))
    }
  }

  suspend fun addPageFromFile(documentId: String, imageFile: File) = withContext(Dispatchers.IO) {
    val existing = pageDao.getPages(documentId)
    val pageId = UUID.randomUUID().toString()
    val origFile = File(storage.originalsDir(documentId), "$pageId.jpg")
    imageFile.copyTo(origFile, overwrite = true)
    val bitmap = storage.decodeSampledBitmap(origFile.absolutePath, 2200)
    val thumbFile = File(storage.previewsDir(documentId), "${pageId}_thumb.jpg")
    if (bitmap != null) {
      val thumb = scaleToMax(bitmap, 420)
      storage.saveBitmapJpeg(thumb, thumbFile, 82)
      if (thumb !== bitmap) thumb.recycle()
    }
    pageDao.upsertPage(
      PageEntity(
        id = pageId,
        documentId = documentId,
        position = existing.size,
        widthPx = bitmap?.width ?: 0,
        heightPx = bitmap?.height ?: 0,
        originalPath = origFile.absolutePath,
        processedPath = null,
        thumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() },
        createdAt = System.currentTimeMillis(),
      )
    )
    bitmap?.recycle()
    docDao.getDocumentById(documentId)?.let {
      docDao.updateDocument(it.copy(pageCount = existing.size + 1, updatedAt = System.currentTimeMillis()))
    }
  }

  suspend fun rotatePage(pageId: String, deltaDegrees: Int) = withContext(Dispatchers.IO) {
    val page = pageDao.getPageById(pageId) ?: return@withContext
    val newRot = ((page.rotationDegrees + deltaDegrees) % 360 + 360) % 360
    pageDao.upsertPage(page.copy(rotationDegrees = newRot))
    docDao.getDocumentById(page.documentId)?.let {
      docDao.updateDocument(it.copy(updatedAt = System.currentTimeMillis()))
    }
  }

  suspend fun movePage(documentId: String, pageId: String, direction: Int) = withContext(Dispatchers.IO) {
    val pages = pageDao.getPages(documentId).toMutableList()
    val idx = pages.indexOfFirst { it.id == pageId }
    val target = idx + direction
    if (idx < 0 || target !in pages.indices) return@withContext
    val item = pages.removeAt(idx)
    pages.add(target, item)
    val reindexed = pages.mapIndexed { i, p -> p.copy(position = i) }
    pageDao.upsertPages(reindexed)
    docDao.getDocumentById(documentId)?.let {
      docDao.updateDocument(
        it.copy(
          coverThumbnailPath = reindexed.firstOrNull()?.thumbnailPath ?: it.coverThumbnailPath,
          updatedAt = System.currentTimeMillis(),
        )
      )
    }
  }

  suspend fun deletePage(pageId: String) = withContext(Dispatchers.IO) {
    val page = pageDao.getPageById(pageId) ?: return@withContext
    pageDao.deletePageById(pageId)
    val remaining = pageDao.getPages(page.documentId).mapIndexed { i, p -> p.copy(position = i) }
    pageDao.upsertPages(remaining)
    docDao.getDocumentById(page.documentId)?.let {
      docDao.updateDocument(
        it.copy(
          pageCount = remaining.size,
          coverThumbnailPath = remaining.firstOrNull()?.thumbnailPath,
          updatedAt = System.currentTimeMillis(),
        )
      )
    }
  }

  suspend fun updatePageAnnotations(pageId: String, annotationsJson: String) = withContext(Dispatchers.IO) {
    val page = pageDao.getPageById(pageId) ?: return@withContext
    pageDao.upsertPage(page.copy(annotationsJson = annotationsJson))
    docDao.getDocumentById(page.documentId)?.let {
      docDao.updateDocument(it.copy(updatedAt = System.currentTimeMillis()))
    }
  }

  suspend fun updatePageOcrTranscript(pageId: String, transcript: String) = withContext(Dispatchers.IO) {
    val page = pageDao.getPageById(pageId) ?: return@withContext
    pageDao.upsertPage(page.copy(ocrTranscript = transcript))
    docDao.getDocumentById(page.documentId)?.let {
      docDao.updateDocument(it.copy(updatedAt = System.currentTimeMillis()))
    }
  }

  suspend fun renameDocument(documentId: String, newTitle: String) = withContext(Dispatchers.IO) {
    val clean = newTitle.trim().take(80)
    if (clean.isEmpty()) return@withContext
    docDao.getDocumentById(documentId)?.let {
      docDao.updateDocument(it.copy(title = clean, updatedAt = System.currentTimeMillis()))
    }
  }

  suspend fun toggleFavorite(documentId: String) = withContext(Dispatchers.IO) {
    docDao.getDocumentById(documentId)?.let {
      docDao.updateDocument(it.copy(isFavorite = !it.isFavorite))
    }
  }

  suspend fun deleteDocument(documentId: String) = withContext(Dispatchers.IO) {
    docDao.deleteDocumentById(documentId)
    assetDao.deleteByDocumentId(documentId)
    storage.deleteDocumentFiles(documentId)
  }

  // --- Durable ID Card Session (Front always saved before Back capture) ---

  suspend fun getOrCreateActiveIdSession(): IdCardSessionEntity = withContext(Dispatchers.IO) {
    idDao.getLatestSession() ?: IdCardSessionEntity(
      id = UUID.randomUUID().toString(),
      label = defaultScanTitle("ID Card"),
      profileType = CardProfileType.ID1.name,
      customWidthMm = IdCardSpec.ID1_WIDTH_MM,
      customHeightMm = IdCardSpec.ID1_HEIGHT_MM,
      customCornerRadiusMm = IdCardSpec.ID1_CORNER_RADIUS_MM,
      layout = IdCardLayout.ONE_PAGE.name,
      createdAt = System.currentTimeMillis(),
      updatedAt = System.currentTimeMillis(),
    ).also { idDao.upsertSession(it) }
  }

  suspend fun saveIdCardFace(
    sessionId: String,
    isFront: Boolean,
    sourceFile: File,
    rectifiedBitmap: Bitmap?,
  ): IdCardSessionEntity = withContext(Dispatchers.IO) {
    val session = idDao.getSessionById(sessionId) ?: getOrCreateActiveIdSession()
    val dir = storage.idSessionDir(session.id)
    val side = if (isFront) "front" else "back"
    val orig = File(dir, "${side}_orig.jpg")
    if (sourceFile.canonicalPath != orig.canonicalPath) {
      sourceFile.copyTo(orig, overwrite = true)
    }
    val rect = File(dir, "${side}_rect.jpg")
    if (rectifiedBitmap != null) {
      storage.saveBitmapJpeg(rectifiedBitmap, rect, 98)
    } else if (!rect.exists() && orig.exists()) {
      orig.copyTo(rect, overwrite = true)
    }
    val updated = if (isFront) {
      session.copy(
        frontOriginalPath = orig.absolutePath,
        frontRectifiedPath = rect.absolutePath,
        updatedAt = System.currentTimeMillis(),
      )
    } else {
      session.copy(
        backOriginalPath = orig.absolutePath,
        backRectifiedPath = rect.absolutePath,
        updatedAt = System.currentTimeMillis(),
      )
    }
    idDao.upsertSession(updated)
    updated
  }

  suspend fun updateIdSessionSettings(
    sessionId: String,
    profileType: CardProfileType,
    layout: IdCardLayout,
    customWidthMm: Double,
    customHeightMm: Double,
    customRadiusMm: Double,
  ): IdCardSessionEntity = withContext(Dispatchers.IO) {
    val session = idDao.getSessionById(sessionId) ?: getOrCreateActiveIdSession()
    val w = if (profileType == CardProfileType.ID1) IdCardSpec.ID1_WIDTH_MM else customWidthMm.coerceIn(20.0, 200.0)
    val h = if (profileType == CardProfileType.ID1) IdCardSpec.ID1_HEIGHT_MM else customHeightMm.coerceIn(20.0, 280.0)
    val r = if (profileType == CardProfileType.ID1) IdCardSpec.ID1_CORNER_RADIUS_MM else customRadiusMm.coerceIn(0.0, minOf(w, h) / 4.0)
    val updated = session.copy(
      profileType = profileType.name,
      layout = layout.name,
      customWidthMm = w,
      customHeightMm = h,
      customCornerRadiusMm = r,
      updatedAt = System.currentTimeMillis(),
    )
    idDao.upsertSession(updated)
    updated
  }

  suspend fun deleteIdSessionAndTempFiles(sessionId: String) = withContext(Dispatchers.IO) {
    idDao.deleteSession(sessionId)
    storage.deleteIdSessionFiles(sessionId)
    storage.cleanupTempCaches()
  }

  suspend fun beginFreshIdCardSession(): IdCardSessionEntity = withContext(Dispatchers.IO) {
    idDao.deleteAllSessions()
    storage.clearAllIdSessionFiles()
    storage.cleanupTempCaches()
    val now = System.currentTimeMillis()
    val fresh = IdCardSessionEntity(
      id = UUID.randomUUID().toString(),
      label = defaultScanTitle("ID Card"),
      profileType = CardProfileType.ID1.name,
      customWidthMm = IdCardSpec.ID1_WIDTH_MM,
      customHeightMm = IdCardSpec.ID1_HEIGHT_MM,
      customCornerRadiusMm = IdCardSpec.ID1_CORNER_RADIUS_MM,
      layout = IdCardLayout.ONE_PAGE.name,
      createdAt = now,
      updatedAt = now,
    )
    idDao.upsertSession(fresh)
    fresh
  }

  suspend fun resetIdCardSession(previousSessionId: String? = null): IdCardSessionEntity =
    beginFreshIdCardSession()

  suspend fun recordExportJob(
    sourceDocId: String?,
    operation: String,
    state: String,
    outputPath: String? = null,
    errorMessage: String? = null,
  ) {
    val now = System.currentTimeMillis()
    jobDao.upsertJob(
      ExportJobEntity(
        id = UUID.randomUUID().toString(),
        sourceDocumentId = sourceDocId,
        operation = operation,
        state = state,
        tempPath = null,
        outputPath = outputPath,
        errorMessage = errorMessage,
        createdAt = now,
        updatedAt = now,
      )
    )
  }

  fun scaleToMax(bitmap: Bitmap, maxDim: Int): Bitmap {
    val largest = maxOf(bitmap.width, bitmap.height)
    if (largest <= maxDim) return bitmap
    val scale = maxDim.toFloat() / largest.toFloat()
    val targetW = (bitmap.width * scale).toInt().coerceAtLeast(1)
    val targetH = (bitmap.height * scale).toInt().coerceAtLeast(1)
    return Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
  }
}
