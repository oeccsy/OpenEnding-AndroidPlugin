package com.oeccsy.openending_ble.central

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import com.oeccsy.openending_ble.common.GameProfile
import com.oeccsy.openending_ble.common.LOG_TAG
import com.oeccsy.openending_ble.common.UnityContext

@SuppressLint("MissingPermission")
internal class Scanner(private val onFound: (deviceId: Int, device: BluetoothDevice) -> Unit, private val onFailed: (errorCode: Int) -> Unit, private val onTimeout: () -> Unit) {
    private val bluetoothAdapter: BluetoothAdapter = (UnityContext.context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val handler = Handler(Looper.getMainLooper())

    private var isScanning = false
    private val timeoutTask = Runnable {
        stopScan()
        onTimeout()
    }
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            if (!isScanning) return
            val deviceId = readDeviceId(result) ?: return

            onFound(deviceId, result.device)
        }

        override fun onScanFailed(errorCode: Int) {
            stopScan()
            onFailed(errorCode)
        }
    }

    fun startScan(timeoutMillis: Long) {
        if (isScanning) return

        val bleScanner = bluetoothAdapter.bluetoothLeScanner ?: return onFailed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR)

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(GameProfile.GAME_SERVICE))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        isScanning = true
        handler.postDelayed(timeoutTask, timeoutMillis)

        bleScanner.startScan(listOf(filter), settings, scanCallback)
        Log.i(LOG_TAG, "Scan 시작 요청 (timeoutMillis: $timeoutMillis)")
    }

    fun stopScan() {
        if (!isScanning) return

        isScanning = false
        handler.removeCallbacks(timeoutTask)

        if (!bluetoothAdapter.isEnabled) return
        val bleScanner = bluetoothAdapter.bluetoothLeScanner ?: return

        bleScanner.stopScan(scanCallback)
        Log.i(LOG_TAG, "Scan 중지 요청")
    }

    private fun readDeviceId(result: ScanResult): Int? {
        val serviceData = result.scanRecord?.getServiceData(ParcelUuid(GameProfile.GAME_SERVICE))
        if (serviceData == null || serviceData.isEmpty()) return null

        return serviceData[0].toInt() and 0xFF
    }
}
