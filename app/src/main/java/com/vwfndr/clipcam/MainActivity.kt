package com.vwfndr.clipcam

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.util.Range
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.camera2.interop.Camera2CameraControl
import androidx.camera.camera2.interop.Camera2CameraInfo
import androidx.camera.camera2.interop.CaptureRequestOptions
import androidx.camera.camera2.interop.ExperimentalCamera2Interop
import androidx.camera.core.Camera
import androidx.camera.core.CameraFilter
import androidx.camera.core.CameraInfo
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.FileOutputOptions
import androidx.camera.video.Quality
import androidx.camera.video.QualitySelector
import androidx.camera.video.Recorder
import androidx.camera.video.Recording
import androidx.camera.video.VideoCapture
import androidx.camera.video.VideoRecordEvent
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.Presentation
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.delay
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class CameraMode(val label: String) {
    AUTO("AUTO"),
    PRO("PRO"),
    CLIP("CLIP")
}

enum class DialTarget(val label: String) {
    SHUTTER("SPEED"),
    EV("EV"),
    ISO("ISO"),
    FOCUS("FOCUS")
}

enum class FilmFilter(val label: String, val overlay: Color, val matrix4x4: FloatArray) {
    NONE("RAW", Color.Transparent, floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )),
    MONO("B&W", Color(0x48777777), floatArrayOf(
        0.33f, 0.33f, 0.33f, 0f,
        0.59f, 0.59f, 0.59f, 0f,
        0.11f, 0.11f, 0.11f, 0f,
        0f,    0f,    0f,    1f
    )),
    KODAK("KODAK", Color(0x26FFB347), floatArrayOf(
        1.14f, 0.02f, -0.05f, 0f,
        0.04f, 1.05f,  0.02f, 0f,
       -0.04f, 0.00f,  0.88f, 0f,
        0.03f, 0.015f,-0.015f, 1f
    )),
    S16("S16", Color(0x22D8A25E), floatArrayOf(
        1.08f, 0.04f, 0.02f, 0f,
        0.08f, 1.02f, 0.08f, 0f,
        0.02f, 0.04f, 0.94f, 0f,
        0.02f, 0.015f,0.04f, 1f
    )),
    TEAL("TEAL", Color(0x2626A69A), floatArrayOf(
        0.92f, 0.02f, 0.08f, 0f,
        0.00f, 1.04f, 0.12f, 0f,
        0.08f, 0.06f, 1.16f, 0f,
       -0.015f,0.01f, 0.04f, 1f
    ))
}

data class DetectedLens(
    val cameraId: String,
    val mmLabel: String,
    val subLabel: String,
    val isFront: Boolean,
    val isMacro: Boolean,
    val zoomRatio: Float = 1f,
    val useDirectIdFilter: Boolean = true
)

data class RecordedClip(
    val id: Long,
    val file: File,
    val filter: FilmFilter,
    val targetFps: Int,
    val is1080p: Boolean,
    val lensLabel: String,
    val durationSec: Float,
    val thumbnail: Bitmap?
)

// VWFNDR Reference Palette: Pure Black Grid + Neon Lime-Yellow Pill Trigger
private val BgBlack = Color(0xFF000000)
private val CellSurface = Color(0xFF0A0A0B)
private val CellSelected = Color(0xFF141417)
private val GridLine = Color(0xFF232327)
private val TextBright = Color(0xFFFFFFFF)
private val TextDim = Color(0xFF5A5A60)
private val NeonLime = Color(0xFFC8E655)
private val RecRed = Color(0xFFFF3B30)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            PermissionGate()
        }
    }
}

@Composable
fun PermissionGate() {
    val context = LocalContext.current
    val permissions = remember {
        if (Build.VERSION.SDK_INT <= Build.VERSION_CODES.P) {
            arrayOf(
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO,
                Manifest.permission.WRITE_EXTERNAL_STORAGE
            )
        } else {
            arrayOf(
                Manifest.permission.CAMERA,
                Manifest.permission.RECORD_AUDIO
            )
        }
    }
    var granted by remember {
        mutableStateOf(permissions.all {
            ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
        })
    }
    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { result ->
        granted = result.values.all { it }
    }

    LaunchedEffect(Unit) {
        if (!granted) launcher.launch(permissions)
    }

    if (granted) {
        VwfndrVueCameraApp()
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(BgBlack),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "TAP TO GRANT CAMERA & MIC",
                color = TextBright,
                fontFamily = FontFamily.SansSerif,
                modifier = Modifier.clickable { launcher.launch(permissions) }
            )
        }
    }
}

