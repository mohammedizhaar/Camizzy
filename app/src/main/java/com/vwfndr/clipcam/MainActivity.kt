package com.vwfndr.clipcam

import android.Manifest
import android.annotation.SuppressLint
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageManager
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import android.view.OrientationEventListener
import android.view.Surface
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
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.CameraSelector
import androidx.camera.core.AspectRatio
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
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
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
import androidx.compose.material3.Slider
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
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
import androidx.media3.effect.SingleColorLut
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DialTarget(val label: String) {
    SHUTTER("SPEED"),
    EV("EV"),
    ISO("ISO"),
    FOCUS("FOCUS"),
    CLIP("CLIP")
}

enum class FilmFilter(
    val label: String,
    val lutAssetName: String?,
    val overlay: Color,
    val matrix4x4: FloatArray
) {
    MONOCHROME("MONO", "mono.cube", Color.Transparent, floatArrayOf(
        0.299f, 0.587f, 0.114f, 0f, 0.299f, 0.587f, 0.114f, 0f,
        0.299f, 0.587f, 0.114f, 0f, 0f, 0f, 0f, 1f
    )),
    NATURAL("NATURAL", null, Color.Transparent, floatArrayOf(
        1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f, 0f, 0f, 0f, 0f, 1f
    )),
    NIHON("NIHON", "nihon.cube", Color.Transparent, floatArrayOf(
        0.865f, 0.045f, 0.020f, 0.006f,
        0.018f, 0.925f, 0.060f, 0.012f,
        0.028f, 0.095f, 1.105f, 0.045f,
        0f, 0f, 0f, 1f
    )),
    VIVID_FILM("VIVID", "vivid.cube", Color.Transparent, floatArrayOf(
        1.12f, 0.025f, -0.015f, 0f,
        0.015f, 1.08f, 0.005f, 0f,
        -0.025f, 0.015f, 1.04f, 0f,
        0.012f, 0.008f, -0.008f, 1f
    )),
    FILM("FILM", "film.cube", Color.Transparent, floatArrayOf(
        1.02f, 0.01f, 0f, 0f,
        0.005f, 1.0f, 0.005f, 0f,
        0f, 0.01f, 0.98f, 0f,
        0f, 0f, 0f, 1f
    ))
}
data class DetectedLens(
    // CameraX binds to a camera ID exposed by CameraManager. For a physical
    // lens inside a logical multi-camera, this is the parent logical camera ID.
    val cameraId: String,
    val mmLabel: String,
    val subLabel: String,
    val isFront: Boolean,
    val isMacro: Boolean,
    val zoomRatio: Float = 1f,
    val useDirectIdFilter: Boolean = true,
    val opticalFocalLengthMm: Float = 0f,
    val equivalentFocalLengthMm: Float = 0f,
    val physicalCameraId: String? = null
)

data class RecordedClip(
    val id: Long,
    val file: File,
    val filter: FilmFilter,
    val targetFps: Int,
    val is1080p: Boolean,
    val lensLabel: String,
    val durationSec: Float,
    val thumbnail: Bitmap?,
    val slowShutter: Boolean = false,
    val slowShutterStrength: Float = 0.5f,
    val trimStartMs: Long = 0L,
    val trimEndMs: Long = -1L
)

private val BgBlack = Color(0xFF000000)
private val CellSurface = Color(0xFF0A0A0B)
private val CellSelected = Color(0xFF151519)
private val GridLine = Color(0xFF242429)
private val TextBright = Color(0xFFFFFFFF)
private val TextDim = Color(0xFF66666E)
private val NeonLime = Color(0xFFC8E655)
private val RecRed = Color(0xFFFF3B30)

fun formatShutterTime(nanos: Long): String {
    val seconds = nanos.coerceAtLeast(1L) / 1_000_000_000.0
    return if (seconds >= 1.0) "${seconds.roundToInt()}S" else "1/${(1.0 / seconds).roundToInt().coerceAtLeast(1)}"
}

@OptIn(ExperimentalCamera2Interop::class)
fun supportedShutterRange(camera: Camera?, photoMode: Boolean): Range<Long>? {
    val info = camera?.let { Camera2CameraInfo.from(it.cameraInfo) } ?: return null
    val exposure = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_EXPOSURE_TIME_RANGE) ?: return null
    val lower = exposure.lower.coerceAtLeast(1L)
    val upper = if (photoMode) {
        val maxFrame = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION) ?: 30_000_000_000L
        minOf(exposure.upper, maxFrame, 30_000_000_000L)
    } else {
        exposure.upper.coerceAtMost(66_666_666L)
    }
    return Range(lower, upper.coerceAtLeast(lower))
}

fun getDraftsDir(context: Context): File {
    val base = context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir
    return File(base, "drafts").apply { if (!exists()) mkdirs() }
}

fun saveDraftsManifest(context: Context, clips: List<RecordedClip>) {
    try {
        val dir = getDraftsDir(context)
        val arr = JSONArray()
        for (c in clips) {
            if (!c.file.exists()) continue
            val obj = JSONObject().apply {
                put("id", c.id)
                put("fileName", c.file.name)
                put("filter", c.filter.name)
                put("targetFps", c.targetFps)
                put("is1080p", c.is1080p)
                put("lensLabel", c.lensLabel)
                put("durationSec", c.durationSec.toDouble())
                put("slowShutter", c.slowShutter)
                put("slowShutterStrength", c.slowShutterStrength.toDouble())
                put("trimStartMs", c.trimStartMs)
                put("trimEndMs", c.trimEndMs)
            }
            arr.put(obj)
        }
        File(dir, "drafts_manifest.json").writeText(arr.toString())
    } catch (_: Exception) {
    }
}

fun loadDraftsFromDisk(context: Context): List<RecordedClip> {
    val dir = getDraftsDir(context)
    val manifest = File(dir, "drafts_manifest.json")
    val result = mutableListOf<RecordedClip>()
    val seenNames = mutableSetOf<String>()

    if (manifest.exists()) {
        try {
            val arr = JSONArray(manifest.readText())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val name = obj.optString("fileName")
                val file = File(dir, name)
                if (file.exists() && file.length() > 0L) {
                    val meta = extractClipMetadata(file)
                    val filterName = obj.optString("filter", FilmFilter.NATURAL.name)
                    val filter = when (filterName) {
                        "BW" -> FilmFilter.MONOCHROME
                        "VIVID", "LEICA", "FUJI" -> FilmFilter.VIVID_FILM
                        else -> FilmFilter.entries.firstOrNull { it.name == filterName } ?: FilmFilter.NATURAL
                    }
                    result.add(
                        RecordedClip(
                            id = obj.optLong("id", System.nanoTime() + i),
                            file = file,
                            filter = filter,
                            targetFps = obj.optInt("targetFps", 24),
                            is1080p = obj.optBoolean("is1080p", true),
                            lensLabel = obj.optString("lensLabel", "25MM"),
                            durationSec = obj.optDouble("durationSec", meta.first.toDouble()).toFloat(),
                            thumbnail = meta.second,
                            slowShutter = obj.optBoolean("slowShutter", false),
                            slowShutterStrength = obj.optDouble("slowShutterStrength", 0.5).toFloat().coerceIn(0f, 1f),
                            trimStartMs = obj.optLong("trimStartMs", 0L),
                            trimEndMs = obj.optLong("trimEndMs", -1L)
                        )
                    )
                    seenNames.add(name)
                }
            }
        } catch (_: Exception) {
        }
    }

    val extraFiles = dir.listFiles { f -> f.isFile && f.extension.equals("mp4", ignoreCase = true) && f.name !in seenNames }
        ?.sortedBy { it.lastModified() }
        ?: emptyList()

    for (f in extraFiles) {
        if (f.length() > 0L) {
            val meta = extractClipMetadata(f)
            result.add(
                RecordedClip(
                    id = System.nanoTime(),
                    file = f,
                    filter = FilmFilter.NATURAL,
                    targetFps = 24,
                    is1080p = true,
                    lensLabel = "25MM",
                    durationSec = meta.first,
                    thumbnail = meta.second
                )
            )
        }
    }

    return result
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Camera viewfinder is edge-to-edge: remove the Android status bar entirely.
        window.setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN)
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

private data class LensMetadata(
    val cameraId: String,
    val physicalCameraId: String?,
    val facing: Int,
    val opticalFocalLengthMm: Float,
    val equivalentFocalLengthMm: Float,
    val minFocusDiopters: Float,
    val megapixels: Float,
    val maxDigitalZoom: Float
)

private fun readLensMetadata(
    manager: CameraManager,
    cameraId: String,
    physicalCameraId: String? = null
): LensMetadata? {
    return try {
        val chars = manager.getCameraCharacteristics(cameraId)
        val facing = chars.get(CameraCharacteristics.LENS_FACING) ?: return null
        val opticalFocal = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_FOCAL_LENGTHS)
            ?.filter { it > 0f }
            ?.minOrNull() ?: return null
        val sensorSize = chars.get(CameraCharacteristics.SENSOR_INFO_PHYSICAL_SIZE)
        val equivalentFocal = if (sensorSize != null && sensorSize.width > 0f && sensorSize.height > 0f) {
            // 35mm full-frame diagonal is approximately 43.27mm.
            // Using the reported physical sensor dimensions avoids the old fixed 5.8x guess.
            val sensorDiagonal = kotlin.math.hypot(sensorSize.width.toDouble(), sensorSize.height.toDouble()).toFloat()
            opticalFocal * (43.27f / sensorDiagonal)
        } else {
            // If the OEM omits sensor dimensions, show the actual optical focal length;
            // do not fabricate a 35mm-equivalent value.
            opticalFocal
        }
        val minFocus = chars.get(CameraCharacteristics.LENS_INFO_MINIMUM_FOCUS_DISTANCE) ?: 0f
        val pixelArray = chars.get(CameraCharacteristics.SENSOR_INFO_PIXEL_ARRAY_SIZE)
        val megapixels = if (pixelArray != null) {
            pixelArray.width.toFloat() * pixelArray.height.toFloat() / 1_000_000f
        } else 0f
        val maxZoom = chars.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM) ?: 1f
        LensMetadata(
            cameraId = cameraId,
            physicalCameraId = physicalCameraId,
            facing = facing,
            opticalFocalLengthMm = opticalFocal,
            equivalentFocalLengthMm = equivalentFocal,
            minFocusDiopters = minFocus,
            megapixels = megapixels,
            maxDigitalZoom = maxZoom
        )
    } catch (_: Exception) {
        null
    }
}

