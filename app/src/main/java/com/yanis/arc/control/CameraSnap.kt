package com.yanis.arc.control

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageFormat
import android.graphics.Matrix
import android.graphics.Rect
import android.graphics.YuvImage
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.media.Image
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Une seule image de l'appareil photo arrière, sans aperçu ni enregistrement : envoyée à la voix puis oubliée. */
object CameraSnap {
    fun hasPermission(ctx: Context): Boolean =
        ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    fun capture(ctx: Context, maxSide: Int = 1280): ByteArray? {
        if (!hasPermission(ctx)) return null
        val manager = ctx.getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return null
        val id = try {
            manager.cameraIdList.firstOrNull {
                manager.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
        } catch (_: Exception) { null } ?: return null
        val chars = manager.getCameraCharacteristics(id)
        val sizes = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)?.getOutputSizes(ImageFormat.YUV_420_888) ?: return null
        val size = sizes.filter { it.width <= maxSide && it.height <= maxSide }.maxByOrNull { it.width * it.height }
            ?: sizes.minByOrNull { it.width * it.height } ?: return null
        val rotation = chars.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90

        val thread = HandlerThread("yanis-cam").also { it.start() }
        val handler = Handler(thread.looper)
        val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        val done = CountDownLatch(1)
        val shot = java.util.concurrent.atomic.AtomicReference<ByteArray?>(null)
        var frames = 0
        var device: CameraDevice? = null
        var session: CameraCaptureSession? = null

        reader.setOnImageAvailableListener({ r ->
            val image = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                frames++
                // Laisser l'exposition se stabiliser avant de garder une image.
                if (frames >= 12 && shot.get() == null) {
                    shot.set(toJpeg(image, rotation))
                    done.countDown()
                }
            } catch (_: Exception) {
                done.countDown()
            } finally {
                image.close()
            }
        }, handler)

        try {
            manager.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    try {
                        val request = camera.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                            addTarget(reader.surface)
                            set(CaptureRequest.CONTROL_AF_MODE, CaptureRequest.CONTROL_AF_MODE_CONTINUOUS_PICTURE)
                        }
                        @Suppress("DEPRECATION")
                        camera.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                            override fun onConfigured(s: CameraCaptureSession) {
                                session = s
                                try { s.setRepeatingRequest(request.build(), null, handler) } catch (_: Exception) { done.countDown() }
                            }
                            override fun onConfigureFailed(s: CameraCaptureSession) { done.countDown() }
                        }, handler)
                    } catch (_: Exception) { done.countDown() }
                }
                override fun onDisconnected(camera: CameraDevice) { done.countDown() }
                override fun onError(camera: CameraDevice, error: Int) { done.countDown() }
            }, handler)
        } catch (_: SecurityException) {
            done.countDown()
        } catch (_: Exception) {
            done.countDown()
        }

        done.await(8, TimeUnit.SECONDS)
        try { session?.close() } catch (_: Exception) {}
        try { device?.close() } catch (_: Exception) {}
        try { reader.close() } catch (_: Exception) {}
        thread.quitSafely()
        return shot.get()
    }

    internal fun toJpeg(image: Image, rotation: Int): ByteArray {
        val width = image.width
        val height = image.height
        val nv21 = ByteArray(width * height * 3 / 2)
        val y = image.planes[0]
        var pos = 0
        for (row in 0 until height) {
            val base = row * y.rowStride
            for (col in 0 until width) nv21[pos++] = y.buffer.get(base + col * y.pixelStride)
        }
        val u = image.planes[1]
        val v = image.planes[2]
        for (row in 0 until height / 2) {
            for (col in 0 until width / 2) {
                val ui = row * u.rowStride + col * u.pixelStride
                val vi = row * v.rowStride + col * v.pixelStride
                nv21[pos++] = v.buffer.get(vi)
                nv21[pos++] = u.buffer.get(ui)
            }
        }
        val raw = ByteArrayOutputStream()
        YuvImage(nv21, ImageFormat.NV21, width, height, null).compressToJpeg(Rect(0, 0, width, height), 75, raw)
        val bytes = raw.toByteArray()
        if (rotation % 360 == 0) return bytes
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return bytes
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
        val out = ByteArrayOutputStream()
        rotated.compress(Bitmap.CompressFormat.JPEG, 75, out)
        return out.toByteArray()
    }
}
