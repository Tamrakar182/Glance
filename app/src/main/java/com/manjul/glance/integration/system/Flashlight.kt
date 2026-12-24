package com.manjul.glance.integration.system

import android.content.Context
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.manjul.glance.core.diagnostics.Diagnostics

/** Toggles the torch without the camera permission, whoever switched it on. */
class Flashlight(context: Context) {
    private val cameras = context.getSystemService(CameraManager::class.java)
    private val main = Handler(Looper.getMainLooper())

    /** [failed] runs if this device has no usable flash. */
    fun toggle(failed: () -> Unit) {
        val id = try {
            cameras.cameraIdList.firstOrNull {
                cameras.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
        } catch (e: CameraAccessException) {
            Log.w("Glance", "Cameras are unavailable", e)
            Diagnostics.problem("flashlight", e)
            null
        }
        if (id == null) {
            failed()
            return
        }
        // Registering reports the current state at once, which is the only way to ask for it.
        cameras.registerTorchCallback(object : CameraManager.TorchCallback() {
            override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
                if (cameraId != id) return
                cameras.unregisterTorchCallback(this)
                try {
                    cameras.setTorchMode(id, !enabled)
                } catch (e: CameraAccessException) {
                    Log.w("Glance", "Torch is in use", e)
                    Diagnostics.problem("flashlight", e)
                    failed()
                }
            }

            override fun onTorchModeUnavailable(cameraId: String) {
                if (cameraId != id) return
                cameras.unregisterTorchCallback(this)
                failed()
            }
        }, main)
    }
}
