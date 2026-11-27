package com.example.testdome.camera

import com.example.testdome.CameraActivity
import java.util.function.Consumer

/**
 * @author wanglei
 * @date 2024/8/26 9:29
 * @Description：
 */
interface ICameraVideoHelper<in T> {
    /**
     * 使用相机API开始预览
     *
     * @param activity 带lifecycle的activity，提供context，并且便于使用协程
     * @param view 根据不同的API可能传入不同的预览页面: SurfaceView、TextureView、PreviewView
     */
    fun startPreview(
        activity: CameraActivity,
        view: T
    )

    /**
     * 使用相机API 拍视频
     *
     * @param activity 带lifecycle的activity，提供context，并且便于使用协程
     * @param view 根据不同的API可能传入不同的预览页面: SurfaceView、TextureView、PreviewView
     * @param callback 结果回调
     */
    fun startRecord(
        activity: CameraActivity,
        view: T,
        callback: Consumer<String>
    )

    /**
     * 缩放
     *
     * @param activity 带lifecycle的activity，提供context，并且便于使用协程
     * @param zoom 缩放倍数
     */
    fun zoom(
        activity: CameraActivity,
        zoom: Float
    )

    /**
     * 结束视频
     *
     * @param activity 带lifecycle的activity，提供context，并且便于使用协程
     * @param callback 结果回调
     */
    fun stopRecord(
        activity: CameraActivity,
        callback: Consumer<String>
    )

    /**
     * 释放资源
     */
    fun release()

}