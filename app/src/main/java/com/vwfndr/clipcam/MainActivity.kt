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
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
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

// VWFNDR + MBL Authentic Aspect Ratios (1:1, 7:6, 4:3, 3:2, 16:9, 2:1)
enum class MblAspect(val label: String, val ratio: Float, val exportW: Int, val exportH: Int) {
    ONE_ONE("1:1", 1f, 1080, 1080),
    SEVEN_SIX("7:6", 7f / 6f, 1260, 1080),
    FOUR_THREE("4:3", 4f / 3f, 1440, 1080),
    THREE_TWO("3:2", 3f / 2f, 1620, 1080),
    SIXTEEN_NINE("16:9", 16f / 9f, 1920, 1080),
    TWO_ONE("2:1", 2f / 1f, 1920, 960)
}

// VWFNDR + MBL Priority Modes
enum class ExposureMode(val code: String) {
    AUTO("A"),
    PROGRAM("P"),
    SHUTTER("S"),
    MANUAL("M")
}

// VWFNDR + MBL Grades + Extra Video Looks
enum class MblGrade(val label: String, val previewOverlay: Color, val rgbMatrix4x4: FloatArray) {
    NATURAL("Natural", Color.Transparent, floatArrayOf(
        1f, 0f, 0f, 0f,
        0f, 1f, 0f, 0f,
        0f, 0f, 1f, 0f,
        0f, 0f, 0f, 1f
    )),
    NIHON("Nihon", Color(0x227FB3D5), floatArrayOf(
        0.94f, 0.02f, 0.06f, 0f,
        0.02f, 1.03f, 0.08f, 0f,
        0.05f, 0.08f, 1.12f, 0f,
       -0.01f, 0.01f, 0.03f, 1f
    )),
    BW("B+W", Color(0x48777777), floatArrayOf(
        0.33f, 0.33f, 0.33f, 0f,
        0.59f, 0.59f, 0.59f, 0f,
        0.11f, 0.11f, 0.11f, 0f,
        0f,    0f,    0f,    1f
    )),
    KODAK("Kodak", Color(0x26FFB347), floatArrayOf(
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
    ))
}

data class DetectedLens(
    val cameraId: String,
    val label: String,
    val mmLabel: String,
    val isFront: Boolean,
    val isMacro: Boolean,
    val zoomRatio: Float = 1f,
    val useDirectIdFilter: Boolean = true
)

data class RecordedClip(
    val id: Long,
    val file: File,
    val grade: MblGrade,
    val targetFps: Int,
    val aspect: MblAspect,
    val lensLabel: String,
    val durationSec: Float,
    val thumbnail: Bitmap?
)

// Rearrangeable Hardware Control Blocks (VWFNDR MBL Style)
enum class MblBlockId {
    MODE, SHUTTER, ISO, EV, FOCUS, LENS, CLIP, FPS_RES
}

// VWFNDR + MBL Tactile Light-Silver / Matte-Charcoal Hardware Palette
private val MblChassisBg = Color(0xFFE7E6E2)     // Warm anodized silver-stone camera body
private val MblKeycapFace = Color(0xFFF5F4F0)    // Crisp tactile keycap surface
private val MblKeycapDim = Color(0xFFD9D8D3)     // Inactive / auto keycap
private val MblKeycapActive = Color(0xFF18181A)  // Selected / active dark keycap
private val MblBorderHairline = Color(0xFFC8C7C1)
private val MblInkPrimary = Color(0xFF141416)
private val MblInkSecondary = Color(0xFF6E6D68)
private val MblAccentOrange = Color(0xFFFF4D1C)  // Iconic Japanese camera index orange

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
        VwfndrMblVideoApp()
    } else {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MblChassisBg),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "(っ◔◡◔)っ[°◉]¨
TAP TO ENABLE CAMERA",
                color = MblInkPrimary,
                fontFamily = FontFamily.Monospace,
                textAlign = TextAlign.Center,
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
                id == "0" -> "1X"
                focal < 2.6f -> "0.6X"
                focal > 6.0f -> "TELE"
                else -> "AUX#$id"
            }
            val eqMm = "${(focal * 5.6f).roundToInt()}mm"
            val uniqueLabel = if (detected.any { it.label == label }) "$label-$id" else label

            detected.add(
                DetectedLens(
                    cameraId = id,
                    label = uniqueLabel,
                    mmLabel = eqMm,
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
                label = "2X",
                mmLabel = "48mm",
                isFront = false,
                isMacro = false,
                zoomRatio = 2.0f,
                useDirectIdFilter = true
            )
        )
    }

    return detected.ifEmpty {
        listOf(
            DetectedLens("0", "1X", "24mm", isFront = false, isMacro = false, useDirectIdFilter = false),
            DetectedLens("1", "FRONT", "26mm", isFront = true, isMacro = false, useDirectIdFilter = false)
        )
    }
}

