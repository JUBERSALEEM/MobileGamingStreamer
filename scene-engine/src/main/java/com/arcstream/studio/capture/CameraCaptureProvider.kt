package com.arcstream.studio.capture

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.ImageFormat
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.params.StreamConfigurationMap
import android.media.Image
import android.media.ImageReader
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.core.content.ContextCompat
import com.arcstream.studio.ui.model.CameraFacing
import com.arcstream.studio.ui.model.CameraZoomMath
import com.arcstream.studio.ui.model.CameraLifecyclePolicy
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.math.max

/** One camera layer's capture request. The first visible request owns the single physical camera. */
data class CameraSourceRequest(val layerId: String, val facing: CameraFacing, val zoom: Float)

data class CameraFrame(val bitmap: Bitmap, val capturedAtMillis: Long, val sequence: Long)

/**
 * Process camera owner shared by Compose preview and the broadcast compositor.
 *
 * It keeps exactly one Camera2 device/session open, switches lenses only when facing changes, and updates zoom by
 * replacing the repeating request (or by a bounded software crop) without restarting capture. Images are converted
 * off the UI/render threads at a bounded size and cadence. The latest immutable frame is freshness-checked by each
 * consumer; render ticks never wait for the camera.
 */
object CameraCaptureProvider {
    private const val MAX_EDGE = 1280
    private const val MAX_PIXELS = 640 * 480
    private const val FRAME_INTERVAL_MS = 66L
    private const val STALE_AFTER_MS = CameraLifecyclePolicy.FRAME_STALE_AFTER_MS
    private const val SOFTWARE_MAX_ZOOM = 4f

    private data class Session(
        val context: Context,
        val facing: CameraFacing,
        val cameraId: String,
        val characteristics: CameraCharacteristics,
        val activeArray: Rect,
        val reader: ImageReader,
        val handlerThread: HandlerThread,
        val handler: Handler,
        val generation: Long,
        var device: CameraDevice? = null,
        var captureSession: CameraCaptureSession? = null,
        var requestBuilder: CaptureRequest.Builder? = null,
        var zoom: Float = 1f,
        var maxZoom: Float = 1f,
        var softwareZoom: Float = 1f,
        var startedAtMs: Long = SystemClock.elapsedRealtime(),
        var lastFrameAtMs: Long = 0L,
        var sequence: Long = 0L,
        var recoveryRequested: Boolean = false,
        var closed: Boolean = false
    )

