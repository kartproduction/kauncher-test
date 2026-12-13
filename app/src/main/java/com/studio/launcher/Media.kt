package com.studio.launcher

import android.Manifest
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date

// Kauncher's own camera and voice recorder. Photos and recordings are stored inside the app.
private fun mediaDir(ctx: Context, sub: String): File = File(ctx.filesDir, sub).apply { mkdirs() }

private fun listMedia(dir: File): List<File> =
    (dir.listFiles() ?: emptyArray()).filter { it.isFile && it.length() > 0 }.sortedByDescending { it.lastModified() }

private fun hasPermission(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

private fun loadBitmap(path: String, target: Int): ImageBitmap? = try {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    var s = 1
    while (bounds.outWidth / (s * 2) >= target && bounds.outHeight / (s * 2) >= target) s *= 2
    val bmp = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = s })
    if (bmp == null) null else {
        val rot = when (ExifInterface(path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val out = if (rot != 0f) Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rot) }, true) else bmp
        out.asImageBitmap()
    }
} catch (e: Exception) { null }

// Copies a photo or recording to the phone's normal gallery or music folder.
private fun exportFile(ctx: Context, f: File, image: Boolean): Boolean = try {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
        put(MediaStore.MediaColumns.MIME_TYPE, if (image) "image/jpeg" else "audio/mp4")
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, if (image) "Pictures/Kauncher" else "Music/Kauncher")
    }
    val uri = ctx.contentResolver.insert(
        if (image) MediaStore.Images.Media.EXTERNAL_CONTENT_URI else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values
    )
    if (uri == null) false else {
        ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
        true
    }
} catch (e: Exception) { false }

private fun openAppSettings(ctx: Context) {
    try {
        ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
    } catch (e: Exception) { }
}

@Composable
private fun TextButton(label: String, color: Color, onClick: () -> Unit) {
    Text(label, color = color, fontSize = 13.sp, fontFamily = KMono, modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { onClick() }.padding(vertical = 9.dp, horizontal = 6.dp))
}

// ================= Kamera (camera: photos and video, with zoom) =================
private fun isVideo(f: File) = f.extension.equals("mp4", ignoreCase = true)

private fun loadVideoFrame(path: String): ImageBitmap? = try {
    val m = MediaMetadataRetriever()
    m.setDataSource(path)
    val fr = m.getFrameAtTime(0)
    m.release()
    fr?.let { Bitmap.createScaledBitmap(it, 320, (320f * it.height / it.width).toInt().coerceAtLeast(1), true).asImageBitmap() }
} catch (e: Exception) { null }

private fun exportVideo(ctx: Context, f: File): Boolean = try {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, f.name)
        put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
        if (Build.VERSION.SDK_INT >= 29) put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Kauncher")
    }
    val uri = ctx.contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
    if (uri == null) false else {
        ctx.contentResolver.openOutputStream(uri)?.use { out -> f.inputStream().use { it.copyTo(out) } }
        true
    }
} catch (e: Exception) { false }

