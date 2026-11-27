package com.example.testdome

import android.annotation.SuppressLint
import android.app.Activity
import android.os.Bundle
import android.util.Log
import android.view.SurfaceView
import com.example.testdome.camera.Camera1VideoHelper
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.function.Consumer

/**
 * @author wanglei
 * @date 2024/8/26 9:27
 * @Description：
 */
class CameraActivity : Activity() {
    private val camera1Helper: Camera1VideoHelper = Camera1VideoHelper()
    private var surfaceView: SurfaceView? = null

    @SuppressLint("MissingInflatedId")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_camera)
        surfaceView = findViewById<SurfaceView>(R.id.surfaceView)
        initCamera()
    }

    private fun initCamera() {
        val callback = Consumer<String> {
            Log.d("TAG", "onRecordCallback: $it")
        }
        camera1Helper.startPreview(this, surfaceView!!)
//        camera1Helper.startRecord(this, surfaceView!!, callback)

        GlobalScope.launch {
            delay(3000)
            camera1Helper.startRecord(this@CameraActivity, surfaceView!!, callback)
            delay(10000)
            camera1Helper.stopRecord(this@CameraActivity,callback)
        }
    }
}