fun probeAllPhysicalLenses(context: Context): List<DetectedLens> {
    val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val detected = mutableListOf<DetectedLens>()
    val ids = try {
        manager.cameraIdList
    } catch (_: Exception) {
        emptyArray()
    }

    val candidateIds = (ids.toList() + (0..7).map { it.toString() }).distinct()

    for (id in candidateIds) {
        try {
            val chars = manager.getCameraCharacteristics(id)
            val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: continue
            val focalLengths = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            val focal = focalLengths?.firstOrNull() ?: 4.2f
            val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val pixelSize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val megaPixels = if (pixelSize != null) (pixelSize.width * pixelSize.height) / 1_000_000f else 0f

            val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT
            val isMacro = !isFront && id != "0" && (minFocusDist >= 14f || (megaPixels in 1.5f..5.5f && focal in 1.8f..3.6f))

            val eqMm = "${(focal * 5.8f).roundToInt()}MM"
            val tag = when {
                isFront -> "FRONT"
                isMacro -> "MACRO"
                id == "0" -> "MAIN"
                focal < 2.6f -> "UW"
                focal > 6.0f -> "TELE"
                else -> "ID$id"
            }
            val uniqueTag = if (detected.any { it.subLabel == tag }) "$tag-$id" else tag

            detected.add(
                DetectedLens(
                    cameraId = id,
                    mmLabel = if (isMacro) "MACRO" else eqMm,
                    subLabel = uniqueTag,
                    isFront = isFront,
                    isMacro = isMacro,
                    zoomRatio = 1f,
                    useDirectIdFilter = true
                )
            )
        } catch (_: Exception) {
        }
    }

    val mainLens = detected.firstOrNull { !it.isFront && it.cameraId == "0" }
    if (mainLens != null) {
        detected.add(
            DetectedLens(
                cameraId = mainLens.cameraId,
                mmLabel = "50MM",
                subLabel = "2X",
                isFront = false,
                isMacro = false,
                zoomRatio = 2.0f,
                useDirectIdFilter = true
            )
        )
    }

    return detected.ifEmpty {
        listOf(
            DetectedLens("0", "25MM", "MAIN", isFront = false, isMacro = false, useDirectIdFilter = false),
            DetectedLens("1", "26MM", "FRONT", isFront = true, isMacro = false, useDirectIdFilter = false)
        )
    }
}

