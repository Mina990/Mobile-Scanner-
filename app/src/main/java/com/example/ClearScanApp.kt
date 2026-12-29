package com.example

import android.app.Application
import android.util.Log
import com.example.core.data.AppDatabase
import com.example.core.repository.DocumentRepository
import com.example.core.storage.StorageManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.opencv.android.OpenCVLoader

class AppContainer(application: Application) {
  val database: AppDatabase = AppDatabase.getInstance(application)
  val storageManager: StorageManager = StorageManager(application)
  val repository: DocumentRepository = DocumentRepository(application, database, storageManager)
}

class ClearScanApp : Application() {
  lateinit var container: AppContainer
    private set

  @Volatile
  var isOpenCvReady: Boolean = false
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    // Initialize bundled OpenCV 4.13.0 native library
    isOpenCvReady = runCatching {
      OpenCVLoader.initLocal()
    }.onFailure {
      Log.w("ClearScanApp", "OpenCV initLocal failed: ${it.message}")
    }.getOrDefault(false)

    // Initialize PdfBox-Android 2.0.27.0 resource loader (PRD Section 10.2)
    runCatching {
      PDFBoxResourceLoader.init(applicationContext)
    }.onFailure {
      Log.w("ClearScanApp", "PDFBoxResourceLoader init failed: ${it.message}")
    }

    container = AppContainer(this)
    appScope.launch {
      container.repository.runStartupRecovery()
    }
  }
}
