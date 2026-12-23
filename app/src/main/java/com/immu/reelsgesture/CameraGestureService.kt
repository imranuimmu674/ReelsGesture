package com.immu.reelsgesture

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Matrix
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarker
import com.google.mediapipe.tasks.vision.handlandmarker.HandLandmarkerResult
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import kotlin.math.abs
import kotlin.math.hypot

class CameraGestureService : Service(), LifecycleOwner {

    private val lifecycleRegistry = LifecycleRegistry(this)
    override val lifecycle: Lifecycle
        get() = lifecycleRegistry

    private lateinit var cameraExecutor: ExecutorService
    private var handLandmarker: HandLandmarker? = null

    private var lastActionTime = 0L
    private val cooldownMs = 950L

    // Swipe tracking
    private var anchorX: Float? = null
    private var anchorY: Float? = null
    private var anchorTime = 0L
    private val swipeThreshold = 0.17f
    private val swipeMaxWindowMs = 600L

    // Hold (Pause/Play) tracking
    private var holdStartTime = 0L
    private var holdTriggered = false
    private val holdDurationMs = 700L
    private val holdMoveTolerance = 0.06f

    override fun onCreate() {
        super.onCreate()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_CREATE)
        cameraExecutor = Executors.newSingleThreadExecutor()
        startForegroundNotification()
        setupHandLandmarker()
        startCamera()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_START)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_RESUME)
        return START_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_PAUSE)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_STOP)
        lifecycleRegistry.handleLifecycleEvent(Lifecycle.Event.ON_DESTROY)
        handLandmarker?.close()
        cameraExecutor.shutdown()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startForegroundNotification() {
        val channelId = "reels_gesture_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                channelId,
                "ReelsGesture Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }

        val notification: Notification = NotificationCompat.Builder(this, channelId)
            .setContentTitle("ReelsGesture Active")
            .setContentText("Swipe Up/Down/Left/Right | Hold Palm = Pause/Play")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()

        startForeground(1, notification)
    }

    private fun setupHandLandmarker() {
        val baseOptions = BaseOptions.builder()
            .setModelAssetPath("hand_landmarker.task")
            .build()

        val options = HandLandmarker.HandLandmarkerOptions.builder()
            .setBaseOptions(baseOptions)
            .setRunningMode(RunningMode.LIVE_STREAM)
            .setNumHands(1)
            .setResultListener { result, _ -> handleResult(result) }
            .build()

        handLandmarker = HandLandmarker.createFromOptions(this, options)
    }

    private fun startCamera() {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(this)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val imageAnalyzer = ImageAnalysis.Builder()
                .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
                .also {
                    it.setAnalyzer(cameraExecutor) { imageProxy ->
                        processImage(imageProxy)
                    }
                }

            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
            try {
                cameraProvider.unbindAll()
                cameraProvider.bindToLifecycle(this, cameraSelector, imageAnalyzer)
            } catch (_: Exception) {
            }
        }, ContextCompat.getMainExecutor(this))
    }

    private fun processImage(imageProxy: ImageProxy) {
        try {
            val bitmapBuffer = Bitmap.createBitmap(
                imageProxy.width,
                imageProxy.height,
                Bitmap.Config.ARGB_8888
            )
            imageProxy.planes[0].buffer.rewind()
            bitmapBuffer.copyPixelsFromBuffer(imageProxy.planes[0].buffer)

            val matrix = Matrix().apply {
                postRotate(imageProxy.imageInfo.rotationDegrees.toFloat())
                postScale(-1f, 1f) // Mirror front camera so Left/Right matches screen
            }
            val transformedBitmap = Bitmap.createBitmap(
                bitmapBuffer, 0, 0,
                bitmapBuffer.width, bitmapBuffer.height,
                matrix, true
            )

            val mpImage = BitmapImageBuilder(transformedBitmap).build()
            handLandmarker?.detectAsync(mpImage, SystemClock.uptimeMillis())
        } catch (_: Exception) {
        } finally {
            imageProxy.close()
        }
    }

    private fun resetTracking() {
        anchorX = null
        anchorY = null
        anchorTime = 0L
        holdStartTime = 0L
        holdTriggered = false
    }

    private fun handleResult(result: HandLandmarkerResult) {
        val landmarksList = result.landmarks()
        if (landmarksList.isEmpty()) {
            resetTracking()
            return
        }

        val now = System.currentTimeMillis()
        if (now - lastActionTime < cooldownMs) return

        val accessibility = GestureAccessibilityService.instance ?: return
        val lm = landmarksList[0]

        // Stable palm center landmark
        val cx = lm[9].x()
        val cy = lm[9].y()

        // Open palm check for Hold (Pause/Play)
        val indexUp = lm[8].y() < lm[6].y()
        val middleUp = lm[12].y() < lm[10].y()
        val ringUp = lm[16].y() < lm[14].y()
        val pinkyUp = lm[20].y() < lm[18].y()
        val isOpenPalm = indexUp && middleUp && ringUp && pinkyUp

        if (anchorX == null || anchorY == null || (now - anchorTime > swipeMaxWindowMs && !isOpenPalm)) {
            anchorX = cx
            anchorY = cy
            anchorTime = now
            holdStartTime = if (isOpenPalm) now else 0L
            return
        }

        val dx = cx - anchorX!!
        val dy = cy - anchorY!!
        val dist = hypot(dx, dy)

        // 1. Directional Swipe Check (Up / Down / Left / Right)
        if (dist >= swipeThreshold && (now - anchorTime <= swipeMaxWindowMs)) {
            if (abs(dy) > abs(dx)) {
                if (dy < 0) {
                    accessibility.swipeUp()
                } else {
                    accessibility.swipeDown()
                }
            } else {
                if (dx < 0) {
                    accessibility.swipeLeft()
                } else {
                    accessibility.swipeRight()
                }
            }
            lastActionTime = now
            resetTracking()
            return
        }

        // 2. Steady Open Palm Hold Check (Pause / Play)
        if (isOpenPalm && dist < holdMoveTolerance) {
            if (holdStartTime == 0L) {
                holdStartTime = now
            } else if (!holdTriggered && (now - holdStartTime >= holdDurationMs)) {
                accessibility.tapCenter()
                holdTriggered = true
                lastActionTime = now
            }
        } else {
            holdStartTime = 0L
            holdTriggered = false
            if (now - anchorTime > swipeMaxWindowMs) {
                anchorX = cx
                anchorY = cy
                anchorTime = now
            }
        }
    }
}
