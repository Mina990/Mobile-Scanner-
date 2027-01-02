package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.Surface as AndroidSurface
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.model.DocumentQuad
import com.example.core.model.IdCardSpec
import com.example.engine.scan.DocumentEdgeDetector
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.OrangePrimary
import java.io.File
import java.util.concurrent.Executors

@Composable
fun ScanCameraScreen(
  modeLabel: String,
  detectionMode: DocumentEdgeDetector.DetectionMode = DocumentEdgeDetector.DetectionMode.DOCUMENT,
  autoDetectEnabled: Boolean,
  onToggleAutoDetect: (Boolean) -> Unit,
  onCaptured: (File, DocumentQuad?) -> Unit,
  onImportFallback: (List<android.net.Uri>) -> Unit,
  onBack: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val view = LocalView.current

  var hasCameraPermission by remember {
    mutableStateOf(
      ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    )
  }
  val permissionLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.RequestPermission()
  ) { granted -> hasCameraPermission = granted }

  val photoPickerLauncher = rememberLauncherForActivityResult(
    ActivityResultContracts.PickMultipleVisualMedia(10)
  ) { uris ->
    if (uris.isNotEmpty()) onImportFallback(uris)
  }

  LaunchedEffect(Unit) {
    if (!hasCameraPermission) {
      permissionLauncher.launch(Manifest.permission.CAMERA)
    }
  }

  var torchEnabled by remember { mutableStateOf(false) }
  var detectedQuad by remember { mutableStateOf<DocumentQuad?>(null) }
  var frameW by remember { mutableIntStateOf(0) }
  var frameH by remember { mutableIntStateOf(0) }
  var cameraError by remember { mutableStateOf<String?>(null) }
  var isCapturing by remember { mutableStateOf(false) }
  var cameraRef by remember { mutableStateOf<Camera?>(null) }
  var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }

  val smoother = remember(detectionMode) { DocumentEdgeDetector.QuadSmoother(alpha = 0.34f) }
  val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
  val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

  DisposableEffect(Unit) {
    onDispose {
      analyzerExecutor.shutdown()
    }
  }

  if (!hasCameraPermission) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(ObsidianBg)
        .statusBarsPadding()
        .navigationBarsPadding()
        .padding(24.dp),
      contentAlignment = Alignment.Center,
    ) {
      Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp),
      ) {
        Icon(
          imageVector = Icons.Rounded.CameraAlt,
          contentDescription = null,
          tint = OrangePrimary,
          modifier = Modifier.size(56.dp),
        )
        Text("Camera Access Required", style = MaterialTheme.typography.headlineSmall, color = Color.White)
        Text(
          text = stringResource(R.string.permission_camera_rationale),
          style = MaterialTheme.typography.bodyMedium,
          color = Color.White.copy(alpha = 0.72f),
          textAlign = TextAlign.Center,
        )
        Button(
          onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
          colors = ButtonDefaults.buttonColors(containerColor = OrangePrimary),
          modifier = Modifier.height(48.dp).testTag("grant_camera_button"),
        ) {
          Text("Grant Camera Permission", color = Color.White)
        }
        OutlinedButton(
          onClick = {
            photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
          },
          modifier = Modifier.height(48.dp).testTag("camera_import_fallback_button"),
        ) {
          Icon(Icons.Outlined.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.size(6.dp))
          Text("Import From Gallery Instead")
        }
        OutlinedButton(onClick = onBack, modifier = Modifier.height(48.dp)) {
          Text("Back")
        }
      }
    }
    return
  }

  Box(
    modifier = Modifier
      .fillMaxSize()
      .background(Color.Black),
  ) {
    val previewView = remember {
      PreviewView(context).apply {
        scaleType = PreviewView.ScaleType.FILL_CENTER
        implementationMode = PreviewView.ImplementationMode.PERFORMANCE
      }
    }

    AndroidView(
      factory = { previewView },
      modifier = Modifier
        .fillMaxSize()
        .pointerInput(cameraRef) {
          detectTapGestures { offset ->
            val cam = cameraRef ?: return@detectTapGestures
            val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
            cam.cameraControl.startFocusAndMetering(FocusMeteringAction.Builder(point).build())
          }
        },
    )

    DisposableEffect(lifecycleOwner, autoDetectEnabled, detectionMode) {
      val providerFuture = ProcessCameraProvider.getInstance(context)
      var provider: ProcessCameraProvider? = null
      providerFuture.addListener({
        runCatching {
          provider = providerFuture.get()
          val rotation = view.display?.rotation ?: AndroidSurface.ROTATION_0
          val highResSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
            .build()

          val preview = Preview.Builder()
            .setResolutionSelector(highResSelector)
            .setTargetRotation(rotation)
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }

          val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setJpegQuality(100)
            .setResolutionSelector(highResSelector)
            .setTargetRotation(rotation)
            .build()
          imageCaptureRef = capture

          val analysisSelector = ResolutionSelector.Builder()
            .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
            .setResolutionStrategy(
              ResolutionStrategy(
                android.util.Size(1280, 960),
                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER,
              )
            )
            .build()

          val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .setResolutionSelector(analysisSelector)
            .setTargetRotation(rotation)
            .build()
            .also { useCase ->
              useCase.setAnalyzer(analyzerExecutor) { proxy ->
                try {
                  if (autoDetectEnabled) {
                    val planes = proxy.planes
                    val yPlane = planes.getOrNull(0)
                    if (yPlane != null) {
                      val yBuf = yPlane.buffer.duplicate().apply { rewind() }
                      val yBytes = ByteArray(yBuf.remaining())
                      yBuf.get(yBytes)

                      val uPlane = planes.getOrNull(1)
                      val uBytes = uPlane?.let { p ->
                        val b = p.buffer.duplicate().apply { rewind() }
                        ByteArray(b.remaining()).also { b.get(it) }
                      }
                      val vPlane = planes.getOrNull(2)
                      val vBytes = vPlane?.let { p ->
                        val b = p.buffer.duplicate().apply { rewind() }
                        ByteArray(b.remaining()).also { b.get(it) }
                      }

                      val rotDeg = proxy.imageInfo.rotationDegrees
                      val normRot = ((rotDeg % 360) + 360) % 360
                      val rW = if (normRot == 90 || normRot == 270) proxy.height else proxy.width
                      val rH = if (normRot == 90 || normRot == 270) proxy.width else proxy.height
                      val rawResult = DocumentEdgeDetector.detectQuadFromYuv(
                        yPlane = yBytes,
                        yRowStride = yPlane.rowStride,
                        uPlane = uBytes,
                        uRowStride = uPlane?.rowStride ?: 0,
                        uPixelStride = uPlane?.pixelStride ?: 0,
                        vPlane = vBytes,
                        vRowStride = vPlane?.rowStride ?: 0,
                        vPixelStride = vPlane?.pixelStride ?: 0,
                        width = proxy.width,
                        height = proxy.height,
                        rotationDegrees = rotDeg,
                        mode = detectionMode,
                      )
                      val smoothed = smoother.update(rawResult?.quad)
                      mainExecutor.execute {
                        frameW = rW
                        frameH = rH
                        detectedQuad = smoothed
                      }
                    }
                  } else {
                    mainExecutor.execute { detectedQuad = null }
                  }
                } catch (_: Throwable) {
                  // Ignore single-frame analyzer faults safely
                } finally {
                  proxy.close()
                }
              }
            }

          provider?.unbindAll()
          val cam = provider?.bindToLifecycle(
            lifecycleOwner,
            CameraSelector.DEFAULT_BACK_CAMERA,
            preview,
            capture,
            analysis,
          )
          cameraRef = cam
          // Kick off crisp center autofocus for immediate document text clarity
          cam?.let { bound ->
            previewView.post {
              runCatching {
                val center = previewView.meteringPointFactory.createPoint(
                  previewView.width * 0.5f,
                  previewView.height * 0.5f,
                )
                val action = FocusMeteringAction.Builder(center, FocusMeteringAction.FLAG_AF or FocusMeteringAction.FLAG_AE)
                  .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
                  .build()
                bound.cameraControl.startFocusAndMetering(action)
              }
            }
          }
          cameraError = null
        }.onFailure { err ->
          cameraError = err.message ?: "Camera unavailable on this device"
        }
      }, mainExecutor)

      onDispose {
        runCatching { provider?.unbindAll() }
      }
    }

    // Live accurately aligned boundary overlay (uses rotationDegrees + FILL_CENTER viewport transform!)
    Canvas(modifier = Modifier.fillMaxSize()) {
      val locked = detectedQuad
      if (autoDetectEnabled && locked != null && frameW > 0 && frameH > 0) {
        val mapped = DocumentEdgeDetector.mapQuadToFillCenter(
          quad = locked,
          frameW = frameW,
          frameH = frameH,
          viewW = size.width,
          viewH = size.height,
        ).map { Offset(it.first, it.second) }

        val isIdCard = detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD
        val path = Path().apply {
          if (isIdCard) {
            // Smooth rounded-corner polygon matching ISO/IEC 7810 ID-1 card curvature
            val roundFrac = 0.085f
            for (i in 0 until 4) {
              val prev = mapped[(i + 3) % 4]
              val curr = mapped[i]
              val next = mapped[(i + 1) % 4]
              val pIn = Offset(curr.x + (prev.x - curr.x) * roundFrac, curr.y + (prev.y - curr.y) * roundFrac)
              val pOut = Offset(curr.x + (next.x - curr.x) * roundFrac, curr.y + (next.y - curr.y) * roundFrac)
              if (i == 0) moveTo(pIn.x, pIn.y) else lineTo(pIn.x, pIn.y)
              quadraticTo(curr.x, curr.y, pOut.x, pOut.y)
            }
            close()
          } else {
            moveTo(mapped[0].x, mapped[0].y)
            for (i in 1 until 4) lineTo(mapped[i].x, mapped[i].y)
            close()
          }
        }
        val activeColor = if (isIdCard) Color(0xFF22C55E) else OrangePrimary
        drawPath(path, color = activeColor.copy(alpha = 0.16f))
        drawPath(
          path,
          color = activeColor,
          style = Stroke(width = 3.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
        // Corner reticle accents showing exact detected vertices
        mapped.forEachIndexed { i, pt ->
          val prev = mapped[(i + 3) % 4]
          val next = mapped[(i + 1) % 4]
          val t = 0.14f
          val arm1 = Offset(pt.x + (prev.x - pt.x) * t, pt.y + (prev.y - pt.y) * t)
          val arm2 = Offset(pt.x + (next.x - pt.x) * t, pt.y + (next.y - pt.y) * t)
          drawLine(Color.White, arm1, pt, strokeWidth = 3.5.dp.toPx(), cap = StrokeCap.Round)
          drawLine(Color.White, pt, arm2, strokeWidth = 3.5.dp.toPx(), cap = StrokeCap.Round)
          drawCircle(Color.White, radius = 5.5.dp.toPx(), center = pt)
          drawCircle(activeColor, radius = 5.5.dp.toPx(), center = pt, style = Stroke(width = 2.5.dp.toPx()))
        }
      } else if (detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD) {
        // Subtle ISO/IEC 7810 ID-1 guide frame when no lock yet so user places card neatly
        val guideW = size.width * 0.84f
        val guideH = guideW / IdCardSpec.ID1_ASPECT_RATIO.toFloat()
        val gx = (size.width - guideW) / 2f
        val gy = (size.height - guideH) / 2f - 24.dp.toPx()
        val r = guideW * (IdCardSpec.ID1_CORNER_RADIUS_MM / IdCardSpec.ID1_WIDTH_MM).toFloat()
        drawRoundRect(
          color = Color.White.copy(alpha = 0.65f),
          topLeft = Offset(gx, gy),
          size = Size(guideW, guideH),
          cornerRadius = CornerRadius(r, r),
          style = Stroke(
            width = 2.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(18f, 12f)),
          ),
        )
      }
    }

    // Top control bar
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .statusBarsPadding()
        .padding(horizontal = 12.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = onBack,
        modifier = Modifier
          .background(Color.Black.copy(alpha = 0.48f), CircleShape)
          .testTag("camera_back_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }

      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Black.copy(alpha = 0.60f),
      ) {
        Text(
          text = modeLabel,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(
          onClick = { onToggleAutoDetect(!autoDetectEnabled) },
          modifier = Modifier
            .background(
              if (autoDetectEnabled) OrangePrimary.copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.48f),
              CircleShape,
            )
            .testTag("camera_autodetect_toggle"),
        ) {
          Icon(
            Icons.Rounded.AutoFixHigh,
            contentDescription = "Toggle edge detection",
            tint = Color.White,
          )
        }
        IconButton(
          onClick = {
            torchEnabled = !torchEnabled
            cameraRef?.cameraControl?.enableTorch(torchEnabled)
          },
          modifier = Modifier
            .background(Color.Black.copy(alpha = 0.48f), CircleShape)
            .testTag("camera_torch_toggle"),
        ) {
          Icon(
            if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
            contentDescription = "Toggle flash torch",
            tint = if (torchEnabled) OrangePrimary else Color.White,
          )
        }
      }
    }

    // Status pill right above bottom shutter bar
    val statusText = when {
      !autoDetectEnabled -> "Auto edge detection off"
      detectedQuad != null && detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD -> "ID corners locked — tap shutter"
      detectedQuad != null -> "Borders locked — tap shutter"
      detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD -> "Align ID card inside guide"
      else -> "Place paper on a contrasting surface"
    }
    Surface(
      shape = RoundedCornerShape(999.dp),
      color = when {
        detectedQuad != null && autoDetectEnabled && detectionMode == DocumentEdgeDetector.DetectionMode.ID_CARD -> Color(0xFF16A34A).copy(alpha = 0.92f)
        detectedQuad != null && autoDetectEnabled -> OrangePrimary.copy(alpha = 0.92f)
        else -> Color.Black.copy(alpha = 0.56f)
      },
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .navigationBarsPadding()
        .padding(bottom = 128.dp),
    ) {
      Text(
        text = statusText,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Medium,
        color = Color.White,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp),
      )
    }

    if (cameraError != null) {
      Surface(
        modifier = Modifier
          .align(Alignment.Center)
          .padding(24.dp),
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.errorContainer,
      ) {
        Column(
          modifier = Modifier.padding(16.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          Text(cameraError.orEmpty(), color = MaterialTheme.colorScheme.onErrorContainer)
          OutlinedButton(
            onClick = {
              photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            },
          ) {
            Text("Import Image Instead")
          }
        }
      }
    }

    // Bottom shutter bar
    Row(
      modifier = Modifier
        .align(Alignment.BottomCenter)
        .fillMaxWidth()
        .background(Color.Black.copy(alpha = 0.62f))
        .navigationBarsPadding()
        .padding(horizontal = 24.dp, vertical = 20.dp),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(
        onClick = {
          photoPickerLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        },
        modifier = Modifier
          .background(Color.White.copy(alpha = 0.16f), CircleShape)
          .testTag("camera_gallery_button"),
      ) {
        Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Import from gallery", tint = Color.White)
      }

      // 72.dp vivid orange shutter button
      Box(
        modifier = Modifier
          .size(72.dp)
          .border(4.dp, Color.White, CircleShape)
          .padding(6.dp)
          .background(if (isCapturing) Color.Gray else OrangePrimary, CircleShape)
          .clickable(enabled = !isCapturing && cameraError == null) {
            val capture = imageCaptureRef ?: return@clickable
            val lockedAtCapture = if (autoDetectEnabled) {
              detectedQuad?.takeIf { DocumentEdgeDetector.isValidConvexQuad(it) }
            } else {
              null
            }
            isCapturing = true
            val outFile = File(context.cacheDir, "capture_${System.currentTimeMillis()}.jpg")
            val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
            capture.takePicture(
              opts,
              mainExecutor,
              object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                  isCapturing = false
                  onCaptured(outFile, lockedAtCapture)
                }

                override fun onError(exception: ImageCaptureException) {
                  isCapturing = false
                  cameraError = exception.message ?: "Capture failed"
                }
              },
            )
          }
          .testTag("camera_shutter_button"),
      )

      Spacer(modifier = Modifier.size(48.dp))
    }
  }
}
