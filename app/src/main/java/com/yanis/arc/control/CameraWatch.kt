package com.yanis.arc.control

import android.content.Context
import android.graphics.ImageFormat
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.SystemClock

/**
 * « Regarde avec moi » : la caméra arrière reste ouverte, une image toutes les [PERIOD_MS] part à la voix, rien n'est enregistré.
 * Elle se ferme à la demande, au bout du temps prévu, ou quand la conversation n'accepte plus les images.
 */
class CameraWatch private constructor(private val thread: HandlerThread, private val reader: ImageReader) {
    @Volatile var running = true
        private set
    private var device: CameraDevice? = null
    private var session: CameraCaptureSession? = null

    @Synchronized fun stop() {
        if (!running) return
        running = false
        try { session?.close() } catch (_: Exception) {}
        try { device?.close() } catch (_: Exception) {}
        try { reader.close() } catch (_: Exception) {}
        thread.quitSafely()
    }

    companion object {
        const val PERIOD_MS = 2_000L

        fun start(ctx: Context, maxMs: Long, onFrame: (ByteArray) -> Boolean): CameraWatch? {
            if (!CameraSnap.hasPermission(ctx)) return null
            val manager = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
            return runCatching {
                val id = manager.cameraIdList.first {
                    manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                }
                val chars = manager.getCameraCharacteristics(id)
                val sizes = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)!!.getOutputSizes(ImageFormat.YUV_420_888)
                val size = sizes.filter { it.width <= 1280 && it.height <= 1280 }.maxByOrNull { it.width * it.height }
                    ?: sizes.minByOrNull { it.width * it.height }!!
                val rotation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
                val thread = HandlerThread("yanis-watch").also { it.start() }
                val handler = Handler(thread.looper)
                val watch = CameraWatch(thread, ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2))
                val began = SystemClock.elapsedRealtime()
                var last = 0L
                var frames = 0
                var failures = 0
                watch.reader.setOnImageAvailableListener({ r ->
                    val image = runCatching { r.acquireLatestImage() }.getOrNull() ?: return@setOnImageAvailableListener
                    var end = false
                    try {
                        val now = SystemClock.elapsedRealtime()
                        frames++
                        if (now - began > maxMs) end = true
                        else if (frames >= 12 && now - last >= PERIOD_MS) {
                            last = now
                            failures = if (onFrame(CameraSnap.toJpeg(image, rotation))) 0 else failures + 1
                            if (failures >= 5) end = true
                        }
                    } catch (_: Exception) {
                        end = true
                    } finally {
                        image.close()
                    }
                    if (end) watch.stop()
                }, handler)
                manager.openCamera(id, object : CameraDevice.StateCallback() {
                    override fun onOpened(camera: CameraDevice) {
                        if (!watch.running) { camera.close(); return }
                        watch.device = camera
                        try {
                            val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(watch.reader.surface)
                                set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                            }
                            @Suppress("DEPRECATION")
                            camera.createCaptureSession(listOf(watch.reader.surface), object : CameraCaptureSession.StateCallback() {
                                override fun onConfigured(s: CameraCaptureSession) {
                                    watch.session = s
                                    try { s.setRepeatingRequest(request.build(), null, handler) } catch (_: Exception) { watch.stop() }
                                }
                                override fun onConfigureFailed(s: CameraCaptureSession) { watch.stop() }
                            }, handler)
                        } catch (_: Exception) { watch.stop() }
                    }
                    override fun onDisconnected(camera: CameraDevice) { watch.stop() }
                    override fun onError(camera: CameraDevice, error: Int) { watch.stop() }
                }, handler)
                watch
            }.getOrNull()
        }
    }
}