@OptIn(ExperimentalCamera2Interop::class, UnstableApi::class)
@SuppressLint("MissingPermission")
@Composable
fun VwfndrVueCameraApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    val lensOptions = remember { probeAllPhysicalLenses(context) }
    var lensIdx by remember { mutableIntStateOf(0) }

    // Modes & Filters (Toggle on click)
    var cameraMode by remember { mutableStateOf(CameraMode.AUTO) }
    var activeFilter by remember { mutableStateOf(FilmFilter.NONE) }

    // Top row mapped to Dial Ring
    var activeDialTarget by remember { mutableStateOf(DialTarget.EV) }
    var speedNorm by remember { mutableStateOf<Float?>(null) } // null = Auto
    var evNorm by remember { mutableFloatStateOf(0.5f) }      // 0.0 EV
    var isoNorm by remember { mutableStateOf<Float?>(null) }   // null = Auto
    var focusNorm by remember { mutableStateOf<Float?>(null) } // null = AF

    // Slide-up Drawer & Editor State
    var showSettingsSheet by remember { mutableStateOf(false) }
    var showVueEditor by remember { mutableStateOf(false) }

    // Settings inside slide-up sheet
    var is1080p by remember { mutableStateOf(true) }
    val fpsOptions = listOf(5, 12, 18, 24, 30, 60, 120)
    var fpsIdx by remember { mutableIntStateOf(3) } // 24fps
    val clipDurations = listOf(3, 5, 10, 0) // 3s, 5s, 10s, FREE
    var clipDurIdx by remember { mutableIntStateOf(0) } // 3s default

    // Recording & Clips
    var camera by remember { mutableStateOf<Camera?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var resumeAfterLensSwitch by remember { mutableStateOf(false) }
    var clipProgress by remember { mutableFloatStateOf(0f) }

    val recordedClips = remember { mutableStateListOf<RecordedClip>() }
    var isExporting by remember { mutableStateOf(false) }

    val currentLens = lensOptions[lensIdx.coerceIn(0, lensOptions.lastIndex)]
    val currentFps = fpsOptions[fpsIdx]
    val currentClipSec = clipDurations[clipDurIdx]

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    fun startClipRecording(vc: VideoCapture<Recorder>?) {
        val capture = vc ?: return
        val tempFile = File(context.cacheDir, "vue_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(tempFile).build()
        val capFilter = activeFilter
        val capFps = currentFps
        val cap1080 = is1080p && !currentLens.isMacro
        val capLens = currentLens.mmLabel

        isRecording = true
        clipProgress = 0f

        activeRecording = capture.output
            .prepareRecording(context, outputOptions)
            .withAudioEnabled()
            .start(ContextCompat.getMainExecutor(context)) { event ->
                if (event is VideoRecordEvent.Finalize) {
                    isRecording = false
                    clipProgress = 0f
                    if (!event.hasError() && tempFile.exists() && tempFile.length() > 0L) {
                        val meta = extractClipMetadata(tempFile)
                        recordedClips.add(
                            RecordedClip(
                                id = System.nanoTime(),
                                file = tempFile,
                                filter = capFilter,
                                targetFps = capFps,
                                is1080p = cap1080,
                                lensLabel = capLens,
                                durationSec = meta.first,
                                thumbnail = meta.second
                            )
                        )
                    }
                    if (resumeAfterLensSwitch) {
                        resumeAfterLensSwitch = false
                        startClipRecording(videoCapture)
                    }
                }
            }
    }

    fun stopClipRecording() {
        activeRecording?.stop()
        activeRecording = null
    }

    LaunchedEffect(isRecording, currentClipSec) {
        if (isRecording && currentClipSec > 0) {
            val totalMs = currentClipSec * 1000L
            val stepMs = 40L
            var elapsed = 0L
            while (isRecording && elapsed < totalMs) {
                delay(stepMs)
                elapsed += stepMs
                clipProgress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
            }
            if (isRecording) stopClipRecording()
        }
    }

    // Bind physical camera sensor (including macro/aux)
    LaunchedEffect(lensIdx, is1080p, fpsIdx) {
        val provider = ProcessCameraProvider.getInstance(context).get()
        provider.unbindAll()

        val preview = Preview.Builder().build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }

        val preferredQuality = if (is1080p && !currentLens.isMacro) Quality.FHD else Quality.HD
        val qualitySelector = QualitySelector.fromOrderedList(
            listOf(preferredQuality, Quality.HD, Quality.SD)
        )
        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .build()
        val vc = VideoCapture.withOutput(recorder)
        videoCapture = vc

        val selector = if (currentLens.useDirectIdFilter) {
            CameraSelector.Builder()
                .addCameraFilter(CameraFilter { cameraInfos: List<CameraInfo> ->
                    val exact = cameraInfos.filter { info ->
                        Camera2CameraInfo.from(info).cameraId == currentLens.cameraId
                    }
                    exact.ifEmpty { cameraInfos }
                })
                .build()
        } else if (currentLens.isFront) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        try {
            val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, vc)
            camera = cam
            val minZoom = cam.cameraInfo.zoomState.value?.minZoomRatio ?: 1f
            val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 4f
            cam.cameraControl.setZoomRatio(currentLens.zoomRatio.coerceIn(minZoom, maxZoom))
            if (resumeAfterLensSwitch) startClipRecording(vc)
        } catch (_: Exception) {
            try {
                val fallback = if (currentLens.isFront) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                val cam = provider.bindToLifecycle(lifecycleOwner, fallback, preview, vc)
                camera = cam
                if (resumeAfterLensSwitch) {
                    resumeAfterLensSwitch = false
                    startClipRecording(vc)
                }
            } catch (e: Exception) {
                Toast.makeText(context, "Camera error: ${e.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Live Camera2 Sensor Controls (works mid-recording)
    LaunchedEffect(camera, cameraMode, speedNorm, isoNorm, evNorm, focusNorm, fpsIdx) {
        val cam = camera ?: return@LaunchedEffect
        val info = Camera2CameraInfo.from(cam.cameraInfo)
        val control = Camera2CameraControl.from(cam.cameraControl)

        val isoRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_SENSITIVITY_RANGE)
            ?: Range(100, 3200)
        val expRange = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE)
            ?: Range(1_000_000L, 100_000_000L)
        val minFocus = info.getCameraCharacteristic(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val availableFpsRanges = info.getCameraCharacteristic(CameraCharacteristics.CONTROL_AE_AVAILABLE_TARGET_FPS_RANGES)

        val builder = CaptureRequestOptions.Builder()

        val desiredFps = currentFps.coerceIn(24, 120)
        val bestRange = availableFpsRanges?.minByOrNull { range ->
            abs(range.upper - desiredFps) + abs(range.lower - desiredFps)
        } ?: Range(24, 30)
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, bestRange)

        val manualExp = (cameraMode == CameraMode.PRO) || (speedNorm != null || isoNorm != null)
        if (manualExp) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val isoVal = isoNorm?.let {
                (isoRange.lower + it * (isoRange.upper - isoRange.lower)).roundToInt()
            } ?: 400
            val minNs = expRange.lower.coerceAtLeast(1_000_000L)
            val maxNs = expRange.upper.coerceAtMost(66_666_666L)
            val expVal = speedNorm?.let {
                (minNs + it * (maxNs - minNs)).toLong()
            } ?: 16_666_666L
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, isoVal)
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, expVal)
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
            val evRange = cam.cameraInfo.exposureState.exposureCompensationRange
            if (evRange.upper > evRange.lower) {
                val evIdx = (evRange.lower + evNorm * (evRange.upper - evRange.lower)).roundToInt()
                cam.cameraControl.setExposureCompensationIndex(evIdx)
            }
        }

        if (focusNorm != null && minFocus > 0f) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusNorm!! * minFocus)
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
        }

        control.setCaptureRequestOptions(builder.build())
    }

    val activeDialValue = when (activeDialTarget) {
        DialTarget.SHUTTER -> speedNorm ?: 0.4f
        DialTarget.EV -> evNorm
        DialTarget.ISO -> isoNorm ?: 0.25f
        DialTarget.FOCUS -> focusNorm ?: 0.5f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. CLEAN FULL-TOP VIEWFINDER PREVIEW (NO DISTRACTIONS)
            // Swipe up on bottom edge or pull handle opens Settings sheet
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .pointerInput(Unit) {
                        var dy = 0f
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dy < -70f && !isRecording) {
                                    showSettingsSheet = true
                                }
                                dy = 0f
                            }
                        ) { _, dragAmount -> dy += dragAmount }
                    }
            ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize()
                )
                if (activeFilter != FilmFilter.NONE) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(activeFilter.overlay)
                    )
                }

                // Minimalist bottom-center grabber handle (like screenshot) to slide up Settings
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 8.dp)
                        .width(38.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.75f))
                        .clickable(enabled = !isRecording) { showSettingsSheet = true }
                )
            }

            // 2. DIAL RING AT TOP OF BUTTONS (MAPPED TO SPEED / EV / ISO / FOCUS)
            VwfndrDialRing(
                activeLabel = activeDialTarget.label,
                value = activeDialValue,
                onValueChange = { next ->
                    when (activeDialTarget) {
                        DialTarget.SHUTTER -> {
                            cameraMode = CameraMode.PRO
                            speedNorm = next
                        }
                        DialTarget.EV -> {
                            if (cameraMode == CameraMode.PRO) {
                                cameraMode = CameraMode.AUTO
                                speedNorm = null
                                isoNorm = null
                            }
                            evNorm = next
                        }
                        DialTarget.ISO -> {
                            cameraMode = CameraMode.PRO
                            isoNorm = next
                        }
                        DialTarget.FOCUS -> {
                            focusNorm = next
                        }
                    }
                },
                onDoubleTap = {
                    when (activeDialTarget) {
                        DialTarget.SHUTTER -> {
                            speedNorm = null
                            if (isoNorm == null) cameraMode = CameraMode.AUTO
                        }
                        DialTarget.EV -> evNorm = 0.5f
                        DialTarget.ISO -> {
                            isoNorm = null
                            if (speedNorm == null) cameraMode = CameraMode.AUTO
                        }
                        DialTarget.FOCUS -> focusNorm = null
                    }
                }
            )

            // 3. ONLY TWO ROWS OF BUTTONS AT BOTTOM
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GridLine),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                // ROW 1: SHUTTER (SPEED) | EV | ISO | FOCUS (Mapped to Dial Ring)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(82.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    // SPEED
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "SPEED",
                        mainValue = speedNorm?.let { "${(1000 - it * 985).roundToInt()}" } ?: "15",
                        isSelected = activeDialTarget == DialTarget.SHUTTER,
                        isDimmed = speedNorm == null && activeDialTarget != DialTarget.SHUTTER,
                        onClick = { activeDialTarget = DialTarget.SHUTTER }
                    )
                    // EV
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "EV",
                        mainValue = formatEvFraction(evNorm),
                        isSelected = activeDialTarget == DialTarget.EV,
                        isDimmed = false,
                        onClick = { activeDialTarget = DialTarget.EV }
                    )
                    // ISO
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "ISO",
                        mainValue = isoNorm?.let { "${(100 + it * 3100).roundToInt()}" } ?: "AUTO",
                        isSelected = activeDialTarget == DialTarget.ISO,
                        isDimmed = isoNorm == null && activeDialTarget != DialTarget.ISO,
                        onClick = { activeDialTarget = DialTarget.ISO }
                    )
                    // FOCUS
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "FOCUS",
                        mainValue = focusNorm?.let { "${(it * 100).roundToInt()}%" } ?: "AF",
                        isSelected = activeDialTarget == DialTarget.FOCUS,
                        isDimmed = focusNorm == null && activeDialTarget != DialTarget.FOCUS,
                        onClick = { activeDialTarget = DialTarget.FOCUS }
                    )
                }

                // ROW 2: LENS (Toggle) | FILTER (Toggle) | MODE + VUE GALLERY | SHUTTER PILL
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(84.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    // LENS (Click toggles through all detected lenses including MACRO)
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "LENS",
                        mainValue = currentLens.mmLabel,
                        isSelected = false,
                        isDimmed = false,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isRecording) {
                                resumeAfterLensSwitch = true
                                stopClipRecording()
                            }
                            lensIdx = (lensIdx + 1) % lensOptions.size
                        }
                    )

                    // FILTER (Click toggles through RAW / B&W / KODAK / S16 / TEAL)
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "FILTER",
                        mainValue = activeFilter.label,
                        isSelected = activeFilter != FilmFilter.NONE,
                        isDimmed = false,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val next = (activeFilter.ordinal + 1) % FilmFilter.entries.size
                            activeFilter = FilmFilter.entries[next]
                        }
                    )

                    // MODE + SEPARATE VUE GALLERY/EDITOR BUTTON
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(GridLine),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        // Top half: MODE toggle (AUTO / PRO / CLIP)
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(CellSurface)
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    val next = (cameraMode.ordinal + 1) % CameraMode.entries.size
                                    cameraMode = CameraMode.entries[next]
                                    if (cameraMode == CameraMode.AUTO) {
                                        speedNorm = null
                                        isoNorm = null
                                    }
                                }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = "MODE ${cameraMode.label}",
                                color = TextBright,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif
                            )
                        }
                        // Bottom half: VUE GALLERY / EDITOR BUTTON
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(if (recordedClips.isNotEmpty()) CellSelected else CellSurface)
                                .clickable(enabled = !isRecording) {
                                    showVueEditor = true
                                }
                                .padding(horizontal = 6.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = "EDIT (${recordedClips.size})",
                                color = if (recordedClips.isNotEmpty()) NeonLime else TextDim,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.SansSerif
                            )
                        }
                    }

                    // SIGNATURE NEON LIME-YELLOW PILL SHUTTER BUTTON (Like Reference)
                    Box(
                        modifier = Modifier
                            .weight(1.35f)
                            .fillMaxHeight()
                            .background(CellSurface)
                            .padding(8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(if (isRecording) RecRed else NeonLime)
                                .clickable(enabled = !isExporting) {
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    if (isRecording) {
                                        resumeAfterLensSwitch = false
                                        stopClipRecording()
                                    } else {
                                        startClipRecording(videoCapture)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            if (isRecording && currentClipSec > 0) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(clipProgress.coerceIn(0.05f, 1f))
                                        .align(Alignment.CenterStart)
                                        .background(Color.Black.copy(alpha = 0.25f))
                                )
                            }
                            if (isRecording) {
                                Box(
                                    modifier = Modifier
                                        .size(16.dp)
                                        .background(Color.White, RoundedCornerShape(3.dp))
                                )
                            } else {
                                // Crosshair reticle inside Neon Lime pill (matches reference image)
                                Canvas(modifier = Modifier.size(22.dp)) {
                                    val c = Color.Black
                                    val sw = 1.6.dp.toPx()
                                    drawLine(c, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), sw)
                                    drawLine(c, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), sw)
                                }
                            }
                        }
                    }
                }
            }
        }

        // SLIDE-UP SETTINGS SHEET (720P / 1080P, SEPARATE FPS 5-120, CLIP TIMER)
        if (showSettingsSheet) {
            SlideUpSettingsSheet(
                is1080p = is1080p,
                onSelect1080p = { is1080p = it },
                fpsOptions = fpsOptions,
                selectedFps = currentFps,
                onSelectFps = { fps ->
                    val idx = fpsOptions.indexOf(fps)
                    if (idx >= 0) fpsIdx = idx
                },
                clipDurations = clipDurations,
                selectedClipSec = currentClipSec,
                onSelectClipSec = { sec ->
                    val idx = clipDurations.indexOf(sec)
                    if (idx >= 0) clipDurIdx = idx
                },
                onClose = { showSettingsSheet = false }
            )
        }

        // VUE VLOG STYLE GALLERY + TIMELINE EDITOR
        if (showVueEditor) {
            VueVlogEditorScreen(
                clips = recordedClips,
                isExporting = isExporting,
                onReorder = { fromIdx, toIdx ->
                    if (fromIdx in recordedClips.indices && toIdx in recordedClips.indices) {
                        val item = recordedClips.removeAt(fromIdx)
                        recordedClips.add(toIdx, item)
                    }
                },
                onChangeClipFilter = { idx, newFilter ->
                    recordedClips[idx] = recordedClips[idx].copy(filter = newFilter)
                },
                onDeleteClip = { idx ->
                    val removed = recordedClips.removeAt(idx)
                    removed.file.delete()
                },
                onClose = { if (!isExporting) showVueEditor = false },
                onExport = {
                    isExporting = true
                    exportStitchedClips(
                        context = context,
                        clips = recordedClips.toList(),
                        onComplete = { success, msg ->
                            isExporting = false
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                            if (success) {
                                recordedClips.forEach { it.file.delete() }
                                recordedClips.clear()
                                showVueEditor = false
                            }
                        }
                    )
                }
            )
        }
    }
}

