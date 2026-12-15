package com.hayat.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executor

/**
 * Camera dekh kar sawal poochne ka screen: live preview dikhti hai, beech wala button dabate hi
 * ek tasveer li jaati hai aur yeh screen band ho jata hai — agla jumla (Home chat mein) HAYAT
 * isi tasveer ko dekh kar jawab deti hai.
 */
@Composable
fun CameraView(onCaptured: (Bitmap) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var front by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { c ->
                PreviewView(c).also { pv ->
                    pv.scaleType = PreviewView.ScaleType.FILL_CENTER
                }
            },
            update = { pv ->
                val providerFuture = ProcessCameraProvider.getInstance(ctx)
                providerFuture.addListener({
                    try {
                        val provider = providerFuture.get()
                        val preview = Preview.Builder().build().also { it.setSurfaceProvider(pv.surfaceProvider) }
                        val capture = ImageCapture.Builder()
                            .setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY)
                            .build()
                        val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                        provider.unbindAll()
                        provider.bindToLifecycle(lifecycleOwner, selector, preview, capture)
                        imageCapture = capture
                        error = null
                    } catch (e: Exception) {
                        error = "Camera nahi khul saki."
                    }
                }, ContextCompat.getMainExecutor(ctx))
            }
        )

        // Upar: band karne aur agla/peechla camera badalne ke buttons
        Box(
            Modifier.fillMaxSize().padding(18.dp),
        ) {
            Box(
                Modifier.align(Alignment.TopStart).size(44.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)).clickable { onClose() },
                contentAlignment = Alignment.Center
            ) { Text("✕", color = Color.White, fontSize = 20.sp) }

            Box(
                Modifier.align(Alignment.TopEnd).size(44.dp).clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.18f)).clickable { front = !front },
                contentAlignment = Alignment.Center
            ) { Text("🔄", fontSize = 20.sp) }

            if (error != null) {
                Text(error ?: "", color = Color.White, fontSize = 14.sp, modifier = Modifier.align(Alignment.Center))
            }

            Text(
                "Jo dikhana hai usay camera ke saamne rakhein, phir neeche dabayein",
                color = Color.White, fontSize = 13.sp,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 110.dp)
            )

            Box(
                Modifier.align(Alignment.BottomCenter).padding(bottom = 26.dp).size(76.dp)
                    .clip(CircleShape).background(Color.White.copy(alpha = 0.25f))
                    .clickable {
                        val cap = imageCapture ?: return@clickable
                        cap.takePicture(
                            ContextCompat.getMainExecutor(ctx),
                            object : ImageCapture.OnImageCapturedCallback() {
                                override fun onCaptureSuccess(image: ImageProxy) {
                                    val bmp = imageProxyToBitmap(image)
                                    image.close()
                                    if (bmp != null) onCaptured(bmp) else { error = "Tasveer nahi li ja saki."; }
                                }

                                override fun onError(exc: ImageCaptureException) {
                                    error = "Tasveer nahi li ja saki."
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.size(60.dp).clip(CircleShape).background(Color.White))
            }
        }
    }
}

private fun imageProxyToBitmap(image: ImageProxy): Bitmap? {
    return try {
        val buffer = image.planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rot = image.imageInfo.rotationDegrees
        if (rot != 0) {
            val m = Matrix().apply { postRotate(rot.toFloat()) }
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, m, true)
        }
        bmp
    } catch (_: Exception) {
        null
    }
}
