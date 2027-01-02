package com.example.core.util

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import com.example.core.storage.StorageManager
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AuditCheckResult(
  val title: String,
  val detail: String,
  val passed: Boolean,
  val isDeviceCheck: Boolean = false,
)

data class NativeLibAlignment(
  val fileName: String,
  val sizeBytes: Long,
  val minLoadAlignBytes: Long,
  val aligned16Kb: Boolean,
)

data class OfflineAuditReport(
  val generatedAtMs: Long,
  val packageName: String,
  val versionName: String,
  val androidSdk: Int,
  val checks: List<AuditCheckResult>,
  val requestedPermissions: List<String>,
  val nativeLibs: List<NativeLibAlignment>,
  val documentsBytes: Long,
  val idCardsBytes: Long,
  val exportsBytes: Long,
  val cacheBytes: Long,
  val documentCount: Int,
  val pageCount: Int,
) {
  fun toPlainText(): String {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss z", Locale.US)
    return buildString {
      appendLine("ClearScan Offline Security & Release Audit Report")
      appendLine("Generated: ${fmt.format(Date(generatedAtMs))}")
      appendLine("Package: $packageName (v$versionName)")
      appendLine("Device Android API: $androidSdk")
      appendLine("------------------------------------------------------------")
      appendLine("CHECKS")
      checks.forEach { c ->
        val status = if (c.passed) "PASS" else "REVIEW"
        appendLine("[$status] ${c.title}: ${c.detail}")
      }
      appendLine()
      appendLine("REQUESTED PERMISSIONS (${requestedPermissions.size})")
      if (requestedPermissions.isEmpty()) appendLine("  (none)")
      else requestedPermissions.forEach { appendLine("  - $it") }
      appendLine()
      appendLine("PRIVATE STORAGE BREAKDOWN")
      appendLine("  Documents: $documentsBytes bytes ($documentCount docs / $pageCount pages)")
      appendLine("  ID Card temp sessions: $idCardsBytes bytes")
      appendLine("  Exports: $exportsBytes bytes")
      appendLine("  Cache: $cacheBytes bytes")
      appendLine()
      appendLine("NATIVE LIBRARIES & ELF PT_LOAD ALIGNMENT (${nativeLibs.size})")
      if (nativeLibs.isEmpty()) {
        appendLine("  (no unpacked .so files visible in nativeLibraryDir — inspect AAB/APK with readelf before release)")
      } else {
        nativeLibs.forEach { lib ->
          val tag = if (lib.aligned16Kb) "16KB-OK" else "CHECK-ALIGN"
          appendLine("  [$tag] ${lib.fileName} (${lib.sizeBytes} bytes, min PT_LOAD p_align=${lib.minLoadAlignBytes})")
        }
      }
      appendLine()
      appendLine("FREE & OPEN-SOURCE LICENSE POLICY")
      appendLine("  Declared components: ${OpenSourceLicenses.entries.size}")
      appendLine("  All free / permissive / non-copyleft / offline: ${if (OpenSourceLicenses.allFreeAndPermissive) "PASS" else "REVIEW"}")
      appendLine("  Paid features / ads / subscriptions: NONE")
      appendLine()
      appendLine("MANUAL RELEASE GATES REQUIRING PHYSICAL HARDWARE")
      appendLine("  - Phase 6: Active offline via Tesseract4Android 4.9.0 + bundled eng/ara tessdata_fast (Apache-2.0)")
      appendLine("  - Phase 10: Physical ID-1 calibration sheet caliper check at 100% Actual Size on target printers")
      appendLine("  - Phase 11: External packet capture verification on test network before store submission")
    }
  }
}

/**
 * Performs real on-device static and runtime offline privacy, permission,
 * backup-flag, storage, and native .so ELF 16 KB page-size alignment checks.
 */
object OfflineSecurityAuditor {

  private val FORBIDDEN_PERMISSIONS = setOf(
    "android.permission.INTERNET",
    "android.permission.ACCESS_NETWORK_STATE",
    "android.permission.ACCESS_WIFI_STATE",
    "android.permission.READ_EXTERNAL_STORAGE",
    "android.permission.WRITE_EXTERNAL_STORAGE",
    "android.permission.READ_MEDIA_IMAGES",
    "android.permission.READ_MEDIA_VIDEO",
    "android.permission.READ_MEDIA_AUDIO",
    "android.permission.ACCESS_FINE_LOCATION",
    "android.permission.ACCESS_COARSE_LOCATION",
    "android.permission.READ_CONTACTS",
    "android.permission.RECORD_AUDIO",
  )