@Composable
fun VwfndrGridCell(
    modifier: Modifier = Modifier,
    topLabel: String,
    mainValue: String,
    isSelected: Boolean,
    isDimmed: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(if (isSelected) CellSelected else CellSurface)
            .clickable { onClick() }
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        Text(
            text = topLabel,
            color = if (isSelected) NeonLime else TextBright,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.SansSerif,
            modifier = Modifier.align(Alignment.TopStart)
        )
        Text(
            text = mainValue,
            color = if (isDimmed) TextDim else TextBright,
            fontSize = 18.sp,
            fontWeight = FontWeight.Medium,
            fontFamily = FontFamily.SansSerif,
            maxLines = 1,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

@Composable
fun VwfndrDialRing(
    activeLabel: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onDoubleTap: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var lastTick by remember { mutableIntStateOf((value * 40).toInt()) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(38.dp)
            .background(BgBlack)
            .border(0.5.dp, GridLine)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTap() })
            }
            .pointerInput(value) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val next = (value - dragAmount / 520f).coerceIn(0f, 1f)
                    val tick = (next * 40).toInt()
                    if (tick != lastTick) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        lastTick = tick
                    }
                    onValueChange(next)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val spacing = 14.dp.toPx()
            val offsetTicks = value * 40f

            for (i in -24..64) {
                val x = centerX + (i - offsetTicks) * spacing
                if (x in 0f..size.width) {
                    val isMajor = i % 5 == 0
                    val dotRadius = if (isMajor) 1.5.dp.toPx() else 1.dp.toPx()
                    drawCircle(
                        color = if (isMajor) Color(0xFF9A9AA0) else Color(0xFF3E3E44),
                        radius = dotRadius,
                        center = Offset(x, size.height / 2f)
                    )
                }
            }
            // Center vertical needle (matches reference EV dial needle)
            drawLine(
                color = NeonLime,
                start = Offset(centerX, 6.dp.toPx()),
                end = Offset(centerX, size.height - 6.dp.toPx()),
                strokeWidth = 2.dp.toPx()
            )
        }

        Text(
            text = activeLabel,
            color = NeonLime,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp)
        )
    }
}