@OptIn(ExperimentalCamera2Interop::class, UnstableApi::class)
@SuppressLint("MissingPermission")
@Composable
fun VwfndrMblVideoApp() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptics = LocalHapticFeedback.current

    val lensOptions = remember { probeAllPhysicalLenses(context) }
    var lensIdx by remember { mutableIntStateOf(0) }

    // VWFNDR + MBL state
    var aspectIndex by remember { mutableIntStateOf(2) } // Default 4:3 (authentic MBL default)
    var exposureMode by remember { mutableStateOf(ExposureMode.AUTO) }
    var activeGrade by remember { mutableStateOf(MblGrade.NATURAL) }

    // Rearrangeable control block order + Edit Lock toggle
    val blockOrder = remember {
        mutableStateListOf(
            MblBlockId.MODE,
            MblBlockId.SHUTTER,
            MblBlockId.ISO,
            MblBlockId.EV,
            MblBlockId.FOCUS,
            MblBlockId.LENS,
            MblBlockId.CLIP,
            MblBlockId.FPS_RES
        )
    }
    var isEditLocked by remember { mutableStateOf(true) }

    // Exposure & Focus values (0f..1f)
    var shutterNorm by remember { mutableFloatStateOf(0.42f) } // ~1/50s
    var isoNorm by remember { mutableFloatStateOf(0.20f) }     // ~ISO 200
    var evNorm by remember { mutableFloatStateOf(0.50f) }      // 0.0 EV
    var focusNorm by remember { mutableStateOf<Float?>(null) } // null = AF

    // Video-specific settings
    val clipDurations = listOf(1, 2, 3, 5, 10, 0) // 0 = FREE
    var clipDurIdx by remember { mutableIntStateOf(2) } // Default 3s
    val fpsOptions = listOf(5, 12, 18, 24, 30, 60, 120)
    var fpsIdx by remember { mutableIntStateOf(3) } // Default 24fps
    var is1080p by remember { mutableStateOf(true) }

    // Camera & Recording state
    var camera by remember { mutableStateOf<Camera?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var resumeAfterLensSwitch by remember { mutableStateOf(false) }
    var clipProgress by remember { mutableFloatStateOf(0f) }

    val recordedClips = remember { mutableStateListOf<RecordedClip>() }
    var showRollDrawer by remember { mutableStateOf(false) }
    var isExporting by remember { mutableStateOf(false) }

    val currentAspect = MblAspect.entries[aspectIndex]
    val animatedRatio by animateFloatAsState(
        targetValue = currentAspect.ratio,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow, dampingRatio = 0.85f),
        label = "mbl_aspect"
    )
    val currentLens = lensOptions[lensIdx.coerceIn(0, lensOptions.lastIndex)]
    val currentClipSec = clipDurations[clipDurIdx]
    val currentFps = fpsOptions[fpsIdx]

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    fun startClipRecording(vc: VideoCapture<Recorder>?) {
        val capture = vc ?: return
        val tempFile = File(context.cacheDir, "mbl_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(tempFile).build()
        val capturedGrade = activeGrade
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
                                grade = capturedGrade,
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

    // Apply live exposure & focus based on VWFNDR MBL A / P / S / M mode
    LaunchedEffect(camera, exposureMode, shutterNorm, isoNorm, evNorm, focusNorm, fpsIdx) {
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

        val isManualExposure = exposureMode == ExposureMode.MANUAL || exposureMode == ExposureMode.SHUTTER
        if (isManualExposure) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val isoVal = if (exposureMode == ExposureMode.MANUAL) {
                (isoRange.lower + isoNorm * (isoRange.upper - isoRange.lower)).roundToInt()
            } else {
                400
            }
            val minNs = expRange.lower.coerceAtLeast(1_000_000L)
            val maxNs = expRange.upper.coerceAtMost(66_666_666L)
            val expVal = (minNs + shutterNorm * (maxNs - minNs)).toLong()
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MblChassisBg)
            .systemBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // 1. MINIMAL MBL TOP STRIP (Ratio Pills + Lock Toggle + Film Roll Counter)
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                // Interactive 6-ratio indicator strip (like MBL website & app)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    MblAspect.entries.forEachIndexed { idx, preset ->
                        val active = idx == aspectIndex
                        Text(
                            text = preset.label,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                            color = if (active) MblInkPrimary else MblInkSecondary,
                            modifier = Modifier
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    aspectIndex = idx
                                }
                                .padding(vertical = 2.dp)
                        )
                    }
                }

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Subtle keycap lock toggle for rearranging buttons
                    Text(
                        text = if (isEditLocked) "LOCKED" else "ARRANGE",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (isEditLocked) MblInkSecondary else Color.White,
                        modifier = Modifier
                            .background(
                                if (isEditLocked) MblKeycapDim else MblAccentOrange,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable(enabled = !isRecording) { isEditLocked = !isEditLocked }
                            .padding(horizontal = 7.dp, vertical = 3.dp)
                    )

                    // Film Roll / Clip Drawer trigger
                    Text(
                        text = "ROLL ${recordedClips.size}",
                        fontSize = 10.sp,
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.Bold,
                        color = if (recordedClips.isNotEmpty()) Color.White else MblInkSecondary,
                        modifier = Modifier
                            .background(
                                if (recordedClips.isNotEmpty()) MblKeycapActive else MblKeycapDim,
                                RoundedCornerShape(6.dp)
                            )
                            .clickable(enabled = recordedClips.isNotEmpty() && !isRecording) {
                                showRollDrawer = true
                            }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            // 2. SIGNATURE VWFNDR + MBL MORPHING VIEWFINDER
            // Drag Left/Right: morphs aspect ratio | Drag Up/Down: opens Film Roll
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        var dx = 0f
                        var dy = 0f
                        detectDragGestures(
                            onDragEnd = {
                                if (abs(dx) > abs(dy) && abs(dx) > 45f) {
                                    aspectIndex = if (dx < 0) {
                                        (aspectIndex + 1) % MblAspect.entries.size
                                    } else {
                                        (aspectIndex - 1 + MblAspect.entries.size) % MblAspect.entries.size
                                    }
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                } else if (dy < -70f && recordedClips.isNotEmpty() && !isRecording) {
                                    showRollDrawer = true
                                }
                                dx = 0f
                                dy = 0f
                            }
                        ) { _, dragAmount ->
                            dx += dragAmount.x
                            dy += dragAmount.y
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(animatedRatio, matchHeightConstraintsFirst = true),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MblBorderHairline),
                    color = Color.Black,
                    shadowElevation = 2.dp
                ) {
                    Box(modifier = Modifier.fillMaxSize().clipToBounds()) {
                        AndroidView(
                            factory = { previewView },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (activeGrade != MblGrade.NATURAL) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(activeGrade.previewOverlay)
                            )
                        }
                        // Minimal corner framing reticle
                        ViewfinderReticleOverlay(
                            aspectLabel = currentAspect.label,
                            gradeLabel = activeGrade.label,
                            lensInfo = "${currentLens.mmLabel} (${currentLens.label})"
                        )
                    }
                }
            }

            // 3. FILM GRADE PRESET PILLS (Natural / Nihon / B+W / Kodak / S16)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MblGrade.entries.forEach { grade ->
                    val selected = grade == activeGrade
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(30.dp)
                            .background(
                                if (selected) MblKeycapActive else MblKeycapFace,
                                RoundedCornerShape(8.dp)
                            )
                            .border(1.dp, if (selected) MblKeycapActive else MblBorderHairline, RoundedCornerShape(8.dp))
                            .clickable {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                activeGrade = grade
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = grade.label,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            color = if (selected) Color.White else MblInkPrimary
                        )
                    }
                }
            }

            // 4. VWFNDR + MBL TACTILE SLIDING KEYCAP BLOCKS (2 ROWS OF 4)
            // Slide horizontally directly ON any parameter keycap to scrub its value!
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                blockOrder.chunked(4).forEachIndexed { rowIdx, rowBlocks ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        rowBlocks.forEachIndexed { colIdx, blockId ->
                            val flatIndex = rowIdx * 4 + colIdx
                            MblTactileKeycap(
                                modifier = Modifier.weight(1f),
                                blockId = blockId,
                                isEditMode = !isEditLocked,
                                canMoveLeft = flatIndex > 0,
                                canMoveRight = flatIndex < blockOrder.lastIndex,
                                onMoveLeft = {
                                    val item = blockOrder.removeAt(flatIndex)
                                    blockOrder.add(flatIndex - 1, item)
                                },
                                onMoveRight = {
                                    val item = blockOrder.removeAt(flatIndex)
                                    blockOrder.add(flatIndex + 1, item)
                                },
                                exposureMode = exposureMode,
                                shutterNorm = shutterNorm,
                                isoNorm = isoNorm,
                                evNorm = evNorm,
                                focusNorm = focusNorm,
                                currentLens = currentLens,
                                currentClipSec = currentClipSec,
                                currentFps = currentFps,
                                is1080p = is1080p,
                                isRecording = isRecording,
                                onCycleMode = {
                                    exposureMode = ExposureMode.entries[(exposureMode.ordinal + 1) % ExposureMode.entries.size]
                                },
                                onScrubShutter = { delta ->
                                    if (exposureMode == ExposureMode.AUTO || exposureMode == ExposureMode.PROGRAM) {
                                        exposureMode = ExposureMode.SHUTTER
                                    }
                                    shutterNorm = (shutterNorm + delta).coerceIn(0f, 1f)
                                },
                                onScrubIso = { delta ->
                                    if (exposureMode != ExposureMode.MANUAL) exposureMode = ExposureMode.MANUAL
                                    isoNorm = (isoNorm + delta).coerceIn(0f, 1f)
                                },
                                onScrubEv = { delta ->
                                    evNorm = (evNorm + delta).coerceIn(0f, 1f)
                                },
                                onScrubFocus = { delta ->
                                    val base = focusNorm ?: 0.5f
                                    focusNorm = (base + delta).coerceIn(0f, 1f)
                                },
                                onResetFocusAuto = { focusNorm = null },
                                onNextLens = {
                                    if (isRecording) {
                                        resumeAfterLensSwitch = true
                                        stopClipRecording()
                                    }
                                    lensIdx = (lensIdx + 1) % lensOptions.size
                                },
                                onCycleClipDur = {
                                    clipDurIdx = (clipDurIdx + 1) % clipDurations.size
                                },
                                onCycleFps = {
                                    if (!isRecording) fpsIdx = (fpsIdx + 1) % fpsOptions.size
                                },
                                onToggleRes = {
                                    if (!isRecording) is1080p = !is1080p
                                }
                            )
                        }
                    }
                }
            }

            // 5. ICONIC LARGE TACTILE SHUTTER DECK (VWFNDR MBL Signature Hardware Shutter)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(74.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Big Physical-Feel Shutter / Clip Trigger
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (isRecording) MblKeycapActive else MblKeycapFace)
                        .border(1.5.dp, if (isRecording) MblAccentOrange else MblBorderHairline, RoundedCornerShape(16.dp))
                        .clickable(enabled = !isExporting && isEditLocked) {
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
                                .fillMaxWidth(clipProgress.coerceIn(0.03f, 1f))
                                .align(Alignment.CenterStart)
                                .background(MblAccentOrange.copy(alpha = 0.28f))
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Tactile shutter dot
                        Box(
                            modifier = Modifier
                                .size(18.dp)
                                .background(
                                    if (isRecording) MblAccentOrange else MblAccentOrange,
                                    if (isRecording) RoundedCornerShape(4.dp) else CircleShape
                                )
                        )
                        Text(
                            text = if (isRecording) "STOP" else if (currentClipSec == 0) "REC FREE" else "SHOOT ${currentClipSec}S",
                            color = if (isRecording) Color.White else MblInkPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                }

                // Quick Film Roll / Stitch Keycap
                if (recordedClips.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .width(96.dp)
                            .fillMaxHeight()
                            .clip(RoundedCornerShape(16.dp))
                            .background(MblAccentOrange)
                            .clickable(enabled = !isRecording && !isExporting) {
                                showRollDrawer = true
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "STITCH",
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                fontSize = 13.sp
                            )
                            Text(
                                text = "${recordedClips.size} CLIPS",
                                color = Color.White.copy(alpha = 0.85f),
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp
                            )
                        }
                    }
                }
            }
        }

        // FILM ROLL TIMELINE & REORDER SHEET
        if (showRollDrawer) {
            MblFilmRollSheet(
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
                onCycleGrade = { idx ->
                    val c = recordedClips[idx]
                    val next = MblGrade.entries[(c.grade.ordinal + 1) % MblGrade.entries.size]
                    recordedClips[idx] = c.copy(grade = next)
                },
                onDelete = { idx ->
                    val removed = recordedClips.removeAt(idx)
                    removed.file.delete()
                    if (recordedClips.isEmpty()) showRollDrawer = false
                },
                onClose = { if (!isExporting) showRollDrawer = false },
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
                                showRollDrawer = false
                            }
                        }
                    )
                }
            )
        }
    }
}

