package com.zhangyuanquan.safebox.ui

import com.zhangyuanquan.safebox.core.L

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScanner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.zhangyuanquan.safebox.core.ScanPayload
import com.zhangyuanquan.safebox.core.Totp
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 扫码填入两步验证。
 *
 * 这里刻意用 PreviewView.FIT_CENTER：**整帧完整显示，不裁切**。
 * 之前 WebView 版一直解决不了的「二维码被放大、装不下」，根因是预览层按容器比例 cover 裁切，
 * 加上请求了非传感器比例的分辨率，等于多了一层数字变焦。CameraX 的 PreviewView 直接拿
 * 传感器的真实帧，FIT_CENTER 不裁一刀，视野是多少就看到多少。
 */
@Composable
fun ScanScreen(
    onCancel: () -> Unit,
    onParsed: (Totp.Parsed) -> Unit
) {
    val ctx = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    var granted by remember { mutableStateOf(hasCamera(ctx)) }
    val permLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted = it }

    var tip by remember { mutableStateOf(L.t("scanscreen.0")) }
    var torchOn by remember { mutableStateOf(false) }
    var hasTorch by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }

    // 只扫描一次：拿到 otpauth 就置位，后续帧直接丢弃，避免重复回调
    val done = remember { AtomicBoolean(false) }
    val disposed = remember { AtomicBoolean(false) }
    val scanner: BarcodeScanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )
    }
    val analyzerExecutor = remember { Executors.newSingleThreadExecutor() }
    var provider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var previewView by remember { mutableStateOf<PreviewView?>(null) }

    LaunchedEffect(Unit) {
        if (!granted) permLauncher.launch(Manifest.permission.CAMERA)
    }

    fun accept(raw: String) {
        // 识别回调可能晚于页面退出：已退出或已出结果就不再回填
        if (disposed.get() || done.get()) return
        val parsed = runCatching { ScanPayload.parse(raw) }
        parsed.onSuccess {
            done.set(true)
            onParsed(it)
        }.onFailure {
            // 认出来了但不是验证器码：提示一次，继续扫
            tip = it.message ?: L.t("scanscreen.1")
        }
    }

    // 相册选图走 SAF，不需要读存储权限
    val pickLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        ExternalFlow.end()
        if (uri == null) return@rememberLauncherForActivityResult
        tip = L.t("scanscreen.2")
        scope.launch {
            // 读图放 IO 线程：大图在主线程解码会明显卡一下
            val img = withContext(Dispatchers.IO) {
                runCatching { InputImage.fromFilePath(ctx, uri) }
            }
            img.onFailure { tip = L.t("scanscreen.3") }
                .onSuccess { image ->
                    val task = runCatching { scanner.process(image) }.getOrNull()
                    if (task == null) {
                        tip = L.t("scanscreen.4")
                    } else {
                        task
                            .addOnSuccessListener { codes ->
                                val raw = codes.firstNotNullOfOrNull { it.rawValue }
                                if (raw == null) tip = L.t("scanscreen.5") else accept(raw)
                            }
                            .addOnFailureListener { tip = L.t("scanscreen.6") }
                    }
                }
        }
    }

    // 从系统设置里授权回来时，自动接上相机（否则要再点一次「重新申请」）
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) granted = hasCamera(ctx)
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    // 绑定相机
    LaunchedEffect(granted, previewView) {
        val view = previewView
        if (!granted || view == null) return@LaunchedEffect

        val future = ProcessCameraProvider.getInstance(ctx)
        future.addListener({
            // 扫码页已经退出：别再绑相机，否则相机会一直挂在 Activity 上，还会往已关闭的线程池投帧
            if (disposed.get()) return@addListener
            val p = runCatching { future.get() }.getOrNull() ?: run {
                tip = L.t("scanscreen.7")
                return@addListener
            }
            provider = p

            val preview = Preview.Builder().build().also { it.surfaceProvider = view.surfaceProvider }

            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                // 1280×720 对 ML Kit 足够，再高只是白烧电
                .setResolutionSelector(
                    ResolutionSelector.Builder()
                        .setResolutionStrategy(
                            ResolutionStrategy(
                                Size(1280, 720),
                                ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                            )
                        )
                        .build()
                )
                .build()

            analysis.setAnalyzer(analyzerExecutor) { proxy ->
                val media = proxy.image
                if (media == null || done.get()) {
                    proxy.close()
                    return@setAnalyzer
                }
                val input = InputImage.fromMediaImage(media, proxy.imageInfo.rotationDegrees)
                // dispose 关掉 scanner 后，在途帧再调 process 会抛 IllegalStateException，
                // 这里是 CameraX 的线程，抛出去就是崩溃
                val task = runCatching { scanner.process(input) }.getOrNull()
                if (task == null) {
                    proxy.close()
                    return@setAnalyzer
                }
                task
                    .addOnSuccessListener { codes ->
                        if (done.get()) return@addOnSuccessListener
                        val raw = codes.firstNotNullOfOrNull { it.rawValue } ?: return@addOnSuccessListener
                        if (ScanPayload.looksLikeOtp(raw)) {
                            ContextCompat.getMainExecutor(ctx).execute { accept(raw) }
                        } else {
                            ContextCompat.getMainExecutor(ctx).execute {
                                if (!done.get()) tip = L.t("scanscreen.8")
                            }
                        }
                    }
                    .addOnCompleteListener { proxy.close() }
            }

            runCatching {
                p.unbindAll()
                val c = p.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                camera = c
                hasTorch = c.cameraInfo.hasFlashUnit()
                tip = L.t("scanscreen.9")
            }.onFailure {
                tip = L.f("scanscreen.10", it.message ?: L.t("scanscreen.19"))
            }
        }, ContextCompat.getMainExecutor(ctx))
    }

    DisposableEffect(Unit) {
        onDispose {
            disposed.set(true)
            runCatching { provider?.unbindAll() }
            runCatching { scanner.close() }
            analyzerExecutor.shutdown()
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        if (granted) {
            AndroidView(
                factory = { c ->
                    PreviewView(c).apply {
                        scaleType = PreviewView.ScaleType.FIT_CENTER
                        implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    }.also { previewView = it }
                },
                modifier = Modifier.fillMaxSize()
            )
            GuideFrame()
        }

        // 顶部
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RoundIcon(L.t("scanscreen.11")) { onCancel() }
            Spacer(Modifier.weight(1f))
            if (granted && hasTorch) {
                RoundIcon(if (torchOn) L.t("scanscreen.12") else L.t("scanscreen.13")) {
                    torchOn = !torchOn
                    runCatching { camera?.cameraControl?.enableTorch(torchOn) }
                }
            }
        }

        // 底部
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                tip,
                fontSize = 13.sp,
                color = Color(0xFFE6E1D6),
                modifier = Modifier.padding(bottom = 18.dp)
            )
            if (granted) {
                Text(
                    L.t("scanscreen.14"),
                    fontSize = 14.sp,
                    color = C.Gold,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable {
                            ExternalFlow.begin()
                            pickLauncher.launch("image/*")
                        }
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                )
            } else {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        L.t("scanscreen.15"),
                        fontSize = 12.5.sp,
                        color = Color(0xFFB9B2A4)
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        Text(
                            L.t("scanscreen.16"),
                            fontSize = 14.sp,
                            color = C.Gold,
                            modifier = Modifier
                                .clickable { permLauncher.launch(Manifest.permission.CAMERA) }
                                .padding(8.dp)
                        )
                        Text(
                            L.t("scanscreen.17"),
                            fontSize = 14.sp,
                            color = C.Gold,
                            modifier = Modifier
                                .clickable {
                                    ExternalFlow.begin()
                                    ctx.startActivity(
                                        Intent(
                                            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                            Uri.fromParts("package", ctx.packageName, null)
                                        )
                                    )
                                }
                                .padding(8.dp)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        L.t("scanscreen.18"),
                        fontSize = 14.sp,
                        color = C.Gold,
                        modifier = Modifier
                            .clickable {
                            ExternalFlow.begin()
                            pickLauncher.launch("image/*")
                        }
                            .padding(8.dp)
                    )
                }
            }
        }
    }
}

