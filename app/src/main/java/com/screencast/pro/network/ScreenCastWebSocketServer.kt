package com.screencast.pro.network

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Base64
import android.util.Log
import org.java_websocket.WebSocket
import org.java_websocket.handshake.ClientHandshake
import org.java_websocket.server.WebSocketServer
import java.io.ByteArrayOutputStream
import java.net.InetSocketAddress
import java.nio.ByteBuffer
import java.util.Collections
import java.util.concurrent.CopyOnWriteArraySet

/**
 * WebSocket 服务器
 * 用于将截图推送到客户端
 */
class ScreenCastWebSocketServer(
    private val port: Int = 8080
) : WebSocketServer(InetSocketAddress(port)) {
    
    companion object {
        private const val TAG = "ScreenCastWebSocket"
        private const val MAX_QUALITY = 80
        private const val MAX_WIDTH = 1920
        private const val MAX_HEIGHT = 1080
    }
    
    private val clients = CopyOnWriteArraySet<WebSocket>()
    private var latestBitmap: Bitmap? = null
    
    override fun onOpen(conn: WebSocket?, handshake: ClientHandshake?) {
        if (conn != null) {
            clients.add(conn)
            Log.d(TAG, "Client connected: ${conn.remoteSocketAddress}")
            sendMessage(conn, "Connected to ScreenCast Pro")
        }
    }
    
    override fun onClose(conn: WebSocket?, reason: Int, remote: Boolean, message: String?) {
        if (conn != null) {
            clients.remove(conn)
            Log.d(TAG, "Client disconnected: ${conn.remoteSocketAddress}")
        }
    }
    
    override fun onMessage(conn: WebSocket?, message: String?) {
        when (message) {
            "screenshot" -> {
                // 客户端请求截图
                sendLatestScreenshot(conn)
            }
            "info" -> {
                sendInfo(conn)
            }
            else -> {
                sendMessage(conn, "Unknown command: $message")
            }
        }
    }
    
    override fun onError(conn: WebSocket?, ex: Exception?) {
        Log.e(TAG, "WebSocket error: ${ex?.message}", ex)
    }
    
    override fun onStart() {
        Log.d(TAG, "WebSocket server started on port $port")
    }
    
    /**
     * 广播位图到所有客户端
     */
    fun broadcastBitmap(bitmap: Bitmap) {
        // 压缩位图
        val compressedBitmap = compressBitmap(bitmap)
        
        // 转换为 Base64
        val base64Image = bitmapToBase64(compressedBitmap)
        
        // 构建 JSON 消息
        val jsonMessage = """
            {
                "type": "screenshot",
                "width": ${compressedBitmap.width},
                "height": ${compressedBitmap.height},
                "data": "$base64Image"
            }
        """.trimIndent()
        
        // 广播给所有客户端
        broadcast(jsonMessage)
        
        // 保存最新截图
        latestBitmap?.recycle()
        latestBitmap = bitmap.copy(bitmap.config ?: Bitmap.Config.ARGB_8888, true)
    }
    
    /**
     * 发送最新截图给指定客户端
     */
    private fun sendLatestScreenshot(conn: WebSocket?) {
        if (conn == null) return
        
        val bitmap = latestBitmap
        if (bitmap == null) {
            sendMessage(conn, "No screenshot available")
            return
        }
        
        val compressedBitmap = compressBitmap(bitmap)
        val base64Image = bitmapToBase64(compressedBitmap)
        
        val jsonMessage = """
            {
                "type": "screenshot",
                "width": ${compressedBitmap.width},
                "height": ${compressedBitmap.height},
                "data": "$base64Image"
            }
        """.trimIndent()
        
        sendMessage(conn, jsonMessage)
    }
    
    /**
     * 发送设备信息
     */
    private fun sendInfo(conn: WebSocket?) {
        if (conn == null) return
        
        val message = """
            {
                "type": "info",
                "service": "ScreenCast Pro",
                "version": "1.0.0",
                "status": "running"
            }
        """.trimIndent()
        
        sendMessage(conn, message)
    }
    
    /**
     * 压缩位图（减小传输大小）
     */
    private fun compressBitmap(bitmap: Bitmap): Bitmap {
        var width = bitmap.width
        var height = bitmap.height
        
        // 按比例缩放
        if (width > MAX_WIDTH || height > MAX_HEIGHT) {
            val ratio = minOf(
                MAX_WIDTH.toFloat() / width,
                MAX_HEIGHT.toFloat() / height
            )
            width = (width * ratio).toInt()
            height = (height * ratio).toInt()
        }
        
        return Bitmap.createScaledBitmap(bitmap, width, height, true)
    }
    
    /**
     * 位图转 Base64
     */
    private fun bitmapToBase64(bitmap: Bitmap): String {
        return ByteArrayOutputStream().use { outputStream ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, MAX_QUALITY, outputStream)
            val bytes = outputStream.toByteArray()
            Base64.encodeToString(bytes, Base64.NO_WRAP)
        }
    }
    
    /**
     * 发送消息给指定客户端
     */
    private fun sendMessage(conn: WebSocket?, message: String) {
        if (conn != null && conn.isOpen) {
            conn.send(message)
        }
    }
    
    /**
     * 停止服务器
     */
    fun shutdown() {
        try {
            stop()
            clients.clear()
            latestBitmap?.recycle()
            latestBitmap = null
        } catch (e: Exception) {
            Log.e(TAG, "Error shutting down: ${e.message}")
        }
    }
}
