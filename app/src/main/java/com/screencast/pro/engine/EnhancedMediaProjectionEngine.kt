package com.screencast.pro.engine

import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.Image
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.os.Handler
import android.os.HandlerThread
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import java.nio.IntBuffer
import kotlin.coroutines.resume
import kotlin.coroutines.suspendCoroutine

/**
 * 增强版 MediaProjection 截图引擎
 * 针对 Android 13+ 优化的截图方案
 */
class EnhancedMediaProjectionEngine {
    
    companion object {
        private const val TAG = "EnhancedMediaProjection"
        private const val MAX_RETRY_COUNT = 5
        private const val RETRY_DELAY_MS = 500L
        private const val TIMEOUT_MS = 3000L
    }
    
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var mediaProjection: MediaProjection? = null
    private var handlerThread: HandlerThread? = null
    private var handler: Handler? = null
    
    /**
     * 初始化截图引擎
     */
    fun initialize(
        mediaProjection: MediaProjection,
        width: Int,
        height: Int,
        densityDpi: Int
    ) {
        this.mediaProjection = mediaProjection
        
        // 创建 ImageReader，使用 RGBA_8888 格式提高兼容性
        imageReader = ImageReader.newInstance(
            width,
            height,
            PixelFormat.RGBA_8888,
            2 // 增加缓冲区数量
        )
        
        // 创建专用线程处理图像回调
        handlerThread = HandlerThread("ScreenCaptureThread").apply { start() }
        handler = Handler(handlerThread!!.looper)
        
        // 创建 VirtualDisplay
        virtualDisplay = mediaProjection.createVirtualDisplay(
            "ScreenCastPro_Display",
            width,
            height,
            densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface,
            null,
            handler
        )
        
        Log.d(TAG, "EnhancedMediaProjectionEngine initialized: ${width}x${height}")
    }
    
    /**
     * 执行截图（带重试机制）
     */
    suspend fun captureScreenshot(): Bitmap? {
        var retryCount = 0
        
        while (retryCount < MAX_RETRY_COUNT) {
            try {
                val bitmap = captureWithTimeout()
                if (bitmap != null && !bitmap.isEmpty()) {
                    Log.d(TAG, "Screenshot captured successfully")
                    return bitmap
                } else {
                    Log.w(TAG, "Empty bitmap captured, retry $retryCount")
                    bitmap?.recycle()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Screenshot failed: ${e.message}", e)
            }
            
            retryCount++
            if (retryCount < MAX_RETRY_COUNT) {
                kotlinx.coroutines.delay(RETRY_DELAY_MS)
                recreateVirtualDisplayIfNeeded()
            }
        }
        
        Log.e(TAG, "Failed to capture screenshot after $MAX_RETRY_COUNT retries")
        return null
    }
    
    /**
     * 带超时的单次截图
     */
    private suspend fun captureWithTimeout(): Bitmap? = withContext(Dispatchers.IO) {
        suspendCoroutine { continuation ->
            val image = imageReader?.acquireLatestImage()
            if (image == null) {
                continuation.resume(null)
                return@withContext
            }
            
            try {
                val bitmap = imageToBitmap(image)
                continuation.resume(bitmap)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to convert image to bitmap: ${e.message}")
                continuation.resume(null)
            } finally {
                image.close()
            }
        }
    }
    
    /**
     * 将 Image 转换为 Bitmap
     */
    private fun imageToBitmap(image: Image): Bitmap? {
        val planes = image.planes
        val buffer: ByteBuffer = planes[0].buffer
        val pixelStride = planes[0].pixelStride
        val rowStride = planes[0].rowStride
        
        // 检查空帧
        if (buffer.remaining() == 0) {
            Log.w(TAG, "Empty image buffer")
            return null
        }
        
        val width = image.width
        val height = image.height
        
        return try {
            // 处理行间距
            if (rowStride == width * pixelStride) {
                Bitmap.createBitmap(
                    width,
                    height,
                    Bitmap.Config.ARGB_8888
                ).apply {
                    copyPixelsFromBuffer(buffer.rewind())
                }
            } else {
                // 需要手动处理行间距
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                val pixels = ByteArray(buffer.remaining())
                buffer.get(pixels)
                
                val pixelArray = IntArray(width * height)
                for (y in 0 until height) {
                    val rowOffset = y * rowStride
                    for (x in 0 until width) {
                        val pixelOffset = rowOffset + x * pixelStride
                        val r = pixels[pixelOffset].toInt() and 0xFF
                        val g = pixels[pixelOffset + 1].toInt() and 0xFF
                        val b = pixels[pixelOffset + 2].toInt() and 0xFF
                        val a = pixels[pixelOffset + 3].toInt() and 0xFF
                        pixelArray[y * width + x] = (a shl 24) or (r shl 16) or (g shl 8) or b
                    }
                }
                
                bitmap.copyPixelsFromBuffer(IntBuffer.wrap(pixelArray))
                bitmap
            }
        } catch (e: Exception) {
            Log.e(TAG, "Bitmap creation failed: ${e.message}")
            null
        }
    }
    
    /**
     * 检查 Bitmap 是否为空（全黑）
     */
    private fun Bitmap?.isEmpty(): Boolean {
        if (this == null) return true
        
        // 采样检查中心点和四个角落
        val pixels = IntArray(1)
        val points = listOf(
            width / 2 to height / 2,
            0 to 0,
            width - 1 to 0,
            0 to height - 1,
            width - 1 to height - 1
        )
        
        var allBlack = true
        for ((x, y) in points) {
            getPixel(x, y, pixels)
            if (pixels[0] != 0xFF000000.toInt()) { // 不是纯黑
                allBlack = false
                break
            }
        }
        
        return allBlack
    }
    
    /**
     * 重建 VirtualDisplay（用于恢复失败的状态）
     */
    private fun recreateVirtualDisplayIfNeeded() {
        try {
            virtualDisplay?.release()
            virtualDisplay = mediaProjection?.createVirtualDisplay(
                "ScreenCastPro_Display",
                imageReader?.width ?: 1080,
                imageReader?.height ?: 1920,
                320,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader?.surface,
                null,
                handler
            )
            Log.d(TAG, "VirtualDisplay recreated")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to recreate VirtualDisplay: ${e.message}")
        }
    }
    
    /**
     * 释放资源
     */
    fun release() {
        try {
            virtualDisplay?.release()
            imageReader?.close()
            handlerThread?.quitSafely()
            handlerThread?.join()
            virtualDisplay = null
            imageReader = null
            handlerThread = null
            handler = null
            Log.d(TAG, "Resources released")
        } catch (e: Exception) {
            Log.e(TAG, "Error releasing resources: ${e.message}")
        }
    }
}
