package com.oeccsy.openending_ble.peripheral

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import android.util.Log
import com.oeccsy.openending_ble.common.GameProfile
import com.oeccsy.openending_ble.common.LOG_TAG
import com.oeccsy.openending_ble.common.UnityContext

@SuppressLint("MissingPermission")
internal class Advertiser(private val onStarted: () -> Unit, private val onFailed: (errorCode: Int) -> Unit, private val onTimeout: () -> Unit) {
    private val bluetoothAdapter: BluetoothAdapter = (UnityContext.context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter
    private val handler = Handler(Looper.getMainLooper())

    private var isAdvertising = false
    private val timeoutTask = Runnable {
        stopAdvertise()
        onTimeout()
    }
    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings) {
            onStarted()
        }

        override fun onStartFailure(errorCode: Int) {
            stopAdvertise()
            onFailed(errorCode)
        }
    }

    fun startAdvertise(deviceId: Int, timeoutMillis: Long) {
        if (isAdvertising) return

        val bleAdvertiser = bluetoothAdapter.bluetoothLeAdvertiser ?: return onFailed(AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR)

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
            .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_LOW)
            .setConnectable(true)
            .setTimeout(0)
            .build()
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addServiceUuid(ParcelUuid(GameProfile.GAME_SERVICE))
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .addServiceData(ParcelUuid(GameProfile.GAME_SERVICE), byteArrayOf(deviceId.toByte()))
            .build()

        isAdvertising = true
        handler.postDelayed(timeoutTask, timeoutMillis)

        bleAdvertiser.startAdvertising(settings, data, scanResponse, advertiseCallback)
        Log.i(LOG_TAG, "Advertise 시작 요청 (deviceId: $deviceId, timeoutMillis: $timeoutMillis)")
    }

    fun stopAdvertise() {
        if (!isAdvertising) return

        isAdvertising = false
        handler.removeCallbacks(timeoutTask)

        if (!bluetoothAdapter.isEnabled) return
        val bleAdvertiser = bluetoothAdapter.bluetoothLeAdvertiser ?: return

        bleAdvertiser.stopAdvertising(advertiseCallback)
        Log.i(LOG_TAG, "Advertise 중지 요청")
    }
}