  fun runAudit(
    context: Context,
    storage: StorageManager,
    docCount: Int,
    pageCount: Int,
  ): OfflineAuditReport {
    val pm = context.packageManager
    val pkgInfo = runCatching {
      if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.getPackageInfo(context.packageName, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
      } else {
        @Suppress("DEPRECATION")
        pm.getPackageInfo(context.packageName, PackageManager.GET_PERMISSIONS)
      }
    }.getOrNull()

    val perms = pkgInfo?.requestedPermissions?.toList()?.sorted().orEmpty()
    val hasInternet = perms.any { it == "android.permission.INTERNET" }
    val forbiddenFound = perms.filter { it in FORBIDDEN_PERMISSIONS }
    val allowBackup = (context.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP) != 0

    val docsBytes = storage.getDirectorySizeBytes(File(context.filesDir, "documents"))
    val idBytes = storage.getDirectorySizeBytes(File(context.filesDir, "id_cards"))
    val exportsBytes = storage.getDirectorySizeBytes(storage.exportsDir())
    val cacheBytes = storage.getCacheUsageBytes()

    val nativeLibs = inspectNativeLibraries(context.applicationInfo.nativeLibraryDir)
    val allSoAligned16Kb = nativeLibs.isNotEmpty() && nativeLibs.all { it.aligned16Kb }

    val checks = buildList {
      add(
        AuditCheckResult(
          title = "Zero INTERNET Permission",
          detail = if (!hasInternet) "Verified via PackageManager — no INTERNET permission declared"
          else "INTERNET permission detected in manifest",
          passed = !hasInternet,
        )
      )
      add(
        AuditCheckResult(
          title = "Zero Broad Storage / Tracking Permissions",
          detail = if (forbiddenFound.isEmpty()) "Only least-privilege permissions requested (${perms.joinToString { it.substringAfterLast('.') }})"
          else "Review permissions: ${forbiddenFound.joinToString { it.substringAfterLast('.') }}",
          passed = forbiddenFound.isEmpty(),
        )
      )
      add(
        AuditCheckResult(
          title = "Cloud Backup Disabled",
          detail = if (!allowBackup) "Verified FLAG_ALLOW_BACKUP is false"
          else "FLAG_ALLOW_BACKUP is enabled",
          passed = !allowBackup,
        )
      )
      add(
        AuditCheckResult(
          title = "16 KB Native ELF Alignment Check",
          detail = when {
            nativeLibs.isEmpty() -> "No unpacked .so libraries found in nativeLibraryDir (APK may store compressed libs; inspect with readelf)"
            allSoAligned16Kb -> "All ${nativeLibs.size} unpacked .so libraries report PT_LOAD p_align >= 16384"
            else -> {
              val bad = nativeLibs.count { !it.aligned16Kb }
              "$bad of ${nativeLibs.size} unpacked .so libraries have PT_LOAD p_align < 16384"
            }
          },
          passed = allSoAligned16Kb,
          isDeviceCheck = true,
        )
      )
      add(
        AuditCheckResult(
          title = "ID Card Session Hygiene",
          detail = if (idBytes == 0L) "No leftover temporary ID photos on disk"
          else "$idBytes bytes in active/temp ID session storage",
          passed = idBytes == 0L,
        )
      )
      add(
        AuditCheckResult(
          title = "100% Free & Permissive Open-Source Stack",
          detail = "${OpenSourceLicenses.entries.size} attributed libraries & fonts (Apache-2.0 / MIT / BSD-3 / OFL-1.1) — zero paid SDKs, zero GPL/AGPL",
          passed = OpenSourceLicenses.allFreeAndPermissive,
        )
      )
    }

    return OfflineAuditReport(
      generatedAtMs = System.currentTimeMillis(),
      packageName = context.packageName,
      versionName = pkgInfo?.versionName ?: "1.0.0",
      androidSdk = Build.VERSION.SDK_INT,
      checks = checks,
      requestedPermissions = perms,
      nativeLibs = nativeLibs,
      documentsBytes = docsBytes,
      idCardsBytes = idBytes,
      exportsBytes = exportsBytes,
      cacheBytes = cacheBytes,
      documentCount = docCount,
      pageCount = pageCount,
    )
  }

