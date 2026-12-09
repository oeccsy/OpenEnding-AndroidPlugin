package com.oeccsy.openending_ble

import android.Manifest
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import com.oeccsy.openending_ble.common.LOG_TAG
import com.oeccsy.openending_ble.common.UnityContext

object BlePermission {
    private const val REQUEST_PERMISSION_CODE = 1030

    private val permissionsMaxApi30 = arrayOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.BLUETOOTH,
        Manifest.permission.BLUETOOTH_ADMIN,
    )

    private val permissionsMinApi31 = arrayOf(
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_CONNECT,
    )

    @JvmStatic fun isBluetoothSupported(): Boolean {
        val context = UnityContext.context
        val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager?
        if (manager?.adapter == null) return false

        return context.packageManager.hasSystemFeature(PackageManager.FEATURE_BLUETOOTH_LE)
    }

    @JvmStatic fun isBluetoothEnabled(): Boolean {
        val manager = UnityContext.context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager?
        return manager?.adapter?.isEnabled == true
    }

    @JvmStatic fun isPermissionGranted(): Boolean {
        val context = UnityContext.context
        return getRequiredPermissions().all { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    }

    @JvmStatic fun requestPermission() {
        UnityContext.activity.requestPermissions(getRequiredPermissions(), REQUEST_PERMISSION_CODE)
        Log.i(LOG_TAG, "권한 요청 (permissions: ${getRequiredPermissions().joinToString()})")
    }

    private fun getRequiredPermissions(): Array<String> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return permissionsMinApi31
        return permissionsMaxApi30
    }
}