/** 四角参考框。只是给个大概位置，画面里任何地方能认出就算成功。 */
@Composable
private fun GuideFrame() {
    Canvas(modifier = Modifier.fillMaxSize()) {
        val side = minOf(size.width, size.height) * 0.72f
        val left = (size.width - side) / 2f
        val top = (size.height - side) / 2f
        val arm = side * 0.18f
        val w = 3.dp.toPx()
        val col = Color(0xCCFFFFFF)

        fun line(x1: Float, y1: Float, x2: Float, y2: Float) {
            drawLine(col, Offset(x1, y1), Offset(x2, y2), strokeWidth = w, cap = StrokeCap.Round)
        }
        // 左上
        line(left, top, left + arm, top)
        line(left, top, left, top + arm)
        // 右上
        line(left + side, top, left + side - arm, top)
        line(left + side, top, left + side, top + arm)
        // 左下
        line(left, top + side, left + arm, top + side)
        line(left, top + side, left, top + side - arm)
        // 右下
        line(left + side, top + side, left + side - arm, top + side)
        line(left + side, top + side, left + side, top + side - arm)
    }
}

@Composable
private fun RoundIcon(text: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(44.dp)
            .background(Color(0x66000000), CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(text, fontSize = 12.sp, color = Color(0xFFEDE8DC))
    }
}

private fun hasCamera(ctx: Context): Boolean =
    ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) ==
        PackageManager.PERMISSION_GRANTED