private fun focalLabel(mm: Float): String = "${mm.roundToInt()}MM"

fun probeAllPhysicalLenses(context: Context): List<DetectedLens> {
    val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    val cameraIds = try {
        manager.cameraIdList.toList()
    } catch (_: Exception) {
        emptyList()
    }
    if (cameraIds.isEmpty()) {
        return listOf(
            DetectedLens("", "AUTO", "BACK", false, false, useDirectIdFilter = false)
        )
    }

    val detected = mutableListOf<DetectedLens>()
    val backMetadata = mutableListOf<LensMetadata>()
    val frontMetadata = mutableListOf<LensMetadata>()
    val standaloneIds = cameraIds.toSet()

    // First collect cameras that Android exposes as independently openable IDs.
    for (id in cameraIds) {
        val metadata = readLensMetadata(manager, id) ?: continue
        if (metadata.facing == CameraCharacteristics.LENS_FACING_FRONT) frontMetadata.add(metadata)
        else backMetadata.add(metadata)
    }

    // Also inspect physical sensors hidden behind logical multi-camera IDs.
    // On Android 10+ these physical IDs can be queried but cannot be opened directly;
    // CameraX must bind their logical parent and request the corresponding zoom ratio.
    val logicalParentsWithReadablePhysicalLenses = mutableSetOf<String>()
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        for (logicalId in cameraIds) {
            val logicalChars = try { manager.getCameraCharacteristics(logicalId) } catch (_: Exception) { continue }
            if (logicalChars.get(CameraCharacteristics.LENS_FACING) != CameraCharacteristics.LENS_FACING_BACK) continue
            val physicalIds = try { logicalChars.physicalCameraIds } catch (_: Exception) { emptySet<String>() }
            for (physicalId in physicalIds) {
                // IDs also listed as standalone cameras are already represented above.
                if (physicalId in standaloneIds) continue
                if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) continue
                val physical = readLensMetadata(manager, physicalId, physicalId) ?: continue
                if (physical.facing != CameraCharacteristics.LENS_FACING_BACK) continue
                val parent = readLensMetadata(manager, logicalId) ?: continue
                // The logical camera is the CameraX-bindable ID. Optical switching is
                // requested through its zoom ratio, based on the two sensors' real FOVs.
                if (parent.equivalentFocalLengthMm > 0f) {
                    backMetadata.add(physical.copy(cameraId = logicalId, physicalCameraId = physicalId))
                    logicalParentsWithReadablePhysicalLenses.add(logicalId)
                }
            }
        }
    }

    // When a logical camera's physical children were readable, show those sensors
    // instead of also showing the aggregate logical camera as a duplicate lens tile.
    backMetadata.removeAll {
        it.physicalCameraId == null && it.cameraId in logicalParentsWithReadablePhysicalLenses
    }

    val primaryBack = backMetadata
        .filter { it.physicalCameraId == null || it.cameraId != it.physicalCameraId }
        .maxByOrNull { it.megapixels }
        ?: backMetadata.maxByOrNull { it.megapixels }
    val primaryEq = primaryBack?.equivalentFocalLengthMm ?: 0f

    // Create one tile per real rear camera. Physical children of logical cameras use
    // their parent ID and an optical zoom ratio; standalone IDs bind directly.
    for (metadata in backMetadata.distinctBy { it.cameraId to it.physicalCameraId }) {
        val relativeZoom = if (metadata.physicalCameraId != null && primaryEq > 0f) {
            metadata.equivalentFocalLengthMm / primaryEq
        } else 1f
        val isMacro = metadata.minFocusDiopters >= 10f &&
            metadata.megapixels in 0.5f..8f &&
            (primaryEq <= 0f || metadata.equivalentFocalLengthMm >= primaryEq * 0.72f)
        val isUltraWide = !isMacro && primaryEq > 0f && metadata.equivalentFocalLengthMm < primaryEq * 0.78f
        val isTele = !isMacro && primaryEq > 0f && metadata.equivalentFocalLengthMm > primaryEq * 1.25f
        val tag = when {
            isMacro -> "MACRO"
            isUltraWide -> "ULTRA WIDE"
            isTele -> "TELE"
            metadata == primaryBack -> "MAIN"
            else -> "WIDE"
        }
        val mm = focalLabel(metadata.equivalentFocalLengthMm)
        val label = if (isMacro) "MACRO $mm" else mm
        detected.add(
            DetectedLens(
                cameraId = metadata.cameraId,
                mmLabel = label,
                subLabel = tag,
                isFront = false,
                isMacro = isMacro,
                zoomRatio = relativeZoom.coerceAtLeast(0.5f),
                useDirectIdFilter = true,
                opticalFocalLengthMm = metadata.opticalFocalLengthMm,
                equivalentFocalLengthMm = metadata.equivalentFocalLengthMm,
                physicalCameraId = metadata.physicalCameraId
            )
        )
    }

    for (metadata in frontMetadata) {
        detected.add(
            DetectedLens(
                cameraId = metadata.cameraId,
                mmLabel = focalLabel(metadata.equivalentFocalLengthMm),
                subLabel = "FRONT",
                isFront = true,
                isMacro = false,
                useDirectIdFilter = true,
                opticalFocalLengthMm = metadata.opticalFocalLengthMm,
                equivalentFocalLengthMm = metadata.equivalentFocalLengthMm
            )
        )
    }

    // Keep an explicit 2x digital crop option on the primary rear camera.
    // Its displayed focal length is calculated from the primary lens metadata.
    if (primaryBack != null) {
        val twoXEquivalent = primaryBack.equivalentFocalLengthMm * 2f
        detected.add(
            DetectedLens(
                cameraId = primaryBack.cameraId,
                mmLabel = focalLabel(twoXEquivalent),
                subLabel = "2X DIGITAL",
                isFront = false,
                isMacro = false,
                zoomRatio = 2f,
                useDirectIdFilter = true,
                opticalFocalLengthMm = primaryBack.opticalFocalLengthMm,
                equivalentFocalLengthMm = twoXEquivalent
            )
        )
    }

    return detected.distinctBy { Triple(it.cameraId, it.physicalCameraId, it.subLabel) }
        .sortedWith(compareBy<DetectedLens>({ it.isFront }, { it.equivalentFocalLengthMm }, { it.subLabel }))
        .ifEmpty {
            listOf(DetectedLens("", "AUTO", "BACK", false, false, useDirectIdFilter = false))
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

    var activeFilter by remember { mutableStateOf(FilmFilter.NATURAL) }
    val cameraLutRenderEffect = remember(activeFilter) {
        if (Build.VERSION.SDK_INT >= 33 && activeFilter != FilmFilter.NATURAL) {
            runCatching { createLutRenderEffect(context, activeFilter) }.getOrNull()
        } else null
    }
    var slowShutterEnabled by remember { mutableStateOf(false) }
    var slowShutterStrength by remember { mutableFloatStateOf(0.5f) }

    var activeDialTarget by remember { mutableStateOf(DialTarget.EV) }
    var speedNorm by remember { mutableStateOf<Float?>(null) }
    var evNorm by remember { mutableFloatStateOf(0.5f) }
    var isoNorm by remember { mutableStateOf<Float?>(null) }
    var focusNorm by remember { mutableStateOf<Float?>(null) }

    var isSettingsExpanded by remember { mutableStateOf(false) }
    var showVueEditor by remember { mutableStateOf(false) }
    var showSettingsPage by remember { mutableStateOf(false) }
    var isPhotoMode by remember { mutableStateOf(false) }
    var isWideAspect by remember { mutableStateOf(false) } // 4:3 default; toggle to 16:9
    var orientationLock by remember { mutableStateOf("AUTO") }
    var physicalOrientationDegrees by remember { mutableIntStateOf(0) }
    var cameraTargetRotation by remember { mutableIntStateOf(Surface.ROTATION_0) }
    val isLandscapeShooting = when (orientationLock) {
        "LANDSCAPE" -> true
        "PORTRAIT" -> false
        else -> physicalOrientationDegrees in 45..134 || physicalOrientationDegrees in 225..314
    }
    // Keep the app window portrait while still reading the device's physical rotation.
    DisposableEffect(context) {
        val activity = context as? ComponentActivity
        activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                physicalOrientationDegrees = orientation
                cameraTargetRotation = when {
                    orientation in 45..134 -> Surface.ROTATION_270
                    orientation in 225..314 -> Surface.ROTATION_90
                    orientation in 135..224 -> Surface.ROTATION_180
                    else -> Surface.ROTATION_0
                }
            }
        }
        if (listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }

    var is1080p by remember { mutableStateOf(true) }
    val fpsOptions = listOf(5, 8, 12, 18, 24, 30, 48, 60, 120)
    var fpsIdx by remember { mutableIntStateOf(4) }
    val clipDurations = listOf(1, 2, 3, 5, 8, 10, 15, 30, 0)
    var clipDurIdx by remember { mutableIntStateOf(2) }

    var camera by remember { mutableStateOf<Camera?>(null) }
    var previewUseCase by remember { mutableStateOf<Preview?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    LaunchedEffect(cameraTargetRotation, orientationLock) {
        val rotation = when (orientationLock) {
            "LANDSCAPE" -> Surface.ROTATION_90
            "PORTRAIT" -> Surface.ROTATION_0
            else -> cameraTargetRotation
        }
        previewUseCase?.targetRotation = rotation
        imageCapture?.targetRotation = rotation
        videoCapture?.targetRotation = rotation
    }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isRecording by remember { mutableStateOf(false) }
    var resumeAfterLensSwitch by remember { mutableStateOf(false) }
    var clipProgress by remember { mutableFloatStateOf(0f) }

    val recordedClips = remember {
        mutableStateListOf<RecordedClip>().apply {
            addAll(loadDraftsFromDisk(context))
        }
    }
    var isExporting by remember { mutableStateOf(false) }
    var isCapturingPhoto by remember { mutableStateOf(false) }

    val currentLens = lensOptions[lensIdx.coerceIn(0, lensOptions.lastIndex)]
    val currentFps = fpsOptions[fpsIdx]
    val currentClipSec = clipDurations[clipDurIdx]

    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            // Fill the 3:4 / 9:16 preview viewport edge-to-edge.
            // FIT_CENTER letterboxed the camera stream with black bands.
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }

    val slowShutterFrames = remember { mutableStateListOf<Bitmap>() }
    LaunchedEffect(slowShutterEnabled) {
        slowShutterFrames.forEach { runCatching { it.recycle() } }
        slowShutterFrames.clear()
        if (slowShutterEnabled) {
            while (slowShutterEnabled) {
                delay(90L)
                val frame = runCatching { previewView.bitmap?.copy(Bitmap.Config.ARGB_8888, false) }.getOrNull()
                if (frame != null) {
                    slowShutterFrames.add(frame)
                    while (slowShutterFrames.size > 5) slowShutterFrames.removeAt(0).recycle()
                }
            }
        }
    }

    fun startClipRecording(vc: VideoCapture<Recorder>?) {
        val capture = vc ?: return
        val draftFile = File(getDraftsDir(context), "draft_${System.currentTimeMillis()}.mp4")
        val outputOptions = FileOutputOptions.Builder(draftFile).build()
        val capFilter = activeFilter
        val capSlowShutter = slowShutterEnabled
        val capSlowShutterStrength = slowShutterStrength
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
                    if (!event.hasError() && draftFile.exists() && draftFile.length() > 0L) {
                        val meta = extractClipMetadata(draftFile)
                        recordedClips.add(
                            RecordedClip(
                                id = System.nanoTime(),
                                file = draftFile,
                                filter = capFilter,
                                targetFps = capFps,
                                slowShutter = capSlowShutter,
                                slowShutterStrength = capSlowShutterStrength,
                                is1080p = cap1080,
                                lensLabel = capLens,
                                durationSec = meta.first,
                                thumbnail = meta.second
                            )
                        )
                        saveDraftsManifest(context, recordedClips)
                    } else {
                        draftFile.delete()
                    }
                    if (resumeAfterLensSwitch) {
                        resumeAfterLensSwitch = false
                        startClipRecording(videoCapture)
                    }
                }
            }
    }

    fun captureStillPhoto() {
        val capture = imageCapture ?: return
        if (isCapturingPhoto || isRecording) return
        isCapturingPhoto = true
        val name = "VWFNDR_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(java.util.Date())}.jpg"
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, name)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/VWFNDR")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }
        val output = ImageCapture.OutputFileOptions.Builder(
            context.contentResolver,
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            values
        ).build()
        val photoFilter = activeFilter
        capture.takePicture(output, ContextCompat.getMainExecutor(context), object : ImageCapture.OnImageSavedCallback {
            override fun onImageSaved(result: ImageCapture.OutputFileResults) {
                val uri = result.savedUri
                if (uri == null) {
                    isCapturingPhoto = false
                    Toast.makeText(context, "Photo saved, but its gallery entry could not be updated", Toast.LENGTH_LONG).show()
                    return
                }
                Thread {
                    val processed = runCatching {
                        applyFilmFilterToSavedPhoto(context, uri, photoFilter)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            val ready = ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }
                            context.contentResolver.update(uri, ready, null, null)
                        }
                    }.isSuccess
                    android.os.Handler(android.os.Looper.getMainLooper()).post {
                        isCapturingPhoto = false
                        Toast.makeText(
                            context,
                            if (processed) "Photo saved to Pictures/VWFNDR" else "Photo saved, but filter processing failed",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }.start()
            }
            override fun onError(exception: ImageCaptureException) {
                isCapturingPhoto = false
                Toast.makeText(context, "Photo failed: ${exception.message}", Toast.LENGTH_LONG).show()
            }
        })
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

    LaunchedEffect(lensIdx, is1080p, fpsIdx, isPhotoMode, isWideAspect) {
        val provider = ProcessCameraProvider.getInstance(context).get()
        provider.unbindAll()

        val previewRatio = if (isWideAspect) AspectRatio.RATIO_16_9 else AspectRatio.RATIO_4_3
        val preview = Preview.Builder()
            .setTargetAspectRatio(previewRatio)
            .build().also {
            it.setSurfaceProvider(previewView.surfaceProvider)
        }
        previewUseCase = preview
        preview.targetRotation = cameraTargetRotation

        val preferredQuality = if (is1080p && !currentLens.isMacro) Quality.FHD else Quality.HD
        val qualitySelector = QualitySelector.fromOrderedList(
            listOf(preferredQuality, Quality.HD, Quality.SD)
        )
        val recorder = Recorder.Builder()
            .setQualitySelector(qualitySelector)
            .build()
        // Give CameraX the requested capture rate as a use-case target.
        // Camera2Interop below still selects the nearest range actually exposed
        // by this lens; low-FPS modes are finalized by frame dropping on export.
        val vc = VideoCapture.Builder(recorder)
            .setTargetFrameRate(Range(currentFps, currentFps))
            .build()
        vc.targetRotation = cameraTargetRotation
        videoCapture = vc
        val stillCapture = ImageCapture.Builder()
            // Use the maximum still resolution exposed by the selected lens.
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
        stillCapture.targetRotation = cameraTargetRotation
        imageCapture = stillCapture

        val selector = if (currentLens.useDirectIdFilter && currentLens.cameraId.isNotBlank()) {
            CameraSelector.Builder()
                .addCameraFilter(CameraFilter { cameraInfos: List<CameraInfo> ->
                    cameraInfos.filter { info ->
                        Camera2CameraInfo.from(info).cameraId == currentLens.cameraId
                    }
                })
                .build()
        } else if (currentLens.isFront) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }

        try {
            val cam = provider.bindToLifecycle(lifecycleOwner, selector, preview, vc, stillCapture)
            camera = cam
            val minZoom = cam.cameraInfo.zoomState.value?.minZoomRatio ?: 1f
            val maxZoom = cam.cameraInfo.zoomState.value?.maxZoomRatio ?: 4f
            cam.cameraControl.setZoomRatio(currentLens.zoomRatio.coerceIn(minZoom, maxZoom))
            if (resumeAfterLensSwitch) startClipRecording(vc)
        } catch (e: Exception) {
            camera = null
            if (resumeAfterLensSwitch) resumeAfterLensSwitch = false
            Toast.makeText(
                context,
                "Selected lens is not available to CameraX on this device: ${e.message ?: "unsupported camera"}",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    LaunchedEffect(camera, speedNorm, isoNorm, evNorm, focusNorm, fpsIdx, isPhotoMode) {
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

        // Request the selected FPS instead of clamping every choice to 24 FPS.
        // Camera2 only accepts ranges advertised by this specific camera. For
        // rates outside those ranges, use the closest native range; sub-24 FPS
        // is additionally applied during final export via FrameDropEffect.
        val desiredFps = currentFps
        val bestRange = availableFpsRanges?.minByOrNull { range ->
            val distance = when {
                desiredFps in range.lower..range.upper -> 0
                desiredFps < range.lower -> range.lower - desiredFps
                else -> desiredFps - range.upper
            }
            distance * 1000 + (range.upper - range.lower)
        } ?: Range(24, 30)
        builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, bestRange)

        val hasManualExposure = (speedNorm != null || isoNorm != null)
        if (hasManualExposure) {
            builder.setCaptureRequestOption(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_OFF)
            val isoVal = isoNorm?.let {
                (isoRange.lower + it * (isoRange.upper - isoRange.lower)).roundToInt()
            } ?: 400
            val minNs = expRange.lower.coerceAtLeast(1L)
            val maxFrameDuration = info.getCameraCharacteristic(CameraCharacteristics.SENSOR_INFO_MAX_FRAME_DURATION)
                ?: 30_000_000_000L
            val photoMaxNs = minOf(expRange.upper, maxFrameDuration, 30_000_000_000L)
            val maxNs = if (isPhotoMode) photoMaxNs else expRange.upper.coerceAtMost(66_666_666L)
            val expVal = speedNorm?.let { norm ->
                // Logarithmic shutter mapping gives useful control from fast speeds to long exposures.
                val minLog = kotlin.math.ln(minNs.toDouble())
                val maxLog = kotlin.math.ln(maxNs.coerceAtLeast(minNs).toDouble())
                kotlin.math.exp(minLog + norm * (maxLog - minLog)).toLong()
            } ?: 16_666_666L
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_SENSITIVITY, isoVal)
            builder.setCaptureRequestOption(CaptureRequest.SENSOR_EXPOSURE_TIME, expVal.coerceAtMost(maxNs))
            if (isPhotoMode) {
                builder.setCaptureRequestOption(
                    CaptureRequest.SENSOR_FRAME_DURATION,
                    (expVal + 1_000_000L).coerceAtMost(maxFrameDuration)
                )
            }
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
            builder.setCaptureRequestOption(
                CaptureRequest.CONTROL_AF_MODE,
                if (isPhotoMode) CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE
                else CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO
            )
        }

        control.setCaptureRequestOptions(builder.build())
    }

    val activeDialValue = when (activeDialTarget) {
        DialTarget.SHUTTER -> speedNorm ?: 0.35f
        DialTarget.EV -> evNorm
        DialTarget.ISO -> isoNorm ?: 0.25f
        DialTarget.FOCUS -> focusNorm ?: 0.5f
        DialTarget.CLIP -> clipDurIdx.toFloat() / (clipDurations.size - 1).coerceAtLeast(1)
    }

    val speedButtonValue = speedNorm?.let { norm ->
        val activeRange = supportedShutterRange(camera, isPhotoMode)
        val minNs = activeRange?.lower?.coerceAtLeast(1L) ?: 1_000_000L
        val maxNs = activeRange?.upper ?: 66_666_666L
        val exposureNs = kotlin.math.exp(kotlin.math.ln(minNs.toDouble()) + norm * (kotlin.math.ln(maxNs.coerceAtLeast(minNs).toDouble()) - kotlin.math.ln(minNs.toDouble()))).toLong()
        formatShutterTime(exposureNs)
    } ?: "AUTO"
    val evButtonValue = formatEvFraction(evNorm)
    val isoButtonValue = isoNorm?.let { "${(100 + it * 3100).roundToInt()}" } ?: "AUTO"
    val focusButtonValue = focusNorm?.let { "${(it * 100).roundToInt()}%" } ?: "AF"
    val clipButtonValue = if (currentClipSec == 0) "FREE" else "${currentClipSec}S"

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
    ) {
        Layout(
            modifier = Modifier.fillMaxSize(),
            content = {
            // 1. CLEAN FULL-TOP VIEWFINDER PREVIEW (SWIPE LEFT FOR GALLERY/EDITOR)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Top))
                    .clipToBounds()
                    .pointerInput(isRecording) {
                        // Observe at Initial pass so the AndroidView camera preview
                        // cannot consume the horizontal swipe before the parent sees it.
                        awaitEachGesture {
                            val down = awaitFirstDown(
                                requireUnconsumed = false,
                                pass = PointerEventPass.Initial
                            )
                            var totalX = 0f
                            var totalY = 0f
                            var openedGallery = false
                            do {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val change = event.changes.firstOrNull { it.id == down.id }
                                    ?: break
                                totalX += change.position.x - change.previousPosition.x
                                totalY += change.position.y - change.previousPosition.y
                                if (!openedGallery && !isRecording &&
                                    totalX < -72.dp.toPx() &&
                                    kotlin.math.abs(totalX) > kotlin.math.abs(totalY) * 1.25f
                                ) {
                                    openedGallery = true
                                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                    showVueEditor = true
                                }
                            } while (event.changes.any { it.pressed })
                        }
                    }
                    .pointerInput(isRecording, isSettingsExpanded, showSettingsPage) {
                        var dy = 0f
                        detectVerticalDragGestures(
                            onDragEnd = {
                                if (!isRecording && dy < -50.dp.toPx()) {
                                    if (!isSettingsExpanded) isSettingsExpanded = true
                                    else showSettingsPage = true
                                } else if (dy > 50.dp.toPx()) {
                                    showSettingsPage = false
                                    isSettingsExpanded = false
                                }
                                dy = 0f
                            }
                        ) { _, dragAmount -> dy += dragAmount }
                    }
            ) {
                val previewAspect = if (isWideAspect) 9f / 16f else 3f / 4f
                Box(
                    modifier = Modifier.fillMaxWidth().aspectRatio(previewAspect)
                        .align(Alignment.TopCenter)
                        .clipToBounds()
                ) {
                AndroidView(
                    factory = { previewView },
                    modifier = Modifier.fillMaxSize().graphicsLayer {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                            if (cameraLutRenderEffect != null) {
                                renderEffect = cameraLutRenderEffect.asComposeRenderEffect()
                            } else {
                                val m = activeFilter.matrix4x4
                                val androidMatrix = android.graphics.ColorMatrix(floatArrayOf(
                                    m[0], m[1], m[2], m[3], 0f,
                                    m[4], m[5], m[6], m[7], 0f,
                                    m[8], m[9], m[10], m[11], 0f,
                                    m[12], m[13], m[14], m[15], 0f
                                ))
                                renderEffect = android.graphics.RenderEffect.createColorFilterEffect(
                                    android.graphics.ColorMatrixColorFilter(androidMatrix)
                                ).asComposeRenderEffect()
                            }
                        }
                    }
                )
                if (slowShutterEnabled && slowShutterFrames.isNotEmpty()) {
                    // Multi-frame temporal trail: older frames are progressively
                    // fainter, producing a smooth motion-blend preview.
                    slowShutterFrames.forEachIndexed { index, frame ->
                        Image(
                            bitmap = frame.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = ((0.025f + index * 0.018f) * slowShutterStrength * 2.2f).coerceIn(0.01f, 0.34f),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                if (activeFilter.overlay != Color.Transparent) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(activeFilter.overlay)
                    )
                }

                } // end ratio-constrained viewfinder content

                if (recordedClips.isNotEmpty()) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopStart)
                            .padding(12.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.Black.copy(alpha = 0.6f))
                            .clickable(enabled = !isRecording) { showVueEditor = true }
                            .padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = "DRAFTS (${recordedClips.size}) →",
                            color = NeonLime,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        // A generous invisible hit area keeps the tiny visual handle easy to grab.
                        .padding(bottom = 27.dp)
                        .size(width = 76.dp, height = 28.dp)
                        .pointerInput(isRecording, isSettingsExpanded, showSettingsPage) {
                            var dragY = 0f
                            detectDragGestures(
                                onDragEnd = {
                                    if (!isRecording) {
                                        when {
                                            dragY < -28.dp.toPx() -> {
                                                if (showSettingsPage) {
                                                    // Already on settings; another upward drag changes nothing.
                                                    isSettingsExpanded = true
                                                } else if (!isSettingsExpanded) {
                                                    isSettingsExpanded = true
                                                } else {
                                                    showSettingsPage = true
                                                }
                                            }
                                            dragY > 28.dp.toPx() -> {
                                                if (showSettingsPage) {
                                                    showSettingsPage = false
                                                }
                                                isSettingsExpanded = false
                                            }
                                        }
                                    }
                                    dragY = 0f
                                },
                                onDrag = { change, amount ->
                                    change.consume()
                                    dragY += amount.y
                                }
                            )
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        Modifier
                            .width(44.dp)
                            .height(5.dp)
                            .clip(CircleShape)
                            .background(if (isSettingsExpanded) NeonLime else Color.White.copy(alpha = 0.8f))
                    )
                }
            }

            // 2. DIRECT-TRACKING RULER SLIDER
            DirectRulerSlider(
                modifier = Modifier.height(24.dp),
                activeLabel = activeDialTarget.label,
                minLabel = when (activeDialTarget) {
                    DialTarget.SHUTTER -> supportedShutterRange(camera, isPhotoMode)?.lower?.let { formatShutterTime(it) } ?: "AUTO"
                    DialTarget.EV -> "-2.0"
                    DialTarget.ISO -> "100"
                    DialTarget.FOCUS -> "FAR"
                    DialTarget.CLIP -> "1S"
                },
                maxLabel = when (activeDialTarget) {
                    DialTarget.SHUTTER -> supportedShutterRange(camera, isPhotoMode)?.upper?.let { formatShutterTime(it) } ?: "AUTO"
                    DialTarget.EV -> "+2.0"
                    DialTarget.ISO -> "3200"
                    DialTarget.FOCUS -> "NEAR"
                    DialTarget.CLIP -> "FREE"
                },
                value = activeDialValue,
                onValueChange = { next ->
                    when (activeDialTarget) {
                        DialTarget.SHUTTER -> speedNorm = next
                        DialTarget.EV -> {
                            if (speedNorm != null || isoNorm != null) {
                                speedNorm = null
                                isoNorm = null
                            }
                            evNorm = next
                        }
                        DialTarget.ISO -> isoNorm = next
                        DialTarget.FOCUS -> focusNorm = next
                        DialTarget.CLIP -> {
                            clipDurIdx = (next * (clipDurations.size - 1)).roundToInt()
                                .coerceIn(0, clipDurations.lastIndex)
                        }
                    }
                },
                onDoubleTap = {
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    when (activeDialTarget) {
                        DialTarget.SHUTTER -> speedNorm = null
                        DialTarget.EV -> evNorm = 0.5f
                        DialTarget.ISO -> isoNorm = null
                        DialTarget.FOCUS -> focusNorm = null
                        DialTarget.CLIP -> clipDurIdx = 2
                    }
                }
            )

            // 3. CLEAN 3-ROW BUTTON GRID (NO EXTRA BOTTOM ROW)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(GridLine),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                // ROW 1: SPEED | EV | ISO | FOCUS
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(44.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "SPEED",
                        onDoubleClick = { speedNorm = null },
                        mainValue = speedButtonValue,
                        isSelected = activeDialTarget == DialTarget.SHUTTER,
                        isDimmed = speedNorm == null && activeDialTarget != DialTarget.SHUTTER,
                        rotateText = isLandscapeShooting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.SHUTTER
                            if (speedNorm == null) speedNorm = 0.35f
                        }
                    )
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "EV",
                        onDoubleClick = { evNorm = 0.5f; speedNorm = null; isoNorm = null },
                        mainValue = evButtonValue,
                        isSelected = activeDialTarget == DialTarget.EV,
                        isDimmed = false,
                        rotateText = isLandscapeShooting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.EV
                        }
                    )
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "ISO",
                        onDoubleClick = { isoNorm = null },
                        mainValue = isoButtonValue,
                        isSelected = activeDialTarget == DialTarget.ISO,
                        isDimmed = isoNorm == null && activeDialTarget != DialTarget.ISO,
                        rotateText = isLandscapeShooting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.ISO
                            if (isoNorm == null) isoNorm = 0.25f
                        }
                    )
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "FOCUS",
                        onDoubleClick = { focusNorm = null },
                        mainValue = focusButtonValue,
                        isSelected = activeDialTarget == DialTarget.FOCUS,
                        isDimmed = focusNorm == null && activeDialTarget != DialTarget.FOCUS,
                        rotateText = isLandscapeShooting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            activeDialTarget = DialTarget.FOCUS
                            if (focusNorm == null) focusNorm = 0.5f
                        }
                    )
                }

                // ROW 2: LENS | FILTER | WIDE SHUTTER BUTTON (covers 2 tiles)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "LENS",
                        mainValue = currentLens.mmLabel,
                        isSelected = false,
                        isDimmed = false,
                        rotateText = isLandscapeShooting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isRecording) {
                                resumeAfterLensSwitch = true
                                stopClipRecording()
                            }
                            lensIdx = (lensIdx + 1) % lensOptions.size
                        }
                    )

                    VwfndrGridCell(
                        modifier = Modifier.weight(1f),
                        topLabel = "FILTER",
                        mainValue = activeFilter.label,
                        isSelected = activeFilter != FilmFilter.NATURAL,
                        isDimmed = false,
                        rotateText = isLandscapeShooting,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val next = (activeFilter.ordinal + 1) % FilmFilter.entries.size
                            activeFilter = FilmFilter.entries[next]
                        }
                    )

                    Box(
                        modifier = Modifier
                            .weight(2f)
                            .fillMaxHeight()
                            .background(CellSurface)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(CircleShape)
                                .background(
                                    when {
                                        isRecording -> RecRed
                                        isPhotoMode -> Color(0xFF35B7A5)
                                        else -> NeonLime
                                    }
                                )
                                .pointerInput(isPhotoMode, isRecording, isExporting, isCapturingPhoto) {
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        var totalX = 0f
                                        var totalY = 0f
                                        var dragged = false
                                        var pointerId = down.id
                                        while (true) {
                                            val event = awaitPointerEvent()
                                            val change = event.changes.firstOrNull { it.id == pointerId }
                                                ?: event.changes.firstOrNull()
                                                ?: break
                                            totalX += change.position.x - change.previousPosition.x
                                            totalY += change.position.y - change.previousPosition.y
                                            if (!dragged && (kotlin.math.abs(totalX) > viewConfiguration.touchSlop ||
                                                kotlin.math.abs(totalY) > viewConfiguration.touchSlop)) {
                                                dragged = true
                                            }
                                            if (dragged) change.consume()
                                            pointerId = change.id
                                            if (!change.pressed) break
                                        }
                                        if (dragged && !isRecording && !isExporting && !isCapturingPhoto &&
                                            kotlin.math.abs(totalX) > 40.dp.toPx() &&
                                            kotlin.math.abs(totalX) > kotlin.math.abs(totalY) * 1.2f
                                        ) {
                                            // Left = camcorder, right = camera.
                                            isPhotoMode = totalX > 0f
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        } else if (!dragged && !isExporting && !isCapturingPhoto) {
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                            if (isPhotoMode) {
                                                captureStillPhoto()
                                            } else if (isRecording) {
                                                resumeAfterLensSwitch = false
                                                stopClipRecording()
                                            } else {
                                                startClipRecording(videoCapture)
                                            }
                                        }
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
                                Box(modifier = Modifier.size(18.dp).background(Color.White, RoundedCornerShape(3.dp)))
                            } else if (isPhotoMode) {
                                Box(modifier = Modifier.size(25.dp).clip(CircleShape).background(Color.White))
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

            // Compact settings row is available in both photo and video modes.
            AnimatedVisibility(
                visible = !isRecording && (!isWideAspect || isSettingsExpanded),
                enter = expandVertically(expandFrom = Alignment.Bottom),
                exit = shrinkVertically(shrinkTowards = Alignment.Bottom)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().height(54.dp)
                        .background(GridLine).padding(top = 1.dp),
                    horizontalArrangement = Arrangement.spacedBy(1.dp)
                ) {
                    VwfndrGridCell(modifier = Modifier.weight(1f), topLabel = "ASPECT", mainValue = if (isWideAspect) "16:9" else "4:3", isSelected = true, isDimmed = false, rotateText = isLandscapeShooting, onClick = { isWideAspect = !isWideAspect })
                    VwfndrGridCell(modifier = Modifier.weight(1f), topLabel = "RES", mainValue = if (is1080p) "1080P" else "720P", isSelected = false, isDimmed = false, rotateText = isLandscapeShooting, onClick = { is1080p = !is1080p })
                    VwfndrGridCell(modifier = Modifier.weight(1f), topLabel = "FPS", mainValue = "$currentFps", isSelected = false, isDimmed = false, rotateText = isLandscapeShooting, onClick = { fpsIdx = (fpsIdx + 1) % fpsOptions.size })
                    VwfndrGridCell(modifier = Modifier.weight(1f), topLabel = "LENGTH", mainValue = clipButtonValue, isSelected = activeDialTarget == DialTarget.CLIP, isDimmed = false, rotateText = isLandscapeShooting, onClick = { activeDialTarget = DialTarget.CLIP })
                }
            }
            },
            measurePolicy = { measurables, constraints ->
                val width = constraints.maxWidth
                val maxHeight = constraints.maxHeight
                val ruler = measurables[1].measure(
                    androidx.compose.ui.unit.Constraints.fixed(width, 24.dp.roundToPx())
                )
                val grid = measurables[2].measure(
                    androidx.compose.ui.unit.Constraints(
                        minWidth = width, maxWidth = width,
                        minHeight = 0, maxHeight = maxHeight
                    )
                )
                val settings = measurables[3].measure(
                    androidx.compose.ui.unit.Constraints(
                        minWidth = width, maxWidth = width,
                        minHeight = 0, maxHeight = maxHeight
                    )
                )
                val rulerOverlap = ruler.height / 2
                val previewHeight = (maxHeight - rulerOverlap - grid.height - settings.height).coerceAtLeast(0)
                val preview = measurables[0].measure(
                    androidx.compose.ui.unit.Constraints.fixed(width, previewHeight)
                )
                layout(width, maxHeight) {
                    preview.placeRelative(0, 0)
                    ruler.placeRelative(0, (preview.height - rulerOverlap).coerceAtLeast(0))
                    grid.placeRelative(0, preview.height + rulerOverlap)
                    settings.placeRelative(0, preview.height + rulerOverlap + grid.height)
                }
            }
        )

        if (showSettingsPage) {
            CameraSettingsPage(
                is1080p = is1080p,
                onResolution = { is1080p = it },
                currentFps = currentFps,
                fpsOptions = fpsOptions,
                onFps = { fpsIdx = fpsOptions.indexOf(it).coerceAtLeast(0) },
                currentClipSec = currentClipSec,
                clipDurations = clipDurations,
                onClipDuration = { clipDurIdx = clipDurations.indexOf(it).coerceAtLeast(0) },
                isPhotoMode = isPhotoMode,
                onPhotoMode = { isPhotoMode = it },
                slowShutterEnabled = slowShutterEnabled,
                onSlowShutter = { slowShutterEnabled = it },
                slowShutterStrength = slowShutterStrength,
                onSlowShutterStrength = { slowShutterStrength = it },
                orientationLock = orientationLock,
                onOrientationLock = { selected ->
                    orientationLock = selected
                    val activity = context as? ComponentActivity
                    // The camera interface always stays portrait; this selection
                    // changes label and capture orientation only.
                    activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
                },
                onResetExposure = { speedNorm = null; isoNorm = null; focusNorm = null; evNorm = 0.5f },
                onOpenEditor = { showSettingsPage = false; showVueEditor = true },
                onClose = { showSettingsPage = false }
            )
        }

        if (showVueEditor) {
            VueVlogEditorScreen(
                clips = recordedClips,
                isExporting = isExporting,
                onReorder = { fromIdx, toIdx ->
                    if (fromIdx in recordedClips.indices && toIdx in recordedClips.indices && fromIdx != toIdx) {
                        val item = recordedClips.removeAt(fromIdx)
                        recordedClips.add(toIdx, item)
                        saveDraftsManifest(context, recordedClips)
                    }
                },
                onChangeClipFilter = { idx, newFilter ->
                    recordedClips[idx] = recordedClips[idx].copy(filter = newFilter)
                    saveDraftsManifest(context, recordedClips)
                },
                onChangeClipSlowShutter = { idx, enabled, strength ->
                    recordedClips[idx] = recordedClips[idx].copy(slowShutter = enabled, slowShutterStrength = strength.coerceIn(0f, 1f))
                    saveDraftsManifest(context, recordedClips)
                },
                onChangeClipTrim = { idx, startMs, endMs ->
                    recordedClips[idx] = recordedClips[idx].copy(
                        trimStartMs = startMs.coerceAtLeast(0L),
                        trimEndMs = endMs.coerceAtLeast(startMs + 100L)
                    )
                    saveDraftsManifest(context, recordedClips)
                },
                onDeleteClip = { idx ->
                    val removed = recordedClips.removeAt(idx)
                    removed.file.delete()
                    saveDraftsManifest(context, recordedClips)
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
    rotateText: Boolean = false,
    onDoubleClick: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxHeight()
            .background(if (isSelected) CellSelected else CellSurface)
            .pointerInput(onClick, onDoubleClick) {
                detectTapGestures(
                    onTap = { onClick() },
                    onDoubleTap = { onDoubleClick?.invoke() }
                )
            }
            .padding(horizontal = 8.dp, vertical = 8.dp)
    ) {
        if (rotateText) {
            Column(
                modifier = Modifier.align(Alignment.Center).graphicsLayer { rotationZ = 90f },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = topLabel,
                    color = if (isSelected) NeonLime else TextBright,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = mainValue,
                    color = if (isDimmed) TextDim else TextBright,
                    fontSize = 20.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        } else {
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
}

@Composable
fun CameraSettingsPage(
    is1080p: Boolean,
    onResolution: (Boolean) -> Unit,
    currentFps: Int,
    fpsOptions: List<Int>,
    onFps: (Int) -> Unit,
    currentClipSec: Int,
    clipDurations: List<Int>,
    onClipDuration: (Int) -> Unit,
    isPhotoMode: Boolean,
    onPhotoMode: (Boolean) -> Unit,
    orientationLock: String,
    onOrientationLock: (String) -> Unit,
    slowShutterEnabled: Boolean,
    onSlowShutter: (Boolean) -> Unit,
    slowShutterStrength: Float,
    onSlowShutterStrength: (Float) -> Unit,
    onResetExposure: () -> Unit,
    onOpenEditor: () -> Unit,
    onClose: () -> Unit
) {
    Box(Modifier.fillMaxSize().background(BgBlack).systemBarsPadding()) {
        Column(Modifier.fillMaxSize().padding(22.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("SETTINGS", color = TextBright, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text("DONE  ✕", color = NeonLime, fontSize = 12.sp, modifier = Modifier.clickable { onClose() }.padding(8.dp))
            }
            Text("CAPTURE MODE", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(false, true).forEach { photo ->
                    Box(Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (isPhotoMode == photo) CellSelected else CellSurface).border(1.dp, if (isPhotoMode == photo) NeonLime else GridLine, RoundedCornerShape(8.dp)).clickable { onPhotoMode(photo) }.padding(16.dp), contentAlignment = Alignment.Center) {
                        Text(if (photo) "PHOTO" else "VIDEO", color = if (isPhotoMode == photo) NeonLime else TextBright, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("ORIENTATION LOCK", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("AUTO", "PORTRAIT", "LANDSCAPE").forEach { option ->
                    Box(
                        Modifier.weight(1f)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (orientationLock == option) CellSelected else CellSurface)
                            .border(1.dp, if (orientationLock == option) NeonLime else GridLine, RoundedCornerShape(8.dp))
                            .clickable { onOrientationLock(option) }
                            .padding(vertical = 13.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(option, color = if (orientationLock == option) NeonLime else TextBright, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
            Text("LOOKS & MOTION", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            SettingsChoiceRow("SLOW SHUTTER BLEND", if (slowShutterEnabled) "ON" else "OFF", "LIVE PREVIEW • EDITOR PREVIEW") { onSlowShutter(!slowShutterEnabled) }
            Text("BLEND STRENGTH  ${(slowShutterStrength * 100).roundToInt()}%", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Slider(value = slowShutterStrength, onValueChange = onSlowShutterStrength, valueRange = 0f..1f, enabled = slowShutterEnabled)
            Text("Higher values create a stronger motion trail. This affects the live viewfinder and editor playback preview; export still needs a frame-accumulation video effect.", color = TextDim, fontSize = 10.sp)
            Text("VIDEO QUALITY", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            SettingsChoiceRow("RESOLUTION", if (is1080p) "1080P" else "720P", "TAP TO CHANGE") { onResolution(!is1080p) }
            SettingsChoiceRow("FRAME RATE", "$currentFps FPS", "NEXT AVAILABLE • LOW FPS APPLIED ON EXPORT") { onFps(fpsOptions[(fpsOptions.indexOf(currentFps) + 1) % fpsOptions.size]) }
            Text("The selected FPS is a capture target; CameraX and the selected lens may use the nearest supported range. Below 24 FPS is finalized during export. 48/60/120 FPS require matching camera hardware support.", color = TextDim, fontSize = 10.sp)
            SettingsChoiceRow("DEFAULT CLIP LENGTH", if (currentClipSec == 0) "FREE" else "${currentClipSec} SEC", "NEXT AVAILABLE") { onClipDuration(clipDurations[(clipDurations.indexOf(currentClipSec) + 1) % clipDurations.size]) }
            Text("CAMERA CONTROLS", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            SettingsChoiceRow("EXPOSURE / ISO / FOCUS", "RESET TO AUTO", "CLEAR MANUAL OVERRIDES", onResetExposure)
            SettingsChoiceRow("DRAFT GALLERY", "OPEN EDITOR", "REVIEW AND EXPORT CLIPS", onOpenEditor)
            Spacer(Modifier.weight(1f))
            Text("Long photo exposures are limited by the selected camera sensor's hardware range, up to 30 seconds.", color = TextDim, fontSize = 11.sp)
        }
    }
}

@Composable
fun SettingsChoiceRow(title: String, value: String, hint: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(CellSurface).clickable { onClick() }.padding(14.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = TextBright, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            Text(hint, color = TextDim, fontSize = 9.sp)
        }
        Text(value, color = NeonLime, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun DirectRulerSlider(
    modifier: Modifier = Modifier,
    activeLabel: String,
    minLabel: String,
    maxLabel: String,
    value: Float,
    onValueChange: (Float) -> Unit,
    onDoubleTap: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val currentOnValueChange by rememberUpdatedState(onValueChange)
    var lastDetent by remember { mutableIntStateOf((value * 24).roundToInt()) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(Color.Transparent)
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = { onDoubleTap() })
            }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val padPx = 20.dp.toPx()
                    val usableW = (size.width - padPx * 2f).coerceAtLeast(1f)

                    fun updateFromX(x: Float) {
                        val norm = ((x - padPx) / usableW).coerceIn(0f, 1f)
                        val detent = (norm * 24).roundToInt()
                        if (detent != lastDetent) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            lastDetent = detent
                        }
                        currentOnValueChange(norm)
                    }

                    down.consume()
                    updateFromX(down.position.x)

                    var pointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == pointerId }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed) break
                        pointerId = change.id
                        change.consume()
                        updateFromX(change.position.x)
                    }
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val padPx = 20.dp.toPx()
            val trackStart = padPx
            val trackEnd = size.width - padPx
            val trackW = (trackEnd - trackStart).coerceAtLeast(1f)
            val thumbX = trackStart + value.coerceIn(0f, 1f) * trackW
            val centerY = size.height * 0.50f

            val totalTicks = 24
            for (i in 0..totalTicks) {
                val tx = trackStart + (i.toFloat() / totalTicks) * trackW
                val isMajor = i % 6 == 0
                val isMid = i % 3 == 0
                val tickH = when {
                    isMajor -> 16.dp.toPx()
                    isMid -> 11.dp.toPx()
                    else -> 7.dp.toPx()
                }
                val passed = tx <= thumbX
                drawLine(
                    color = if (passed) NeonLime.copy(alpha = 0.75f) else Color(0xFF4A4A52),
                    start = Offset(tx, centerY - tickH / 2f),
                    end = Offset(tx, centerY + tickH / 2f),
                    strokeWidth = if (isMajor) 1.35.dp.toPx() else 0.8.dp.toPx()
                )
            }

            drawLine(
                color = NeonLime,
                start = Offset(trackStart, centerY),
                end = Offset(thumbX, centerY),
                strokeWidth = 1.4.dp.toPx()
            )

            val thumbW = 10.dp.toPx()
            val thumbH = 16.dp.toPx()
            drawRoundRect(
                color = NeonLime,
                topLeft = Offset(thumbX - thumbW / 2f, centerY - thumbH / 2f),
                size = androidx.compose.ui.geometry.Size(thumbW, thumbH),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4.dp.toPx(), 4.dp.toPx())
            )
            drawLine(
                color = Color.Black,
                start = Offset(thumbX, centerY - 7.dp.toPx()),
                end = Offset(thumbX, centerY + 7.dp.toPx()),
                strokeWidth = 1.8.dp.toPx()
            )
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(text = minLabel, color = TextDim, fontSize = 9.sp, fontWeight = FontWeight.Bold)
            Text(text = activeLabel, color = NeonLime, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text(text = maxLabel, color = TextDim, fontSize = 9.sp, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
fun VueVlogEditorScreen(
    clips: List<RecordedClip>,
    isExporting: Boolean,
    onReorder: (Int, Int) -> Unit,
    onChangeClipFilter: (Int, FilmFilter) -> Unit,
    onChangeClipSlowShutter: (Int, Boolean, Float) -> Unit,
    onChangeClipTrim: (Int, Long, Long) -> Unit,
    onDeleteClip: (Int) -> Unit,
    onClose: () -> Unit,
    onExport: () -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val context = LocalContext.current
    var selectedIdx by remember { mutableIntStateOf(0) }
    var isPlaying by remember { mutableStateOf(true) }
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var playbackPositionMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var showTrimControls by remember { mutableStateOf(false) }
    val editorBlendFrames = remember { mutableStateListOf<Bitmap>() }

    val safeIdx = selectedIdx.coerceIn(0, (clips.size - 1).coerceAtLeast(0))
    val activeClip = clips.getOrNull(safeIdx)
    val editorLutRenderEffect = remember(activeClip?.filter) {
        val filter = activeClip?.filter
        if (Build.VERSION.SDK_INT >= 33 && filter != null && filter != FilmFilter.NATURAL) {
            runCatching { createLutRenderEffect(context, filter) }.getOrNull()
        } else null
    }
    val totalDuration = clips.sumOf { it.durationSec.toDouble() }.toFloat()

    // Sample a few earlier frames from the selected clip and layer them over
    // VideoView to provide a temporal-blend preview while the clip is playing.
    LaunchedEffect(activeClip?.id, activeClip?.slowShutter, activeClip?.slowShutterStrength, isPlaying) {
        editorBlendFrames.forEach { runCatching { it.recycle() } }
        editorBlendFrames.clear()
        val clip = activeClip
        if (clip != null && clip.slowShutter && clip.slowShutterStrength > 0f && isPlaying) {
            val retriever = MediaMetadataRetriever()
            try {
                withContext(Dispatchers.IO) { retriever.setDataSource(clip.file.absolutePath) }
                while (isPlaying && activeClip?.id == clip.id) {
                    val positionMs = videoViewRef?.currentPosition?.toLong() ?: 0L
                    val offsets = listOf(360L, 240L, 120L)
                    val sampled = withContext(Dispatchers.IO) {
                        offsets.mapNotNull { offset ->
                            if (positionMs <= offset) null else runCatching {
                                retriever.getFrameAtTime((positionMs - offset) * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)?.copy(Bitmap.Config.ARGB_8888, false)
                            }.getOrNull()
                        }
                    }
                    editorBlendFrames.forEach { runCatching { it.recycle() } }
                    editorBlendFrames.clear()
                    editorBlendFrames.addAll(sampled)
                    delay(140L)
                }
            } catch (_: Exception) {
            } finally {
                withContext(Dispatchers.IO) { runCatching { retriever.release() } }
            }
        }
    }

    var draggedIndex by remember { mutableStateOf<Int?>(null) }
    var dragOffsetX by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(activeClip?.id) {
        isPlaying = true
        playbackPositionMs = activeClip?.trimStartMs ?: 0L
        activeClip?.let { videoViewRef?.seekTo(it.trimStartMs.toInt()) }
    }

    LaunchedEffect(activeClip?.id, activeClip?.trimStartMs, activeClip?.trimEndMs, isPlaying, isSeeking) {
        val clip = activeClip
        if (clip != null) {
            val durationMs = (clip.durationSec * 1000f).toLong().coerceAtLeast(1L)
            val startMs = clip.trimStartMs.coerceIn(0L, durationMs - 1L)
            val endMs = (if (clip.trimEndMs < 0L) durationMs else clip.trimEndMs)
                .coerceIn(startMs + 1L, durationMs)
            while (isPlaying && !isSeeking && activeClip?.id == clip.id) {
                val position = videoViewRef?.currentPosition?.toLong() ?: playbackPositionMs
                if (position >= endMs || position < startMs) {
                    videoViewRef?.seekTo(startMs.toInt())
                    playbackPositionMs = startMs
                } else {
                    playbackPositionMs = position
                }
                delay(100L)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(BgBlack)
            .pointerInput(isExporting) {
                awaitEachGesture {
                    val down = awaitFirstDown(
                        requireUnconsumed = false,
                        pass = PointerEventPass.Initial
                    )
                    var totalX = 0f
                    var totalY = 0f
                    var returnedToCamera = false
                    do {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        totalX += change.position.x - change.previousPosition.x
                        totalY += change.position.y - change.previousPosition.y
                        if (!returnedToCamera && !isExporting &&
                            totalX > 72.dp.toPx() &&
                            kotlin.math.abs(totalX) > kotlin.math.abs(totalY) * 1.25f
                        ) {
                            returnedToCamera = true
                            onClose()
                        }
                    } while (event.changes.any { it.pressed })
                }
            }
    ) {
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
                text = "${clips.size} DRAFTS • ${String.format(Locale.US, "%.1fS", totalDuration)}",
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
                                    mp.isLooping = false
                                    seekTo(activeClip.trimStartMs.toInt())
                                    start()
                                }
                                setOnCompletionListener {
                                    seekTo(activeClip.trimStartMs.toInt())
                                    start()
                                }
                                videoViewRef = this
                            }
                        },
                        modifier = Modifier.fillMaxSize().graphicsLayer {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                if (editorLutRenderEffect != null) {
                                    renderEffect = editorLutRenderEffect.asComposeRenderEffect()
                                } else {
                                    val m = activeClip.filter.matrix4x4
                                    val androidMatrix = android.graphics.ColorMatrix(floatArrayOf(
                                        m[0], m[1], m[2], m[3], 0f,
                                        m[4], m[5], m[6], m[7], 0f,
                                        m[8], m[9], m[10], m[11], 0f,
                                        m[12], m[13], m[14], m[15], 0f
                                    ))
                                    renderEffect = android.graphics.RenderEffect.createColorFilterEffect(
                                        android.graphics.ColorMatrixColorFilter(androidMatrix)
                                    ).asComposeRenderEffect()
                                }
                            }
                        }
                    )
                }
                if (activeClip.filter.overlay != Color.Transparent) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(activeClip.filter.overlay)
                    )
                }
                if (activeClip.slowShutter && activeClip.slowShutterStrength > 0f) {
                    editorBlendFrames.forEachIndexed { index, frame ->
                        Image(
                            bitmap = frame.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            alpha = (activeClip.slowShutterStrength * (0.10f + index * 0.055f)).coerceIn(0f, 0.30f),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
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
                    text = "NO DRAFTS YET\nSHOOT CLIPS TO PLAYBACK & STITCH",
                    color = TextDim,
                    textAlign = TextAlign.Center,
                    fontSize = 14.sp
                )
            }
        }

        if (activeClip != null) {
            val clipDurationMs = (activeClip.durationSec * 1000f).toLong().coerceAtLeast(1L)
            val trimStart = activeClip.trimStartMs.coerceIn(0L, clipDurationMs - 1L)
            val trimEnd = (if (activeClip.trimEndMs < 0L) clipDurationMs else activeClip.trimEndMs)
                .coerceIn(trimStart + 1L, clipDurationMs)
            if (showTrimControls) {
                ClipTrimEditor(
                    clip = activeClip,
                    durationMs = clipDurationMs,
                    initialStartMs = trimStart,
                    initialEndMs = trimEnd,
                    enabled = !isExporting,
                    onCancel = { showTrimControls = false },
                    onConfirm = { start, end ->
                        onChangeClipTrim(safeIdx, start, end)
                        showTrimControls = false
                        playbackPositionMs = start
                        videoViewRef?.seekTo(start.toInt())
                    }
                )
            } else {
                Column(
                    modifier = Modifier.fillMaxWidth().background(Color(0xFF08090C)).padding(horizontal = 14.dp, vertical = 4.dp)
                ) {
                    Slider(
                        value = playbackPositionMs.coerceIn(trimStart, trimEnd).toFloat(),
                        onValueChange = {
                            isSeeking = true
                            playbackPositionMs = it.toLong()
                            videoViewRef?.seekTo(playbackPositionMs.toInt())
                        },
                        onValueChangeFinished = {
                            videoViewRef?.seekTo(playbackPositionMs.toInt())
                            isSeeking = false
                        },
                        valueRange = trimStart.toFloat()..trimEnd.toFloat(),
                        enabled = !isExporting
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(String.format(Locale.US, "%.2fs", playbackPositionMs / 1000f), color = NeonLime, fontSize = 10.sp)
                        Text(String.format(Locale.US, "%.2fs", trimEnd / 1000f), color = TextDim, fontSize = 10.sp)
                    }
                }
            }
            if (!showTrimControls) {
            // Compact tool row above the clip strip. Only TRIM is active for now.
            Row(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF08090C)).padding(horizontal = 10.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.spacedBy(7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("CLIPS", "TRIM", "FILTER", "MUSIC", "SPEED").forEach { tool ->
                    val selectedTool = tool == "TRIM" && showTrimControls
                    Box(
                        modifier = Modifier.clip(CircleShape)
                            .background(if (selectedTool) NeonLime else CellSurface)
                            .then(if (tool == "TRIM") Modifier.clickable(enabled = !isExporting) { showTrimControls = !showTrimControls } else Modifier)
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(tool, color = if (selectedTool) Color.Black else if (tool == "TRIM") TextBright else TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Spacer(modifier = Modifier.weight(1f))
                Text("DELETE", color = RecRed, fontSize = 10.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.clickable(enabled = activeClip != null && !isExporting) {
                        onDeleteClip(safeIdx); selectedIdx = (safeIdx - 1).coerceAtLeast(0); showTrimControls = false
                    }.padding(horizontal = 5.dp, vertical = 8.dp))
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(CellSurface)
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "CLIPS",
                        color = TextDim,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold
                    )

                val itemWidthPx = with(density) { 78.dp.toPx() }
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(clips, key = { _, c -> c.id }) { idx, clip ->
                        val selected = idx == safeIdx
                        val isBeingDragged = draggedIndex == idx
                        Box(
                            modifier = Modifier
                                .width(82.dp)
                                .height(58.dp)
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
                                .clickable { selectedIdx = idx; showTrimControls = false }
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
}
}

@Composable
private fun ClipTrimEditor(
    clip: RecordedClip,
    durationMs: Long,
    initialStartMs: Long,
    initialEndMs: Long,
    enabled: Boolean,
    onCancel: () -> Unit,
    onConfirm: (Long, Long) -> Unit
) {
    var startMs by remember(clip.id, initialStartMs, initialEndMs) { mutableLongStateOf(initialStartMs) }
    var endMs by remember(clip.id, initialStartMs, initialEndMs) { mutableLongStateOf(initialEndMs) }
    var activeHandle by remember(clip.id) { mutableIntStateOf(0) }
    val safeDuration = durationMs.coerceAtLeast(100L)
    val frameBitmaps = remember(clip.id) { mutableStateListOf<Bitmap>() }
    LaunchedEffect(clip.id) {
        val frames = withContext(Dispatchers.IO) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(clip.file.absolutePath)
                (0..6).mapNotNull { index ->
                    runCatching {
                        retriever.getFrameAtTime(
                            (safeDuration * index / 6L) * 1000L,
                            MediaMetadataRetriever.OPTION_CLOSEST_SYNC
                        )?.copy(Bitmap.Config.ARGB_8888, false)
                    }.getOrNull()
                }
            } catch (_: Exception) {
                emptyList()
            } finally {
                runCatching { retriever.release() }
            }
        }
        frameBitmaps.clear()
        frameBitmaps.addAll(frames)
    }
    DisposableEffect(clip.id) {
        onDispose {
            frameBitmaps.forEach { runCatching { it.recycle() } }
            frameBitmaps.clear()
        }
    }

    Column(
        modifier = Modifier.fillMaxWidth().background(Color(0xFF050607)).padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val timelineWidth = maxWidth
            val startFraction = startMs.toFloat() / safeDuration
            val endFraction = endMs.toFloat() / safeDuration
            Column {
                Row(modifier = Modifier.fillMaxWidth().height(25.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    (0..5).forEach { tick ->
                        Text("${(safeDuration * tick / 5000L)}s", color = TextDim, fontSize = 9.sp)
                    }
                }
                Box(
                    modifier = Modifier.fillMaxWidth().height(76.dp).clip(RoundedCornerShape(9.dp))
                        .background(Color(0xFF101317))
                        .pointerInput(safeDuration, enabled, startMs, endMs) {
                            if (enabled) detectDragGestures(
                                onDragStart = { point ->
                                    val fraction = (point.x / size.width.toFloat()).coerceIn(0f, 1f)
                                    activeHandle = if (abs(fraction - startMs.toFloat() / safeDuration) <= abs(fraction - endMs.toFloat() / safeDuration)) 0 else 1
                                },
                                onDrag = { change, dragAmount ->
                                    change.consume()
                                    val delta = (dragAmount.x / size.width.toFloat() * safeDuration).toLong()
                                    if (activeHandle == 0) startMs = (startMs + delta).coerceIn(0L, endMs - 100L)
                                    else endMs = (endMs + delta).coerceIn(startMs + 100L, safeDuration)
                                }
                            )
                        }
                ) {
                    Row(modifier = Modifier.fillMaxSize()) {
                        repeat(7) { index ->
                            val frame = frameBitmaps.getOrNull(index) ?: clip.thumbnail
                            if (frame != null) {
                                Image(bitmap = frame.asImageBitmap(), contentDescription = null, contentScale = ContentScale.Crop,
                                    modifier = Modifier.weight(1f).fillMaxHeight())
                            } else Box(modifier = Modifier.weight(1f).fillMaxHeight().background(Color(0xFF20252A)))
                        }
                    }
                    Box(modifier = Modifier.fillMaxHeight().width(timelineWidth * (endFraction - startFraction))
                        .offset(x = timelineWidth * startFraction).border(3.dp, Color.White, RoundedCornerShape(9.dp)))
                    Box(modifier = Modifier.align(Alignment.CenterStart).offset(x = timelineWidth * startFraction)
                        .width(7.dp).fillMaxHeight().padding(vertical = 5.dp).background(Color.White, RoundedCornerShape(4.dp)))
                    Box(modifier = Modifier.align(Alignment.CenterStart).offset(x = timelineWidth * endFraction - 7.dp)
                        .width(7.dp).fillMaxHeight().padding(vertical = 5.dp).background(Color.White, RoundedCornerShape(4.dp)))
                    Text(String.format(Locale.US, "%02d:%02d", startMs / 60000L, (startMs / 1000L) % 60L),
                        color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopStart).padding(start = (timelineWidth * startFraction + 12.dp).coerceAtMost(timelineWidth - 54.dp), top = 7.dp)
                            .background(Color(0xCC26313A), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.dp))
                    Text(String.format(Locale.US, "%02d:%02d", endMs / 60000L, (endMs / 1000L) % 60L),
                        color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.align(Alignment.TopEnd).padding(end = 12.dp, top = 7.dp)
                            .background(Color(0xCC26313A), RoundedCornerShape(5.dp)).padding(horizontal = 6.dp, vertical = 3.dp))
                }
            }
            Box(modifier = Modifier.align(Alignment.TopCenter).padding(top = 17.dp).width(1.dp).height(84.dp).background(Color.White.copy(alpha = 0.7f)))
            Box(modifier = Modifier.align(Alignment.TopCenter).padding(top = 11.dp).size(13.dp)
                .background(Color(0xFFBFC4C8), CircleShape).border(1.dp, Color.DarkGray, CircleShape))
        }
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("IN  ${String.format(Locale.US, "%.2fs", startMs / 1000f)}", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("OUT  ${String.format(Locale.US, "%.2fs", endMs / 1000f)}", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            Text("${String.format(Locale.US, "%.2fs", (endMs - startMs) / 1000f)}", color = NeonLime, fontSize = 10.sp, fontWeight = FontWeight.Bold)
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 3.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF17191C)).border(1.dp, Color(0xFF45494E), CircleShape)
                .clickable(enabled = enabled) { onCancel() }, contentAlignment = Alignment.Center) {
                Text("×", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Light)
            }
            Box(modifier = Modifier.size(48.dp).clip(CircleShape).background(Color(0xFF303438)).border(1.dp, Color(0xFF777D82), CircleShape)
                .clickable(enabled = enabled) { onConfirm(startMs, endMs) }, contentAlignment = Alignment.Center) {
                Text("✓", color = Color.White, fontSize = 25.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private data class CubeLutData(val size: Int, val rgb: FloatArray)
private val cubeLutCache = mutableMapOf<String, CubeLutData>()

private fun loadCubeLut(context: Context, filter: FilmFilter): CubeLutData? {
    val asset = filter.lutAssetName ?: return null
    synchronized(cubeLutCache) {
        cubeLutCache[asset]?.let { return it }
        return runCatching {
            var size = 0
            val values = ArrayList<Float>(33 * 33 * 33 * 3)
            context.assets.open("luts/$asset").bufferedReader().useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.substringBefore('#').trim()
                    if (line.isEmpty() || line.startsWith("TITLE", true) ||
                        line.startsWith("DOMAIN_", true)) return@forEach
                    if (line.startsWith("LUT_3D_SIZE", true)) {
                        size = line.substringAfter(' ').trim().toInt()
                    } else {
                        val parts = line.split(Regex("\\s+"))
                        if (parts.size == 3) {
                            values.add(parts[0].toFloat())
                            values.add(parts[1].toFloat())
                            values.add(parts[2].toFloat())
                        }
                    }
                }
            }
            require(size > 1 && values.size == size * size * size * 3) {
                "Invalid 3D LUT $asset: size=$size entries=${values.size / 3}"
            }
            CubeLutData(size, values.toFloatArray()).also { cubeLutCache[asset] = it }
        }.getOrNull()
    }
}

@OptIn(UnstableApi::class)
private fun createMedia3Lut(context: Context, filter: FilmFilter): SingleColorLut? {
    val data = loadCubeLut(context, filter) ?: return null
    val n = data.size
    val cube = Array(n) { r ->
        Array(n) { g ->
            IntArray(n) { b ->
                val index = ((b * n + g) * n + r) * 3
                android.graphics.Color.rgb(
                    (data.rgb[index].coerceIn(0f, 1f) * 255f).roundToInt(),
                    (data.rgb[index + 1].coerceIn(0f, 1f) * 255f).roundToInt(),
                    (data.rgb[index + 2].coerceIn(0f, 1f) * 255f).roundToInt()
                )
            }
        }
    }
    return SingleColorLut.createFromCube(cube)
}

@androidx.annotation.RequiresApi(33)
private fun createLutRenderEffect(context: Context, filter: FilmFilter): android.graphics.RenderEffect? {
    val data = loadCubeLut(context, filter) ?: return null
    val n = data.size
    val pixels = IntArray(n * n * n)
    for (r in 0 until n) for (g in 0 until n) for (b in 0 until n) {
        val index = ((b * n + g) * n + r) * 3
        pixels[(r * n + g) * n + b] = android.graphics.Color.rgb(
            (data.rgb[index].coerceIn(0f, 1f) * 255f).roundToInt(),
            (data.rgb[index + 1].coerceIn(0f, 1f) * 255f).roundToInt(),
            (data.rgb[index + 2].coerceIn(0f, 1f) * 255f).roundToInt()
        )
    }
    val lutBitmap = Bitmap.createBitmap(pixels, n, n * n, Bitmap.Config.ARGB_8888)
    val shader = RuntimeShader("""
        uniform shader input;
        uniform shader lut;
        float3 sampleLut(float3 c) {
            float n = ${n}.0;
            float3 p = clamp(c, 0.0, 1.0) * (n - 1.0);
            float3 lo = floor(p);
            float3 hi = min(lo + 1.0, n - 1.0);
            float3 f = p - lo;
            float3 c000 = lut.eval(float2((lo.z + 0.5), (n * lo.x + lo.y + 0.5))).rgb;
            float3 c001 = lut.eval(float2((hi.z + 0.5), (n * lo.x + lo.y + 0.5))).rgb;
            float3 c010 = lut.eval(float2((lo.z + 0.5), (n * lo.x + hi.y + 0.5))).rgb;
            float3 c011 = lut.eval(float2((hi.z + 0.5), (n * lo.x + hi.y + 0.5))).rgb;
            float3 c100 = lut.eval(float2((lo.z + 0.5), (n * hi.x + lo.y + 0.5))).rgb;
            float3 c101 = lut.eval(float2((hi.z + 0.5), (n * hi.x + lo.y + 0.5))).rgb;
            float3 c110 = lut.eval(float2((lo.z + 0.5), (n * hi.x + hi.y + 0.5))).rgb;
            float3 c111 = lut.eval(float2((hi.z + 0.5), (n * hi.x + hi.y + 0.5))).rgb;
            float3 z0 = mix(mix(c000, c010, f.y), mix(c100, c110, f.y), f.x);
            float3 z1 = mix(mix(c001, c011, f.y), mix(c101, c111, f.y), f.x);
            return mix(z0, z1, f.z);
        }
        half4 main(float2 coord) {
            half4 src = input.eval(coord);
            return half4(sampleLut(src.rgb), src.a);
        }
    """.trimIndent())
    shader.setInputShader("lut", BitmapShader(lutBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
    return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "input")
}

private fun applyCubeLutToBitmap(source: Bitmap, data: CubeLutData): Bitmap {
    val width = source.width
    val height = source.height
    val input = IntArray(width * height)
    source.getPixels(input, 0, width, 0, 0, width, height)
    val output = IntArray(input.size)
    val n = data.size
    val scale = (n - 1).toFloat()
    val lut = data.rgb
    for (i in input.indices) {
        val color = input[i]
        val rf = android.graphics.Color.red(color) / 255f * scale
        val gf = android.graphics.Color.green(color) / 255f * scale
        val bf = android.graphics.Color.blue(color) / 255f * scale
        val r0 = rf.toInt(); val g0 = gf.toInt(); val b0 = bf.toInt()
        val r1 = (r0 + 1).coerceAtMost(n - 1)
        val g1 = (g0 + 1).coerceAtMost(n - 1)
        val b1 = (b0 + 1).coerceAtMost(n - 1)
        val fr = rf - r0; val fg = gf - g0; val fb = bf - b0
        fun channel(ch: Int): Int {
            fun at(r: Int, g: Int, b: Int): Float = lut[((b * n + g) * n + r) * 3 + ch]
            val c00 = at(r0,g0,b0) * (1f-fb) + at(r0,g0,b1) * fb
            val c01 = at(r0,g1,b0) * (1f-fb) + at(r0,g1,b1) * fb
            val c10 = at(r1,g0,b0) * (1f-fb) + at(r1,g0,b1) * fb
            val c11 = at(r1,g1,b0) * (1f-fb) + at(r1,g1,b1) * fb
            val c0 = c00 * (1f-fg) + c01 * fg
            val c1 = c10 * (1f-fg) + c11 * fg
            return ((c0 * (1f-fr) + c1 * fr).coerceIn(0f,1f) * 255f).roundToInt()
        }
        output[i] = android.graphics.Color.argb(android.graphics.Color.alpha(color), channel(0), channel(1), channel(2))
    }
    return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also {
        it.setPixels(output, 0, width, 0, 0, width, height)
    }
}

fun applyFilmFilterToSavedPhoto(context: Context, uri: Uri, filter: FilmFilter) {
    if (filter == FilmFilter.NATURAL) return
    val source = runCatching {
        context.contentResolver.openInputStream(uri)?.use { android.graphics.BitmapFactory.decodeStream(it) }
    }.getOrNull() ?: return
    val output = runCatching {
        val lut = loadCubeLut(context, filter)
        if (lut != null) applyCubeLutToBitmap(source, lut) else source.copy(Bitmap.Config.ARGB_8888, true)
    }.getOrNull()
    if (output != null) {
        runCatching {
            context.contentResolver.openOutputStream(uri, "w")?.use {
                output.compress(Bitmap.CompressFormat.JPEG, 96, it)
            }
        }
        output.recycle()
    }
    source.recycle()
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
        if (clip.filter != FilmFilter.NATURAL) {
            val lutEffect = runCatching { createMedia3Lut(context, clip.filter) }.getOrNull()
            if (lutEffect != null) effects.add(lutEffect)
            else {
                val m = clip.filter.matrix4x4
                effects.add(RgbMatrix { _, _ -> m })
            }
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
        val sourceDurationMs = (clip.durationSec * 1000f).toLong().coerceAtLeast(1L)
        val trimStartMs = clip.trimStartMs.coerceIn(0L, sourceDurationMs - 1L)
        val trimEndMs = (if (clip.trimEndMs < 0L) sourceDurationMs else clip.trimEndMs)
            .coerceIn(trimStartMs + 1L, sourceDurationMs)
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.fromFile(clip.file))
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(trimStartMs)
                    .setEndPositionMs(trimEndMs)
                    .build()
            )
            .build()
        EditedMediaItem.Builder(mediaItem)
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
