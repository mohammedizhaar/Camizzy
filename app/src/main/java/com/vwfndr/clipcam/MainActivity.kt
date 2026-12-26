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
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed as lazyListItemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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

enum class AspectPreset(val label: String, val ratio: Float, val exportWidth: Int, val exportHeight: Int) {
    SQUARE("1:1", 1f, 1080, 1080),
    CLASSIC("4:3", 4f / 3f, 1440, 1080),
    CINEMA("16:9", 16f / 9f, 1920, 1080),
    XPAN("2:1", 2f / 1f, 1920, 960),
    VERTICAL("9:16", 9f / 16f, 1080, 1920)
}

enum class FilmLook(
    val label: String,
    val previewTint: Color,
    val rgbMatrix4x4: FloatArray
) {
    CLEAN("CLEAN", Color.Transparent, floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )),
    MONO("MONO", Color(0x44888888), floatArrayOf(
        0.33f, 0.33f, 0.33f, 0f,
        0.59f, 0.59f, 0.59f, 0f,
        0.11f, 0.11f, 0.11f, 0f,
        0f,    0f,    0f,    1f
    )),
    KODAK("KODAK", Color(0x28FFB347), floatArrayOf(
        1.14f, 0.02f, -0.05f, 0f,
        0.04f, 1.05f,  0.02f, 0f,
       -0.04f, 0.00f,  0.88f, 0f,
        0.03f, 0.015f,-0.015f, 1f
    )),
    SUPER16("S16", Color(0x24D8A25E), floatArrayOf(
        1.08f, 0.04f, 0.02f, 0f,
        0.08f, 1.02f, 0.08f, 0f,
        0.02f, 0.04f, 0.94f, 0f,
        0.02f, 0.015f,0.04f, 1f
    )),
    NOIR("NOIR", Color(0x55222226), floatArrayOf(
        0.45f, 0.45f, 0.45f, 0f,
        0.75f, 0.75f, 0.75f, 0f,
        0.15f, 0.15f, 0.15f, 0f,
       -0.08f,-0.08f,-0.08f, 1f
    )),
    TEAL("TEAL", Color(0x2826A69A), floatArrayOf(
        0.92f, 0.02f, 0.08f, 0f,
        0.00f, 1.04f, 0.12f, 0f,
        0.08f, 0.06f, 1.16f, 0f,
       -0.015f,0.01f, 0.04f, 1f
    ))
}

data class DetectedLens(
    val cameraId: String,
    val label: String,
    val isFront: Boolean,
    val isMacro: Boolean,
    val focalLength: Float,
    val zoomRatio: Float = 1f,
    val useDirectIdFilter: Boolean = true
)

data class RecordedClip(
    val id: Long,
    val file: File,
    val look: FilmLook,
    val targetFps: Int,
    val aspect: AspectPreset,
    val lensLabel: String,
    val durationSec: Float,
    val thumbnail: Bitmap?
)

data class ControlTile(
    val id: String,
    val label: String,
    val isWide: Boolean = false
)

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
        VwfndrClipCameraScreen()
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0B0C)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "TAP TO GRANT CAMERA & MIC",
                color = Color.White,
                fontFamily = FontFamily.Monospace,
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
            val focal = focalLengths?.firstOrNull() ?: 4.0f
            val minFocusDist = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
            val pixelSize = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
            val megaPixels = if (pixelSize != null) (pixelSize.width * pixelSize.height) / 1_000_000f else 0f

            val isFront = facing == CameraCharacteristics.LENS_FACING_FRONT
            val isMacro = !isFront && id != "0" && (minFocusDist >= 14f || (megaPixels in 1.5f..5.5f && focal in 1.8f..3.6f))

            val label = when {
                isFront -> "FRONT"
                isMacro -> "MACRO"
                id == "0" -> "1X MAIN"
                focal < 2.6f -> "UW"
                focal > 6.0f -> "TELE"
                else -> "AUX #$id"
            }

            val uniqueLabel = if (detected.any { it.label == label }) "$label-$id" else label

            detected.add(
                DetectedLens(
                    cameraId = id,
                    label = uniqueLabel,
                    isFront = isFront,
                    isMacro = isMacro,
                    focalLength = focal,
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
                label = "2X",
                isFront = false,
                isMacro = false,
                focalLength = mainLens.focalLength * 2f,
                zoomRatio = 2.0f,
                useDirectIdFilter = true
            )
        )
    }

    return detected.ifEmpty {
        listOf(
            DetectedLens("0", "1X MAIN", isFront = false, isMacro = false, focalLength = 4.2f, useDirectIdFilter = false),
            DetectedLens("1", "FRONT", isFront = true, isMacro = false, focalLength = 3.2f, useDirectIdFilter = false)
        )
    }
}

