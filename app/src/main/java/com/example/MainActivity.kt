package com.example

import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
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
import com.example.ui.screens.HomeScreen
import com.example.ui.screens.IdCardStudioScreen
import com.example.ui.screens.LibraryScreen
import com.example.ui.screens.LicensesScreen
import com.example.ui.screens.OcrExportScreen
import com.example.ui.screens.PdfInspectionDialog
import com.example.ui.screens.PrintStudioScreen
import com.example.ui.screens.PrivacyAuditScreen
import com.example.ui.screens.QrReaderScreen
import com.example.ui.screens.ScanCameraScreen
import com.example.ui.screens.ToolsHubScreen
import com.example.ui.theme.ClearScanTheme
import com.example.ui.theme.ObsidianNav
import com.example.ui.theme.OrangeGradientEnd
import com.example.ui.theme.OrangeGradientStart
import com.example.ui.theme.OrangePrimary
import com.example.ui.viewmodel.MainViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private object Routes {
  const val HOME = "home"
  const val FILES = "files"
  const val TOOLS = "tools"
  const val SETTINGS = "settings"
  const val ID_CARD = "id_card"
  const val QR = "qr"
  const val LICENSES = "licenses"
  const val CAMERA = "camera/{target}"
  const val CROP = "crop/{pageId}"
  const val ID_CROP = "id_crop/{side}"
  const val ID_CAM = "id_cam/{cardId}/{side}"
  const val ID_SLOT_CROP = "id_slot_crop/{cardId}/{side}"
  const val ENHANCE = "enhance/{pageId}"
  const val DETAIL = "detail/{docId}"
  const val PRINT = "print/{docId}"
  const val ANNOTATE = "annotate/{docId}/{pageId}"
  const val OCR = "ocr/{docId}"

  fun camera(target: String) = "camera/$target"
  fun crop(pageId: String) = "crop/$pageId"
  fun idCrop(side: String) = "id_crop/$side"
  fun idCam(cardId: String, side: String) = "id_cam/$cardId/$side"
  fun idSlotCrop(cardId: String, side: String) = "id_slot_crop/$cardId/$side"
  fun enhance(pageId: String) = "enhance/$pageId"
  fun detail(docId: String) = "detail/$docId"
  fun print(docId: String) = "print/$docId"
  fun annotate(docId: String, pageId: String) = "annotate/$docId/$pageId"
  fun ocr(docId: String) = "ocr/$docId"
}

