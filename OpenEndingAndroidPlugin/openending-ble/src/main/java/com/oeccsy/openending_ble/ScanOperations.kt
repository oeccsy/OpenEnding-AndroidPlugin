package com.oeccsy.openending_ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import com.oeccsy.openending_ble.data.ScanEvent
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

@SuppressLint("MissingPermission")
internal class ScanOperations {
    private val bluetoothAdapter: BluetoothAdapter = (UnityContext.getContext().getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val handler = Handler(Looper.getMainLooper())

    private var eventChannel: Channel<ScanEvent>? = null
    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val deviceId = readDeviceId(result) ?: return
            eventChannel?.trySend(ScanEvent.Found(deviceId, result.device))
        }

        override fun onScanFailed(errorCode: Int) {
            eventChannel?.trySend(ScanEvent.Failed(errorCode))
            eventChannel?.close()
        }
    }

    fun startScan(timeoutMillis: Long): ReceiveChannel<ScanEvent> {
        val events = Channel<ScanEvent>(Channel.UNLIMITED)
        eventChannel?.cancel()
        eventChannel = events

        val scanner = bluetoothAdapter.bluetoothLeScanner
        if (scanner == null) {
            events.trySend(ScanEvent.Failed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR))
            events.close()
            return events
        }

        val timeoutTask = Runnable {
            events.trySend(ScanEvent.Timeout)
            events.close()
        }

        events.invokeOnClose {
            handler.removeCallbacks(timeoutTask)
            if (bluetoothAdapter.isEnabled) scanner.stopScan(scanCallback)
        }

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(GameProfile.GAME_SERVICE))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        handler.postDelayed(timeoutTask, timeoutMillis)
        scanner.startScan(listOf(filter), settings, scanCallback)
        return events
    }

    fun stopScan() {
        eventChannel?.cancel()
        eventChannel = null
    }

    private fun readDeviceId(result: ScanResult): Int? {
        val serviceData = result.scanRecord?.getServiceData(ParcelUuid(GameProfile.GAME_SERVICE))
        if (serviceData == null || serviceData.isEmpty()) return null

        return serviceData[0].toInt() and 0xFF
    }
}