@Composable
fun SlideUpSettingsSheet(
    is1080p: Boolean,
    onSelect1080p: (Boolean) -> Unit,
    fpsOptions: List<Int>,
    selectedFps: Int,
    onSelectFps: (Int) -> Unit,
    clipDurations: List<Int>,
    selectedClipSec: Int,
    onSelectClipSec: (Int) -> Unit,
    onClose: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .clickable { onClose() },
        contentAlignment = Alignment.BottomCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(CellSurface, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .border(1.dp, GridLine, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
                .clickable(enabled = false) {}
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "CAMERA SETTINGS",
                    color = TextBright,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp
                )
                Text(
                    text = "DONE",
                    color = NeonLime,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { onClose() }
                )
            }

            // 1. RESOLUTION (720P / 1080P)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("RESOLUTION", color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(false to "720P HD", true to "1080P FHD").forEach { (isFhd, label) ->
                        val active = is1080p == isFhd
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) NeonLime else BgBlack)
                                .border(1.dp, GridLine, RoundedCornerShape(8.dp))
                                .clickable { onSelect1080p(isFhd) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = label,
                                color = if (active) Color.Black else TextBright,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            // 2. SEPARATE FRAME RATE SETTING (5FPS TO 120FPS)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("FRAME RATE (FPS)", color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(fpsOptions) { _, fps ->
                        val active = fps == selectedFps
                        Box(
                            modifier = Modifier
                                .height(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) NeonLime else BgBlack)
                                .border(1.dp, GridLine, RoundedCornerShape(8.dp))
                                .clickable { onSelectFps(fps) }
                                .padding(horizontal = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "${fps}FPS",
                                color = if (active) Color.Black else TextBright,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            // 3. CLIP TIMER DURATION
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("CLIP DURATION", color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    clipDurations.forEach { sec ->
                        val active = sec == selectedClipSec
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (active) NeonLime else BgBlack)
                                .border(1.dp, GridLine, RoundedCornerShape(8.dp))
                                .clickable { onSelectClipSec(sec) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = if (sec == 0) "FREE" else "${sec}S",
                                color = if (active) Color.Black else TextBright,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * VUE VLOG STYLE GALLERY CUM EDITOR:
 * - Top stage preview of the currently selected clip with live filter tint & total timeline counter
 * - Horizontal thumbnail filmstrip where tapping selects a clip, and < / > buttons reorder shots
 * - Bottom filter bar to restyle individual clips, Delete clip button, and Export stitched MP4
 */
@Composable
fun VueVlogEditorScreen(
    clips: List<RecordedClip>,
    isExporting: Boolean,
    onReorder: (Int, Int) -> Unit,
    onChangeClipFilter: (Int, FilmFilter) -> Unit,
    onDeleteClip: (Int) -> Unit,
    onClose: () -> Unit,
    onExport: () -> Unit
) {
    var selectedIdx by remember { mutableIntStateOf(0) }
    val safeIdx = selectedIdx.coerceIn(0, (clips.size - 1).coerceAtLeast(0))
    val activeClip = clips.getOrNull(safeIdx)
    val totalDuration = clips.sumOf { it.durationSec.toDouble() }.toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
    ) {
        // VUE Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "← CAM",
                color = TextBright,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                modifier = Modifier.clickable(enabled = !isExporting) { onClose() }
            )
            Text(
                text = "${clips.size} SHOTS • ${String.format(Locale.US, "%.1fS", totalDuration)}",
                color = TextDim,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (clips.isNotEmpty() && !isExporting) NeonLime else CellSurface)
                    .clickable(enabled = clips.isNotEmpty() && !isExporting) { onExport() }
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Text(
                    text = if (isExporting) "SAVING..." else "EXPORT",
                    color = if (clips.isNotEmpty() && !isExporting) Color.Black else TextDim,
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                )
            }
        }

        // VUE Center Clip Stage Preview
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(CellSurface),
            contentAlignment = Alignment.Center
        ) {
            if (activeClip != null) {
                Box(modifier = Modifier.fillMaxSize()) {
                    if (activeClip.thumbnail != null) {
                        Image(
                            bitmap = activeClip.thumbnail.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    if (activeClip.filter != FilmFilter.NONE) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(activeClip.filter.overlay)
                        )
                    }
                    Text(
                        text = "SHOT ${safeIdx + 1} • ${activeClip.lensLabel} • ${activeClip.targetFps}FPS • ${String.format(Locale.US, "%.1fs", activeClip.durationSec)}",
                        color = TextBright,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(10.dp)
                            .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    )
                }
            } else {
                Text(
                    text = "NO CLIPS RECORDED YET\nSHOOT CLIPS TO EDIT & STITCH",
                    color = TextDim,
                    textAlign = TextAlign.Center,
                    fontSize = 13.sp
                )
            }
        }

        if (activeClip != null) {
            // Per-Clip Filter Selector Strip (VUE Style)
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(BgBlack)
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(FilmFilter.entries) { _, filter ->
                    val isSelected = activeClip.filter == filter
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (isSelected) NeonLime else CellSurface)
                            .clickable(enabled = !isExporting) {
                                onChangeClipFilter(safeIdx, filter)
                            }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = filter.label,
                            color = if (isSelected) Color.Black else TextBright,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // VUE Horizontal Storyboard Filmstrip + Reorder / Delete Controls
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CellSurface)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(clips, key = { _, c -> c.id }) { idx, clip ->
                        val selected = idx == safeIdx
                        Box(
                            modifier = Modifier
                                .width(68.dp)
                                .height(86.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    width = if (selected) 2.dp else 1.dp,
                                    color = if (selected) NeonLime else GridLine,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .background(BgBlack)
                                .clickable { selectedIdx = idx }
                        ) {
                            if (clip.thumbnail != null) {
                                Image(
                                    bitmap = clip.thumbnail.asImageBitmap(),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Text(
                                text = "${idx + 1}",
                                color = Color.Black,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .background(if (selected) NeonLime else Color.White.copy(alpha = 0.8f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1fs", clip.durationSec),
                                color = TextBright,
                                fontSize = 9.sp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color.Black.copy(alpha = 0.7f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }

                // Storyboard Reorder (< / >) & Delete Shot Bar
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(BgBlack)
                                .clickable(enabled = safeIdx > 0 && !isExporting) {
                                    onReorder(safeIdx, safeIdx - 1)
                                    selectedIdx = safeIdx - 1
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "← MOVE LEFT",
                                color = if (safeIdx > 0) TextBright else TextDim,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .background(BgBlack)
                                .clickable(enabled = safeIdx < clips.lastIndex && !isExporting) {
                                    onReorder(safeIdx, safeIdx + 1)
                                    selectedIdx = safeIdx + 1
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "MOVE RIGHT →",
                                color = if (safeIdx < clips.lastIndex) TextBright else TextDim,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color(0xFF2A1212))
                            .clickable(enabled = !isExporting) {
                                onDeleteClip(safeIdx)
                                selectedIdx = (safeIdx - 1).coerceAtLeast(0)
                            }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "DELETE",
                            color = RecRed,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }
    }
}

fun formatEvFraction(evNorm: Float): String {
    val fifths = ((evNorm - 0.5f) * 10f).roundToInt()
    return when {
        fifths == 0 -> "0"
        fifths > 0 -> "+$fifths/5"
        else -> "$fifths/5"
    }
}

fun extractClipMetadata(file: File): Pair<Float, Bitmap?> {
    val retriever = MediaMetadataRetriever()
    return try {
        retriever.setDataSource(file.absolutePath)
        val durMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        val thumb = retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
        Pair((durMs / 1000f).coerceAtLeast(0.1f), thumb)
    } catch (_: Exception) {
        Pair(1.0f, null)
    } finally {
        try {
            retriever.release()
        } catch (_: Exception) {
        }
    }
}

@OptIn(UnstableApi::class)
fun exportStitchedClips(
    context: Context,
    clips: List<RecordedClip>,
    onComplete: (Boolean, String) -> Unit
) {
    if (clips.isEmpty()) return

    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
    val fileName = "VWFNDR_VUE_$timestamp.mp4"
    val tempExport = File(context.cacheDir, fileName)

    val use1080 = clips.first().is1080p
    val targetW = if (use1080) 1080 else 720
    val targetH = if (use1080) 1920 else 1280

    val editedItems = clips.map { clip ->
        val effects = mutableListOf<Effect>()
        if (clip.filter != FilmFilter.NONE) {
            val m = clip.filter.matrix4x4
            effects.add(RgbMatrix { _, _ -> m })
        }
        if (clip.targetFps < 24) {
            effects.add(FrameDropEffect.createDefaultFrameDropEffect(clip.targetFps.toFloat()))
        }
        effects.add(
            Presentation.createForWidthAndHeight(
                targetW,
                targetH,
                Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP
            )
        )
        EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(clip.file)))
            .setEffects(Effects(emptyList(), effects))
            .build()
    }

    val sequence = EditedMediaItemSequence(editedItems)
    val composition = Composition.Builder(listOf(sequence)).build()

    val transformer = Transformer.Builder(context)
        .addListener(object : Transformer.Listener {
            override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                val saved = saveVideoToGallery(context, tempExport, fileName)
                tempExport.delete()
                onComplete(saved, if (saved) "Saved to Movies/VWFNDR/$fileName" else "Export save failed")
            }

            override fun onError(
                composition: Composition,
                exportResult: ExportResult,
                exportException: ExportException
            ) {
                tempExport.delete()
                onComplete(false, "Stitch error: ${exportException.message}")
            }
        })
        .build()

    transformer.start(composition, tempExport.absolutePath)
}

fun saveVideoToGallery(context: Context, sourceFile: File, displayName: String): Boolean {
    return try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, "${Environment.DIRECTORY_MOVIES}/VWFNDR")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values) ?: return false
            resolver.openOutputStream(uri)?.use { out ->
                sourceFile.inputStream().use { input -> input.copyTo(out) }
            }
            values.clear()
            values.put(MediaStore.Video.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            true
        } else {
            val dir = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                "VWFNDR"
            )
            if (!dir.exists()) dir.mkdirs()
            val dest = File(dir, displayName)
            sourceFile.copyTo(dest, overwrite = true)
            true
        }
    } catch (_: Exception) {
        false
    }
}