private data class BottomTabDef(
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
  val idSessionExported by viewModel.idSessionExported.collectAsStateWithLifecycle()
  val idPaperSize by viewModel.idPaperSize.collectAsStateWithLifecycle()
  val idIsLandscape by viewModel.idIsLandscape.collectAsStateWithLifecycle()
  val idArrangement by viewModel.idArrangement.collectAsStateWithLifecycle()
  val idVerticalAlign by viewModel.idVerticalAlign.collectAsStateWithLifecycle()
  val idCards by viewModel.idCards.collectAsStateWithLifecycle()
  val idCardMode by viewModel.idCardMode.collectAsStateWithLifecycle()
  val idRepeatCount by viewModel.idRepeatCount.collectAsStateWithLifecycle()
  val idFilter by viewModel.idFilter.collectAsStateWithLifecycle()
  val idPaperColor by viewModel.idPaperColor.collectAsStateWithLifecycle()
  val recentJobs by viewModel.recentJobs.collectAsStateWithLifecycle()
  val storageStats by viewModel.storageStats.collectAsStateWithLifecycle()
  val documentSizes by viewModel.documentSizes.collectAsStateWithLifecycle()
  val auditReport by viewModel.auditReport.collectAsStateWithLifecycle()
  val autoDetect by viewModel.autoDetectEnabled.collectAsStateWithLifecycle()
  val darkTheme by viewModel.darkThemeEnabled.collectAsStateWithLifecycle()
  val isBusy by viewModel.isBusy.collectAsStateWithLifecycle()
  val busyLabel by viewModel.busyLabel.collectAsStateWithLifecycle()

  var inspectionDialogData by remember { mutableStateOf<PdfInspection?>(null) }
  var pendingIdImportSlot by remember { mutableStateOf<Pair<String, Boolean>?>(null) }
  var pendingSafFile by remember { mutableStateOf<java.io.File?>(null) }
  var pendingSafImages by remember { mutableStateOf<List<java.io.File>>(emptyList()) }

  LaunchedEffect(Unit) {
    viewModel.events.collect { event ->
      snackbarHostState.showSnackbar(event.message)
    }
  }

  val importImagesLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 25),
  ) { uris: List<Uri> ->
    if (uris.isNotEmpty()) {
      viewModel.importImages(uris) { docId ->
        navController.navigate(Routes.detail(docId))
      }
    }
  }

  val importIdFaceLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.PickVisualMedia(),
  ) { uri: Uri? ->
    val targetSlot = pendingIdImportSlot
    pendingIdImportSlot = null
    if (uri != null && targetSlot != null) {
      val (cardId, isFront) = targetSlot
      scope.launch {
        val temp = withContext(Dispatchers.IO) {
          val f = viewModel.repository.storage.createTempJobFile("id_import", "jpg")
          viewModel.repository.storage.copyUriToFile(uri, f)
          f
        }
        viewModel.stageIdCardSlotOriginal(cardId = cardId, isFront = isFront, imageFile = temp) {
          navController.navigate(Routes.idSlotCrop(cardId, if (isFront) "front" else "back"))
        }
      }
    }
  }

  val importPdfLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      viewModel.importPdf(context, uri) { docId ->
        navController.navigate(Routes.detail(docId))
      }
    }
  }

  val inspectPdfLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument(),
  ) { uri: Uri? ->
    if (uri != null) {
      viewModel.inspectPdfUri(context, uri) { inspection ->
        inspectionDialogData = inspection
      }
    }
  }

  val savePdfSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("application/pdf"),
  ) { uri: Uri? ->
    val src = pendingSafFile
    pendingSafFile = null
    if (uri != null && src != null) {
      viewModel.copyExportToSaf(src, uri, src.name)
    } else if (src != null) {
      scope.launch { snackbarHostState.showSnackbar("Saved locally: ${src.name}") }
    }
  }

  val saveDocxSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument(
      "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
    ),
  ) { uri: Uri? ->
    val src = pendingSafFile
    pendingSafFile = null
    if (uri != null && src != null) {
      viewModel.copyExportToSaf(src, uri, src.name)
    } else if (src != null) {
      scope.launch { snackbarHostState.showSnackbar("Saved locally: ${src.name}") }
    }
  }

  val saveSingleImageSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.CreateDocument("image/jpeg"),
  ) { uri: Uri? ->
    val src = pendingSafFile
    pendingSafFile = null
    if (uri != null && src != null) {
      viewModel.copyExportToSaf(src, uri, src.name)
    } else if (src != null) {
      scope.launch { snackbarHostState.showSnackbar("Saved locally: ${src.name}") }
    }
  }

  val saveImagesTreeSafLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocumentTree(),
  ) { treeUri: Uri? ->
    val files = pendingSafImages
    pendingSafImages = emptyList()
    if (treeUri != null && files.isNotEmpty()) {
      viewModel.copyExportsToSafTree(files, treeUri, "image/jpeg")
    } else if (files.isNotEmpty()) {
      scope.launch { snackbarHostState.showSnackbar("Exported ${files.size} image(s) to private exports/") }
    }
  }

  val tabs = remember {
    listOf(
      BottomTabDef(Routes.HOME, R.string.nav_home, Icons.Rounded.Home, Icons.Outlined.Home, "nav_home"),
      BottomTabDef(Routes.FILES, R.string.nav_files, Icons.Rounded.Folder, Icons.Outlined.Folder, "nav_files"),
      BottomTabDef(Routes.TOOLS, R.string.nav_tools, Icons.Rounded.GridView, Icons.Outlined.GridView, "nav_tools"),
      BottomTabDef(Routes.SETTINGS, R.string.nav_settings, Icons.Rounded.Tune, Icons.Outlined.Tune, "nav_settings"),
    )
  }

  fun goTab(route: String) {
    navController.navigate(route) {
      popUpTo(Routes.HOME) { saveState = true }
      launchSingleTop = true
      restoreState = true
    }
  }

  fun openIdCardStudio() {
    viewModel.beginFreshIdCardSession()
    navController.navigate(Routes.ID_CARD)
  }

  val navBackStack by navController.currentBackStackEntryAsState()
  val currentRoute = navBackStack?.destination?.route
  val showChrome = currentRoute in setOf(Routes.HOME, Routes.FILES, Routes.TOOLS, Routes.SETTINGS)

  BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
    val useRail = maxWidth >= 600.dp

    Row(modifier = Modifier.fillMaxSize()) {
      if (useRail && showChrome) {
        NavigationRail(
          containerColor = ObsidianNav,
          modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars),
        ) {
          Spacer(modifier = Modifier.weight(1f))
          tabs.forEach { tab ->
            val sel = currentRoute == tab.route
            NavigationRailItem(
              selected = sel,
              onClick = { goTab(tab.route) },
              icon = { Icon(if (sel) tab.selectedIcon else tab.unselectedIcon, contentDescription = stringResource(tab.labelRes)) },
              label = { Text(stringResource(tab.labelRes)) },
            )
          }
          Spacer(modifier = Modifier.weight(1f))
        }
      }

      Scaffold(
        modifier = Modifier.weight(1f),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
      ) { innerPadding ->
        Box(
          modifier = Modifier
            .fillMaxSize()
            .padding(top = innerPadding.calculateTopPadding()),
        ) {
          NavHost(
            navController = navController,
            startDestination = Routes.HOME,
            modifier = Modifier.fillMaxSize(),
          ) {
            composable(Routes.HOME) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                HomeScreen(
                  documents = documents,
                  documentSizes = documentSizes,
                  onScanClick = { navController.navigate(Routes.camera("scan")) },
                  onGalleryClick = {
                    importImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  onOpenPdfClick = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                  onIdCardClick = { openIdCardStudio() },
                  onImageToTextClick = {
                    val first = documents.firstOrNull()
                    if (first != null) navController.navigate(Routes.ocr(first.id))
                    else goTab(Routes.TOOLS)
                  },
                  onMergePdfClick = { goTab(Routes.TOOLS) },
                  onPrintClick = {
                    val first = documents.firstOrNull()
                    if (first != null) navController.navigate(Routes.print(first.id))
                    else goTab(Routes.TOOLS)
                  },
                  onSearchClick = { goTab(Routes.FILES) },
                  onSeeAllFiles = { goTab(Routes.FILES) },
                  onDocumentClick = { docId -> navController.navigate(Routes.detail(docId)) },
                  modifier = Modifier.widthIn(max = 780.dp),
                )
              }
            }

            composable(Routes.FILES) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LibraryScreen(
                  documents = documents,
                  docCount = docCount,
                  totalPageCount = totalPages,
                  documentSizes = documentSizes,
                  onScanClick = { navController.navigate(Routes.camera("scan")) },
                  onImportImagesClick = {
                    importImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  onImportPdfClick = { importPdfLauncher.launch(arrayOf("application/pdf")) },
                  onIdCardClick = { openIdCardStudio() },
                  onDocumentClick = { docId -> navController.navigate(Routes.detail(docId)) },
                  onToggleFavorite = viewModel::toggleFavorite,
                  onDeleteDocument = { viewModel.deleteDocument(it) },
                  onPrivacyClick = { goTab(Routes.SETTINGS) },
                  modifier = Modifier.widthIn(max = 840.dp).padding(bottom = 84.dp),
                )
              }
            }

            composable(Routes.TOOLS) {
              Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                ToolsHubScreen(
                  documents = documents,
                  onInspectExternalPdf = { inspectPdfLauncher.launch(arrayOf("application/pdf")) },
                  onMergeDocuments = { ids -> viewModel.mergeDocumentsToPdf(context, ids, share = true) },
                  onSplitDocument = { id, s, e -> viewModel.splitDocumentPdf(id, s, e) },
                  onExportPdfWithOptions = { docId, opts, pwd ->
                    viewModel.exportDocumentPdf(context, docId, options = opts, password = pwd, share = true)
                  },
                  onExportPdfToImages = { docId ->
                    viewModel.exportPdfToImages(
                      documentId = docId,
                      action = com.example.ui.screens.ExportAction.SAVE_TO_FILES,
                      onSavedToSafRequest = { files ->
                        if (files.size == 1) {
                          pendingSafFile = files.first()
                          saveSingleImageSafLauncher.launch(files.first().name)
                        } else {
                          pendingSafImages = files
                          saveImagesTreeSafLauncher.launch(null)
                        }
                      },
                    )
                  },
                  onOpenOcrExport = { docId -> navController.navigate(Routes.ocr(docId)) },
                  onOpenDocument = { docId -> navController.navigate(Routes.detail(docId)) },
                  onOpenCropDoc = { docId ->
                    scope.launch {
                      val firstPage = viewModel.repository.getPages(docId).firstOrNull()
                      if (firstPage != null) navController.navigate(Routes.crop(firstPage.id))
                      else navController.navigate(Routes.detail(docId))
                    }
                  },
                  onOpenAnnotateDoc = { docId ->
                    scope.launch {
                      val firstPage = viewModel.repository.getPages(docId).firstOrNull()
                      if (firstPage != null) navController.navigate(Routes.annotate(docId, firstPage.id))
                      else navController.navigate(Routes.detail(docId))
                    }
                  },
                  onOpenPrintDoc = { docId -> navController.navigate(Routes.print(docId)) },
                  onOpenIdCard = { openIdCardStudio() },
                  onOpenQrReader = { navController.navigate(Routes.QR) },
                  onImportImages = {
                    importImagesLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  onUnlockPdf = { docId, pwd -> viewModel.decryptDocumentPdf(docId, pwd) },
                  onCalibrationSheet = { viewModel.exportCalibrationSheet(context, print = true) },
                  modifier = Modifier.widthIn(max = 760.dp),
                )
              }
            }

            composable(Routes.SETTINGS) {
              PrivacyAuditScreen(
                storageStats = storageStats,
                recentJobs = recentJobs,
                darkThemeEnabled = darkTheme,
                autoDetectEnabled = autoDetect,
                auditReport = auditReport,
                onRunAudit = viewModel::runOfflineSecurityAudit,
                onExportAuditReport = viewModel::exportAuditReport,
                onPrintCalibrationSheet = { viewModel.exportCalibrationSheet(context, print = true) },
                onOpenLicenses = { navController.navigate(Routes.LICENSES) },
                onToggleDarkTheme = viewModel::setDarkTheme,
                onToggleAutoDetect = viewModel::setAutoDetect,
                onCleanTempCache = viewModel::clearTempCaches,
                onBack = { goTab(Routes.HOME) },
              )
            }

            composable(Routes.LICENSES) {
              LicensesScreen(
                onExportNotices = viewModel::exportOpenSourceNotices,
                onBack = { navController.popBackStack() },
              )
            }

            composable(Routes.ID_CARD) {
              val hasAnyIdMedia = idCards.any { it.hasAnyMedia }
              val hasUnsavedIdProgress = hasAnyIdMedia && !idSessionExported
              Box(modifier = Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.statusBars), contentAlignment = Alignment.TopCenter) {
                IdCardStudioScreen(
                  session = activeIdSession,
                  cards = idCards,
                  cardMode = idCardMode,
                  repeatCount = idRepeatCount,
                  paperSize = idPaperSize,
                  isLandscape = idIsLandscape,
                  arrangement = idArrangement,
                  verticalAlign = idVerticalAlign,
                  selectedFilter = idFilter,
                  paperColor = idPaperColor,
                  onCardModeChange = viewModel::setIdCardMode,
                  onRepeatCountChange = viewModel::setIdRepeatCount,
                  onPaperSizeChange = viewModel::setIdPaperSize,
                  onOrientationChange = viewModel::setIdOrientation,
                  onArrangementChange = viewModel::setIdArrangement,
                  onVerticalAlignChange = viewModel::setIdVerticalAlign,
                  onFilterChange = viewModel::setIdFilter,
                  onPaperColorChange = viewModel::setIdPaperColor,
                  onAddCard = viewModel::addIdCard,
                  onRemoveCard = viewModel::removeIdCard,
                  onToggleIncludeBack = viewModel::toggleIdCardIncludeBack,
                  onCaptureSlot = { cardId, isFront ->
                    navController.navigate(Routes.idCam(cardId, if (isFront) "front" else "back"))
                  },
                  onImportSlot = { cardId, isFront ->
                    pendingIdImportSlot = cardId to isFront
                    importIdFaceLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                  },
                  onAdjustSlot = { cardId, isFront ->
                    navController.navigate(Routes.idSlotCrop(cardId, if (isFront) "front" else "back"))
                  },
                  onLockedTap = viewModel::notifyIdMessage,
                  hasUnsavedProgress = hasUnsavedIdProgress,
                  onUpdateSettings = viewModel::updateIdCardSettings,
                  onNewSession = viewModel::startNewIdCardSession,
                  onSavePdf = { viewModel.exportIdCardPdf(context, share = false, print = false) },
                  onSharePdf = { viewModel.exportIdCardPdf(context, share = true, print = false) },
                  onPrintPdf = { viewModel.exportIdCardPdf(context, share = false, print = true) },
                  onBack = {
                    if (hasAnyIdMedia && idSessionExported) {
                      viewModel.startNewIdCardSession()
                    }
                    navController.popBackStack()
                  },
                  onSaveAndExit = {
                    viewModel.saveIdCardPdfAndExit {
                      navController.popBackStack()
                    }
                  },
                  onDiscardAndExit = {
                    viewModel.discardIdCardAndExit {
                      navController.popBackStack()
                    }
                  },
                  modifier = Modifier.widthIn(max = 760.dp),
                )
              }
            }

            composable(Routes.QR) {
              QrReaderScreen(
                onBack = { navController.popBackStack() },
                onCopied = { scope.launch { snackbarHostState.showSnackbar("Copied QR code text") } },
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
              val isIdTarget = target == "id_front" || target == "id_back"
              ScanCameraScreen(
                modeLabel = label,
                detectionMode = if (isIdTarget) {
                  com.example.engine.scan.DocumentEdgeDetector.DetectionMode.ID_CARD
                } else {
                  com.example.engine.scan.DocumentEdgeDetector.DetectionMode.DOCUMENT
                },
                autoDetectEnabled = autoDetect,
                onToggleAutoDetect = viewModel::setAutoDetect,
                onCaptured = { file, liveQuad ->
                  when {
                    target == "id_front" -> {
                      viewModel.stageIdCardOriginal(isFront = true, imageFile = file, liveQuad = liveQuad) {
                        navController.navigate(Routes.idCrop("front")) {
                          popUpTo(Routes.camera(target)) { inclusive = true }
                        }
                      }
                    }
                    target == "id_back" -> {
                      viewModel.stageIdCardOriginal(isFront = false, imageFile = file, liveQuad = liveQuad) {
                        navController.navigate(Routes.idCrop("back")) {
                          popUpTo(Routes.camera(target)) { inclusive = true }
                        }
                      }
                    }
                    target.startsWith("add_") -> {
                      val docId = target.removePrefix("add_")
                      viewModel.addPageToDocument(docId, file)
                      navController.popBackStack()
                    }
                    else -> {
                      viewModel.onImageCaptured(file, liveQuad) { _, pageId ->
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
              route = Routes.ID_CROP,
              arguments = listOf(navArgument("side") { type = NavType.StringType }),
            ) { entry ->
              val side = entry.arguments?.getString("side") ?: "front"
              val isFront = side == "front"
              val origPath = if (isFront) activeIdSession?.frontOriginalPath else activeIdSession?.backOriginalPath
              CropEditorScreen(
                pageId = "id_$side",
                title = if (isFront) "Crop ID • Front" else "Crop ID • Back",
                pageIndexLabel = "ISO/IEC 7810 ID-1 (85.60 × 53.98 mm)",
                detectionMode = com.example.engine.scan.DocumentEdgeDetector.DetectionMode.ID_CARD,
                loadSource = { viewModel.loadIdCardCropSource(isFront) },
                onApply = { quad, rotDeg ->
                  val src = origPath?.let { java.io.File(it) }
                  if (src != null && src.exists()) {
                    viewModel.saveIdCardFace(isFront = isFront, imageFile = src, quad = quad, rotationDegrees = rotDeg) {
                      navController.popBackStack()
                    }
                  } else {
                    navController.popBackStack()
                  }
                },
                onRetake = {
                  navController.navigate(Routes.camera(if (isFront) "id_front" else "id_back")) {
                    popUpTo(Routes.idCrop(side)) { inclusive = true }
                  }
                },
                onDelete = { navController.popBackStack() },
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.ID_CAM,
              arguments = listOf(
                navArgument("cardId") { type = NavType.StringType },
                navArgument("side") { type = NavType.StringType },
              ),
            ) { entry ->
              val cardId = entry.arguments?.getString("cardId") ?: return@composable
              val side = entry.arguments?.getString("side") ?: "front"
              val isFront = side == "front"
              val cardLabel = idCards.firstOrNull { it.id == cardId }?.label ?: "ID Card"
              ScanCameraScreen(
                modeLabel = "$cardLabel • ${if (isFront) "Front Side" else "Back Side"}",
                detectionMode = com.example.engine.scan.DocumentEdgeDetector.DetectionMode.ID_CARD,
                autoDetectEnabled = autoDetect,
                onToggleAutoDetect = viewModel::setAutoDetect,
                onCaptured = { file, liveQuad ->
                  viewModel.stageIdCardSlotOriginal(cardId = cardId, isFront = isFront, imageFile = file, liveQuad = liveQuad) {
                    navController.navigate(Routes.idSlotCrop(cardId, side)) {
                      popUpTo(Routes.idCam(cardId, side)) { inclusive = true }
                    }
                  }
                },
                onImportFallback = { uris ->
                  val uri = uris.firstOrNull()
                  if (uri != null) {
                    scope.launch {
                      val temp = withContext(Dispatchers.IO) {
                        val f = viewModel.repository.storage.createTempJobFile("id_import", "jpg")
                        viewModel.repository.storage.copyUriToFile(uri, f)
                        f
                      }
                      viewModel.stageIdCardSlotOriginal(cardId = cardId, isFront = isFront, imageFile = temp) {
                        navController.navigate(Routes.idSlotCrop(cardId, side)) {
                          popUpTo(Routes.idCam(cardId, side)) { inclusive = true }
                        }
                      }
                    }
                  }
                },
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.ID_SLOT_CROP,
              arguments = listOf(
                navArgument("cardId") { type = NavType.StringType },
                navArgument("side") { type = NavType.StringType },
              ),
            ) { entry ->
              val cardId = entry.arguments?.getString("cardId") ?: return@composable
              val side = entry.arguments?.getString("side") ?: "front"
              val isFront = side == "front"
              val cardLabel = idCards.firstOrNull { it.id == cardId }?.label ?: "ID Card"
              CropEditorScreen(
                pageId = "${cardId}_$side",
                title = "Crop $cardLabel • ${if (isFront) "Front" else "Back"}",
                pageIndexLabel = "ISO/IEC 7810 ID-1 (85.60 × 53.98 mm)",
                detectionMode = com.example.engine.scan.DocumentEdgeDetector.DetectionMode.ID_CARD,
                loadSource = { viewModel.loadIdCardSlotCropSource(cardId, isFront) },
                onApply = { quad, rotDeg ->
                  viewModel.saveIdCardSlotFace(
                    cardId = cardId,
                    isFront = isFront,
                    quad = quad,
                    rotationDegrees = rotDeg,
                  ) {
                    navController.popBackStack()
                  }
                },
                onRetake = {
                  navController.navigate(Routes.idCam(cardId, side)) {
                    popUpTo(Routes.idSlotCrop(cardId, side)) { inclusive = true }
                  }
                },
                onDelete = { navController.popBackStack() },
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
                detectionMode = com.example.engine.scan.DocumentEdgeDetector.DetectionMode.DOCUMENT,
                loadSource = viewModel::loadCropSource,
                onApply = { quad, rotDeg ->
                  viewModel.applyCropAndPerspective(pageId, quad, rotDeg) {
                    navController.navigate(Routes.enhance(pageId)) {
                      popUpTo(Routes.crop(pageId)) { inclusive = true }
                    }
                  }
                },
                onGoToFilter = { quad, rotDeg ->
                  viewModel.applyCropAndPerspective(pageId, quad, rotDeg) {
                    navController.navigate(Routes.enhance(pageId)) {
                      popUpTo(Routes.crop(pageId)) { inclusive = true }
                    }
                  }
                },
                onRetake = { navController.navigate(Routes.camera("scan")) },
                onDelete = {
                  viewModel.deletePage(pageId)
                  navController.popBackStack()
                },
                onBack = { navController.popBackStack() },
              )
            }

            composable(
              route = Routes.ENHANCE,
              arguments = listOf(navArgument("pageId") { type = NavType.StringType }),
            ) { entry ->
              val pageId = entry.arguments?.getString("pageId") ?: return@composable
              var activeDocId by remember(pageId) { mutableStateOf<String?>(null) }
              LaunchedEffect(pageId) {
                val p = viewModel.repository.getPage(pageId)
                if (p != null) activeDocId = p.documentId
              }
              val docPages by remember(activeDocId) {
                activeDocId?.let { viewModel.repository.observePages(it) } ?: kotlinx.coroutines.flow.flowOf(emptyList())
              }.collectAsStateWithLifecycle(initialValue = emptyList())
              val currentIndex = docPages.indexOfFirst { it.id == pageId }
              val pageLabel = if (currentIndex >= 0 && docPages.isNotEmpty()) {
                "Page ${currentIndex + 1} of ${docPages.size}"
              } else {
                "Page 1 of 1"
              }
              val prevPageId = docPages.getOrNull(currentIndex - 1)?.id
              val nextPageId = docPages.getOrNull(currentIndex + 1)?.id

              EnhanceScreen(
                pageId = pageId,
                pageIndexLabel = pageLabel,
                loadEnhanceSource = viewModel::loadEnhanceSource,
                onSave = { filter, profile, adjustments, applyAll ->
                  viewModel.saveEnhancementWithAdjustments(pageId, filter, profile, adjustments, applyAll) {
                    navController.popBackStack()
                  }
                },
                onPrevPage = prevPageId?.let { target ->
                  {
                    navController.navigate(Routes.enhance(target)) {
                      popUpTo(Routes.enhance(pageId)) { inclusive = true }
                    }
                  }
                },
                onNextPage = nextPageId?.let { target ->
                  {
                    navController.navigate(Routes.enhance(target)) {
                      popUpTo(Routes.enhance(pageId)) { inclusive = true }
                    }
                  }
                },
                onGoToCrop = {
                  navController.navigate(Routes.crop(pageId)) {
                    popUpTo(Routes.enhance(pageId)) { inclusive = true }
                  }
                },
                onRotate = { viewModel.rotatePage(pageId, 90) },
                onRetake = {
                  val target = activeDocId?.let { "add_$it" } ?: "scan"
                  navController.navigate(Routes.camera(target)) {
                    popUpTo(Routes.enhance(pageId)) { inclusive = true }
                  }
                },
                onDelete = {
                  viewModel.deletePage(pageId)
                  navController.popBackStack()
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
                onExportPdf = { opts, pwd, action ->
                  when (action) {
                    com.example.ui.screens.ExportAction.WHATSAPP ->
                      viewModel.exportDocumentPdf(context, docId, options = opts, password = pwd, shareToWhatsApp = true)
                    com.example.ui.screens.ExportAction.SHARE ->
                      viewModel.exportDocumentPdf(context, docId, options = opts, password = pwd, share = true)
                    com.example.ui.screens.ExportAction.SAVE_TO_FILES ->
                      viewModel.exportDocumentPdf(
                        context = context,
                        documentId = docId,
                        options = opts,
                        password = pwd,
                        onSavedToSafRequest = { file ->
                          pendingSafFile = file
                          savePdfSafLauncher.launch(file.name)
                        },
                      )
                  }
                },
                onExportImages = { action ->
                  viewModel.exportPdfToImages(
                    documentId = docId,
                    action = action,
                    onSavedToSafRequest = { files ->
                      if (files.size == 1) {
                        pendingSafFile = files.first()
                        saveSingleImageSafLauncher.launch(files.first().name)
                      } else {
                        pendingSafImages = files
                        saveImagesTreeSafLauncher.launch(null)
                      }
                    },
                  )
                },
                onExportDocx = { action ->
                  when (action) {
                    com.example.ui.screens.ExportAction.WHATSAPP ->
                      viewModel.exportTranscript(docId, "DOCX", share = false, shareToWhatsApp = true)
                    com.example.ui.screens.ExportAction.SHARE ->
                      viewModel.exportTranscript(docId, "DOCX", share = true)
                    com.example.ui.screens.ExportAction.SAVE_TO_FILES ->
                      viewModel.exportTranscript(
                        documentId = docId,
                        format = "DOCX",
                        share = false,
                        onSavedToSafRequest = { file, _ ->
                          pendingSafFile = file
                          saveDocxSafLauncher.launch(file.name)
                        },
                      )
                  }
                },
                onPrintStudio = { navController.navigate(Routes.print(docId)) },
                onInspectPdf = {
                  viewModel.inspectDocumentPdf(docId) { inspection ->
                    inspectionDialogData = inspection
                  }
                },
              )
            }

            composable(
              route = Routes.PRINT,
              arguments = listOf(navArgument("docId") { type = NavType.StringType }),
            ) { entry ->
              val docId = entry.arguments?.getString("docId") ?: return@composable
              val doc by viewModel.repository.observeDocument(docId)
                .collectAsStateWithLifecycle(initialValue = null)
              val pages by viewModel.repository.observePages(docId)
                .collectAsStateWithLifecycle(initialValue = emptyList())

              PrintStudioScreen(
                document = doc,
                pages = pages,
                onPrintNow = { opts ->
                  viewModel.exportDocumentPdf(context, docId, options = opts, print = true)
                },
                onPrintCalibrationSheet = { size ->
                  viewModel.exportCalibrationSheet(context, pageSize = size, print = true)
                },
                onBack = { navController.popBackStack() },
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
                onExtractPdfText = { onDone -> viewModel.extractEmbeddedPdfText(docId, onDone) },
                onRunPageOcr = { pageId, lang, dewarp, onDone ->
                  viewModel.runPageOcr(pageId, lang, dewarp, onDone)
                },
                onRunAllOcr = { lang, dewarp, onDone ->
                  viewModel.runDocumentOcr(docId, lang, dewarp, onDone)
                },
                onCopied = { scope.launch { snackbarHostState.showSnackbar("Copied text to clipboard") } },
                onBack = { navController.popBackStack() },
              )
            }
          }

          // Floating Bottom Nav Bar with Raised Center Orange Camera FAB (Screenshots 1 & 2!)
          if (!useRail && showChrome) {
            BottomNavWithCenterScan(
              tabs = tabs,
              currentRoute = currentRoute,
              onSelectTab = { goTab(it) },
              onScanClick = { navController.navigate(Routes.camera("scan")) },
              modifier = Modifier.align(Alignment.BottomCenter),
            )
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

@Composable
private fun BottomNavWithCenterScan(
  tabs: List<BottomTabDef>,
  currentRoute: String?,
  onSelectTab: (String) -> Unit,
  onScanClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  Box(
    modifier = modifier
      .fillMaxWidth()
      .background(Color.Transparent),
  ) {
    Surface(
      color = ObsidianNav,
      tonalElevation = 8.dp,
      modifier = Modifier
        .fillMaxWidth()
        .align(Alignment.BottomCenter),
    ) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .windowInsetsPadding(WindowInsets.navigationBars)
          .height(66.dp)
          .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        tabs.take(2).forEach { tab ->
          BottomTabItem(tab, currentRoute == tab.route, { onSelectTab(tab.route) }, Modifier.weight(1f))
        }
        // Gap for center raised Camera button
        Spacer(modifier = Modifier.width(68.dp))
        tabs.drop(2).forEach { tab ->
          BottomTabItem(tab, currentRoute == tab.route, { onSelectTab(tab.route) }, Modifier.weight(1f))
        }
      }
    }

    // Raised vivid orange rounded-square Camera FAB
    Box(
      modifier = Modifier
        .align(Alignment.TopCenter)
        .offset(y = (-24).dp)
        .size(62.dp)
        .shadow(10.dp, RoundedCornerShape(20.dp))
        .clip(RoundedCornerShape(20.dp))
        .background(
          Brush.linearGradient(listOf(OrangeGradientStart, OrangeGradientEnd))
        )
        .clickable(onClick = onScanClick)
        .testTag("nav_center_scan_fab"),
      contentAlignment = Alignment.Center,
    ) {
      Icon(
        imageVector = Icons.Rounded.CameraAlt,
        contentDescription = stringResource(R.string.nav_scan),
        tint = Color.White,
        modifier = Modifier.size(30.dp),
      )
    }
  }
}

@Composable
private fun BottomTabItem(
  tab: BottomTabDef,
  selected: Boolean,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val tint = if (selected) OrangePrimary else MaterialTheme.colorScheme.onSurfaceVariant
  Column(
    modifier = modifier
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .padding(vertical = 6.dp)
      .testTag(tab.testTag),
    horizontalAlignment = Alignment.CenterHorizontally,
    verticalArrangement = Arrangement.spacedBy(2.dp),
  ) {
    Icon(
      imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
      contentDescription = stringResource(tab.labelRes),
      tint = tint,
      modifier = Modifier.size(24.dp),
    )
    Text(
      text = stringResource(tab.labelRes),
      style = MaterialTheme.typography.labelSmall,
      fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
      color = tint,
      maxLines = 1,
    )
  }
}