    private val worker = Executors.newSingleThreadExecutor { task ->
        Thread(task, "arcstream-camera-owner").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }
    private val watchdog = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "arcstream-camera-watchdog").apply { isDaemon = true; priority = Thread.NORM_PRIORITY - 1 }
    }
    private val frames = ConcurrentHashMap<CameraFacing, MutableState<CameraFrame?>>()
    private val statuses = ConcurrentHashMap<CameraFacing, MutableState<String>>()
    private val zoomModes = ConcurrentHashMap<CameraFacing, MutableState<String>>()
    private val maximums = ConcurrentHashMap<CameraFacing, MutableState<Float>>()
    @Volatile private var current: Session? = null
    @Volatile private var generation = 0L
    @Volatile private var latestRequest: CameraSourceRequest? = null
    @Volatile private var uiVisible = true
    @Volatile private var broadcastActive = false

    init {
        watchdog.scheduleAtFixedRate({
            val session = current ?: return@scheduleAtFixedRate
            if (session.closed) return@scheduleAtFixedRate
            if (ContextCompat.checkSelfPermission(session.context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                statuses[session.facing]?.value = "Permission required"
                worker.execute {
                    if (current === session) closeCurrent("Permission required")
                }
                return@scheduleAtFixedRate
            }
            val reference = session.lastFrameAtMs.takeIf { it > 0L } ?: session.startedAtMs
            val age = SystemClock.elapsedRealtime() - reference
            if (age > STALE_AFTER_MS) {
                statuses[session.facing]?.value = "Stalled · no camera frame for ${age / 1_000L}s · recovering"
                if (CameraLifecyclePolicy.shouldRecover(age, STALE_AFTER_MS, session.recoveryRequested)) {
                    session.recoveryRequested = true
                    worker.execute { recover(session) }
                }
            }
        }, 500L, 500L, TimeUnit.MILLISECONDS)
    }

    fun setUiVisible(visible: Boolean) {
        uiVisible = visible
        worker.execute {
            if (!uiVisible && !broadcastActive) closeCurrent("Paused · app background")
        }
    }

    fun setBroadcastActive(active: Boolean) {
        broadcastActive = active
        worker.execute {
            if (!broadcastActive && !uiVisible) closeCurrent("Paused · app background")
        }
    }

    /** Reconciles the requested scene set; ordinary transforms do not tear down or recreate camera capture. */
    fun sync(context: Context, requests: Collection<CameraSourceRequest>) {
        val active = requests.filter { it.layerId.isNotBlank() }.distinctBy { it.layerId }
        latestRequest = active.firstOrNull()
        worker.execute {
            val desired = active.firstOrNull()
            val requestedFacings = active.map { it.facing }.distinct()
            requestedFacings.drop(1).forEach { facing ->
                setStatus(facing, "Waiting · another camera lens is active")
            }
            val action = CameraLifecyclePolicy.action(
                hasVisibleSource = desired != null,
                hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                    PackageManager.PERMISSION_GRANTED,
                uiVisible = uiVisible,
                broadcastActive = broadcastActive
            )
            when (action) {
                CameraLifecyclePolicy.Action.NO_SOURCE -> {
                    closeCurrent("Stopped")
                    CameraFacing.entries.forEach { facing ->
                        frames[facing]?.value = null
                        statuses[facing]?.value = "Waiting"
                    }
                    return@execute
                }
                CameraLifecyclePolicy.Action.PAUSE -> {
                    closeCurrent("Paused · app background")
                    setStatus(requireNotNull(desired).facing, "Paused · app background")
                    return@execute
                }
                CameraLifecyclePolicy.Action.PERMISSION_REQUIRED -> {
                    closeCurrent("Permission required")
                    setStatus(requireNotNull(desired).facing, "Permission required")
                    return@execute
                }
                CameraLifecyclePolicy.Action.OPEN -> Unit
            }
            val cameraRequest = requireNotNull(desired)
            val existing = current
            if (existing != null && !existing.closed && existing.facing == cameraRequest.facing) {
                updateZoom(existing, cameraRequest.zoom)
                setStatus(existing.facing, if (existing.lastFrameAtMs > 0L) "Live" else "Starting")
                return@execute
            }
            closeCurrent("Switching camera")
            open(context.applicationContext, cameraRequest)
        }
    }

    fun frameState(facing: CameraFacing): State<CameraFrame?> =
        frames.computeIfAbsent(facing) { mutableStateOf(null) }

    fun status(facing: CameraFacing): State<String> =
        statuses.computeIfAbsent(facing) { mutableStateOf("Waiting") }

    private fun setStatus(facing: CameraFacing, value: String) {
        statuses.computeIfAbsent(facing) { mutableStateOf("Waiting") }.value = value
    }

    fun zoomMode(facing: CameraFacing): State<String> =
        zoomModes.computeIfAbsent(facing) { mutableStateOf("Zoom unavailable") }

    fun maxZoom(facing: CameraFacing): State<Float> =
        maximums.computeIfAbsent(facing) { mutableStateOf(1f) }

    /** Returns only a frame younger than the camera freshness budget. */
    fun frame(facing: CameraFacing): CameraFrame? = frames[facing]?.value?.takeIf {
        CameraLifecyclePolicy.isFrameFresh(SystemClock.elapsedRealtime() - it.capturedAtMillis)
    }

    fun bitmap(facing: CameraFacing): Bitmap? = frame(facing)?.bitmap

    private fun open(context: Context, request: CameraSourceRequest) {
        val manager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val cameraId = try {
            manager.cameraIdList.firstOrNull { id ->
                val facing = manager.getCameraCharacteristics(id).get(CameraCharacteristics.LENS_FACING)
                facing == if (request.facing == CameraFacing.FRONT) {
                    CameraCharacteristics.LENS_FACING_FRONT
                } else {
                    CameraCharacteristics.LENS_FACING_BACK
                }
            }
        } catch (error: Exception) {
            setStatus(request.facing, "Error · ${error.message ?: "camera enumeration failed"}")
            return
        }
        if (cameraId == null) {
            setStatus(request.facing, "Unavailable · ${request.facing.name.lowercase()} lens not found")
            return
        }
        val characteristics = try {
            manager.getCameraCharacteristics(cameraId)
        } catch (error: Exception) {
            setStatus(request.facing, "Error · ${error.message ?: "camera information unavailable"}")
            return
        }
        val map = characteristics.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
        val size = chooseSize(map)
        if (map == null || size == null) {
            setStatus(request.facing, "Unavailable · camera has no YUV output")
            return
        }
        val activeArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE)
            ?: Rect(0, 0, size.width, size.height)
        val maxZoom = reportedMaxZoom(characteristics)
        maximums.computeIfAbsent(request.facing) { mutableStateOf(1f) }.value = maxZoom.coerceAtLeast(1f)
        val thread = HandlerThread("arcstream-camera-${request.facing.name.lowercase()}").apply { start() }
        val handler = Handler(thread.looper)
        val reader = try {
            ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 3)
        } catch (error: Exception) {
            thread.quitSafely()
            setStatus(request.facing, "Error · camera buffer allocation failed")
            return
        }
        val session = Session(
            context = context,
            facing = request.facing,
            cameraId = cameraId,
            characteristics = characteristics,
            activeArray = activeArray,
            reader = reader,
            handlerThread = thread,
            handler = handler,
            generation = ++generation,
            zoom = CameraZoomMath.sanitize(request.zoom, maxZoom.takeIf { it > 1f } ?: SOFTWARE_MAX_ZOOM),
            maxZoom = maxZoom,
            softwareZoom = if (maxZoom > 1.01f) 1f else CameraZoomMath.sanitize(request.zoom, SOFTWARE_MAX_ZOOM)
        )
        current = session
        setStatus(request.facing, "Starting")
        zoomModes.computeIfAbsent(request.facing) { mutableStateOf("Zoom unavailable") }.value =
            if (maxZoom > 1.01f) "Hardware zoom · up to ${"%.1f".format(maxZoom)}×" else "Software crop · up to ${SOFTWARE_MAX_ZOOM.toInt()}×"
        reader.setOnImageAvailableListener({ source ->
            val image = try { source.acquireLatestImage() } catch (_: Exception) { null } ?: return@setOnImageAvailableListener
            image.use { image -> processImage(session, image) }
        }, handler)
        try {
            // Recheck at the resource boundary: permission can change after enumeration.
            if (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                closeCurrent("Permission required")
                setStatus(request.facing, "Permission required")
                return
            }
            manager.openCamera(cameraId, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    if (current !== session || session.closed) {
                        camera.close()
                        return
                    }
                    session.device = camera
                    createSession(session)
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    if (current === session) {
                        session.device = null
                        session.captureSession?.close()
                        session.captureSession = null
                        setStatus(session.facing, "Disconnected · retrying")
                        worker.execute { recover(session) }
                    }
                }

                override fun onError(camera: CameraDevice, error: Int) {
                    camera.close()
                    if (current === session) {
                        session.device = null
                        setStatus(session.facing, "Error · camera device ($error) · retrying")
                        worker.execute { recover(session) }
                    }
                }
            }, handler)
        } catch (error: SecurityException) {
            closeCurrent("Permission required")
            setStatus(request.facing, "Permission required")
        } catch (error: Exception) {
            closeCurrent("Stopped")
            setStatus(request.facing, "Error · ${error.message ?: "camera could not open"}")
        }
    }

    private fun createSession(session: Session) {
        val device = session.device ?: return
        try {
            val builder = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                addTarget(session.reader.surface)
                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_VIDEO)
            }
            session.requestBuilder = builder
            configureZoomRequest(session, builder, session.zoom)
            device.createCaptureSession(listOf(session.reader.surface), object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(captureSession: CameraCaptureSession) {
                    if (current !== session || session.closed) {
                        captureSession.close()
                        return
                    }
                    session.captureSession = captureSession
                    try {
                        captureSession.setRepeatingRequest(builder.build(), null, session.handler)
                        setStatus(session.facing, "Live · waiting for first frame")
                    } catch (error: Exception) {
                        setStatus(session.facing, "Error · capture request failed: ${error.message ?: "unknown"}")
                        worker.execute { recover(session) }
                    }
                }

                override fun onConfigureFailed(captureSession: CameraCaptureSession) {
                    captureSession.close()
                    setStatus(session.facing, "Error · camera output configuration failed")
                    worker.execute { recover(session) }
                }
            }, session.handler)
        } catch (error: Exception) {
            setStatus(session.facing, "Error · camera session failed: ${error.message ?: "unknown"}")
            worker.execute { recover(session) }
        }
    }

    private fun processImage(session: Session, image: Image) {
        if (current !== session || session.closed) return
        val now = SystemClock.elapsedRealtime()
        if (session.lastFrameAtMs > 0L && now - session.lastFrameAtMs < FRAME_INTERVAL_MS) return
        try {
            val bitmap = yuvToBitmap(image, session.softwareZoom, session.characteristics)
            if (current !== session || session.closed) {
                bitmap.recycle()
                return
            }
            session.lastFrameAtMs = now
            session.sequence++
            frames.computeIfAbsent(session.facing) { mutableStateOf(null) }.value =
                CameraFrame(bitmap, now, session.sequence)
            setStatus(session.facing, "Live")
        } catch (error: Exception) {
            setStatus(session.facing, "Error · camera frame conversion failed: ${error.message ?: "unknown"}")
        }
    }

    private fun yuvToBitmap(image: Image, softwareZoom: Float, characteristics: CameraCharacteristics): Bitmap {
        val width = image.width
        val height = image.height
        val crop = if (softwareZoom > 1.01f) CameraZoomMath.crop(softwareZoom) else null
        val left = crop?.let { (it.left * width).toInt() } ?: 0
        val top = crop?.let { (it.top * height).toInt() } ?: 0
        val right = crop?.let { (it.right * width).toInt() } ?: width
        val bottom = crop?.let { (it.bottom * height).toInt() } ?: height
        val cropWidth = (right - left).coerceAtLeast(1)
        val cropHeight = (bottom - top).coerceAtLeast(1)
        val facing = if (characteristics.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT) {
            CameraFacing.FRONT
        } else {
            CameraFacing.BACK
        }
        val transform = CameraSourcePresentation.transform(
            bufferWidth = cropWidth,
            bufferHeight = cropHeight,
            sensorOrientationDegrees = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 0,
            facing = facing
        )
        val rotation = transform.clockwiseDegrees
        val outputSize = CameraPixelTransform.outputSize(cropWidth, cropHeight, rotation)
        val outputWidth = outputSize.width
        val outputHeight = outputSize.height
        val pixels = IntArray(outputWidth * outputHeight)
        val planes = image.planes
        val yPlane = planes[0]
        val uPlane = planes[1]
        val vPlane = planes[2]
        val yBuffer = yPlane.buffer.duplicate()
        val uBuffer = uPlane.buffer.duplicate()
        val vBuffer = vPlane.buffer.duplicate()
        val yRow = yPlane.rowStride
        val uvRowU = uPlane.rowStride
        val uvRowV = vPlane.rowStride
        val uvPixelU = uPlane.pixelStride
        val uvPixelV = vPlane.pixelStride
        for (y in top until bottom) {
            val yIndex = y * yRow
            val uvY = y / 2
            val localY = y - top
            for (x in left until right) {
                val yy = yBuffer.get(yIndex + x * yPlane.pixelStride).toInt() and 0xff
                val uvX = x / 2
                val uu = (uBuffer.get(uvY * uvRowU + uvX * uvPixelU).toInt() and 0xff) - 128
                val vv = (vBuffer.get(uvY * uvRowV + uvX * uvPixelV).toInt() and 0xff) - 128
                val c = max(0, yy - 16)
                val red = ((298 * c + 409 * vv + 128) shr 8).coerceIn(0, 255)
                val green = ((298 * c - 100 * uu - 208 * vv + 128) shr 8).coerceIn(0, 255)
                val blue = ((298 * c + 516 * uu + 128) shr 8).coerceIn(0, 255)
                val point = CameraPixelTransform.map(
                    x = x - left,
                    y = localY,
                    width = cropWidth,
                    height = cropHeight,
                    clockwiseDegrees = rotation,
                    mirrorHorizontally = transform.mirrorHorizontally
                )
                pixels[point.y * outputWidth + point.x] = -0x1000000 or (red shl 16) or (green shl 8) or blue
            }
        }
        return Bitmap.createBitmap(outputWidth, outputHeight, Bitmap.Config.ARGB_8888).apply {
            setPixels(pixels, 0, outputWidth, 0, 0, outputWidth, outputHeight)
        }
    }

    private fun updateZoom(session: Session, requested: Float) {
        val safeZoom = CameraZoomMath.sanitize(
            requested,
            session.maxZoom.takeIf { it > 1.01f } ?: SOFTWARE_MAX_ZOOM
        )
        if (kotlin.math.abs(session.zoom - safeZoom) < 0.01f) return
        session.zoom = safeZoom
        session.softwareZoom = if (session.maxZoom > 1.01f) 1f else safeZoom
        val builder = session.requestBuilder ?: return
        val captureSession = session.captureSession ?: return
        try {
            configureZoomRequest(session, builder, safeZoom)
            captureSession.setRepeatingRequest(builder.build(), null, session.handler)
            setStatus(session.facing, "Live · zoom ${"%.1f".format(safeZoom)}×")
        } catch (error: Exception) {
            setStatus(session.facing, "Error · zoom update failed: ${error.message ?: "unknown"}")
        }
    }

    private fun configureZoomRequest(session: Session, builder: CaptureRequest.Builder, zoom: Float) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val range = session.characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)
            if (range != null) {
                builder.set(CaptureRequest.CONTROL_ZOOM_RATIO, zoom.coerceIn(range.lower, range.upper))
                return
            }
        }
        if (session.maxZoom > 1.01f) {
            val rect = session.activeArray
            val ratio = zoom.coerceIn(1f, session.maxZoom)
            val cropWidth = (rect.width() / ratio).toInt().coerceAtLeast(1)
            val cropHeight = (rect.height() / ratio).toInt().coerceAtLeast(1)
            val left = rect.left + (rect.width() - cropWidth) / 2
            val top = rect.top + (rect.height() - cropHeight) / 2
            builder.set(CaptureRequest.SCALER_CROP_REGION, Rect(left, top, left + cropWidth, top + cropHeight))
        }
    }

    private fun recover(session: Session) {
        if (current !== session || session.closed) return
        setStatus(session.facing, "Recovering camera")
        current = null
        val request = latestRequest
        closeSession(session)
        worker.execute {
            try { Thread.sleep(500L) } catch (_: InterruptedException) { return@execute }
            val latest = latestRequest
            val canRun = uiVisible || broadcastActive
            val hasPermission = ContextCompat.checkSelfPermission(
                session.context,
                Manifest.permission.CAMERA
            ) == PackageManager.PERMISSION_GRANTED
            if (latest != null && latest.facing == request?.facing && current == null && canRun && hasPermission) {
                open(session.context, latest)
            }
        }
    }

    private fun closeCurrent(statusText: String) {
        val session = current ?: return
        current = null
        closeSession(session)
        statuses[session.facing]?.value = statusText
    }

    private fun closeSession(session: Session) {
        if (session.closed) return
        session.closed = true
        runCatching { session.reader.setOnImageAvailableListener(null, null) }
        runCatching { session.captureSession?.stopRepeating() }
        runCatching { session.captureSession?.close() }
        runCatching { session.device?.close() }
        runCatching { session.reader.close() }
        session.captureSession = null
        session.device = null
        session.requestBuilder = null
        session.handlerThread.quitSafely()
        frames[session.facing]?.value = null
    }

    private fun chooseSize(map: StreamConfigurationMap?): android.util.Size? =
        map?.getOutputSizes(ImageFormat.YUV_420_888)
            ?.filter { it.width <= MAX_EDGE && it.height <= MAX_EDGE && it.width.toLong() * it.height <= MAX_PIXELS }
            ?.maxByOrNull { it.width.toLong() * it.height }

    private fun reportedMaxZoom(characteristics: CameraCharacteristics): Float {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            characteristics.get(CameraCharacteristics.CONTROL_ZOOM_RATIO_RANGE)?.upper?.let { return it }
        }
        return characteristics.get(CameraCharacteristics.SCALER_AVAILABLE_MAX_DIGITAL_ZOOM)
            ?.takeIf { it.isFinite() && it >= 1f } ?: 1f
    }
}