@OptIn(ExperimentalCamera2Interop::class, UnstableApi::class)
@SuppressLint("MissingPermission")
@Composable
fun VwfndrClipCameraScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val lensOptions = remember { probeAllPhysicalLenses(context) }
    var lensIdx by remember { mutableIntStateOf(0) }

    val tiles = remember {
        mutableStateListOf(
            ControlTile("LENS", "LENS"),
            ControlTile("CLIP", "CLIP"),
            ControlTile("ISO", "ISO"),
            ControlTile("FOCUS", "FOCUS"),
            ControlTile("SPEED", "SHUTTER"),
            ControlTile("EV", "EV"),
            ControlTile("FPS", "FPS"),
            ControlTile("RES", "RES")
        )
    }
    var isGridEditMode by remember { mutableStateOf(false) }
    var selectedTileId by remember { mutableStateOf("ISO") }

    var isoNorm by remember { mutableStateOf<Float?>(null) }
    var focusNorm by remember { mutableStateOf<Float?>(null) }
    var speedNorm by remember { mutableStateOf<Float?>(null) }
    var evNorm by remember { mutableStateOf(0.5f) }

    val clipDurations = listOf(1, 2, 3, 5, 10, 0)
    var clipDurationIdx by remember { mutableIntStateOf(2) }

    val fpsOptions = listOf(5, 12, 18, 24, 30, 60, 120)
    var fpsIdx by remember { mutableIntStateOf(3) }

    var is1080p by remember { mutableStateOf(true) }
    var aspectIndex by remember { mutableIntStateOf(2) }
    var activeLook by remember { mutableStateOf(FilmLook.CLEAN) }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var resumeAfterLensSwitch by remember { mutableStateOf(false) }
    var clipProgress by remember { mutableFloatStateOf(0f) }

    val recordedClips = remember { mutableStateListOf<RecordedClip>() }
    var showReviewPanel by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    val currentAspect = AspectPreset.entries[aspectIndex]
    val animatedRatio by animateFloatAsState(targetValue = currentAspect.ratio, label = "aspect")
    val currentLens = lensOptions[lensIdx.coerceIn(0, lensOptions.lastIndex)]
    val currentClipSec = clipDurations[clipDurationIdx]
    val currentFps = fpsOptions[fpsIdx]

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    fun startClipRecording(vc: VideoCapture<Recorder>?) {
        val capture = vc ?: return
        val tempFile = File(context.cacheDir, "clip_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(tempFile).build()
        val capturedLook = activeLook
        val capturedFps = currentFps
        val capturedAspect = currentAspect
        val capturedLens = currentLens.label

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
                                look = capturedLook,
                                targetFps = capturedFps,
                                aspect = capturedAspect,
                                lensLabel = capturedLens,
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
            val stepMs = 50L
            var elapsed = 0L
            while (isRecording && elapsed < totalMs) {
                delay(stepMs)
                elapsed += stepMs
                clipProgress = (elapsed.toFloat() / totalMs).coerceIn(0f, 1f)
            }
            if (isRecording) {
                stopClipRecording()
            }
        }
    }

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
            val cam = provider.bindToLifecycle(
                lifecycleOwner,
                selector,
                preview,
                vc
            )
            camera = cam
            val minZoom = cam.cameraInfo.zoomState.value?.minZoomRatio ?: 1f
            val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 4f
            cam.cameraControl.setZoomRatio(currentLens.zoomRatio.coerceIn(minZoom, maxZoom))
            if (resumeAfterLensSwitch) {
                startClipRecording(vc)
            }
        } catch (e: Exception) {
            try {
                val fallbackSelector = if (currentLens.isFront) {
                    CameraSelector.DEFAULT_FRONT_CAMERA
                } else {
                    CameraSelector.DEFAULT_BACK_CAMERA
                }
                val cam = provider.bindToLifecycle(lifecycleOwner, fallbackSelector, preview, vc)
                camera = cam
                Toast.makeText(context, "Using fallback sensor for ${currentLens.label}", Toast.LENGTH_SHORT).show()
                if (resumeAfterLensSwitch) {
                    resumeAfterLensSwitch = false
                    startClipRecording(vc)
                }
            } catch (inner: Exception) {
                Toast.makeText(context, "Camera error: ${inner.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    LaunchedEffect(camera, isoNorm, focusNorm, speedNorm, evNorm, fpsIdx) {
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

        if (isoNorm != null || speedNorm != null) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val isoVal = isoNorm?.let {
                (isoRange.lower + it * (isoRange.upper - isoRange.lower)).roundToInt()
            } ?: 400
            val expVal = speedNorm?.let {
                val minNs = expRange.lower.coerceAtLeast(1_000_000L)
                val maxNs = expRange.upper.coerceAtMost(66_666_666L)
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

    val activeRulerValue = when (selectedTileId) {
        "ISO" -> isoNorm ?: 0.25f
        "FOCUS" -> focusNorm ?: 0.5f
        "SPEED" -> speedNorm ?: 0.4f
        "EV" -> evNorm
        "CLIP" -> clipDurationIdx.toFloat() / (clipDurations.size - 1)
        "FPS" -> fpsIdx.toFloat() / (fpsOptions.size - 1)
        "LENS" -> if (lensOptions.size > 1) lensIdx.toFloat() / (lensOptions.size - 1) else 0f
        "RES" -> if (is1080p) 1f else 0f
        else -> 0.5f
    }

    fun tileDisplayValue(id: String): String = when (id) {
        "LENS" -> currentLens.label
        "CLIP" -> if (currentClipSec == 0) "FREE" else "${currentClipSec}S"
        "ISO" -> isoNorm?.let { "${(100 + it * 3100).roundToInt()}" } ?: "AUTO"
        "FOCUS" -> focusNorm?.let { "${(it * 100).roundToInt()}%" } ?: "AF"
        "SPEED" -> speedNorm?.let { "1/${(1000 - it * 985).roundToInt()}" } ?: "AUTO"
        "EV" -> String.format(Locale.US, "%+.1f", (evNorm - 0.5f) * 4f)
        "FPS" -> "${currentFps}FPS"
        "RES" -> if (is1080p && !currentLens.isMacro) "1080P" else "720P"
        else -> ""
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0B0B0C))
            .systemBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // TOP TELEMETRY BAR + EDIT LOCK TOGGLE
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(36.dp)
                    .padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "ID:${currentLens.cameraId} • ${lensOptions.size} LENSES",
                    color = Color(0xFF9A9AA0),
                    fontSize = 11.sp,
                    fontFamily = FontFamily.Monospace
                )

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(
                        modifier = Modifier
                            .background(
                                if (isGridEditMode) Color(0xFFFF5A1F) else Color(0xFF1A1A1E),
                                RoundedCornerShape(2.dp)
                            )
                            .border(1.dp, Color(0xFF333338), RoundedCornerShape(2.dp))
                            .clickable(enabled = !isRecording) {
                                isGridEditMode = !isGridEditMode
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = if (isGridEditMode) "DONE GRID" else "EDIT GRID",
                            color = if (isGridEditMode) Color.Black else Color(0xFFD0D0D5),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }

                    Box(
                        modifier = Modifier
                            .background(
                                if (recordedClips.isNotEmpty()) Color(0xFF231712) else Color(0xFF1A1A1E),
                                RoundedCornerShape(2.dp)
                            )
                            .border(
                                1.dp,
                                if (recordedClips.isNotEmpty()) Color(0xFFFF5A1F) else Color(0xFF333338),
                                RoundedCornerShape(2.dp)
                            )
                            .clickable(enabled = recordedClips.isNotEmpty() && !isRecording) {
                                showReviewPanel = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "${recordedClips.size} CLIPS",
                            color = if (recordedClips.isNotEmpty()) Color(0xFFFF5A1F) else Color(0xFF6E6E73),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // SWIPEABLE ASPECT-RATIO VIEWFINDER
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var dragSum = 0f
                        detectHorizontalDragGestures(
                            onDragEnd = {
                                if (dragSum < -55f) {
                                    aspectIndex = (aspectIndex + 1) % AspectPreset.entries.size
                                } else if (dragSum > 55f) {
                                    aspectIndex = (aspectIndex - 1 + AspectPreset.entries.size) % AspectPreset.entries.size
                                }
                                dragSum = 0f
                            }
                        ) { _, dragAmount -> dragSum += dragAmount }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(animatedRatio, matchHeightConstraintsFirst = true)
                        .border(1.dp, Color(0xFF2C2C30))
                        .clipToBounds()
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier.fillMaxSize()
                    )
                    if (activeLook != FilmLook.CLEAN) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(activeLook.previewTint)
                        )
                    }
                    Text(
                        text = "${currentLens.label} • ${currentAspect.label} • ${activeLook.label}",
                        color = Color.White,
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .background(Color(0xAA000000), RoundedCornerShape(2.dp))
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            // DIRECT DETECTED LENS BAR
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(34.dp)
                    .background(Color(0xFF0E0E10))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                lensOptions.forEachIndexed { idx, lens ->
                    val selected = idx == lensIdx
                    Box(
                        modifier = Modifier
                            .background(
                                if (selected) Color.White else Color(0xFF1A1A1E),
                                RoundedCornerShape(2.dp)
                            )
                            .clickable {
                                if (idx != lensIdx) {
                                    if (isRecording) {
                                        resumeAfterLensSwitch = true
                                        stopClipRecording()
                                    }
                                    lensIdx = idx
                                }
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = lens.label,
                            color = if (selected) Color.Black else Color(0xFFAEAEB2),
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // DEDICATED DIRECT FILTER BUTTON STRIP
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(38.dp)
                    .background(Color(0xFF121215))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FilmLook.entries.forEach { look ->
                    val selected = look == activeLook
                    Box(
                        modifier = Modifier
                            .background(
                                if (selected) Color(0xFFFF5A1F) else Color(0xFF1D1D21),
                                RoundedCornerShape(2.dp)
                            )
                            .clickable { activeLook = look }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = look.label,
                            color = if (selected) Color.Black else Color(0xFFD0D0D5),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            // TACTILE HAPTIC RULER DIAL
            TactileRulerDial(
                value = activeRulerValue,
                onValueChange = { next ->
                    when (selectedTileId) {
                        "ISO" -> isoNorm = next
                        "FOCUS" -> focusNorm = next
                        "SPEED" -> speedNorm = next
                        "EV" -> evNorm = next
                        "CLIP" -> clipDurationIdx = (next * (clipDurations.size - 1)).roundToInt()
                        "FPS" -> if (!isRecording) fpsIdx = (next * (fpsOptions.size - 1)).roundToInt()
                        "RES" -> if (!isRecording) is1080p = next >= 0.5f
                        "LENS" -> {
                            val nextLens = (next * (lensOptions.size - 1)).roundToInt()
                            if (nextLens != lensIdx) {
                                if (isRecording) {
                                    resumeAfterLensSwitch = true
                                    stopClipRecording()
                                }
                                lensIdx = nextLens
                            }
                        }
                    }
                },
                onDoubleTap = {
                    when (selectedTileId) {
                        "ISO" -> isoNorm = null
                        "FOCUS" -> focusNorm = null
                        "SPEED" -> speedNorm = null
                        "EV" -> evNorm = 0.5f
                    }
                }
            )

            // EDIT MODE HELPER BANNER
            if (isGridEditMode) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF231712))
                        .padding(vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "EDIT MODE: USE < > TO MOVE • [1X/2X] TO RESIZE",
                        color = Color(0xFFFF5A1F),
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // MOVABLE & RESIZABLE TILE GRID
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 148.dp)
                    .background(Color(0xFF262629)),
                horizontalArrangement = Arrangement.spacedBy(1.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                itemsIndexed(
                    items = tiles,
                    key = { _, item -> item.id },
                    span = { _, item -> GridItemSpan(if (item.isWide) 2 else 1) }
                ) { index, tile ->
                    val isSelected = tile.id == selectedTileId
                    val lockedWhileRec = isRecording && (tile.id == "FPS" || tile.id == "RES")
                    Box(
                        modifier = Modifier
                            .height(68.dp)
                            .background(
                                when {
                                    isGridEditMode -> Color(0xFF19191E)
                                    isSelected -> Color(0xFF1F1F24)
                                    else -> Color(0xFF111113)
                                }
                            )
                            .clickable(enabled = !isGridEditMode && !lockedWhileRec) {
                                selectedTileId = tile.id
                                if (tile.id == "LENS") {
                                    if (isRecording) {
                                        resumeAfterLensSwitch = true
                                        stopClipRecording()
                                    }
                                    lensIdx = (lensIdx + 1) % lensOptions.size
                                }
                            }
                            .padding(6.dp)
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (lockedWhileRec) "${tile.label}*" else tile.label,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (isSelected && !isGridEditMode) Color(0xFFFF5A1F) else Color(0xFF8E8E93)
                                )
                                if (isGridEditMode) {
                                    Text(
                                        text = if (tile.isWide) "2X" else "1X",
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        fontFamily = FontFamily.Monospace,
                                        color = Color.Black,
                                        modifier = Modifier
                                            .background(Color(0xFFFF5A1F), RoundedCornerShape(2.dp))
                                            .clickable {
                                                tiles[index] = tile.copy(isWide = !tile.isWide)
                                            }
                                            .padding(horizontal = 4.dp, vertical = 1.dp)
                                    )
                                }
                            }

                            if (isGridEditMode) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(
                                        text = " < ",
                                        color = if (index > 0) Color.White else Color(0xFF44444A),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier
                                            .background(Color(0xFF2A2A30), RoundedCornerShape(2.dp))
                                            .clickable(enabled = index > 0) {
                                                val item = tiles.removeAt(index)
                                                tiles.add(index - 1, item)
                                            }
                                    )
                                    Text(
                                        text = " > ",
                                        color = if (index < tiles.lastIndex) Color.White else Color(0xFF44444A),
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        modifier = Modifier
                                            .background(Color(0xFF2A2A30), RoundedCornerShape(2.dp))
                                            .clickable(enabled = index < tiles.lastIndex) {
                                                val item = tiles.removeAt(index)
                                                tiles.add(index + 1, item)
                                            }
                                    )
                                }
                            } else {
                                Text(
                                    text = tileDisplayValue(tile.id),
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    fontFamily = FontFamily.Monospace,
                                    color = if (lockedWhileRec) Color(0xFF66666B) else Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // BOTTOM SHUTTER & REVIEW/STITCH DECK
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(66.dp)
                    .background(Color(0xFF262629)),
                horizontalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Box(
                    modifier = Modifier
                        .weight(2f)
                        .fillMaxHeight()
                        .background(Color(0xFF141416))
                        .clickable(enabled = !isExporting && !isGridEditMode) {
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
                                .fillMaxWidth(clipProgress.coerceIn(0.03f, 1f))
                                .align(Alignment.CenterStart)
                                .background(Color(0x66FF3B30))
                        )
                    }
                    Text(
                        text = if (isRecording) "STOP CLIP" else "REC ${if (currentClipSec == 0) "FREE" else "${currentClipSec}S"}",
                        color = if (isRecording) Color(0xFFFF453A) else Color.White,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .background(
                            if (recordedClips.isNotEmpty() && !isRecording && !isExporting) Color(0xFFFF5A1F)
                            else Color(0xFF141416)
                        )
                        .clickable(enabled = recordedClips.isNotEmpty() && !isRecording && !isExporting) {
                            showReviewPanel = true
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (isExporting) "EXPORTING..." else "REVIEW (${recordedClips.size})",
                        color = if (recordedClips.isNotEmpty() && !isRecording && !isExporting) Color.Black else Color(0xFF55555A),
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            }
        }

        // CLIP REVIEW, REORDER & EXPORT OVERLAY PANEL
        if (showReviewPanel) {
            ClipReviewPanel(
                clips = recordedClips,
                isExporting = isExporting,
                onMoveUp = { idx ->
                    if (idx > 0) {
                        val item = recordedClips.removeAt(idx)
                        recordedClips.add(idx - 1, item)
                    }
                },
                onMoveDown = { idx ->
                    if (idx < recordedClips.lastIndex) {
                        val item = recordedClips.removeAt(idx)
                        recordedClips.add(idx + 1, item)
                    }
                },
                onCycleClipLook = { idx ->
                    val clip = recordedClips[idx]
                    val nextLookIdx = (clip.look.ordinal + 1) % FilmLook.entries.size
                    recordedClips[idx] = clip.copy(look = FilmLook.entries[nextLookIdx])
                },
                onDeleteClip = { idx ->
                    val removed = recordedClips.removeAt(idx)
                    removed.file.delete()
                    if (recordedClips.isEmpty()) showReviewPanel = false
                },
                onClose = { if (!isExporting) showReviewPanel = false },
                onExportAll = {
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
                                showReviewPanel = false
                            }
                        }
                    )
                }
            )
        }
    }
}

@Composable
fun ClipReviewPanel(
    clips: List<RecordedClip>,
    isExporting: Boolean,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onCycleClipLook: (Int) -> Unit,
    onDeleteClip: (Int) -> Unit,
    onClose: () -> Unit,
    onExportAll: () -> Unit
) {
    val totalSeconds = clips.sumOf { it.durationSec.toDouble() }.toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xF50B0B0C))
            .padding(12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "TIMELINE // ${clips.size} CLIPS (${String.format(Locale.US, "%.1fs", totalSeconds)})",
                color = Color.White,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(
                text = "[CLOSE]",
                color = Color(0xFF9A9AA0),
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier.clickable(enabled = !isExporting) { onClose() }
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            lazyListItemsIndexed(clips, key = { _, clip -> clip.id }) { index, clip ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF151518))
                        .border(1.dp, Color(0xFF2B2B30))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .background(Color.Black)
                            .border(1.dp, Color(0xFF333338)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (clip.thumbnail != null) {
                            Image(
                                bitmap = clip.thumbnail.asImageBitmap(),
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Text(
                                text = "#${index + 1}",
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "TAKE 0${index + 1} • ${String.format(Locale.US, "%.1fs", clip.durationSec)}",
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "${clip.lensLabel} • ${clip.aspect.label} • ${clip.targetFps}FPS",
                            color = Color(0xFF8E8E93),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "LOOK: ${clip.look.label} (TAP)",
                            color = Color(0xFFFF5A1F),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.clickable(enabled = !isExporting) {
                                onCycleClipLook(index)
                            }
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = " UP ",
                                color = if (index > 0) Color.White else Color(0xFF44444A),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .background(Color(0xFF242429))
                                    .clickable(enabled = index > 0 && !isExporting) { onMoveUp(index) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                            Text(
                                text = " DN ",
                                color = if (index < clips.lastIndex) Color.White else Color(0xFF44444A),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .background(Color(0xFF242429))
                                    .clickable(enabled = index < clips.lastIndex && !isExporting) { onMoveDown(index) }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "DEL",
                            color = Color(0xFFFF453A),
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            modifier = Modifier
                                .background(Color(0xFF261414))
                                .clickable(enabled = !isExporting) { onDeleteClip(index) }
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .padding(top = 8.dp)
                .background(if (isExporting) Color(0xFF333338) else Color(0xFFFF5A1F))
                .clickable(enabled = !isExporting && clips.isNotEmpty()) { onExportAll() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isExporting) "STITCHING & EXPORTING..." else "STITCH & SAVE TO MOVIES",
                color = if (isExporting) Color.White else Color.Black,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
        }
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

@Composable
fun TactileRulerDial(
    value: Float,
    onValueChange: (Float) -> Unit,
    onDoubleTap: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var lastTick by remember { mutableIntStateOf((value * 40).toInt()) }

    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(52.dp)
            .background(Color(0xFF0E0E10))
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTap() })
            }
            .pointerInput(value) {
                detectHorizontalDragGestures { _, dragAmount ->
                    val next = (value - dragAmount / 550f).coerceIn(0f, 1f)
                    val tick = (next * 40).toInt()
                    if (tick != lastTick) {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        lastTick = tick
                    }
                    onValueChange(next)
                }
            }
    ) {
        val centerX = size.width / 2f
        val spacing = 14.dp.toPx()
        val offsetTicks = value * 40f

        for (i in -20..60) {
            val x = centerX + (i - offsetTicks) * spacing
            if (x in 0f..size.width) {
                val isMajor = i % 5 == 0
                val tickHeight = if (isMajor) 20.dp.toPx() else 10.dp.toPx()
                drawLine(
                    color = if (isMajor) Color(0xFF9A9AA0) else Color(0xFF3A3A3E),
                    start = Offset(x, size.height - tickHeight - 8.dp.toPx()),
                    end = Offset(x, size.height - 8.dp.toPx()),
                    strokeWidth = if (isMajor) 2.dp.toPx() else 1.dp.toPx()
                )
            }
        }
        drawLine(
            color = Color(0xFFFF5A1F),
            start = Offset(centerX, 6.dp.toPx()),
            end = Offset(centerX, size.height - 6.dp.toPx()),
            strokeWidth = 2.5.dp.toPx()
        )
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
    val fileName = "VWFNDR_$timestamp.mp4"
    val tempExport = File(context.cacheDir, fileName)

    val firstAspect = clips.first().aspect
    val editedItems = clips.map { clip ->
        val effects = mutableListOf<Effect>()
        if (clip.look != FilmLook.CLEAN) {
            val m = clip.look.rgbMatrix4x4
            effects.add(RgbMatrix { _, _ -> m })
        }
        if (clip.targetFps < 24) {
            effects.add(FrameDropEffect.createDefaultFrameDropEffect(clip.targetFps.toFloat()))
        }
        effects.add(
            Presentation.createForWidthAndHeight(
                firstAspect.exportWidth,
                firstAspect.exportHeight,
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
