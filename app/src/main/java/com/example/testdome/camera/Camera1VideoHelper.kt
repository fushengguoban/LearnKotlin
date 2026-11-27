package com.example.testdome.camera

import android.app.Activity
import android.graphics.ImageFormat
import android.hardware.Camera
import android.media.CamcorderProfile
import android.media.MediaRecorder
import android.os.Environment
import android.util.Log
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import com.example.testdome.CameraActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.launch
import java.io.File
import java.lang.ref.WeakReference
import java.util.function.Consumer
import kotlin.math.abs

/**
 * @author wanglei
 * @date 2024/8/26 9:43
 * @Description：
 */
class Camera1VideoHelper(
    private var mFacingType: Int = Camera.CameraInfo.CAMERA_FACING_BACK
) : ICameraVideoHelper<SurfaceView> {

    private var mCamera: Camera? = null
    private var mSurfaceViewRef: WeakReference<SurfaceView>? = null
    private lateinit var mPreviewSize: Camera.Size
    private var mMediaRecorder: MediaRecorder? = null
    private var mTempPath: String = ""
    private val mSurfaceCallback = object : SurfaceHolder.Callback {
        override fun surfaceCreated(holder: SurfaceHolder) {

        }

        override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) {

        }

        override fun surfaceDestroyed(holder: SurfaceHolder) {

        }

    }

    override fun startPreview(activity: CameraActivity, view: SurfaceView) {
        mSurfaceViewRef = WeakReference(view)
        GlobalScope.launch(Dispatchers.IO) {
            // 1、获取后置摄像头ID
//            val cameraId = getCameraId(mFacingType)

//            Log.e("aaaa","cameraId:$cameraId")

            // 2、获取相机实例
            if (mCamera == null) {
                mCamera = Camera.open(Camera.CameraInfo.CAMERA_FACING_BACK)
            }

            // 3、设置和屏幕方向一致
            mCamera!!.setDisplayOrientation(
                getCameraDisplayOrientation(
                    activity,
                    Camera.CameraInfo.CAMERA_FACING_BACK
                )
            )

            // 4、设置相机参数
            setCameraParameters(activity, mCamera!!, view)

            // 5、在startPreview前设置holder(有前提: surfaceCreated已完成)
            // 不要在surfaceCreated设置，不然有问题，使用工具类没法收到surfaceCreated回调
            mCamera!!.setPreviewDisplay(view.holder)

            // 6、设置SurfaceHolder回调
            view.holder.addCallback(mSurfaceCallback)

            // 7、开始预览
            mCamera!!.startPreview()
        }
    }

    private fun setCameraParameters(activity: CameraActivity, camera: Camera, view: SurfaceView) {
        val params = camera.parameters

        // 设置图像格式
        params.previewFormat = ImageFormat.NV21

        // 设置预览尺寸(注意相机方向是width>height)
        mPreviewSize = getOptimalPreviewSize(params.supportedPreviewSizes, 320, 240)
        val supportedPreviewSizes = params.getSupportedPreviewSizes()  //查询对应摄像头支持的分辨率

        /**
         * 这里支持的分辨率为：
         * 640 x 480
         * 1920 x 1080
         * 640 x 360
         * 800 x 600
         * 960 x 720
         * 1280 x 960
         * 1280 x 1024
         * 1280 x 720
         * 320 x 240
         * 1024 x 768
         */
        params.setPreviewSize(320, 240)
        // 设置场景模式
        params.sceneMode = Camera.Parameters.SCENE_MODE_AUTO

        // 应用参数设置
        camera.parameters = params
    }

    private fun getOptimalPreviewSize(sizes: List<Camera.Size>, w: Int, h: Int): Camera.Size {
        val targetRatio = w.toDouble() / h
        val size = sizes.minByOrNull { abs(it.width.toDouble() / it.height - targetRatio) }
        return size ?: sizes[0]
    }


    override fun startRecord(
        activity: CameraActivity,
        view: SurfaceView,
        callback: Consumer<String>
    ) {
        // 创建一个 MediaRecorder 对象，或者重置
        if (mMediaRecorder == null) {
            mMediaRecorder = MediaRecorder()
        }

        // 释放相机资源，给mMediaRecorder使用
        mCamera?.unlock()

        // 设定参数
        mMediaRecorder!!.apply {
            // 绑定相机
            setCamera(mCamera)

            // 设置预览画面
            setPreviewDisplay(view.holder.surface)

            // 设置方向
            setOrientationHint(
                getCameraDisplayOrientation(activity, getCameraId(mFacingType))
            )
            // 设置视频参数
            setVideoSource(MediaRecorder.VideoSource.CAMERA)

            // 设置尺寸，注意两者顺序
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setVideoSize(mPreviewSize.width, mPreviewSize.height)

            setVideoEncoder(MediaRecorder.VideoEncoder.H264)

            // 获取临时视频路径
            mTempPath = getTempVideoPath(activity).absolutePath

            // 设置输出文件路径
            setOutputFile(mTempPath)

            // 准备 MediaRecorder
            prepare()

            // 开始录制
            start()

            // 传出路径
            callback.accept(mTempPath)
        }
    }


    private fun getTempVideoPath(activity: CameraActivity): File {
        // 临时文件，后面会加long型随机数
        return File.createTempFile(
            "video_",
            ".mp4",
            activity.getExternalFilesDir(Environment.DIRECTORY_DCIM)
        )
    }

    private fun getCameraDisplayOrientation(activity: Activity, cameraId: Int): Int {
        val info = Camera.CameraInfo()
        Camera.getCameraInfo(cameraId, info)
        val rotation = activity.windowManager?.defaultDisplay?.rotation
        var degrees = 0
        when (rotation) {
            Surface.ROTATION_0 -> degrees = 0
            Surface.ROTATION_90 -> degrees = 90
            Surface.ROTATION_180 -> degrees = 180
            Surface.ROTATION_270 -> degrees = 270
        }

        var result: Int
        if (info.facing == Camera.CameraInfo.CAMERA_FACING_BACK) {
            result = (info.orientation + degrees) % 360
            result = (360 - result) % 360 // 前置摄像头需要镜像旋转
        } else {
            result = (info.orientation - degrees + 360) % 360
        }

        return result
    }

    @Suppress("SameParameterValue")
    private fun getCameraId(facing: Int): Int {
        // 后置: Camera.CameraInfo.CAMERA_FACING_BACK
        // 前置: Camera.CameraInfo.CAMERA_FACING_FRONT
        val numberOfCameras = Camera.getNumberOfCameras()
        val info = Camera.CameraInfo()
        for (cameraId in 0 until numberOfCameras) {
            Camera.getCameraInfo(cameraId, info)
            if (info.facing == facing) {
                return cameraId
            }
        }
        return -1 // 未找到符合条件的摄像头
    }

    override fun zoom(activity: CameraActivity, zoom: Float) {

    }

    override fun stopRecord(activity: CameraActivity, callback: Consumer<String>) {
        mMediaRecorder?.let {
            var isTooShort = false
            try {
                // 时间过短无法stop
                it.stop()
            } catch (e: Exception) {
                isTooShort = true
                e.printStackTrace()
            }

            it.reset()
            mCamera?.lock()
            continuePreview()
            callback.accept(if (isTooShort) "" else mTempPath)
        }
    }

    private fun continuePreview() {
        try {
            mCamera?.startPreview()
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    override fun release() {
        mSurfaceViewRef?.get()?.holder?.removeCallback(mSurfaceCallback)
        mCamera?.stopPreview()
        mCamera?.release()
        mMediaRecorder?.release()
        mCamera = null
        mMediaRecorder = null
    }
}