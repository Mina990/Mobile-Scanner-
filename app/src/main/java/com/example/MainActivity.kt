package com.example

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Badge
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Security
import androidx.compose.material.icons.rounded.Badge
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.core.model.PdfInspection
import com.example.ui.components.BusyOverlay
import com.example.ui.screens.AnnotateScreen
import com.example.ui.screens.CropEditorScreen
import com.example.ui.screens.DocumentDetailScreen
import com.example.ui.screens.EnhanceScreen
import com.example.ui.screens.IdCardStudioScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.OcrExportScreen
import com.example.ui.screens.PdfInspectionDialog
import com.example.ui.screens.PrivacyAuditScreen
import com.example.ui.screens.ScanCameraScreen
import com.example.ui.screens.ToolsHubScreen
import com.example.ui.theme.ClearScanTheme
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object Routes {
  const val LIBRARY = "library"
  const val ID_CARD = "id_card"
  const val TOOLS = "tools"
  const val PRIVACY = "privacy"
  const val CAMERA = "camera/{target}"
  const val CROP = "crop/{pageId}"
  const val ENHANCE = "enhance/{pageId}"
  const val DETAIL = "detail/{docId}"
  const val ANNOTATE = "annotate/{docId}/{pageId}"
  const val OCR = "ocr/{docId}"

  fun camera(target: String) = "camera/$target"
  fun crop(pageId: String) = "crop/$pageId"
  fun enhance(pageId: String) = "enhance/$pageId"
  fun detail(docId: String) = "detail/$docId"
  fun annotate(docId: String, pageId: String) = "annotate/$docId/$pageId"
  fun ocr(docId: String) = "ocr/$docId"
}

private data class TopNavItem(
  val route: String,
  val labelRes: Int,
  val selectedIcon: ImageVector,
  val unselectedIcon: ImageVector,
  val testTag: String,
)

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge()

    val app = application as ClearScanApp
    setContent {
      val vm: MainViewModel = viewModel(factory = MainViewModel.Factory(app))
      val darkTheme by vm.darkThemeEnabled.collectAsStateWithLifecycle()

      ClearScanTheme(darkTheme = darkTheme) {
        ClearScanRoot(viewModel = vm)
      }
    }
  }
}

