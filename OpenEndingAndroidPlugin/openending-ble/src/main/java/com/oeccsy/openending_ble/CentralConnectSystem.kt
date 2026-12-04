package com.oeccsy.openending_ble

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.ParcelUuid
import com.oeccsy.openending_ble.data.ScanEvent
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.channels.ReceiveChannel

@SuppressLint("MissingPermission")
internal class CentralConnectSystem {
    private val handler = Handler(Looper.getMainLooper())
    private val bluetoothAdapter: BluetoothAdapter = (UnityContext.getContext().getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager).adapter

    private var scanEvents: Channel<ScanEvent>? = null
    private val gattCallbacks = mutableMapOf<BluetoothGatt, GattCallback>()

    fun startScan(timeoutMillis: Long): ReceiveChannel<ScanEvent> {
        scanEvents?.cancel()

        val events = Channel<ScanEvent>(Channel.UNLIMITED)
        scanEvents = events

        val scanner = bluetoothAdapter.bluetoothLeScanner
        if (scanner == null) {
            events.trySend(ScanEvent.Failed(ScanCallback.SCAN_FAILED_INTERNAL_ERROR))
            events.close()
            return events
        }

        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val deviceId = readDeviceId(result) ?: return
                events.trySend(ScanEvent.Found(deviceId, result.device))
            }

            override fun onScanFailed(errorCode: Int) {
                events.trySend(ScanEvent.Failed(errorCode))
                events.close()
            }
        }
        val timeoutTask = Runnable {
            events.trySend(ScanEvent.Timeout)
            events.close()
        }

        events.invokeOnClose {
            handler.removeCallbacks(timeoutTask)
            if (bluetoothAdapter.isEnabled) scanner.stopScan(callback)
        }

        val filter = ScanFilter.Builder()
            .setServiceUuid(ParcelUuid(GameProfile.GAME_SERVICE))
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .build()

        handler.postDelayed(timeoutTask, timeoutMillis)
        scanner.startScan(listOf(filter), settings, callback)
        return events
    }

    fun stopScan() {
        scanEvents?.cancel()
        scanEvents = null
    }

    suspend fun connect(device: BluetoothDevice): BluetoothGatt? {
        val callback = GattCallback()
        val gatt = device.connectGatt(
            UnityContext.getContext(), false, callback,
            BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler,
        ) ?: return null
        gattCallbacks[gatt] = callback

        val isConnected = callback.connectResult.await()
        if (!isConnected) {
            disconnect(gatt)
            return null
        }
        return gatt
    }

    suspend fun requestMtu(gatt: BluetoothGatt): Int? {
        val callback = gattCallbacks[gatt] ?: return null
        if (!gatt.requestMtu(REQUESTED_MTU)) return null

        return callback.mtuResult.await()
    }

    suspend fun discoverServices(gatt: BluetoothGatt): Boolean {
        val callback = gattCallbacks[gatt] ?: return false
        if (!gatt.discoverServices()) return false

        val isDiscovered = callback.discoverResult.await()
        if (!isDiscovered) return false

        return gatt.getService(GameProfile.GAME_SERVICE)
            ?.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA) != null
    }

    suspend fun enableIndication(gatt: BluetoothGatt): Boolean {
        val callback = gattCallbacks[gatt] ?: return false
        val characteristic = gatt.getService(GameProfile.GAME_SERVICE)
            ?.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA) ?: return false
        val descriptor = characteristic.getDescriptor(GameProfile.CLIENT_CHARACTERISTIC_CONFIG) ?: return false

        if (!gatt.setCharacteristicNotification(characteristic, true)) return false
        if (!writeDescriptor(gatt, descriptor, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)) return false

        return callback.descriptorWriteResult.await()
    }

    fun disconnect(gatt: BluetoothGatt) {
        gattCallbacks.remove(gatt)
        gatt.disconnect()
        gatt.close()
    }

    private fun readDeviceId(result: ScanResult): Int? {
        val serviceData = result.scanRecord?.getServiceData(ParcelUuid(GameProfile.GAME_SERVICE))
        if (serviceData == null || serviceData.isEmpty()) return null

        return serviceData[0].toInt() and 0xFF
    }

    @Suppress("DEPRECATION")
    private fun writeDescriptor(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, value: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return gatt.writeDescriptor(descriptor, value) == BluetoothStatusCodes.SUCCESS

        descriptor.value = value
        return gatt.writeDescriptor(descriptor)
    }

    // 연결 하나의 콜백 결과를 기다리는 자리. 끊기면 남은 자리를 모두 실패로 채운다
    private class GattCallback : BluetoothGattCallback() {
        val connectResult = CompletableDeferred<Boolean>()
        val mtuResult = CompletableDeferred<Int?>()
        val discoverResult = CompletableDeferred<Boolean>()
        val descriptorWriteResult = CompletableDeferred<Boolean>()

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                connectResult.complete(true)
                return
            }

            connectResult.complete(false)
            mtuResult.complete(null)
            discoverResult.complete(false)
            descriptorWriteResult.complete(false)
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                mtuResult.complete(null)
                return
            }

            mtuResult.complete(mtu)
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            discoverResult.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            descriptorWriteResult.complete(status == BluetoothGatt.GATT_SUCCESS)
        }
    }

    companion object {
        private const val REQUESTED_MTU = 517
    }
}
