package com.example.core.storage

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.provider.DocumentsContract
import android.util.Log
import androidx.core.content.FileProvider
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "clearscan_prefs")

/**
 * Manages strictly private app storage, SHA-256 asset hashing, atomic temp-to-final promotion,
 * scoped temporary URI sharing, and startup recovery cleanup.
 */
class StorageManager(private val context: Context) {

  private val docsRoot: File get() = File(context.filesDir, "documents").apply { mkdirs() }
  private val idCardsRoot: File get() = File(context.filesDir, "id_cards").apply { mkdirs() }
  private val signaturesRoot: File get() = File(context.filesDir, "signatures").apply { mkdirs() }
  private val exportsRoot: File get() = File(context.filesDir, "exports").apply { mkdirs() }
  private val jobsCacheRoot: File get() = File(context.cacheDir, "jobs").apply { mkdirs() }
  private val sharedCacheRoot: File get() = File(context.cacheDir, "shared").apply { mkdirs() }

  private val keyAutoDetect = booleanPreferencesKey("auto_detect_enabled")
  private val keyDarkTheme = booleanPreferencesKey("dark_theme_enabled")

  val autoDetectFlow: Flow<Boolean> = context.dataStore.data.map { it[keyAutoDetect] ?: true }
  val darkThemeFlow: Flow<Boolean> = context.dataStore.data.map { it[keyDarkTheme] ?: true }

  suspend fun setAutoDetect(enabled: Boolean) {
    context.dataStore.edit { it[keyAutoDetect] = enabled }
  }

  suspend fun setDarkTheme(enabled: Boolean) {
    context.dataStore.edit { it[keyDarkTheme] = enabled }
  }

  fun documentDir(documentId: String): File = File(docsRoot, documentId).apply { mkdirs() }
  fun originalsDir(documentId: String): File = File(documentDir(documentId), "originals").apply { mkdirs() }
  fun processedDir(documentId: String): File = File(documentDir(documentId), "processed").apply { mkdirs() }
  fun previewsDir(documentId: String): File = File(documentDir(documentId), "previews").apply { mkdirs() }
  fun idSessionDir(sessionId: String): File = File(idCardsRoot, sessionId).apply { mkdirs() }
  fun signaturesDir(): File = signaturesRoot
  fun exportsDir(): File = exportsRoot

  fun createTempJobFile(prefix: String, extension: String): File {
    val file = File(jobsCacheRoot, "${prefix}_${UUID.randomUUID()}.$extension")
    file.parentFile?.mkdirs()
    return file
  }

  /** Atomic rename within same filesystem (falls back to verified copy+delete if cross-mount). */
  fun promoteTempFile(tempFile: File, targetFile: File): File {
    targetFile.parentFile?.mkdirs()
    if (targetFile.exists()) targetFile.delete()
    if (tempFile.renameTo(targetFile)) return targetFile
    tempFile.copyTo(targetFile, overwrite = true)
    tempFile.delete()
    return targetFile
  }

  suspend fun sha256Of(file: File): String = withContext(Dispatchers.IO) {
    val digest = MessageDigest.getInstance("SHA-256")
    FileInputStream(file).use { input ->
      val buf = ByteArray(16 * 1024)
      while (true) {
        val read = input.read(buf)
        if (read <= 0) break
        digest.update(buf, 0, read)
      }
    }
    digest.digest().joinToString("") { "%02x".format(it) }
  }

  suspend fun copyUriToFile(uri: Uri, destination: File): Long = withContext(Dispatchers.IO) {
    destination.parentFile?.mkdirs()
    val temp = createTempJobFile("import", "tmp")
    try {
      context.contentResolver.openInputStream(uri)?.use { input ->
        FileOutputStream(temp).use { output ->
          val total = input.copyTo(output)
          output.fd.sync()
          promoteTempFile(temp, destination)
          return@withContext total
        }
      } ?: error("Unable to open selected file stream.")
    } finally {
      if (temp.exists()) temp.delete()
    }
  }

  suspend fun saveBitmapJpeg(bitmap: Bitmap, destination: File, quality: Int = 92): Long =
    withContext(Dispatchers.IO) {
      val temp = createTempJobFile("img", "jpg")
      try {
        FileOutputStream(temp).use { out ->
          bitmap.compress(Bitmap.CompressFormat.JPEG, quality.coerceIn(40, 100), out)
          out.fd.sync()
        }
        promoteTempFile(temp, destination)
        destination.length()
      } finally {
        if (temp.exists()) temp.delete()
      }
    }