@Composable
private fun ClearScanRoot(viewModel: MainViewModel) {
  val navController = rememberNavController()
  val context = LocalContext.current
  val scope = rememberCoroutineScope()
  val snackbarHostState = remember { SnackbarHostState() }

  val documents by viewModel.documents.collectAsStateWithLifecycle()
  val docCount by viewModel.documentCount.collectAsStateWithLifecycle()
  val totalPages by viewModel.totalPageCount.collectAsStateWithLifecycle()
  val activeIdSession by viewModel.activeIdSession.collectAsStateWithLifecycle()
  val recentJobs by viewModel.recentJobs.collectAsStateWithLifecycle()
  val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
  val autoDetect by viewModel.autoDetectEnabled.collectAsStateWithLifecycle()
  val darkTheme by viewModel.darkThemeEnabled.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
  val busyLabel by viewModel.busyLabel.collectAsStateWithLifecycle()

  var inspectionDialogData by remember { mutableStateOf<PdfInspection?>(null) }
  var pendingIdImportSide by remember { mutableStateOf<Boolean?>(null) }

  // Event Snackbar listener
  LaunchedEffect(Unit) {
    viewModel.events.collect { event ->
      snackbarHostState.showSnackbar(event.message)
    }
  }

  // Zero-permission Photo Picker for importing document images
  val importImagesLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
  ) { uris: List<Uri> ->
    if (uris.isNotEmpty()) {
      viewModel.importImages(uris) { docId ->
        navController.navigate(Routes.detail(docId))
      }
    }
  }

  // Single image picker for ID Card Front/Back import fallback
  val importIdFaceLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri: Uri? ->
    val isFront = pendingIdImportSide
    pendingIdImportSide = null
    if (uri != null && isFront != null) {
      scope.launch {
        val temp = withContext(Dispatchers.IO) {
          val f = viewModel.repository.storage.createTempJobFile("id_import", "jpg")
          viewModel.repository.storage.copyUriToFile(uri, f)
          f
        }
        viewModel.saveIdCardFace(isFront = isFront, imageFile = temp, quad = null)
      }
    }
  }

  // SAF launcher for importing PDFs into library
  val importPdfLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      viewModel.importPdf(context, uri) { docId ->
        navController.navigate(Routes.detail(docId))
      }
    }
  }

  // SAF launcher for inspecting an external PDF without importing it
  val inspectPdfLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      viewModel.inspectPdfUri(context, uri) { inspection ->
        inspectionDialogData = inspection
      }
    }
  }

  val topItems = remember {
    listOf(
      TopNavItem(Routes.LIBRARY, R.string.nav_library, Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_library"),
      TopNavItem(Routes.ID_CARD, R.string.nav_id_card, Icons.Rounded.Badge, Icons.Outlined.Badge, "nav_id_card"),
      TopNavItem(Routes.TOOLS, R.string.nav_tools, Icons.Rounded.Build, Icons.Outlined.Build, "nav_tools"),
    )
  }

  val navBackStack by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStack?.destination?.route
  val showChrome = currentRoute == Routes.LIBRARY || currentRoute == Routes.ID_CARD || currentRoute == Routes.TOOLS

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Row(modifier = Modifier.fillMaxSize()) {
      if (useRail && showChrome) {
        NavigationRail(
          containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
          modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
        ) {
          Spacer(modifier = Modifier.weight(1f))
          topItems.forEach { item ->
            val selected = currentRoute == item.route
            NavigationRailItem(
              selected = selected,
              onClick = {
                if (!selected) {
                  navController.navigate(item.route) {
                    popUpTo(Routes.LIBRARY) { saveState = true }
                    launchSingleTop = true
                    restoreState = true
                  }
                }
              },
              icon = {
                Icon(
                  imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                  contentDescription = stringResource(item.labelRes),
                )
              },
              label = { Text(stringResource(item.labelRes)) },
              modifier = Modifier.testTag("${item.testTag}_rail"),
            )
          }
          Spacer(modifier = Modifier.weight(1f))
          NavigationRailItem(
            selected = false,
            onClick = { navController.navigate(Routes.PRIVACY) },
            icon = { Icon(Icons.Outlined.Security, contentDescription = "Privacy Center") },
            label = { Text("Privacy") },
            modifier = Modifier.testTag("nav_privacy_rail"),
          )
        }
      }

      Scaffold(
        modifier = Modifier.weight(1f),
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
          if (!useRail && showChrome) {
            NavigationBar(
              containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
              windowInsets = WindowInsets.navigationBars,
            ) {
              topItems.forEach { item ->
                val selected = currentRoute == item.route
                NavigationBarItem(
                  selected = selected,
                  onClick = {
                    if (!selected) {
                      navController.navigate(item.route) {
                        popUpTo(Routes.LIBRARY) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                      }
                    }
                  },
                  icon = {
                    Icon(
                      imageVector = if (selected) item.selectedIcon else item.unselectedIcon,
                      contentDescription = stringResource(item.labelRes),
                    )
                  },
                  label = { Text(stringResource(item.labelRes)) },
                  modifier = Modifier.testTag(item.testTag),
                )
              }
            }
          }
        },
      ) { innerPadding ->
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(innerPadding),
          contentAlignment = Alignment.TopCenter,
        ) {
          NavHost(
            navController = navController,
            startDestination = Routes.LIBRARY,
            modifier = Modifier.fillMaxSize(),
          ) {
            composable(Routes.LIBRARY) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LibraryScreen(
                  documents = documents,
                  docCount = docCount,
                  totalPageCount = totalPages,
                  onScanClick = { navController.navigate(Routes.camera("scan")) },
                  onImportImagesClick = {
                    importImagesLauncher.launch(
                      PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                  },
                  onImportPdfClick = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                  onIdCardClick = {
                    navController.navigate(Routes.ID_CARD) {
                      popUpTo(Routes.LIBRARY) { saveState = true }
                      launchSingleTop = true
                      restoreState = true
                    }
                  },
                  onDocumentClick = { docId -> navController.navigate(Routes.detail(docId)) },
                  onToggleFavorite = viewModel::toggleFavorite,
                  onDeleteDocument = { viewModel.deleteDocument(it) },
                  onPrivacyClick = { navController.navigate(Routes.PRIVACY) },
                  modifier = Modifier.widthIn(max = 840.dp),
                )
              }
            }

            composable(Routes.ID_CARD) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                IdCardStudioScreen(
                  session = activeIdSession,
                  onCaptureFront = { navController.navigate(Routes.camera("id_front")) },
                  onCaptureBack = { navController.navigate(Routes.camera("id_back")) },
                  onImportFront = {
                    pendingIdImportSide = true
                    importIdFaceLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  onImportBack = {
                    pendingIdImportSide = false
                    importIdFaceLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  onUpdateSettings = viewModel::updateIdCardSettings,
                  onNewSession = viewModel::startNewIdCardSession,
                  onSavePdf = { viewModel.exportIdCardPdf(context, share = false, print = false) },
                  onSharePdf = { viewModel.exportIdCardPdf(context, share = true, print = false) },
                  onPrintPdf = { viewModel.exportIdCardPdf(context, share = false, print = true) },
                  modifier = Modifier.widthIn(max = 760.dp),
                )
              }
            }

            composable(Routes.TOOLS) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                ToolsHubScreen(
                  documents = documents,
                  onInspectExternalPdf = { inspectPdfLauncher.launch(arrayOf("application/pdf")) },
                  onMergeDocuments = { ids -> viewModel.mergeDocumentsToPdf(context, ids, share = true) },
                  onExportPdfWithOptions = { docId, opts ->
                    viewModel.exportDocumentPdf(context, docId, options = opts, share = true)
                  },
                  onExportPdfToImages = viewModel::exportPdfToImages,
                  onOpenOcrExport = { docId -> navController.navigate(Routes.ocr(docId)) },
                  onOpenPrivacyAudit = { navController.navigate(Routes.PRIVACY) },
                  modifier = Modifier.widthIn(max = 760.dp),
                )
              }
            }

            composable(Routes.PRIVACY) {
              PrivacyAuditScreen(
                storageStats = storageStats,
                recentJobs = recentJobs,
                darkThemeEnabled = darkTheme,
                autoDetectEnabled = autoDetect,
                onToggleDarkTheme = viewModel::setDarkTheme,
                onToggleAutoDetect = viewModel::setAutoDetect,
                onCleanTempCache = viewModel::clearTempCaches,
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.CAMERA,
              arguments = listOf(navArgument("target") { type = NavType.StringType }),
            ) { entry ->
              val target = entry.arguments?.getString("target") ?: "scan"
              val label = when {
                target == "id_front" -> "ID Card • Front Side"
                target == "id_back" -> "ID Card • Back Side"
                target.startsWith("add_") -> "Add Page"
                else -> "Scan Document"
              }
              ScanCameraScreen(
                modeLabel = label,
                autoDetectEnabled = autoDetect,
                onToggleAutoDetect = viewModel::setAutoDetect,
                onCaptured = { file, quad ->
                  when {
                    target == "id_front" -> {
                      viewModel.saveIdCardFace(isFront = true, imageFile = file, quad = quad)
                      navController.popBackStack()
                    }
                    target == "id_back" -> {
                      viewModel.saveIdCardFace(isFront = false, imageFile = file, quad = quad)
                      navController.popBackStack()
                    }
                    target.startsWith("add_") -> {
                      val docId = target.removePrefix("add_")
                      viewModel.addPageToDocument(docId, file)
                      navController.popBackStack()
                    }
                    else -> {
                      viewModel.onImageCaptured(file) { docId, pageId ->
                        navController.navigate(Routes.crop(pageId)) {
                          popUpTo(Routes.camera(target)) { inclusive = true }
                        }
                      }
                    }
                  }
                },
                onImportFallback = { uris ->
                  if (uris.isNotEmpty()) {
                    viewModel.importImages(uris) { docId ->
                      navController.navigate(Routes.detail(docId)) {
                        popUpTo(Routes.camera(target)) { inclusive = true }
                      }
                    }
                  }
                },
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.CROP,
              arguments = listOf(navArgument("pageId") { type = NavType.StringType }),
            ) { entry ->
              val pageId = entry.arguments?.getString("pageId") ?: return@composable
              CropEditorScreen(
                pageId = pageId,
                loadSource = viewModel::loadCropSource,
                onApply = { quad ->
                  viewModel.applyCropAndPerspective(pageId, quad) {
                    navController.navigate(Routes.enhance(pageId)) {
                      popUpTo(Routes.crop(pageId)) { inclusive = true }
                    }
                  }
                },
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.ENHANCE,
              arguments = listOf(navArgument("pageId") { type = NavType.StringType }),
            ) { entry ->
              val pageId = entry.arguments?.getString("pageId") ?: return@composable
              EnhanceScreen(
                pageId = pageId,
                previewEnhancement = viewModel::previewEnhancement,
                onSave = { filter, profile ->
                  viewModel.saveEnhancement(pageId, filter, profile) {
                    navController.popBackStack()
                  }
                },
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.DETAIL,
              arguments = listOf(navArgument("docId") { type = NavType.StringType }),
            ) { entry ->
              val docId = entry.arguments?.getString("docId") ?: return@composable
              val doc by viewModel.repository.observeDocument(docId)
                .collectAsStateWithLifecycle(initialValue = null)
              val pages by viewModel.repository.observePages(docId)
                .collectAsStateWithLifecycle(initialValue = emptyList())

              DocumentDetailScreen(
                document = doc,
                pages = pages,
                onBack = { navController.popBackStack() },
                onRename = { newTitle -> viewModel.renameDocument(docId, newTitle) },
                onAddPage = { navController.navigate(Routes.camera("add_$docId")) },
                onCropPage = { pageId -> navController.navigate(Routes.crop(pageId)) },
                onEnhancePage = { pageId -> navController.navigate(Routes.enhance(pageId)) },
                onAnnotatePage = { pageId -> navController.navigate(Routes.annotate(docId, pageId)) },
                onOcrExport = { navController.navigate(Routes.ocr(docId)) },
                onRotatePage = { pageId -> viewModel.rotatePage(pageId, 90) },
                onMovePage = { pageId, dir -> viewModel.movePage(docId, pageId, dir) },
                onDeletePage = viewModel::deletePage,
                onExportPdf = { viewModel.exportDocumentPdf(context, docId, share = false, print = false) },
                onSharePdf = { viewModel.exportDocumentPdf(context, docId, share = true, print = false) },
                onPrintPdf = { viewModel.exportDocumentPdf(context, docId, share = false, print = true) },
                onInspectPdf = {
                  viewModel.inspectDocumentPdf(docId) { inspection ->
                    inspectionDialogData = inspection
                  }
                },
              )
            }

            composable(
              route = Routes.ANNOTATE,
              arguments = listOf(
                navArgument("docId") { type = NavType.StringType },
                navArgument("pageId") { type = NavType.StringType },
              ),
            ) { entry ->
              val docId = entry.arguments?.getString("docId") ?: return@composable
              val pageId = entry.arguments?.getString("pageId") ?: return@composable
              val pages by viewModel.repository.observePages(docId)
                .collectAsStateWithLifecycle(initialValue = emptyList())
              val activePage = pages.firstOrNull { it.id == pageId }

              AnnotateScreen(
                page = activePage,
                onSaveEditable = { anns -> viewModel.saveAnnotationsEditable(pageId, anns) },
                onExportFlattened = { anns, share ->
                  viewModel.exportFlattenedAnnotatedPdf(context, docId, pageId, anns, share)
                },
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.OCR,
              arguments = listOf(navArgument("docId") { type = NavType.StringType }),
            ) { entry ->
              val docId = entry.arguments?.getString("docId") ?: return@composable
              val doc by viewModel.repository.observeDocument(docId)
                .collectAsStateWithLifecycle(initialValue = null)
              val pages by viewModel.repository.observePages(docId)
                .collectAsStateWithLifecycle(initialValue = emptyList())

              OcrExportScreen(
                document = doc,
                pages = pages,
                onSaveTranscript = viewModel::saveTranscript,
                onExportFormat = { fmt -> viewModel.exportTranscript(docId, fmt, share = true) },
                onBack = { navController.popBackStack() },
              )
            }
          }
        }
      }
    }

    BusyOverlay(visible = isBusy, label = busyLabel)

    inspectionDialogData?.let { inspection ->
      PdfInspectionDialog(
        inspection = inspection,
        onDismiss = { inspectionDialogData = null },
      )
    }
  }
}
