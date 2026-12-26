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
import android.widget.VideoView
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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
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
import androidx.compose.ui.platform.LocalDensity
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

// Clean curated filters: RAW, B&W, VIVID, LEICA, FUJI, and SLOW SHUTTER (Instagram-style step-print trail)
enum class FilmFilter(
    val label: String,
    val overlay: Color,
    val isSlowShutter: Boolean,
    val matrix4x4: FloatArray
) {
    RAW("RAW", Color.Transparent, false, floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )),
    BW("B&W", Color(0x526E6E72), false, floatArrayOf(
        0.30f, 0.30f, 0.30f, 0f,
        0.59f, 0.59f, 0.59f, 0f,
        0.11f, 0.11f, 0.11f, 0f,
       -0.02f,-0.02f,-0.02f, 1f
    )),
    VIVID("VIVID", Color(0x18FF6D00), false, floatArrayOf(
        1.24f,-0.06f,-0.06f, 0f,
       -0.06f, 1.22f,-0.06f, 0f,
       -0.06f,-0.06f, 1.26f, 0f,
        0.01f, 0.01f, 0.01f, 1f
    )),
    LEICA("LEICA", Color(0x1E2E2B26), false, floatArrayOf(
        1.14f, 0.02f,-0.04f, 0f,
        0.02f, 1.04f, 0.00f, 0f,
       -0.05f, 0.01f, 0.90f, 0f,
       -0.02f,-0.02f,-0.02f, 1f
    )),
    FUJI("FUJI", Color(0x1C388E3C), false, floatArrayOf(
        1.04f, 0.02f, 0.04f, 0f,
        0.04f, 1.12f, 0.06f, 0f,
        0.02f, 0.06f, 1.08f, 0f,
        0.01f, 0.02f, 0.03f, 1f
    )),
    SLOW("SLOW", Color(0x16FFFFFF), true, floatArrayOf(
        1.06f, 0.02f, 0.02f, 0f,
        0.02f, 1.06f, 0.02f, 0f,
        0.02f, 0.02f, 1.06f, 0f,
        0.02f, 0.02f, 0.02f, 1f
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

private val BgBlack = Color(0xFF000000)
private val CellSurface = Color(0xFF0A0A0B)
private val CellSelected = Color(0xFF151519)
private val GridLine = Color(0xFF242429)
private val TextBright = Color(0xFFFFFFFF)
private val TextDim = Color(0xFF66666E)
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
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold,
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

    var cameraMode by remember { mutableStateOf(CameraMode.AUTO) }
    var activeFilter by remember { mutableStateOf(FilmFilter.RAW) }

    // Top row mapped to Tactile Dial Ring
    var activeDialTarget by remember { mutableStateOf(DialTarget.EV) }
    var speedNorm by remember { mutableStateOf<Float?>(null) } // null = AUTO
    var evNorm by remember { mutableFloatStateOf(0.5f) }      // 0 EV
    var isoNorm by remember { mutableStateOf<Float?>(null) }   // null = AUTO
    var focusNorm by remember { mutableStateOf<Float?>(null) } // null = AF

    // Bottom Dock Drawer (slides button rows up to reveal settings tiles underneath)
    var isSettingsExpanded by remember { mutableStateOf(false) }
    var showVueEditor by remember { mutableStateOf(false) }

    // Settings Tiles (Resolution, Separate FPS, Expanded Clip Duration options)
    var is1080p by remember { mutableStateOf(true) }
    val fpsOptions = listOf(5, 8, 12, 18, 24, 30, 48, 60, 120)
    var fpsIdx by remember { mutableIntStateOf(4) } // 24fps
    val clipDurations = listOf(1, 2, 3, 5, 8, 10, 15, 30, 0) // 0 = FREE
    var clipDurIdx by remember { mutableIntStateOf(2) } // 3s default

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

    // Slow shutter live preview ghost frame (Instagram slow-shutter trail feel)
    var slowGhostBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(activeFilter) {
        if (activeFilter.isSlowShutter) {
            while (activeFilter.isSlowShutter) {
                delay(110L)
                slowGhostBitmap = previewView.bitmap
            }
        } else {
            slowGhostBitmap = null
        }
    }

    fun startClipRecording(vc: VideoCapture<Recorder>?) {
        val capture = vc ?: return
        val tempFile = File(context.cacheDir, "vue_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(tempFile).build()
        val capFilter = activeFilter
        val capFps = if (activeFilter.isSlowShutter) currentFps.coerceAtMost(8) else currentFps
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

    // Bind CameraX sensor (rebinds only when lens, resolution, or FPS changes—NOT during EV/Focus/ISO/Speed changes)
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

    // LIVE Camera2 Focus, EV, ISO & Shutter updates (runs continuously even while recording!)
    LaunchedEffect(camera, speedNorm, isoNorm, evNorm, focusNorm, fpsIdx, activeFilter) {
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

        val desiredFps = if (activeFilter.isSlowShutter) 24 else currentFps.coerceIn(24, 120)
        val bestRange = availableFpsRanges?.minByOrNull { range ->
            abs(range.upper - desiredFps) + abs(range.lower - desiredFps)
        } ?: Range(24, 30)
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, bestRange)

        // Exposure: Manual ISO/Shutter only when user explicitly pulled Speed or ISO; otherwise Auto AE + live EV!
        val hasManualExposure = (speedNorm != null || isoNorm != null)
        if (hasManualExposure) {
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

        // Focus: Live manual focus distance while recording when focusNorm != null
        if (focusNorm != null && minFocus > 0f) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_OFF)
            builder.setCaptureRequestOption(CaptureRequest.LENS_FOCUS_DISTANCE, focusNorm!! * minFocus)
        } else {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
        }

        control.setCaptureRequestOptions(builder.build())
    }

    val activeDialValue = when (activeDialTarget) {
        DialTarget.SHUTTER -> speedNorm ?: 0.35f
        DialTarget.EV -> evNorm
        DialTarget.ISO -> isoNorm ?: 0.25f
        DialTarget.FOCUS -> focusNorm ?: 0.5f
    }

    // Live formatted values shown directly on buttons when slider is pulled
    val speedButtonValue = speedNorm?.let { "1/${(1000 - it * 985).roundToInt()}" } ?: "AUTO"
    val evButtonValue = formatEvFraction(evNorm)
    val isoButtonValue = isoNorm?.let { "${(100 + it * 3100).roundToInt()}" } ?: "AUTO"
    val focusButtonValue = focusNorm?.let { "${(it * 100).roundToInt()}%" } ?: "AF"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // 1. CLEAN FULL-TOP VIEWFINDER PREVIEW (NO DISTRACTIONS)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .pointerInput(Unit) {
                        var dy = 0f
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (dy < -50f && !isRecording) {
                                    isSettingsExpanded = true
                                } else if (dy > 50f) {
                                    isSettingsExpanded = false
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
                // Slow shutter ghost trail overlay
                if (activeFilter.isSlowShutter && slowGhostBitmap != null) {
                    Image(
                        bitmap = slowGhostBitmap!!.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.42f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (activeFilter != FilmFilter.RAW) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(activeFilter.overlay)
                    )
                }

                // Bottom-center pill grabber (drag up/down to slide button deck up and reveal settings below)
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 10.dp)
                        .width(44.dp)
                        .height(5.dp)
                        .clip(CircleShape)
                        .background(if (isSettingsExpanded) NeonLime else Color.White.copy(alpha = 0.8f))
                        .pointerInput(Unit) {
                            var dy = 0f
                            detectVerticalDragGestures(
                                onDragEnd = {
                                    if (dy < -25f && !isRecording) isSettingsExpanded = true
                                    else if (dy > 25f) isSettingsExpanded = false
                                    dy = 0f
                                }
                            ) { _, dragAmount -> dy += dragAmount }
                        }
                        .clickable(enabled = !isRecording) {
                            isSettingsExpanded = !isSettingsExpanded
                        }
                )
            }

            // 2. TACTILE MECHANICAL KNURLED DIAL RING AT TOP OF BUTTONS
            TactileMechanicalDial(
                activeLabel = activeDialTarget.label,
                liveReadout = when (activeDialTarget) {
                    DialTarget.SHUTTER -> speedButtonValue
                    DialTarget.EV -> evButtonValue
                    DialTarget.ISO -> isoButtonValue
                    DialTarget.FOCUS -> focusButtonValue
                },
                value = activeDialValue,
                onValueChange = { next ->
                    when (activeDialTarget) {
                        DialTarget.SHUTTER -> {
                            cameraMode = CameraMode.PRO
                            speedNorm = next
                        }
                        DialTarget.EV -> {
                            // Pulling EV switches to Auto-AE so EV exposure compensation works live even while recording!
                            if (speedNorm != null || isoNorm != null) {
                                speedNorm = null
                                isoNorm = null
                                if (cameraMode == CameraMode.PRO) cameraMode = CameraMode.AUTO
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
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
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

            // 3. TWO ROWS OF BUTTONS AT BOTTOM (BIGGER TEXT, LIVE VALUES)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GridLine),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                // ROW 1: SPEED | EV | ISO | FOCUS (Mapped to Tactile Dial Ring)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(86.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "SPEED",
                        mainValue = speedButtonValue,
                        isSelected = activeDialTarget == DialTarget.SHUTTER,
                        isDimmed = speedNorm == null && activeDialTarget != DialTarget.SHUTTER,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.SHUTTER
                            if (speedNorm == null) {
                                speedNorm = 0.35f
                                cameraMode = CameraMode.PRO
                            }
                        }
                    )
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "EV",
                        mainValue = evButtonValue,
                        isSelected = activeDialTarget == DialTarget.EV,
                        isDimmed = false,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.EV
                        }
                    )
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "ISO",
                        mainValue = isoButtonValue,
                        isSelected = activeDialTarget == DialTarget.ISO,
                        isDimmed = isoNorm == null && activeDialTarget != DialTarget.ISO,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.ISO
                            if (isoNorm == null) {
                                isoNorm = 0.25f
                                cameraMode = CameraMode.PRO
                            }
                        }
                    )
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "FOCUS",
                        mainValue = focusButtonValue,
                        isSelected = activeDialTarget == DialTarget.FOCUS,
                        isDimmed = focusNorm == null && activeDialTarget != DialTarget.FOCUS,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.FOCUS
                            if (focusNorm == null) {
                                focusNorm = 0.5f
                            }
                        }
                    )
                }

                // ROW 2: LENS | FILTER | MODE + VUE GALLERY | SHUTTER PILL
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(88.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    // LENS toggle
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

                    // FILTER toggle (RAW -> B&W -> VIVID -> LEICA -> FUJI -> SLOW)
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "FILTER",
                        mainValue = activeFilter.label,
                        isSelected = activeFilter != FilmFilter.RAW,
                        isDimmed = false,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val next = (activeFilter.ordinal + 1) % FilmFilter.entries.size
                            activeFilter = FilmFilter.entries[next]
                        }
                    )

                    // MODE + VUE GALLERY/EDITOR stacked tile
                    Column(
                        modifier = Modifier
                            .weight(1.05f)
                            .fillMaxHeight()
                            .background(GridLine),
                        verticalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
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
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = cameraMode.label,
                                color = TextBright,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .background(if (recordedClips.isNotEmpty()) CellSelected else CellSurface)
                                .clickable(enabled = !isRecording) {
                                    showVueEditor = true
                                }
                                .padding(horizontal = 8.dp),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text(
                                text = "VUE (${recordedClips.size})",
                                color = if (recordedClips.isNotEmpty()) NeonLime else TextDim,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }

                    // NEON LIME PILL SHUTTER BUTTON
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
                                        .size(18.dp)
                                        .background(Color.White, RoundedCornerShape(3.dp))
                                )
                            } else {
                                Canvas(modifier = Modifier.size(24.dp)) {
                                    val c = Color.Black
                                    val sw = 1.8.dp.toPx()
                                    drawLine(c, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), sw)
                                    drawLine(c, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), sw)
                                }
                            }
                        }
                    }
                }
            }

            // 4. INLINE SLIDE-UP DOCK BELOW THE BUTTON ROWS (Matching Tile Aesthetic!)
            AnimatedVisibility(
                visible = isSettingsExpanded && !isRecording,
                enter = expandVertically(expandFrom = Alignment.Bottom),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(GridLine)
                        .padding(top = 1.dp),
                    verticalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    // Row A: RESOLUTION Tile + SEPARATE FPS Tile + CLIP LENGTH Tile
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp),
                        horizontalArrangement = Arrangement.spacedBy(1.dp)
                    ) {
                        // Resolution toggle tile (720P / 1080P)
                        VwfndrGridCell(
                            modifier = Modifier.weight(1f),
                            topLabel = "RESOLUTION",
                            mainValue = if (is1080p) "1080P" else "720P",
                            isSelected = false,
                            isDimmed = false,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                is1080p = !is1080p
                            }
                        )

                        // Separate FPS toggle tile (5 -> 120 FPS)
                        VwfndrGridCell(
                            modifier = Modifier.weight(1f),
                            topLabel = "FRAME RATE",
                            mainValue = "${currentFps} FPS",
                            isSelected = false,
                            isDimmed = false,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                fpsIdx = (fpsIdx + 1) % fpsOptions.size
                            }
                        )

                        // Clip Length toggle tile (1s, 2s, 3s, 5s, 8s, 10s, 15s, 30s, FREE)
                        VwfndrGridCell(
                            modifier = Modifier.weight(1f),
                            topLabel = "CLIP LENGTH",
                            mainValue = if (currentClipSec == 0) "FREE" else "${currentClipSec}S",
                            isSelected = false,
                            isDimmed = false,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                clipDurIdx = (clipDurIdx + 1) % clipDurations.size
                            }
                        )
                    }

                    // Row B: Quick Clip Length Pills (1S, 2S, 3S, 5S, 8S, 10S, 15S, 30S, FREE)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(44.dp)
                            .background(CellSurface)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        clipDurations.forEachIndexed { idx, sec ->
                            val selected = idx == clipDurIdx
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .padding(vertical = 4.dp)
                                    .background(if (selected) NeonLime else CellSelected)
                                    .clickable {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        clipDurIdx = idx
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = if (sec == 0) "∞" else "${sec}S",
                                    color = if (selected) Color.Black else TextBright,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // VUE VLOG GALLERY + LIVE VIDEO PLAYBACK + DRAG-TO-REORDER EDITOR
        if (showVueEditor) {
            VueVlogEditorScreen(
                clips = recordedClips,
                isExporting = isExporting,
                onReorder = { fromIdx, toIdx ->
                    if (fromIdx in recordedClips.indices && toIdx in recordedClips.indices && fromIdx != toIdx) {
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
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.align(Alignment.TopStart)
        )
        Text(
            text = mainValue,
            color = if (isDimmed) TextDim else TextBright,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            modifier = Modifier.align(Alignment.Center)
        )
    }
}

/**
 * Tactile Mechanical Knurled Dial Ring:
 * - Physical ridged tick drum with perspective shading on left/right edges
 * - Crisp center index needle + live value badge
 * - Haptic mechanical click on every detent notch
 * - Double-tap resets active parameter to AUTO / AF
 */
@Composable
fun TactileMechanicalDial(
    activeLabel: String,
    liveReadout: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onDoubleTap: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val totalNotches = 60
    var lastNotch by remember { mutableIntStateOf((value * totalNotches).roundToInt()) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(Color(0xFF070708))
            .border(0.5.dp, GridLine)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTap() })
            }
            .pointerInput(value) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val next = (value - dragAmount / 480f).coerceIn(0f, 1f)
                    val notch = (next * totalNotches).roundToInt()
                    if (notch != lastNotch) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        lastNotch = notch
                    }
                    onValueChange(next)
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val centerX = size.width / 2f
            val halfW = size.width / 2f
            val spacing = 11.dp.toPx()
            val offsetNotches = value * totalNotches

            // Subtle metallic drum groove lines top & bottom
            drawLine(Color(0xFF1C1C20), Offset(0f, 2.dp.toPx()), Offset(size.width, 2.dp.toPx()), 1.dp.toPx())
            drawLine(Color(0xFF1C1C20), Offset(0f, size.height - 2.dp.toPx()), Offset(size.width, size.height - 2.dp.toPx()), 1.dp.toPx())

            for (i in -30..(totalNotches + 30)) {
                val x = centerX + (i - offsetNotches) * spacing
                if (x in 0f..size.width) {
                    // Perspective falloff towards edges of the physical wheel
                    val distRatio = (abs(x - centerX) / halfW).coerceIn(0f, 1f)
                    val alpha = (1f - distRatio * 0.78f).coerceIn(0.15f, 1f)
                    val isMajor = i % 5 == 0
                    val tickH = if (isMajor) 22.dp.toPx() else 12.dp.toPx()
                    val strokeW = if (isMajor) 2.2.dp.toPx() else 1.2.dp.toPx()
                    val tickColor = if (isMajor) {
                        Color.White.copy(alpha = alpha)
                    } else {
                        Color(0xFF8A8A92).copy(alpha = alpha)
                    }
                    drawLine(
                        color = tickColor,
                        start = Offset(x, (size.height - tickH) / 2f),
                        end = Offset(x, (size.height + tickH) / 2f),
                        strokeWidth = strokeW
                    )
                }
            }

            // Center fixed index needle
            drawLine(
                color = NeonLime,
                start = Offset(centerX, 3.dp.toPx()),
                end = Offset(centerX, size.height - 3.dp.toPx()),
                strokeWidth = 2.5.dp.toPx()
            )
        }

        // Left parameter tag & Right live value readout pill
        Text(
            text = activeLabel,
            color = NeonLime,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
        Text(
            text = liveReadout,
            color = TextBright,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .background(Color(0xCC000000), RoundedCornerShape(4.dp))
                .padding(horizontal = 8.dp, vertical = 2.dp)
        )
    }
}

