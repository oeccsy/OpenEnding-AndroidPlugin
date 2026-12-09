package com.oeccsy.openending_ble.peripheral

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.oeccsy.openending_ble.common.GameProfile
import com.oeccsy.openending_ble.common.LOG_TAG
import com.oeccsy.openending_ble.common.UnityContext
import kotlinx.coroutines.CompletableDeferred

@SuppressLint("MissingPermission")
internal class GattServer(private val onConnected: (device: BluetoothDevice) -> Unit, private val onMtuChanged: (device: BluetoothDevice, mtu: Int) -> Unit, private val onIndicationEnabled: (device: BluetoothDevice) -> Unit, private val onDataReceived: (device: BluetoothDevice, packet: ByteArray) -> Unit, private val onDisconnected: (device: BluetoothDevice, status: Int) -> Unit) {
    private val bluetoothManager = UnityContext.context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val handler = Handler(Looper.getMainLooper())

    private val serverCallback = GattServerCallback()
    private var server: BluetoothGattServer? = null
    private val connectedDevices = mutableSetOf<BluetoothDevice>()

    suspend fun open(): Boolean {
        if (server != null) return serverCallback.serviceAddResult.await()

        val gattServer = bluetoothManager.openGattServer(UnityContext.context, serverCallback) ?: return false
        server = gattServer

        serverCallback.serviceAddResult = CompletableDeferred()
        val isRequested = gattServer.addService(GameProfile.service)
        val isAdded = (isRequested) && (serverCallback.serviceAddResult.await())
        if (!isAdded) close()

        return isAdded
    }

    suspend fun indicate(device: BluetoothDevice, packet: ByteArray): Boolean {
        val gattServer = server ?: return false
        val characteristic = gattServer.getService(GameProfile.GAME_SERVICE)?.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA) ?: return false

        serverCallback.indicateResult = CompletableDeferred()
        if (!notifyCharacteristicChanged(gattServer, device, characteristic, packet)) return false

        return serverCallback.indicateResult.await()
    }

    fun disconnect(device: BluetoothDevice, status: Int) {
        if (!connectedDevices.remove(device)) return

        server?.cancelConnection(device)
        onDisconnected(device, status)
    }

    fun close() {
        for (device in connectedDevices) {
            Log.i(LOG_TAG, "연결 끊기 요청 (central: ${device.address})")
            server?.cancelConnection(device)
        }

        connectedDevices.clear()
        server?.close()
        server = null
        Log.i(LOG_TAG, "GATT Server Close")
    }

    @Suppress("DEPRECATION")
    private fun notifyCharacteristicChanged(gattServer: BluetoothGattServer, device: BluetoothDevice, characteristic: BluetoothGattCharacteristic, value: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val status = gattServer.notifyCharacteristicChanged(device, characteristic, true, value)
            return status == BluetoothStatusCodes.SUCCESS
        }

        characteristic.value = value
        return gattServer.notifyCharacteristicChanged(device, characteristic, true)
    }

    private inner class GattServerCallback : BluetoothGattServerCallback() {
        var serviceAddResult = CompletableDeferred<Boolean>()
        var indicateResult = CompletableDeferred<Boolean>()

        override fun onServiceAdded(status: Int, service: BluetoothGattService) {
            handler.post { serviceAddResult.complete(status == BluetoothGatt.GATT_SUCCESS) }
        }

        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            handler.post {
                Log.i(LOG_TAG, "연결 상태 변경 (central: ${device.address}, status: $status, state: $newState)")

                if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                    connectedDevices.add(device)
                    onConnected(device)
                } else {
                    indicateResult.complete(false)
                    disconnect(device, status)
                }
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            handler.post { this@GattServer.onMtuChanged(device, mtu) }
        }

        override fun onDescriptorWriteRequest(device: BluetoothDevice, requestId: Int, descriptor: BluetoothGattDescriptor, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)

            if (descriptor.uuid != GameProfile.CLIENT_CHARACTERISTIC_CONFIG) return
            if (!value.contentEquals(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)) return

            handler.post { onIndicationEnabled(device) }
        }

        override fun onDescriptorReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, descriptor: BluetoothGattDescriptor) {
            server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
            server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onCharacteristicWriteRequest(device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
            handler.post { onDataReceived(device, value) }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            handler.post { indicateResult.complete(status == BluetoothGatt.GATT_SUCCESS) }
        }
    }
}
