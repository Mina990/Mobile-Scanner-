package com.example

import android.app.Application
import com.example.core.data.AppDatabase
import com.example.core.repository.DocumentRepository
import com.example.core.storage.StorageManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(application: Application) {
  val database: AppDatabase = AppDatabase.getInstance(application)
  val storageManager: StorageManager = StorageManager(application)
  val repository: DocumentRepository = DocumentRepository(application, database, storageManager)
}

class ClearScanApp : Application() {
  lateinit var container: AppContainer
    private set

  private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

  override fun onCreate() {
    super.onCreate()
    container = AppContainer(this)
    appScope.launch {
      container.repository.runStartupRecovery()
    }
  }
}