/**
 * VUE Vlog Gallery & Storyboard Editor:
 * - Real VideoView playback of selected clip (tap preview to play/pause)
 * - Drag thumbnails horizontally to reorder clips smoothly
 * - Per-clip filter bar (RAW, B&W, VIVID, LEICA, FUJI, SLOW) + Delete + Export MP4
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
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    var selectedIdx by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }

    val safeIdx = selectedIdx.coerceIn(0, (clips.size - 1).coerceAtLeast(0))
    val activeClip = clips.getOrNull(safeIdx)
    val totalDuration = clips.sumOf { it.durationSec.toDouble() }.toFloat()

    // Drag-to-reorder state
    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeClip?.id) {
        isPlaying = true
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
    ) {
        // VUE Top Header
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "← CAM",
                color = TextBright,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp,
                modifier = Modifier.clickable(enabled = !isExporting) { onClose() }
            )
            Text(
                text = "${clips.size} CLIPS • ${String.format(Locale.US, "%.1fS", totalDuration)}",
                color = TextDim,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (clips.isNotEmpty() && !isExporting) NeonLime else CellSurface)
                    .clickable(enabled = clips.isNotEmpty() && !isExporting) { onExport() }
                    .padding(horizontal = 16.dp, vertical = 7.dp)
            ) {
                Text(
                    text = if (isExporting) "SAVING..." else "EXPORT",
                    color = if (clips.isNotEmpty() && !isExporting) Color.Black else TextDim,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
            }
        }

        // VUE Video Playback Stage
        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(CellSurface)
                .clickable(enabled = activeClip != null) {
                    val vv = videoViewRef ?: return@clickable
                    if (vv.isPlaying) {
                        vv.pause()
                        isPlaying = false
                    } else {
                        vv.start()
                        isPlaying = true
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            if (activeClip != null) {
                key(activeClip.id) {
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(Uri.fromFile(activeClip.file))
                                setOnPreparedListener { mp ->
                                    mp.isLooping = true
                                    start()
                                }
                                videoViewRef = this
                            }
                        },
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (activeClip.filter != FilmFilter.RAW) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(activeClip.filter.overlay)
                    )
                }
                if (!isPlaying) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text("▶", color = NeonLime, fontSize = 20.sp)
                    }
                }
                Text(
                    text = "CLIP ${safeIdx + 1} • ${activeClip.lensLabel} • ${activeClip.targetFps}FPS • ${String.format(Locale.US, "%.1fs", activeClip.durationSec)}",
                    color = TextBright,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(10.dp)
                        .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 10.dp, vertical = 4.dp)
                )
            } else {
                Text(
                    text = "NO CLIPS YET\nSHOOT CLIPS TO PLAYBACK & STITCH",
                    color = TextDim,
                    textAlign = TextAlign.Center,
                    fontSize = 14.sp
                )
            }
        }

        if (activeClip != null) {
            // Per-Clip Filter Selector Strip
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
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = filter.label,
                            color = if (isSelected) Color.Black else TextBright,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            // Draggable Storyboard Filmstrip + Delete Bar
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CellSurface)
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "DRAG THUMBNAILS TO REORDER",
                        color = TextDim,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "DELETE CLIP",
                        color = RecRed,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .background(Color(0xFF2A1212), RoundedCornerShape(4.dp))
                            .clickable(enabled = !isExporting) {
                                onDeleteClip(safeIdx)
                                selectedIdx = (safeIdx - 1).coerceAtLeast(0)
                            }
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }

                val itemWidthPx = with(density) { 78.dp.toPx() }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(clips, key = { _, c -> c.id }) { idx, clip ->
                        val selected = idx == safeIdx
                        val isBeingDragged = draggedIndex == idx
                        Box(
                            modifier = Modifier
                                .width(72.dp)
                                .height(90.dp)
                                .offset(x = if (isBeingDragged) with(density) { dragOffsetX.toDp() } else 0.dp)
                                .clip(RoundedCornerShape(6.dp))
                                .border(
                                    width = if (selected || isBeingDragged) 2.dp else 1.dp,
                                    color = if (isBeingDragged) Color.White else if (selected) NeonLime else GridLine,
                                    shape = RoundedCornerShape(6.dp)
                                )
                                .background(BgBlack)
                                .pointerInput(clips.size) {
                                    detectDragGestures(
                                        onDragStart = {
                                            draggedIndex = idx
                                            selectedIdx = idx
                                            dragOffsetX = 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragOffsetX += dragAmount.x
                                            val curIdx = draggedIndex ?: return@detectDragGestures
                                            if (dragOffsetX > itemWidthPx * 0.65f && curIdx < clips.lastIndex) {
                                                onReorder(curIdx, curIdx + 1)
                                                draggedIndex = curIdx + 1
                                                selectedIdx = curIdx + 1
                                                dragOffsetX = 0f
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            } else if (dragOffsetX < -itemWidthPx * 0.65f && curIdx > 0) {
                                                onReorder(curIdx, curIdx - 1)
                                                draggedIndex = curIdx - 1
                                                selectedIdx = curIdx - 1
                                                dragOffsetX = 0f
                                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                            }
                                        },
                                        onDragEnd = {
                                            draggedIndex = null
                                            dragOffsetX = 0f
                                        },
                                        onDragCancel = {
                                            draggedIndex = null
                                            dragOffsetX = 0f
                                        }
                                    )
                                }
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
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .align(Alignment.TopStart)
                                    .background(if (selected) NeonLime else Color.White.copy(alpha = 0.85f))
                                    .padding(horizontal = 5.dp, vertical = 1.dp)
                            )
                            Text(
                                text = String.format(Locale.US, "%.1fs", clip.durationSec),
                                color = TextBright,
                                fontSize = 10.sp,
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .background(Color.Black.copy(alpha = 0.75f))
                                    .padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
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
        if (clip.filter != FilmFilter.RAW) {
            val m = clip.filter.matrix4x4
            effects.add(RgbMatrix { _, _ -> m })
        }
        if (clip.filter.isSlowShutter) {
            effects.add(FrameDropEffect.createDefaultFrameDropEffect(6f))
        } else if (clip.targetFps < 24) {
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
