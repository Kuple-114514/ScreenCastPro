package com.screencast.pro.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.graphics.Color
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.screencast.pro.MainActivity
import com.screencast.pro.engine.EnhancedMediaProjectionEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 屏幕捕获前台服务
 * 持续运行并处理截图请求
 */
class ScreenCaptureService : LifecycleService() {
    
    companion object {
        private const val TAG = "ScreenCaptureService"
        private const val NOTIFICATION_ID = 1001
        private const val CHANNEL_ID = "ScreenCastProChannel"
        private const val REQUEST_CODE = 100
        
        // Service 控制
        const val ACTION_START = "ACTION_START"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_CAPTURE = "ACTION_CAPTURE"
        const val EXTRA_RESULT_CODE = "EXTRA_RESULT_CODE"
        const val EXTRA_MEDIA_PROJECTION = "EXTRA_MEDIA_PROJECTION"
    }
    
    private var mediaProjectionEngine: EnhancedMediaProjectionEngine? = null
    private var mediaProjection: MediaProjection? = null
    private var captureJob: Job? = null
    private var isCapturing = false
    
    // WebSocket 服务器（后续实现）
    // private var webSocketServer: WebSocketServer? = null
    
    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
    }
    
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        
        when (intent?.action) {
            ACTION_START -> {
                val resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, -1)
                val projectionIntent = intent.getParcelableExtra<Intent>(EXTRA_MEDIA_PROJECTION)
                
                startForeground(NOTIFICATION_ID, createNotification())
                startCapture(resultCode, projectionIntent)
            }
            ACTION_STOP -> {
                stopCapture()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            ACTION_CAPTURE -> {
                // 触发单次截图
                captureSingleShot()
            }
        }
        
        return START_STICKY
    }
    
    /**
     * 开始屏幕捕获
     */
    private fun startCapture(resultCode: Int, projectionIntent: Intent?) {
        lifecycleScope.launch {
            try {
                // 获取 MediaProjection
                val projectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
                mediaProjection = projectionManager.getMediaProjection(resultCode, projectionIntent!!)
                
                // 处理回调
                mediaProjection?.registerCallback(object : MediaProjection.Callback() {
                    override fun onStop() {
                        super.onStop()
                        stopCapture()
                    }
                }, null)
                
                // 获取屏幕尺寸
                val displayMetrics = resources.displayMetrics
                val width = displayMetrics.widthPixels
                val height = displayMetrics.heightPixels
                val densityDpi = displayMetrics.densityDpi
                
                // 初始化引擎
                mediaProjectionEngine = EnhancedMediaProjectionEngine().apply {
                    initialize(mediaProjection!!, width, height, densityDpi)
                }
                
                isCapturing = true
                startContinuousCapture()
                
            } catch (e: Exception) {
                e.printStackTrace()
                stopSelf()
            }
        }
    }
    
    /**
     * 持续捕获模式（视频流）
     */
    private fun startContinuousCapture() {
        captureJob = lifecycleScope.launch(Dispatchers.IO) {
            while (isActive && isCapturing) {
                try {
                    val bitmap = mediaProjectionEngine?.captureScreenshot()
                    if (bitmap != null) {
                        // 发送位图到 WebSocket 客户端（待实现）
                        // webSocketServer?.broadcastBitmap(bitmap)
                        bitmap.recycle() // 及时释放
                    }
                    
                    // 控制帧率（例如 10 FPS）
                    delay(100)
                } catch (e: Exception) {
                    e.printStackTrace()
                    delay(1000) // 出错时等待更长时间
                }
            }
        }
    }
    
    /**
     * 单次截图
     */
    private fun captureSingleShot() {
        lifecycleScope.launch(Dispatchers.IO) {
            try {
                val bitmap = mediaProjectionEngine?.captureScreenshot()
                if (bitmap != null) {
                    // 保存或发送位图
                    // TODO: 实现保存逻辑
                    bitmap.recycle()
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }
    
    /**
     * 停止捕获
     */
    private fun stopCapture() {
        isCapturing = false
        captureJob?.cancel()
        mediaProjectionEngine?.release()
        mediaProjection?.stop()
        mediaProjection = null
    }
    
    /**
     * 创建通知渠道
     */
    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Screen Capture Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Captures screen content"
                setShowBadge(false)
            }
            
            val notificationManager = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.createNotificationChannel(channel)
        }
    }
    
    /**
     * 创建前台服务通知
     */
    private fun createNotification(): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("ScreenCast Pro")
            .setContentText("Screen capture is active")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }
    
    override fun onBind(intent: Intent): IBinder? {
        super.onBind(intent)
        return null
    }
    
    override fun onDestroy() {
        super.onDestroy()
        stopCapture()
    }
}
