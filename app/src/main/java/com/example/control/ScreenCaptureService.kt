package com.example.control

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext

private const val TAG = "ScreenCaptureService"
private const val CHANNEL_ID = "tabpilot_capture_channel"
private const val NOTIFICATION_ID = 1001

class ScreenCaptureService : Service() {

    companion object {
        const val ACTION_START_CAPTURE = "com.example.control.ACTION_START_CAPTURE"
        const val ACTION_STOP_CAPTURE = "com.example.control.ACTION_STOP_CAPTURE"
        const val ACTION_STOP_AUTOMATION = "com.example.control.ACTION_STOP_AUTOMATION"
        const val EXTRA_RESULT_CODE = "extra_result_code"
        const val EXTRA_RESULT_DATA = "extra_result_data"

        @Volatile var instance: ScreenCaptureService? = null
            private set

        private val _isCapturing = MutableStateFlow(false)
        val isCapturingFlow: StateFlow<Boolean> = _isCapturing.asStateFlow()

        private val _stopRequestedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
        val stopRequestedEvents: SharedFlow<Unit> = _stopRequestedEvents.asSharedFlow()

        fun startCapture(context: Context, resultCode: Int, data: Intent) {
            val intent =
                Intent(context, ScreenCaptureService::class.java).apply {
                    action = ACTION_START_CAPTURE
                    putExtra(EXTRA_RESULT_CODE, resultCode)
                    putExtra(EXTRA_RESULT_DATA, data)
                }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stopCapture(context: Context) {
            val intent =
                Intent(context, ScreenCaptureService::class.java).apply {
                    action = ACTION_STOP_CAPTURE
                }
            context.startService(intent)
        }
    }

    private var mediaProjection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var captureWidth: Int = 0
    private var captureHeight: Int = 0
    @Volatile private var cachedBitmap: Bitmap? = null
    private val bitmapLock = Any()
    private val mainHandler = Handler(Looper.getMainLooper())

    private val projectionCallback =
        object : MediaProjection.Callback() {
            override fun onStop() {
                Log.d(TAG, "MediaProjection stopped by system or user")
                tearDownProjection()
                stopSelf()
            }
        }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_CAPTURE -> {
                tearDownProjection()
                stopForegroundCompat()
                stopSelf()
            }

            ACTION_STOP_AUTOMATION -> {
                _stopRequestedEvents.tryEmit(Unit)
                tearDownProjection()
                stopForegroundCompat()
                stopSelf()
            }

            ACTION_START_CAPTURE -> {
                startForegroundWithType()
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED)
                val resultData = extractResultIntent(intent)
                if (resultCode == Activity.RESULT_OK && resultData != null) {
                    beginProjection(resultCode, resultData)
                } else {
                    Log.e(TAG, "Missing MediaProjection permission result")
                    tearDownProjection()
                    stopSelf()
                }
            }
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        tearDownProjection()
        instance = null
        super.onDestroy()
    }

    suspend fun captureLatestBitmap(): Bitmap? =
        withContext(Dispatchers.IO) {
            val reader = imageReader ?: return@withContext null
            val image =
                try {
                    reader.acquireLatestImage()
                } catch (e: Exception) {
                    Log.w(TAG, "acquireLatestImage failed", e)
                    null
                }

            if (image == null) {
                return@withContext synchronized(bitmapLock) {
                    cachedBitmap?.takeIf { !it.isRecycled }?.let { bmp ->
                        bmp.config?.let { cfg -> bmp.copy(cfg, false) }
                            ?: bmp.copy(Bitmap.Config.ARGB_8888, false)
                    }
                }
            }

            try {
                val plane = image.planes.firstOrNull() ?: return@withContext null
                val buffer = plane.buffer
                val pixelStride = plane.pixelStride
                val rowStride = plane.rowStride
                val rowPadding = rowStride - pixelStride * captureWidth
                val paddedWidth = captureWidth + (rowPadding / pixelStride.coerceAtLeast(1))
                val fullBitmap =
                    Bitmap.createBitmap(
                        paddedWidth.coerceAtLeast(captureWidth),
                        captureHeight,
                        Bitmap.Config.ARGB_8888,
                    )
                fullBitmap.copyPixelsFromBuffer(buffer)
                val finalBitmap =
                    if (fullBitmap.width != captureWidth) {
                        val cropped = Bitmap.createBitmap(fullBitmap, 0, 0, captureWidth, captureHeight)
                        fullBitmap.recycle()
                        cropped
                    } else {
                        fullBitmap
                    }
                synchronized(bitmapLock) {
                    cachedBitmap?.recycle()
                    cachedBitmap = finalBitmap.copy(Bitmap.Config.ARGB_8888, false)
                }
                finalBitmap
            } catch (e: Exception) {
                Log.e(TAG, "Failed converting ImageReader frame to Bitmap", e)
                null
            } finally {
                image.close()
            }
        }

    private fun beginProjection(resultCode: Int, resultData: Intent) {
        tearDownProjection()
        val manager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val projection = manager.getMediaProjection(resultCode, resultData)
        if (projection == null) {
            Log.e(TAG, "MediaProjectionManager returned null")
            stopSelf()
            return
        }
        projection.registerCallback(projectionCallback, mainHandler)

        val metrics = resources.displayMetrics
        // Scale down capture on high-res displays so AI payloads stay fast and crisp.
        val rawW = metrics.widthPixels.coerceAtLeast(1)
        val rawH = metrics.heightPixels.coerceAtLeast(1)
        val scale = if (maxOf(rawW, rawH) > 640) 640f / maxOf(rawW, rawH) else 1f
        captureWidth = (rawW * scale).toInt().coerceAtLeast(2)
        captureHeight = (rawH * scale).toInt().coerceAtLeast(2)

        val reader = ImageReader.newInstance(captureWidth, captureHeight, PixelFormat.RGBA_8888, 2)
        val display =
            projection.createVirtualDisplay(
                "TabPilotCapture",
                captureWidth,
                captureHeight,
                metrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                reader.surface,
                null,
                mainHandler,
            )

        mediaProjection = projection
        imageReader = reader
        virtualDisplay = display
        _isCapturing.value = true
        Log.d(TAG, "MediaProjection started (${captureWidth}x${captureHeight})")
    }

    private fun tearDownProjection() {
        _isCapturing.value = false
        virtualDisplay?.release()
        virtualDisplay = null
        imageReader?.close()
        imageReader = null
        synchronized(bitmapLock) {
            cachedBitmap?.recycle()
            cachedBitmap = null
        }
        mediaProjection?.unregisterCallback(projectionCallback)
        mediaProjection?.stop()
        mediaProjection = null
    }

    private fun startForegroundWithType() {
        val notification = buildCaptureNotification()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION,
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun stopForegroundCompat() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
    }

    private fun buildCaptureNotification(): Notification {
        val openAppIntent =
            PendingIntent.getActivity(
                this,
                1,
                Intent(this, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        val stopIntent =
            PendingIntent.getService(
                this,
                2,
                Intent(this, ScreenCaptureService::class.java).apply {
                    action = ACTION_STOP_AUTOMATION
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(getString(R.string.capture_notification_title))
            .setContentText(getString(R.string.capture_notification_body))
            .setOngoing(true)
            .setContentIntent(openAppIntent)
            .addAction(0, getString(R.string.stop_button_label), stopIntent)
            .build()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel =
                NotificationChannel(
                    CHANNEL_ID,
                    getString(R.string.capture_notification_channel_name),
                    NotificationManager.IMPORTANCE_LOW,
                )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    private fun extractResultIntent(intent: Intent): Intent? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(EXTRA_RESULT_DATA)
        }
}