@android.annotation.SuppressLint("MissingPermission")
@Composable
fun CaptureScreen(ctx: Context, ink: Color, mute: Color, surface: Color, line: Color, accent: Color, onClose: () -> Unit) {
    val dir = remember { mediaDir(ctx, "photos") }
    var items by remember { mutableStateOf(listMedia(dir)) }
    var camGranted by remember { mutableStateOf(hasPermission(ctx, Manifest.permission.CAMERA)) }
    var micGranted by remember { mutableStateOf(hasPermission(ctx, Manifest.permission.RECORD_AUDIO)) }
    var gallery by remember { mutableStateOf(false) }
    var viewing by remember { mutableStateOf<File?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var lens by remember { mutableIntStateOf(CameraSelector.LENS_FACING_BACK) }
    var videoMode by remember { mutableStateOf(false) }
    var filming by remember { mutableStateOf(false) }
    var seconds by remember { mutableIntStateOf(0) }
    var zoom by remember { mutableFloatStateOf(1f) }
    var zoomMax by remember { mutableFloatStateOf(1f) }
    var gridOn by remember { mutableStateOf(false) }
    var timerIdx by remember { mutableIntStateOf(0) }            // self-timer: off, 3 s, 10 s
    var countdown by remember { mutableIntStateOf(0) }
    var flash by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val cdJob = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val camHolder = remember { arrayOfNulls<androidx.camera.core.Camera>(1) }
    val recHolder = remember { arrayOfNulls<androidx.camera.video.Recording>(1) }
    val owner = remember { findActivity(ctx) as? ComponentActivity }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        camGranted = hasPermission(ctx, Manifest.permission.CAMERA)
        micGranted = hasPermission(ctx, Manifest.permission.RECORD_AUDIO)
    }
    LaunchedEffect(Unit) { if (!camGranted) ask.launch(arrayOf(Manifest.permission.CAMERA)) }

    val previewView = remember { PreviewView(ctx).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val imageCapture = remember { ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build() }
    val videoCapture = remember {
        androidx.camera.video.VideoCapture.withOutput(
            androidx.camera.video.Recorder.Builder().setQualitySelector(
                androidx.camera.video.QualitySelector.from(
                    androidx.camera.video.Quality.HD,
                    androidx.camera.video.FallbackStrategy.lowerQualityOrHigherThan(androidx.camera.video.Quality.SD)
                )
            ).build()
        )
    }

    fun applyZoom(z: Float) {
        val c = z.coerceIn(1f, zoomMax)
        zoom = c
        camHolder[0]?.cameraControl?.setZoomRatio(c)
    }

    DisposableEffect(camGranted, lens, gallery) {
        val future = ProcessCameraProvider.getInstance(ctx)
        if (camGranted && !gallery && owner != null) {
            future.addListener({
                try {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    val selector = CameraSelector.Builder().requireLensFacing(lens).build()
                    provider.unbindAll()
                    val cam = try {
                        provider.bindToLifecycle(owner, selector, preview, imageCapture, videoCapture)
                    } catch (e: Exception) {
                        provider.unbindAll()
                        provider.bindToLifecycle(owner, selector, preview, imageCapture)   // video not supported together on this phone
                    }
                    camHolder[0] = cam
                    zoomMax = minOf(cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 1f, 10f)
                    zoom = 1f
                    cam.cameraControl.setZoomRatio(1f)
                } catch (e: Exception) { }
            }, ContextCompat.getMainExecutor(ctx))
        }
        onDispose {
            try { recHolder[0]?.stop() } catch (e: Exception) { }
            try { if (future.isDone) future.get().unbindAll() } catch (e: Exception) { }
        }
    }

    fun shoot() {
        try { previewView.display?.let { imageCapture.targetRotation = it.rotation } } catch (e: Exception) { }
        val file = File(dir, "IMG_${System.currentTimeMillis()}.jpg")
        imageCapture.takePicture(
            ImageCapture.OutputFileOptions.Builder(file).build(), ContextCompat.getMainExecutor(ctx),
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) { items = listMedia(dir) }
                override fun onError(e: ImageCaptureException) {
                    Toast.makeText(ctx, tr("Could not take the photo"), Toast.LENGTH_SHORT).show()
                }
            }
        )
    }

    fun startFilm() {
        val file = File(dir, "VID_${System.currentTimeMillis()}.mp4")
        try {
            var pending = videoCapture.output.prepareRecording(ctx, androidx.camera.video.FileOutputOptions.Builder(file).build())
            if (micGranted) pending = pending.withAudioEnabled()
            recHolder[0] = pending.start(ContextCompat.getMainExecutor(ctx)) { ev ->
                if (ev is androidx.camera.video.VideoRecordEvent.Finalize) {
                    recHolder[0] = null; filming = false
                    if (ev.hasError()) file.delete()
                    items = listMedia(dir)
                }
            }
            filming = true
        } catch (e: Exception) {
            Toast.makeText(ctx, tr("Video isn’t available on this camera"), Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(filming) {
        val start = SystemClock.elapsedRealtime()
        while (filming) { seconds = ((SystemClock.elapsedRealtime() - start) / 1000).toInt(); delay(250) }
        seconds = 0
    }

    fun cancelCountdown() { cdJob[0]?.cancel(); cdJob[0] = null; countdown = 0 }

    // Shutter: with the self-timer on, count down first. Tap again while counting to cancel.
    fun pressShutter() {
        if (countdown > 0) { cancelCountdown(); return }
        val act: () -> Unit = {
            if (!videoMode) { scope.launch { flash = true; delay(90); flash = false }; shoot() }
            else if (filming) recHolder[0]?.stop() else startFilm()
        }
        val secs = listOf(0, 3, 10)[timerIdx]
        if (secs == 0 || filming) act()
        else cdJob[0] = scope.launch {
            var k = secs
            while (k > 0) { countdown = k; delay(1000); k-- }
            countdown = 0
            act()
        }
    }

    BackHandler(viewing != null) { viewing = null; confirmDelete = false }
    BackHandler(gallery && viewing == null) { gallery = false }

    val kp = remember(surface) { kPalette(surface == kPalette(true).bg) }
    Box(
        Modifier.fillMaxSize().background(kp.bg).pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            KHeader("Kamera", tr("Photos and video saved on this phone"), kp) { onClose() }
            Spacer(Modifier.height(12.dp))
            if (!gallery) {
                if (!camGranted) {
                    Text(tr("Kauncher needs permission to use the camera."), color = kp.ink, fontSize = 16.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        TextButton(tr("Allow"), kp.ink) { ask.launch(arrayOf(Manifest.permission.CAMERA)) }
                        TextButton(tr("Open settings"), kp.ink) { openAppSettings(ctx) }
                    }
                    Spacer(Modifier.weight(1f))
                } else {
                    Box(
                        Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Color.Black).border(1.dp, kp.line, RoundedCornerShape(24.dp))
                            .pointerInput(zoomMax) { detectTransformGestures { _, _, zc, _ -> applyZoom(zoom * zc) } }
                    ) {
                        AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                        // viewfinder corners and optional rule-of-thirds grid, like the website
                        Canvas(Modifier.fillMaxSize()) {
                            if (gridOn) {
                                val g = Color.White.copy(alpha = 0.35f)
                                for (k in 1..2) {
                                    drawLine(g, Offset(size.width * k / 3f, 0f), Offset(size.width * k / 3f, size.height), 1.dp.toPx())
                                    drawLine(g, Offset(0f, size.height * k / 3f), Offset(size.width, size.height * k / 3f), 1.dp.toPx())
                                }
                            }
                            val c = Color.White.copy(alpha = 0.85f)
                            val l = 24.dp.toPx(); val sw = 2.dp.toPx(); val m = 14.dp.toPx()
                            fun corner(x: Float, y: Float, dx: Float, dy: Float) {
                                drawLine(c, Offset(x, y), Offset(x + dx * l, y), sw)
                                drawLine(c, Offset(x, y), Offset(x, y + dy * l), sw)
                            }
                            corner(m, m, 1f, 1f); corner(size.width - m, m, -1f, 1f)
                            corner(m, size.height - m, 1f, -1f); corner(size.width - m, size.height - m, -1f, -1f)
                        }
                        if (countdown > 0) Text(
                            "$countdown", color = Color.White, fontSize = 120.sp, fontWeight = FontWeight.Light,
                            modifier = Modifier.align(Alignment.Center)
                        )
                        if (flash) Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.85f)))
                        if (filming) Text(
                            "● %d:%02d".format(seconds / 60, seconds % 60), color = Color(0xFFFF6B6B), fontSize = 16.sp,
                            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        KPill(tr("Photo"), kp, solid = !videoMode) { if (!filming) videoMode = false }
                        KPill(tr("Video"), kp, solid = videoMode) {
                            if (!filming) { videoMode = true; if (!micGranted) ask.launch(arrayOf(Manifest.permission.RECORD_AUDIO)) }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
                        KPill("\u2212", kp, solid = false) { applyZoom(zoom / 1.25f) }
                        Text("%.1f\u00d7".format(zoom), color = kp.ink, fontSize = 13.sp, fontFamily = KMono, modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                        KPill("+", kp, solid = false) { applyZoom(zoom * 1.25f) }
                        KPill(tr("Grid") + ": " + (if (gridOn) tr("on") else tr("off")), kp, solid = gridOn) { gridOn = !gridOn }
                        KPill(tr("Timer") + ": " + (if (timerIdx == 0) tr("off") else listOf(0, 3, 10)[timerIdx].toString() + "s"), kp, solid = timerIdx != 0) { if (!filming) { cancelCountdown(); timerIdx = (timerIdx + 1) % 3 } }
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { TextButton(tr("Gallery") + " (${items.size})", kp.ink) { if (!filming) { cancelCountdown(); gallery = true } } }
                        Box(
                            Modifier.size(74.dp).clip(CircleShape).border(3.dp, kp.ink, CircleShape).padding(7.dp)
                                .clip(if (filming) RoundedCornerShape(12.dp) else CircleShape)
                                .background(if (videoMode) kp.red else kp.ink)
                                .clickable { pressShutter() }
                        )
                        Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                            TextButton(tr("Flip"), kp.ink) {
                                if (!filming) lens = if (lens == CameraSelector.LENS_FACING_BACK) CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
                            }
                        }
                    }
                }
            } else {
                TextButton(tr("← Camera"), kp.ink) { gallery = false }
                if (items.isEmpty()) Text(tr("Nothing here yet."), color = kp.mute, fontSize = 15.sp, modifier = Modifier.padding(top = 20.dp))
                LazyVerticalGrid(GridCells.Fixed(3), Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(items, key = { it.path }) { f ->
                        val thumb by produceState<ImageBitmap?>(null, f.path) {
                            value = withContext(Dispatchers.IO) { if (isVideo(f)) loadVideoFrame(f.path) else loadBitmap(f.path, 300) }
                        }
                        Box(Modifier.aspectRatio(1f).clip(RoundedCornerShape(14.dp)).background(kp.card).border(1.dp, kp.line, RoundedCornerShape(14.dp)).clickable { viewing = f }) {
                            thumb?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
                            if (isVideo(f)) Text("▶", color = Color.White, fontSize = 18.sp, modifier = Modifier.align(Alignment.BottomStart).padding(6.dp))
                        }
                    }
                }
            }
        }

        val open = viewing
        if (open != null) {
            Column(Modifier.fillMaxSize().background(kp.bg)) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(tr("← Back"), kp.ink) { viewing = null; confirmDelete = false }
                    Spacer(Modifier.weight(1f))
                    TextButton(tr("Save to gallery"), kp.ink) {
                        val ok = if (isVideo(open)) exportVideo(ctx, open) else exportFile(ctx, open, true)
                        Toast.makeText(ctx, if (ok) "Saved to your gallery" else "Could not save", Toast.LENGTH_SHORT).show()
                    }
                    TextButton(if (confirmDelete) tr("Tap again") else tr("Delete"), kp.ink) {
                        if (!confirmDelete) confirmDelete = true
                        else { open.delete(); items = listMedia(dir); viewing = null; confirmDelete = false }
                    }
                }
                if (isVideo(open)) {
                    key(open.path) {
                        AndroidView(
                            factory = { c ->
                                android.widget.VideoView(c).apply {
                                    setVideoPath(open.path)
                                    val mc = android.widget.MediaController(c)
                                    mc.setAnchorView(this)
                                    setMediaController(mc)
                                    setOnPreparedListener { start() }
                                }
                            },
                            modifier = Modifier.weight(1f).fillMaxWidth()
                        )
                    }
                } else {
                    val big by produceState<ImageBitmap?>(null, open.path) { value = withContext(Dispatchers.IO) { loadBitmap(open.path, 1600) } }
                    Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        big?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Fit) }
                    }
                }
            }
        }
    }
}