@Composable
fun ViewfinderReticleOverlay(
    aspectLabel: String,
    gradeLabel: String,
    lensInfo: String
) {
    Box(modifier = Modifier.fillMaxSize().padding(10.dp)) {
        // Subtle Japanese-camera style viewfinder corner ticks
        Canvas(modifier = Modifier.fillMaxSize()) {
            val tick = 10.dp.toPx()
            val stroke = 1.dp.toPx()
            val c = Color.White.copy(alpha = 0.55f)
            // Top-left
            drawLine(c, Offset(0f, 0f), Offset(tick, 0f), stroke)
            drawLine(c, Offset(0f, 0f), Offset(0f, tick), stroke)
            // Top-right
            drawLine(c, Offset(size.width, 0f), Offset(size.width - tick, 0f), stroke)
            drawLine(c, Offset(size.width, 0f), Offset(size.width, tick), stroke)
            // Bottom-left
            drawLine(c, Offset(0f, size.height), Offset(tick, size.height), stroke)
            drawLine(c, Offset(0f, size.height), Offset(0f, size.height - tick), stroke)
            // Bottom-right
            drawLine(c, Offset(size.width, size.height), Offset(size.width - tick, size.height), stroke)
            drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - tick), stroke)
        }

        Row(
            modifier = Modifier.align(Alignment.BottomStart),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text(
                text = "$aspectLabel • $lensInfo",
                color = Color.White,
                fontSize = 10.sp,
                fontFamily = FontFamily.Monospace,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(4.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
fun MblTactileKeycap(
    modifier: Modifier = Modifier,
    blockId: MblBlockId,
    isEditMode: Boolean,
    canMoveLeft: Boolean,
    canMoveRight: Boolean,
    onMoveLeft: () -> Unit,
    onMoveRight: () -> Unit,
    exposureMode: ExposureMode,
    shutterNorm: Float,
    isoNorm: Float,
    evNorm: Float,
    focusNorm: Float?,
    currentLens: DetectedLens,
    currentClipSec: Int,
    currentFps: Int,
    is1080p: Boolean,
    isRecording: Boolean,
    onCycleMode: () -> Unit,
    onScrubShutter: (Float) -> Unit,
    onScrubIso: (Float) -> Unit,
    onScrubEv: (Float) -> Unit,
    onScrubFocus: (Float) -> Unit,
    onResetFocusAuto: () -> Unit,
    onNextLens: () -> Unit,
    onCycleClipDur: () -> Unit,
    onCycleFps: () -> Unit,
    onToggleRes: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    var tickAccumulator by remember { mutableFloatStateOf(0f) }

    // VWFNDR MBL authentic behavior: controls grey out when automated in current Priority Mode
    val isActiveInMode = when (blockId) {
        MblBlockId.MODE -> true
        MblBlockId.SHUTTER -> exposureMode == ExposureMode.SHUTTER || exposureMode == ExposureMode.MANUAL
        MblBlockId.ISO -> exposureMode == ExposureMode.MANUAL
        MblBlockId.EV -> exposureMode == ExposureMode.AUTO || exposureMode == ExposureMode.PROGRAM
        MblBlockId.FOCUS -> focusNorm != null
        MblBlockId.LENS -> true
        MblBlockId.CLIP -> true
        MblBlockId.FPS_RES -> !isRecording
    }

    val topLabel = when (blockId) {
        MblBlockId.MODE -> "MODE"
        MblBlockId.SHUTTER -> "SHUT"
        MblBlockId.ISO -> "ISO"
        MblBlockId.EV -> "EV"
        MblBlockId.FOCUS -> "FOC"
        MblBlockId.LENS -> currentLens.mmLabel
        MblBlockId.CLIP -> "CLIP"
        MblBlockId.FPS_RES -> if (is1080p && !currentLens.isMacro) "1080P" else "720P"
    }

    val mainValue = when (blockId) {
        MblBlockId.MODE -> exposureMode.code
        MblBlockId.SHUTTER -> if (isActiveInMode) "1/${(1000 - shutterNorm * 985).roundToInt()}" else "Auto"
        MblBlockId.ISO -> if (isActiveInMode) "${(100 + isoNorm * 3100).roundToInt()}" else "Auto"
        MblBlockId.EV -> String.format(Locale.US, "%+.1f", (evNorm - 0.5f) * 4f)
        MblBlockId.FOCUS -> focusNorm?.let { "${(it * 100).roundToInt()}%" } ?: "AF"
        MblBlockId.LENS -> currentLens.label
        MblBlockId.CLIP -> if (currentClipSec == 0) "FREE" else "${currentClipSec}s"
        MblBlockId.FPS_RES -> "${currentFps}p"
    }

    val scrubbable = blockId in listOf(MblBlockId.SHUTTER, MblBlockId.ISO, MblBlockId.EV, MblBlockId.FOCUS)

    Box(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(
                when {
                    isEditMode -> MblKeycapFace
                    blockId == MblBlockId.MODE -> MblKeycapActive
                    isActiveInMode -> MblKeycapFace
                    else -> MblKeycapDim
                }
            )
            .border(
                1.dp,
                if (isEditMode) MblAccentOrange else MblBorderHairline,
                RoundedCornerShape(10.dp)
            )
            .pointerInput(blockId, isEditMode, isRecording) {
                if (!isEditMode) {
                    detectTapGestures(
                        onTap = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            when (blockId) {
                                MblBlockId.MODE -> onCycleMode()
                                MblBlockId.LENS -> onNextLens()
                                MblBlockId.CLIP -> onCycleClipDur()
                                MblBlockId.FPS_RES -> onCycleFps()
                                MblBlockId.FOCUS -> if (focusNorm == null) onScrubFocus(0f) else onResetFocusAuto()
                                MblBlockId.SHUTTER -> onScrubShutter(0f)
                                MblBlockId.ISO -> onScrubIso(0f)
                                else -> {}
                            }
                        },
                        onDoubleTap = {
                            if (blockId == MblBlockId.FPS_RES) {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onToggleRes()
                            } else if (blockId == MblBlockId.FOCUS) {
                                onResetFocusAuto()
                            }
                        }
                    )
                }
            }
            .pointerInput(blockId, isEditMode, exposureMode) {
                if (!isEditMode && scrubbable) {
                    detectHorizontalDragGestures { _, dragAmount ->
                        val delta = dragAmount / 280f
                        tickAccumulator += dragAmount
                        if (abs(tickAccumulator) > 18f) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            tickAccumulator = 0f
                        }
                        when (blockId) {
                            MblBlockId.SHUTTER -> onScrubShutter(delta)
                            MblBlockId.ISO -> onScrubIso(delta)
                            MblBlockId.EV -> onScrubEv(delta)
                            MblBlockId.FOCUS -> onScrubFocus(delta)
                            else -> {}
                        }
                    }
                }
            }
            .padding(horizontal = 8.dp, vertical = 6.dp)
    ) {
        if (isEditMode) {
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = topLabel,
                    fontSize = 9.sp,
                    fontFamily = FontFamily.Monospace,
                    color = MblAccentOrange,
                    fontWeight = FontWeight.Bold
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "<",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (canMoveLeft) MblInkPrimary else MblBorderHairline,
                        modifier = Modifier.clickable(enabled = canMoveLeft) { onMoveLeft() }
                    )
                    Text(
                        text = ">",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        fontFamily = FontFamily.Monospace,
                        color = if (canMoveRight) MblInkPrimary else MblBorderHairline,
                        modifier = Modifier.clickable(enabled = canMoveRight) { onMoveRight() }
                    )
                }
            }
        } else {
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
                        text = topLabel,
                        fontSize = 9.sp,
                        fontFamily = FontFamily.Monospace,
                        color = if (blockId == MblBlockId.MODE) Color.White.copy(alpha = 0.7f) else MblInkSecondary
                    )
                    if (scrubbable && isActiveInMode) {
                        Text(
                            text = "↔",
                            fontSize = 9.sp,
                            color = MblAccentOrange,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
                Text(
                    text = mainValue,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    fontFamily = FontFamily.Monospace,
                    color = when {
                        blockId == MblBlockId.MODE -> Color.White
                        isActiveInMode -> MblInkPrimary
                        else -> MblInkSecondary
                    },
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
fun MblFilmRollSheet(
    clips: List<RecordedClip>,
    isExporting: Boolean,
    onMoveUp: (Int) -> Unit,
    onMoveDown: (Int) -> Unit,
    onCycleGrade: (Int) -> Unit,
    onDelete: (Int) -> Unit,
    onClose: () -> Unit,
    onExport: () -> Unit
) {
    val totalSec = clips.sumOf { it.durationSec.toDouble() }.toFloat()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MblChassisBg)
            .padding(14.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "FILM ROLL // ${clips.size} CLIPS (${String.format(Locale.US, "%.1fs", totalSec)})",
                color = MblInkPrimary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Text(
                text = "CLOSE",
                color = MblInkSecondary,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold,
                fontSize = 12.sp,
                modifier = Modifier
                    .background(MblKeycapDim, RoundedCornerShape(6.dp))
                    .clickable(enabled = !isExporting) { onClose() }
                    .padding(horizontal = 8.dp, vertical = 4.dp)
            )
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            itemsIndexed(clips, key = { _, c -> c.id }) { index, clip ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(MblKeycapFace, RoundedCornerShape(10.dp))
                        .border(1.dp, MblBorderHairline, RoundedCornerShape(10.dp))
                        .padding(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(54.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.Black),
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
                                text = "0${index + 1}",
                                color = Color.White,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.sp
                            )
                        }
                    }

                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "0${index + 1} • ${String.format(Locale.US, "%.1fs", clip.durationSec)}",
                            color = MblInkPrimary,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Text(
                            text = "${clip.lensLabel} • ${clip.aspect.label} • ${clip.targetFps}fps",
                            color = MblInkSecondary,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "GRADE: ${clip.grade.label}",
                            color = MblAccentOrange,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier.clickable(enabled = !isExporting) { onCycleGrade(index) }
                        )
                    }

                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "↑",
                                color = if (index > 0) MblInkPrimary else MblBorderHairline,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .background(MblKeycapDim, RoundedCornerShape(4.dp))
                                    .clickable(enabled = index > 0 && !isExporting) { onMoveUp(index) }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                            Text(
                                text = "↓",
                                color = if (index < clips.lastIndex) MblInkPrimary else MblBorderHairline,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .background(MblKeycapDim, RoundedCornerShape(4.dp))
                                    .clickable(enabled = index < clips.lastIndex && !isExporting) { onMoveDown(index) }
                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                        Text(
                            text = "DEL",
                            color = Color.White,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            fontSize = 10.sp,
                            modifier = Modifier
                                .background(MblInkPrimary, RoundedCornerShape(4.dp))
                                .clickable(enabled = !isExporting) { onDelete(index) }
                                .padding(horizontal = 7.dp, vertical = 2.dp)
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
                .clip(RoundedCornerShape(12.dp))
                .background(if (isExporting) MblKeycapActive else MblAccentOrange)
                .clickable(enabled = !isExporting && clips.isNotEmpty()) { onExport() },
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (isExporting) "STITCHING FILM ROLL..." else "EXPORT STITCHED MP4",
                color = Color.White,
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

@OptIn(UnstableApi::class)
fun exportStitchedClips(
    context: Context,
    clips: List<RecordedClip>,
    onComplete: (Boolean, String) -> Unit
) {
    if (clips.isEmpty()) return

    val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(System.currentTimeMillis())
    val fileName = "VWFNDR_MBL_$timestamp.mp4"
    val tempExport = File(context.cacheDir, fileName)

    val firstAspect = clips.first().aspect
    val editedItems = clips.map { clip ->
        val effects = mutableListOf<Effect>()
        if (clip.grade != MblGrade.NATURAL) {
            val m = clip.grade.rgbMatrix4x4
            effects.add(RgbMatrix { _, _ -> m })
        }
        if (clip.targetFps < 24) {
            effects.add(FrameDropEffect.createDefaultFrameDropEffect(clip.targetFps.toFloat()))
        }
        effects.add(
            Presentation.createForWidthAndHeight(
                firstAspect.exportW,
                firstAspect.exportH,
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
