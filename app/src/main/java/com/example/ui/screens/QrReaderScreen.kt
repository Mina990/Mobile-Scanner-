package com.example.ui.screens

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.QrCodeScanner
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.engine.qr.QrDecoder
import com.example.ui.theme.ObsidianBg
import com.example.ui.theme.ObsidianSurface
import com.example.ui.theme.OrangePrimary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

@Composable
fun QrReaderScreen(
  onBack: () -> Unit,
  onCopied: () -> Unit,
) {
  BackHandler(onBack = onBack)

  val context = LocalContext.current
  val lifecycleOwner = LocalLifecycleOwner.current
  val scope = rememberCoroutineScope()

  var hasPermission by remember {
    mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
  }
  var decodedResult by remember { mutableStateOf<QrDecoder.DecodeResult?>(null) }

  val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
    hasPermission = granted
  }
  val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
    if (uri != null) {
      scope.launch {
        val res = withContext(Dispatchers.IO) {
          val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
          context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
          }
          val sample = QrDecoder.computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDimension = 1600)
          val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
          context.contentResolver.openInputStream(uri)?.use { stream ->
            val bmp = BitmapFactory.decodeStream(stream, null, decodeOpts)
            bmp?.let { QrDecoder.decodeBitmap(it).also { _ -> bmp.recycle() } }
          }
        }
        if (res != null) decodedResult = res
      }
    }
  }

  LaunchedEffect(Unit) {
    if (!hasPermission) permLauncher.launch(Manifest.permission.CAMERA)
  }

  val executor = remember { Executors.newSingleThreadExecutor() }
  DisposableEffect(Unit) {
    onDispose { executor.shutdown() }
  }

  Column(
    modifier = Modifier
      .fillMaxSize()
      .background(ObsidianBg)
      .statusBarsPadding()
      .navigationBarsPadding(),
  ) {
    Row(
      modifier = Modifier
        .fillMaxWidth()
        .padding(8.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      IconButton(onClick = onBack, modifier = Modifier.testTag("qr_back_button")) {
        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
      }
      Column(modifier = Modifier.weight(1f)) {
        Text("QR & Barcode Reader", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = Color.White)
        Text("100% offline • ZXing Core 3.5.4", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.65f))
      }
      IconButton(
        onClick = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
        modifier = Modifier.testTag("qr_gallery_button"),
      ) {
        Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Scan from gallery", tint = Color.White)
      }
    }

    Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
      if (hasPermission) {
        AndroidView(
          factory = { ctx ->
            PreviewView(ctx).also { previewView ->
              val providerFuture = ProcessCameraProvider.getInstance(ctx)
              providerFuture.addListener({
                val provider = providerFuture.get()
                val preview = Preview.Builder().build().apply {
                  setSurfaceProvider(previewView.surfaceProvider)
                }
                val analysis = ImageAnalysis.Builder()
                  .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                  .build()
                analysis.setAnalyzer(executor) { proxy ->
                  try {
                    val plane = proxy.planes.firstOrNull()
                    if (plane != null) {
                      val buf = plane.buffer
                      buf.rewind()
                      val bytes = ByteArray(buf.remaining())
                      buf.get(bytes)
                      val found = QrDecoder.decodeYuv(
                        planeBytes = bytes,
                        width = proxy.width,
                        height = proxy.height,
                        rowStride = plane.rowStride,
                        pixelStride = plane.pixelStride,
                        rotationDegrees = proxy.imageInfo.rotationDegrees,
                      )
                      if (found != null) decodedResult = found
                    }
                  } finally {
                    proxy.close()
                  }
                }
                runCatching {
                  provider.unbindAll()
                  provider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, analysis)
                }
              }, ContextCompat.getMainExecutor(ctx))
            }
          },
          modifier = Modifier.fillMaxSize(),
        )
        Box(
          modifier = Modifier
            .align(Alignment.Center)
            .size(230.dp)
            .border(3.dp, OrangePrimary, RoundedCornerShape(20.dp)),
        )
      } else {
        Column(
          modifier = Modifier.align(Alignment.Center).padding(24.dp),
          horizontalAlignment = Alignment.CenterHorizontally,
          verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
          Icon(Icons.Rounded.QrCodeScanner, contentDescription = null, tint = OrangePrimary, modifier = Modifier.size(56.dp))
          Text("Camera permission needed for live QR scanning", color = Color.White)
          OutlinedButton(onClick = { galleryLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }) {
            Text("Scan from gallery instead")
          }
        }
      }
    }

    // Decoded Result Sheet
    Surface(
      shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
      color = ObsidianSurface,
      modifier = Modifier.fillMaxWidth(),
    ) {
      Column(
        modifier = Modifier.padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        val res = decodedResult
        if (res != null) {
          Text("Detected • ${res.format}", style = MaterialTheme.typography.labelMedium, color = OrangePrimary, fontWeight = FontWeight.Bold)
          Text(res.text, style = MaterialTheme.typography.bodyMedium, color = Color.White)
          Button(
            onClick = {
              val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
              cm.setPrimaryClip(ClipData.newPlainText("QR Code", res.text))
              onCopied()
            },
            colors = ButtonDefaults.buttonColors(containerColor = OrangePrimary),
            modifier = Modifier.fillMaxWidth().height(48.dp).testTag("qr_copy_button"),
          ) {
            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Copy text")
          }
        } else {
          Text("Point the camera at any QR code or barcode", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
      }
    }
  }
}
