package com.ccdc321.jianwei.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.journeyapps.barcodescanner.BarcodeEncoder
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.DecoratedBarcodeView
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val iconCache = object : android.util.LruCache<String, Bitmap>(256) {}

private fun drawableToBitmap(drawable: Drawable, sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bmp)
    drawable.setBounds(0, 0, sizePx, sizePx)
    drawable.draw(canvas)
    return bmp
}

@Composable
fun AppIcon(
    packageName: String,
    label: String?,
    modifier: Modifier = Modifier.size(40.dp)
) {
    val context = LocalContext.current
    var bitmap by remember(packageName) { mutableStateOf(iconCache.get(packageName)) }

    LaunchedEffect(packageName) {
        if (bitmap == null) {
            val bmp = withContext(Dispatchers.IO) {
                runCatching {
                    val d = context.packageManager.getApplicationIcon(packageName)
                    val size = (48 * context.resources.displayMetrics.density).toInt().coerceAtLeast(48)
                    drawableToBitmap(d, size)
                }.getOrNull()
            }
            if (bmp != null) {
                iconCache.put(packageName, bmp)
                bitmap = bmp
            }
        }
    }

    val current = bitmap
    if (current != null) {
        Image(
            bitmap = current.asImageBitmap(),
            contentDescription = null,
            modifier = modifier.clip(RoundedCornerShape(9.dp))
        )
    } else {
        Box(
            modifier
                .clip(RoundedCornerShape(9.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(
                (label ?: packageName).take(1).uppercase(),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@Composable
fun ExportOptionsDialog(
    title: String,
    onDismiss: () -> Unit,
    onDownload: () -> Unit,
    onShare: () -> Unit,
    onQr: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("导出快照") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(title, style = MaterialTheme.typography.bodySmall)
                Button(onClick = { onDownload(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text("保存 JSON 到 下载/DiffLens")
                }
                OutlinedButton(onClick = { onShare(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text("分享 JSON 文件")
                }
                OutlinedButton(onClick = { onQr(); onDismiss() }, modifier = Modifier.fillMaxWidth()) {
                    Text("生成二维码 / 分片二维码")
                }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("关闭") } }
    )
}

@Composable
fun QrExportDialog(title: String, chunks: List<String>, onDismiss: () -> Unit) {
    var index by remember { mutableIntStateOf(0) }
    var bmp by remember { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(index, chunks) {
        bmp = withContext(Dispatchers.Default) {
            runCatching {
                BarcodeEncoder().encodeBitmap(chunks[index], BarcodeFormat.QR_CODE, 720, 720)
            }.getOrNull()
        }
    }

    LaunchedEffect(chunks.size) {
        if (chunks.size > 1) {
            while (true) {
                delay(650)
                index = (index + 1) % chunks.size
            }
        }
    }

    Dialog(onDismissRequest = onDismiss) {
        Card(Modifier.fillMaxWidth()) {
            Column(
                Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(12.dp))
                val qr = bmp
                if (qr != null) {
                    Image(
                        bitmap = qr.asImageBitmap(),
                        contentDescription = "快照二维码",
                        modifier = Modifier.size(280.dp)
                    )
                } else {
                    Box(Modifier.size(280.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                if (chunks.size > 1) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "第 ${index + 1}/${chunks.size} 帧，自动轮播；另一台手机选择“扫码导入”并对准全部帧。",
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = onDismiss) { Text("关闭") }
            }
        }
    }
}

@Composable
fun QrImportDialog(
    hint: String?,
    onScanned: (String) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    var hasCamera by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCamera = it
    }

    LaunchedEffect(Unit) {
        if (!hasCamera) launcher.launch(Manifest.permission.CAMERA)
    }

    Dialog(onDismissRequest = onCancel) {
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text("扫码导入快照", fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(10.dp))
                if (hasCamera) {
                    AndroidView(
                        factory = { ctx ->
                            DecoratedBarcodeView(ctx).apply {
                                decodeContinuous(object : BarcodeCallback {
                                    override fun barcodeResult(result: BarcodeResult?) {
                                        result?.text?.let(onScanned)
                                    }

                                    override fun possibleResultPoints(
                                        resultPoints: MutableList<com.google.zxing.ResultPoint>?
                                    ) = Unit
                                })
                                resume()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(320.dp),
                        onRelease = { it.pause() }
                    )
                } else {
                    Text("需要相机权限才能扫码。可改用“选择文件导入”。")
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    hint ?: "对准二维码；分片码会自动累计。",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onCancel, modifier = Modifier.align(Alignment.End)) {
                    Text("完成 / 取消")
                }
            }
        }
    }
}