// ================= Record (voice recorder) =================
@Composable
fun RecordScreen(ctx: Context, ink: Color, mute: Color, surface: Color, line: Color, accent: Color, autoStart: Boolean = false, onClose: () -> Unit) {
    val dir = remember { mediaDir(ctx, "recordings") }
    var clips by remember { mutableStateOf(listMedia(dir)) }
    var granted by remember { mutableStateOf(hasPermission(ctx, Manifest.permission.RECORD_AUDIO)) }
    var recording by remember { mutableStateOf(false) }
    var elapsed by remember { mutableIntStateOf(0) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf<String?>(null) }
    var confirmId by remember { mutableStateOf<String?>(null) }
    val recorder = remember { arrayOfNulls<MediaRecorder>(1) }
    val current = remember { arrayOfNulls<File>(1) }
    val player = remember { arrayOfNulls<MediaPlayer>(1) }
    var paused by remember { mutableStateOf(false) }
    val pm = remember { LongArray(2) }                      // time spent paused, and when the current pause began
    val levels = remember { mutableStateListOf<Float>().apply { repeat(28) { add(0f) } } }   // live sound meter
    val kordPrefs = remember { ctx.getSharedPreferences("studio", Context.MODE_PRIVATE) }
    var names by remember {
        mutableStateOf(try { val o = org.json.JSONObject(kordPrefs.getString("kordNames", "{}") ?: "{}"); o.keys().asSequence().associateWith { o.getString(it) } } catch (e: Exception) { emptyMap<String, String>() })
    }
    var renaming by remember { mutableStateOf<File?>(null) }
    var renameText by remember { mutableStateOf("") }
    var speed by remember { mutableFloatStateOf(1f) }

    fun setName(f: File, n: String) {
        names = if (n.isEmpty()) names - f.name else names + (f.name to n)
        val o = org.json.JSONObject(); for ((k, v) in names) o.put(k, v)
        kordPrefs.edit().putString("kordNames", o.toString()).apply()
    }

    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = it }
    LaunchedEffect(Unit) { if (!granted) ask.launch(Manifest.permission.RECORD_AUDIO) }

    fun stopPlayback() {
        try { player[0]?.release() } catch (e: Exception) { }
        player[0] = null; playing = null
    }

    fun stopRecording() {
        val r = recorder[0] ?: return
        recorder[0] = null
        try { r.stop() } catch (e: RuntimeException) { current[0]?.delete() }   // too short to keep
        try { r.release() } catch (e: Exception) { }
        recording = false; paused = false
        clips = listMedia(dir)
    }

    fun togglePause() {
        val r = recorder[0] ?: return
        try {
            if (!paused) { r.pause(); pm[1] = SystemClock.elapsedRealtime(); paused = true }
            else { r.resume(); pm[0] += SystemClock.elapsedRealtime() - pm[1]; pm[1] = 0L; paused = false }
        } catch (e: Exception) { }
    }

    fun startRecording() {
        stopPlayback()
        val file = File(dir, "Recording-${java.text.SimpleDateFormat("yyyyMMdd-HHmmss", java.util.Locale.US).format(Date())}.m4a")
        try {
            val r = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(ctx) else @Suppress("DEPRECATION") MediaRecorder()
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioEncodingBitRate(128000)
            r.setAudioSamplingRate(44100)
            r.setOutputFile(file.absolutePath)
            r.prepare(); r.start()
            recorder[0] = r; current[0] = file; recording = true
        } catch (e: Exception) {
            Toast.makeText(ctx, tr("Could not start recording"), Toast.LENGTH_SHORT).show()
        }
    }

    fun toggle(f: File) {
        if (playing == f.path) { stopPlayback(); return }
        stopPlayback()
        try {
            val p = MediaPlayer()
            p.setDataSource(f.path); p.prepare(); p.start()
            p.setOnCompletionListener { stopPlayback() }
            player[0] = p; playing = f.path
            if (speed != 1f) try { p.playbackParams = p.playbackParams.setSpeed(speed) } catch (e: Exception) { }
        } catch (e: Exception) {
            Toast.makeText(ctx, tr("Could not play this recording"), Toast.LENGTH_SHORT).show()
        }
    }

    // Holding Kord on the home screen starts recording straight away (once the microphone is allowed).
    var autoDone by remember { mutableStateOf(false) }
    LaunchedEffect(granted) {
        if (autoStart && granted && !autoDone && !recording) { autoDone = true; startRecording() }
    }

    LaunchedEffect(recording) {
        val start = SystemClock.elapsedRealtime()
        pm[0] = 0L; pm[1] = 0L
        while (recording) {
            val now = SystemClock.elapsedRealtime()
            elapsedMs = now - start - pm[0] - (if (pm[1] > 0L) now - pm[1] else 0L)
            elapsed = (elapsedMs / 1000).toInt()
            val amp = if (paused) 0 else try { recorder[0]?.maxAmplitude ?: 0 } catch (e: Exception) { 0 }
            levels.removeAt(0); levels.add((kotlin.math.sqrt(amp / 32767f) * 1.4f).coerceIn(0f, 1f))
            delay(100)
        }
        elapsed = 0; elapsedMs = 0L
        for (i in levels.indices) levels[i] = 0f
    }

    val kp = remember(surface) { kPalette(surface == kPalette(true).bg) }
    val onAir = kp.red
    renaming?.let { f ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { renaming = null }, containerColor = kp.card,
            title = { Text(tr("Name this recording"), color = kp.ink) },
            text = {
                BasicTextField(
                    value = renameText, onValueChange = { renameText = it.take(60) }, singleLine = true,
                    textStyle = TextStyle(color = kp.ink, fontSize = 18.sp), cursorBrush = SolidColor(kp.ink), modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = { KLink(tr("Save"), kp) { setName(f, renameText.trim()); renaming = null } },
            dismissButton = { KLink(tr("Cancel"), kp) { renaming = null } }
        )
    }

    // Leaving the screen (Back, Home, Close) stops and keeps whatever is being recorded.
    DisposableEffect(Unit) { onDispose { stopRecording(); stopPlayback() } }

    Box(
        Modifier.fillMaxSize().background(kp.bg).pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = 18.dp, vertical = 18.dp)
    ) {
        Column(Modifier.fillMaxSize()) {
            KHeader("Kord Field Audio Recorder", tr("Offline voice memos & field clips saved on this phone"), kp) { onClose() }
            Spacer(Modifier.height(16.dp))
            if (!granted) {
                KCard(kp, Modifier.fillMaxWidth()) {
                    Text(tr("Kauncher needs permission to use the microphone."), color = kp.ink, fontSize = 15.sp)
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        KPill(tr("Allow"), kp) { ask.launch(Manifest.permission.RECORD_AUDIO) }
                        KPill(tr("Open settings"), kp, solid = false) { openAppSettings(ctx) }
                    }
                }
            } else {
                KCard(kp, Modifier.fillMaxWidth(), inner = true) {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f))
                        KPill(if (recording) tr("Stop & Save") else tr("Start Recording"), kp, dot = onAir) { if (recording) stopRecording() else startRecording() }
                        if (recording) { Spacer(Modifier.width(8.dp)); KPill(if (paused) tr("Resume") else tr("Pause"), kp, solid = false) { togglePause() } }
                    }
                    Spacer(Modifier.height(18.dp))
                    val t = elapsedMs
                    Text(
                        "%02d:%02d.%d".format(t / 60000, (t / 1000) % 60, (t / 100) % 10),
                        color = if (recording) kp.ink else kp.mute, fontSize = 40.sp, fontFamily = KMono, fontWeight = FontWeight.Light, letterSpacing = 3.sp
                    )
                    Spacer(Modifier.height(6.dp))
                    Canvas(Modifier.fillMaxWidth().height(48.dp)) {
                        val n = levels.size
                        val w = size.width / n
                        for (i in 0 until n) {
                            val h = maxOf(5.dp.toPx(), levels[i] * size.height)
                            drawRoundRect(
                                if (recording && levels[i] > 0.02f) onAir else kp.line,
                                topLeft = Offset(i * w + w * 0.25f, (size.height - h) / 2f), size = Size(w * 0.5f, h),
                                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.25f)
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (recording) (if (paused) tr("Paused") else tr("On air")) + " \u2022 " + tr("Saved on this device") else tr("Local session") + " \u2022 " + tr("Saved on this device"),
                        color = kp.mute, fontSize = 11.sp, fontFamily = KMono
                    )
                }
            }
            Spacer(Modifier.height(20.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                KLabel(tr("Saved Kord clips") + " (${clips.size})", kp, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            if (clips.isEmpty()) Text(tr("No saved recordings yet. Tap Start Recording."), color = kp.mute, fontSize = 13.sp, modifier = Modifier.fillMaxWidth().padding(top = 18.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(clips, key = { it.path }) { f ->
                    val seconds = remember(f.path) {
                        try {
                            val m = MediaMetadataRetriever()
                            m.setDataSource(f.path)
                            val ms = m.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
                            m.release(); (ms / 1000).toInt()
                        } catch (e: Exception) { 0 }
                    }
                    Column(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(kp.card)
                            .border(1.dp, kp.line, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        val whenText = DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(f.lastModified()))
                        val nm = names[f.name]
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(nm ?: whenText, color = kp.ink, fontSize = 14.sp, fontWeight = if (nm != null) FontWeight.SemiBold else FontWeight.Medium)
                                Text("%d:%02d".format(seconds / 60, seconds % 60) + (if (nm != null) "  \u00b7  $whenText" else ""), color = kp.mute, fontSize = 11.sp, fontFamily = KMono)
                            }
                            KPill(if (playing == f.path) tr("Stop") else tr("Play"), kp, solid = playing != f.path) { toggle(f) }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (playing == f.path) KLink("%s\u00d7".format(if (speed == 1f) "1" else speed.toString()), kp) {
                                speed = if (speed == 1f) 1.5f else if (speed == 1.5f) 2f else 1f
                                player[0]?.let { try { it.playbackParams = it.playbackParams.setSpeed(speed) } catch (e: Exception) { } }
                            }
                            KLink(tr("Rename"), kp) { renameText = names[f.name] ?: ""; renaming = f }
                            KLink(tr("Save"), kp) {
                                val ok = exportFile(ctx, f, false)
                                Toast.makeText(ctx, if (ok) "Saved to Music/Kauncher" else "Could not save", Toast.LENGTH_SHORT).show()
                            }
                            KLink(if (confirmId == f.path) tr("Tap again") else tr("Delete"), kp, danger = true) {
                                if (confirmId != f.path) confirmId = f.path
                                else { if (playing == f.path) stopPlayback(); f.delete(); setName(f, ""); clips = listMedia(dir); confirmId = null }
                            }
                        }
                    }
                }
            }
        }
    }
}