  suspend fun saveBitmapPng(bitmap: Bitmap, destination: File): Long =
    withContext(Dispatchers.IO) {
      val temp = createTempJobFile("img", "png")
      try {
        FileOutputStream(temp).use { out ->
          bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
          out.fd.sync()
        }
        promoteTempFile(temp, destination)
        destination.length()
      } finally {
        if (temp.exists()) temp.delete()
      }
    }

  suspend fun decodeSampledBitmap(path: String, maxDimension: Int = 1800): Bitmap? =
    withContext(Dispatchers.IO) {
      val file = File(path)
      if (!file.exists()) return@withContext null
      val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
      BitmapFactory.decodeFile(path, bounds)
      if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@withContext null
      var sample = 1
      val largest = maxOf(bounds.outWidth, bounds.outHeight)
      while (largest / sample > maxDimension) {
        sample *= 2
      }
      val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.ARGB_8888
      }
      val raw = BitmapFactory.decodeFile(path, opts) ?: return@withContext null
      val oriented = applyExifOrientation(path, raw)
      if (oriented.config != Bitmap.Config.ARGB_8888) {
        val copy = oriented.copy(Bitmap.Config.ARGB_8888, false)
        if (copy != null) {
          oriented.recycle()
          return@withContext copy
        }
      }
      oriented
    }

  private fun applyExifOrientation(path: String, bitmap: Bitmap): Bitmap {
    val orientation = runCatching {
      ExifInterface(path).getAttributeInt(
        ExifInterface.TAG_ORIENTATION,
        ExifInterface.ORIENTATION_NORMAL,
      )
    }.getOrDefault(ExifInterface.ORIENTATION_NORMAL)

    val matrix = Matrix()
    when (orientation) {
      ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
      ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
      ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
      ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
      ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
      ExifInterface.ORIENTATION_TRANSPOSE -> {
        matrix.postRotate(90f)
        matrix.postScale(-1f, 1f)
      }
      ExifInterface.ORIENTATION_TRANSVERSE -> {
        matrix.postRotate(270f)
        matrix.postScale(-1f, 1f)
      }
      else -> return bitmap
    }

    return runCatching {
      val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
      if (rotated !== bitmap) bitmap.recycle()
      rotated
    }.getOrDefault(bitmap)
  }

  suspend fun rotateFileInPlaceDerivative(sourcePath: String, targetFile: File, degrees: Int): Bitmap? =
    withContext(Dispatchers.IO) {
      val bitmap = decodeSampledBitmap(sourcePath, 2200) ?: return@withContext null
      val normalized = ((degrees % 360) + 360) % 360
      val result = if (normalized == 0) {
        bitmap
      } else {
        val matrix = Matrix().apply { postRotate(normalized.toFloat()) }
        Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true).also {
          if (it !== bitmap) bitmap.recycle()
        }
      }
      saveBitmapJpeg(result, targetFile, 92)
      result
    }

  /** Copies file into scoped cacheDir/shared/ and launches Android Sharesheet with temporary grant. */
  fun shareFileViaSheets(file: File, mimeType: String, title: String) {
    val safeName = file.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val tempShare = File(sharedCacheRoot, safeName)
    file.copyTo(tempShare, overwrite = true)
    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      tempShare,
    )
    val intent = Intent(Intent.ACTION_SEND).apply {
      type = mimeType
      putExtra(Intent.EXTRA_STREAM, uri)
      clipData = ClipData.newRawUri(safeName, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, title).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
  }

  /** Shares a temporary copy directly to WhatsApp if installed, falling back to Android Sharesheet. */
  fun shareFileToWhatsApp(file: File, mimeType: String, title: String) {
    val safeName = file.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val tempShare = File(sharedCacheRoot, safeName)
    file.copyTo(tempShare, overwrite = true)
    val uri = FileProvider.getUriForFile(
      context,
      "${context.packageName}.fileprovider",
      tempShare,
    )
    val waIntent = Intent(Intent.ACTION_SEND).apply {
      type = mimeType
      putExtra(Intent.EXTRA_STREAM, uri)
      clipData = ClipData.newRawUri(safeName, uri)
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      setPackage("com.whatsapp")
    }
    val resolved = context.packageManager.resolveActivity(waIntent, 0)
    if (resolved != null) {
      context.startActivity(waIntent)
    } else {
      shareFileViaSheets(file, mimeType, title)
    }
  }

  /** Copies multiple files into scoped cacheDir/shared/ and launches Android Sharesheet. */
  fun shareFilesViaSheets(files: List<File>, mimeType: String, title: String) {
    if (files.isEmpty()) return
    if (files.size == 1) {
      shareFileViaSheets(files.first(), mimeType, title)
      return
    }
    val uris = ArrayList<Uri>(files.size)
    var clip: ClipData? = null
    files.forEach { file ->
      val safeName = file.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
      val tempShare = File(sharedCacheRoot, safeName)
      file.copyTo(tempShare, overwrite = true)
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempShare)
      uris.add(uri)
      if (clip == null) clip = ClipData.newRawUri(safeName, uri)
      else clip?.addItem(ClipData.Item(uri))
    }
    val intent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      type = mimeType
      putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
      clipData = clip
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    val chooser = Intent.createChooser(intent, title).apply {
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    context.startActivity(chooser)
  }

  /** Shares multiple files directly to WhatsApp if installed, falling back to Android Sharesheet. */
  fun shareFilesToWhatsApp(files: List<File>, mimeType: String, title: String) {
    if (files.isEmpty()) return
    if (files.size == 1) {
      shareFileToWhatsApp(files.first(), mimeType, title)
      return
    }
    val uris = ArrayList<Uri>(files.size)
    var clip: ClipData? = null
    files.forEach { file ->
      val safeName = file.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
      val tempShare = File(sharedCacheRoot, safeName)
      file.copyTo(tempShare, overwrite = true)
      val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", tempShare)
      uris.add(uri)
      if (clip == null) clip = ClipData.newRawUri(safeName, uri)
      else clip?.addItem(ClipData.Item(uri))
    }
    val waIntent = Intent(Intent.ACTION_SEND_MULTIPLE).apply {
      type = mimeType
      putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
      clipData = clip
      addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      setPackage("com.whatsapp")
    }
    val resolved = context.packageManager.resolveActivity(waIntent, 0)
    if (resolved != null) {
      context.startActivity(waIntent)
    } else {
      shareFilesViaSheets(files, mimeType, title)
    }
  }

  /** Copies a local export file into a user-chosen SAF destination URI. */
  suspend fun exportFileToSaf(source: File, destinationUri: Uri): Boolean =
    withContext(Dispatchers.IO) {
      context.contentResolver.openOutputStream(destinationUri)?.use { out ->
        FileInputStream(source).use { input -> input.copyTo(out) }
        true
      } ?: false
    }

  /** Copies multiple local export files into a user-chosen SAF directory tree (OpenDocumentTree). */
  suspend fun exportFilesToSafTree(files: List<File>, treeUri: Uri, mimeType: String): Int =
    withContext(Dispatchers.IO) {
      val docId = DocumentsContract.getTreeDocumentId(treeUri)
      val parentUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
      var saved = 0
      for (file in files) {
        val created = runCatching {
          DocumentsContract.createDocument(context.contentResolver, parentUri, mimeType, file.name)
        }.getOrNull() ?: continue
        val ok = runCatching {
          context.contentResolver.openOutputStream(created)?.use { out ->
            FileInputStream(file).use { input -> input.copyTo(out) }
            true
          } ?: false
        }.getOrDefault(false)
        if (ok) saved++
      }
      saved
    }

  fun deleteDocumentFiles(documentId: String) {
    File(docsRoot, documentId).deleteRecursively()
  }

  fun deleteIdSessionFiles(sessionId: String) {
    File(idCardsRoot, sessionId).deleteRecursively()
  }

  fun clearAllIdSessionFiles() {
    idCardsRoot.listFiles()?.forEach { it.deleteRecursively() }
  }

  fun getDirectorySizeBytes(dir: File): Long {
    if (!dir.exists()) return 0L
    return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
  }

  fun getCacheUsageBytes(): Long =
    getDirectorySizeBytes(jobsCacheRoot) + getDirectorySizeBytes(sharedCacheRoot)

  fun getStorageUsageBytes(): Long =
    getDirectorySizeBytes(docsRoot) +
      getDirectorySizeBytes(idCardsRoot) +
      getDirectorySizeBytes(exportsRoot) +
      getDirectorySizeBytes(signaturesRoot)

  /** Cleans orphaned temp/shared/camera-capture files without ever deleting saved documents. */
  fun cleanupTempCaches(): Int {
    var deleted = 0
    listOf(jobsCacheRoot, sharedCacheRoot).forEach { root ->
      root.listFiles()?.forEach { child ->
        if (child.deleteRecursively()) deleted++
      }
    }
    context.cacheDir.listFiles()?.forEach { child ->
      if (child.isFile && (child.name.startsWith("capture_") || child.name.startsWith("id_import_"))) {
        if (child.delete()) deleted++
      }
    }
    Log.i("ClearScanRecovery", "Cleaned $deleted temporary cache entries")
    return deleted
  }
}
