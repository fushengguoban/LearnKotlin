package com.example.testdome.ui.bluetooth

import android.app.Application
import androidx.lifecycle.AndroidViewModel

/**
 * 托管 [UniversalBluetoothManager]，确保屏幕旋转或配置变更时蓝牙连接与实时日志不丢失。
 */
class BluetoothViewModel(application: Application) : AndroidViewModel(application) {

    val btManager = UniversalBluetoothManager(application)

    override fun onCleared() {
        super.onCleared()
        btManager.release()
    }
}

