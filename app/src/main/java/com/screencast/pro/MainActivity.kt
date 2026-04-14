package com.screencast.pro

import android.content.Intent
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import com.screencast.pro.service.ScreenCaptureService

class MainActivity : AppCompatActivity() {
    
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == RESULT_OK) {
            val resultCode = result.resultCode
            val resultData = result.data
            
            // 启动截图服务
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                action = ScreenCaptureService.ACTION_START
                putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, resultCode)
                putExtra(ScreenCaptureService.EXTRA_MEDIA_PROJECTION, resultData)
            }
            
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            
            Toast.makeText(this, "Screen capture started", Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(this, "Permission denied", Toast.LENGTH_SHORT).show()
        }
    }
    
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        
        val btnStart = findViewById<Button>(R.id.btnStartCapture)
        val btnStop = findViewById<Button>(R.id.btnStopCapture)
        val btnCapture = findViewById<Button>(R.id.btnSingleCapture)
        
        btnStart.setOnClickListener {
            startScreenCapture()
        }
        
        btnStop.setOnClickListener {
            stopScreenCapture()
        }
        
        btnCapture.setOnClickListener {
            captureSingleShot()
        }
    }
    
    /**
     * 请求屏幕捕获权限
     */
    private fun startScreenCapture() {
        val mediaProjectionManager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val permissionIntent = mediaProjectionManager.createScreenCaptureIntent()
        requestPermissionLauncher.launch(permissionIntent)
    }
    
    /**
     * 停止屏幕捕获
     */
    private fun stopScreenCapture() {
        val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_STOP
        }
        startService(serviceIntent)
    }
    
    /**
     * 单次截图
     */
    private fun captureSingleShot() {
        val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
            action = ScreenCaptureService.ACTION_CAPTURE
        }
        startService(serviceIntent)
    }
}
