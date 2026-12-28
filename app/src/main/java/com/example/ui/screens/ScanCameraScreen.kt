package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.view.Display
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.R
import com.example.core.model.DocumentQuad
import com.example.engine.scan.DocumentEdgeDetector
import java.io.File
import java.util.concurrent.Executors

@Composable
fun ScanCameraScreen(
  modeLabel: String,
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
  var detectedQuad by remember { mutableStateOf(DocumentQuad.FULL) }
  var cameraError by remember { mutableStateOf<String?>(null) }
  var isCapturing by remember { mutableStateOf(false) }
  var cameraRef by remember { mutableStateOf<Camera?>(null) }
  var imageCaptureRef by remember { mutableStateOf<ImageCapture?>(null) }

  val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
  DisposableEffect(Unit) {
    onDispose {
      analyzerExecutor.shutdown()
    }
  }

  if (!hasCameraPermission) {
    Box(
      modifier = Modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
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
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(56.dp),
        )
        Text("Camera Access Required", style = MaterialTheme.typography.headlineSmall)
        Text(
          text = stringResource(R.string.permission_camera_rationale),
          style = MaterialTheme.typography.bodyMedium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          textAlign = TextAlign.Center,
        )
        Button(
          onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
          modifier = Modifier.height(48.dp).testTag("grant_camera_button"),
        ) {
          Text("Grant Camera Permission")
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
        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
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

    DisposableEffect(lifecycleOwner, autoDetectEnabled) {
      val providerFuture = ProcessCameraProvider.getInstance(context)
      val executor = ContextCompat.getMainExecutor(context)
      var provider: ProcessCameraProvider? = null
      providerFuture.addListener({
        runCatching {
          provider = providerFuture.get()
          val rotation = view.display?.rotation ?: AndroidSurface.ROTATION_0
          val preview = Preview.Builder()
            .setTargetRotation(rotation)
            .build()
            .also { it.setSurfaceProvider(previewView.surfaceProvider) }

          val capture = ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .setTargetRotation(rotation)
            .build()
          imageCaptureRef = capture

          val analysis = ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_YUV_420_888)
            .setTargetRotation(rotation)
            .build()
            .also { useCase ->
              useCase.setAnalyzer(analyzerExecutor) { proxy ->
                try {
                  if (autoDetectEnabled) {
                    val plane = proxy.planes.firstOrNull()
                    if (plane != null) {
                      val buffer = plane.buffer
                      val bytes = ByteArray(buffer.remaining())
                      buffer.get(bytes)
                      val quad = DocumentEdgeDetector.detectQuadFromLuma(
                        luma = bytes,
                        width = proxy.width,
                        height = proxy.height,
                        rowStride = plane.rowStride,
                      )
                      detectedQuad = quad
                    }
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
          cameraError = null
        }.onFailure { err ->
          cameraError = err.message ?: "Camera unavailable on this device"
        }
      }, executor)

      onDispose {
        runCatching { provider?.unbindAll() }
      }
    }

    // Live detected boundary overlay
    if (autoDetectEnabled) {
      Canvas(modifier = Modifier.fillMaxSize()) {
        val pts = detectedQuad.asList().map { Offset(it.x * size.width, it.y * size.height) }
        val path = Path().apply {
          moveTo(pts[0].x, pts[0].y)
          for (i in 1 until 4) lineTo(pts[i].x, pts[i].y)
          close()
        }
        drawPath(path, color = Color(0x286DD5CE))
        drawPath(path, color = Color(0xFFF5B06C), style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round))
        pts.forEach { pt ->
          drawCircle(Color(0xFFF5B06C), radius = 6.dp.toPx(), center = pt)
        }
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
          .background(Color.Black.copy(alpha = 0.45f), CircleShape)
          .testTag("camera_back_button"),
      ) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }

      Surface(
        shape = RoundedCornerShape(999.dp),
        color = Color.Black.copy(alpha = 0.55f),
      ) {
        Text(
          text = modeLabel,
          style = MaterialTheme.typography.labelMedium,
          color = Color.White,
          modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
      }

      Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        IconButton(
          onClick = { onToggleAutoDetect(!autoDetectEnabled) },
          modifier = Modifier
            .background(
              if (autoDetectEnabled) Color(0xFF0D4F4F).copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.45f),
              CircleShape
            )
            .testTag("camera_autodetect_toggle"),
        ) {
          Icon(
            Icons.Rounded.AutoFixHigh,
            contentDescription = "Toggle edge detection",
            tint = if (autoDetectEnabled) Color(0xFF6DD5CE) else Color.White,
          )
        }
        IconButton(
          onClick = {
            torchEnabled = !torchEnabled
            cameraRef?.cameraControl?.enableTorch(torchEnabled)
          },
          modifier = Modifier
            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
            .testTag("camera_torch_toggle"),
        ) {
          Icon(
            if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
            contentDescription = "Toggle flash torch",
            tint = if (torchEnabled) Color(0xFFF5B06C) else Color.White,
          )
        }
      }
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
        .background(Color.Black.copy(alpha = 0.58f))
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

      // 72.dp shutter button
      Box(
        modifier = Modifier
          .size(72.dp)
          .border(4.dp, Color.White, CircleShape)
          .padding(6.dp)
          .background(if (isCapturing) Color.Gray else Color(0xFFF5B06C), CircleShape)
          .clickable(enabled = !isCapturing && cameraError == null) {
            val capture = imageCaptureRef ?: return@clickable
            isCapturing = true
            val outFile = File(context.cacheDir, "capture_${System.currentTimeMillis()}.jpg")
            val opts = ImageCapture.OutputFileOptions.Builder(outFile).build()
            capture.takePicture(
              opts,
              ContextCompat.getMainExecutor(context),
              object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                  isCapturing = false
                  onCaptured(outFile, if (autoDetectEnabled) detectedQuad else null)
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