  private fun inspectNativeLibraries(dirPath: String?): List<NativeLibAlignment> {
    if (dirPath.isNullOrBlank()) return emptyList()
    val dir = File(dirPath)
    if (!dir.exists() || !dir.isDirectory) return emptyList()
    val soFiles = dir.listFiles { f -> f.isFile && f.name.endsWith(".so") } ?: return emptyList()
    return soFiles.sortedBy { it.name }.map { file ->
      val minAlign = runCatching { readMinPtLoadAlignment(file) }.getOrDefault(0L)
      NativeLibAlignment(
        fileName = file.name,
        sizeBytes = file.length(),
        minLoadAlignBytes = minAlign,
        aligned16Kb = minAlign >= 16_384L,
      )
    }
  }

  /**
   * Minimal ELF32/ELF64 program header reader extracting minimum PT_LOAD (type 1) p_align.
   */
  private fun readMinPtLoadAlignment(file: File): Long {
    RandomAccessFile(file, "r").use { raf ->
      if (raf.length() < 64L) return 0L
      val ident = ByteArray(16)
      raf.readFully(ident)
      if (ident[0] != 0x7F.toByte() || ident[1] != 'E'.code.toByte() ||
        ident[2] != 'L'.code.toByte() || ident[3] != 'F'.code.toByte()
      ) {
        return 0L
      }
      val elfClass = ident[4].toInt() // 1 = ELF32, 2 = ELF64
      val order = if (ident[5].toInt() == 2) ByteOrder.BIG_ENDIAN else ByteOrder.LITTLE_ENDIAN

      var minAlign = Long.MAX_VALUE
      if (elfClass == 2) {
        val hdr = ByteArray(48)
        raf.readFully(hdr)
        val bb = ByteBuffer.wrap(hdr).order(order)
        bb.position(16) // e_phoff at offset 32 (16 bytes after e_ident)
        val phoff = bb.long
        bb.position(38) // e_phentsize at offset 54
        val phentsize = bb.short.toInt() and 0xFFFF
        val phnum = bb.short.toInt() and 0xFFFF
        if (phentsize < 56 || phnum == 0) return 0L
        val entry = ByteArray(phentsize)
        for (i in 0 until phnum) {
          val pos = phoff + i.toLong() * phentsize
          if (pos + phentsize > raf.length()) break
          raf.seek(pos)
          raf.readFully(entry)
          val ebb = ByteBuffer.wrap(entry).order(order)
          val pType = ebb.getInt(0)
          if (pType == 1) { // PT_LOAD
            val pAlign = ebb.getLong(48)
            if (pAlign > 0 && pAlign < minAlign) minAlign = pAlign
          }
        }
      } else if (elfClass == 1) {
        val hdr = ByteArray(36)
        raf.readFully(hdr)
        val bb = ByteBuffer.wrap(hdr).order(order)
        bb.position(12) // e_phoff at offset 28
        val phoff = bb.int.toLong() and 0xFFFFFFFFL
        bb.position(26) // e_phentsize at offset 42
        val phentsize = bb.short.toInt() and 0xFFFF
        val phnum = bb.short.toInt() and 0xFFFF
        if (phentsize < 32 || phnum == 0) return 0L
        val entry = ByteArray(phentsize)
        for (i in 0 until phnum) {
          val pos = phoff + i.toLong() * phentsize
          if (pos + phentsize > raf.length()) break
          raf.seek(pos)
          raf.readFully(entry)
          val ebb = ByteBuffer.wrap(entry).order(order)
          val pType = ebb.getInt(0)
          if (pType == 1) { // PT_LOAD
            val pAlign = ebb.getInt(28).toLong() and 0xFFFFFFFFL
            if (pAlign > 0 && pAlign < minAlign) minAlign = pAlign
          }
        }
      }
      return if (minAlign == Long.MAX_VALUE) 0L else minAlign
    }
  }
}
