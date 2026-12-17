package com.oeccsy.openending_ble.central

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.oeccsy.openending_ble.BleEventListener
import com.oeccsy.openending_ble.common.GameProfile
import com.oeccsy.openending_ble.common.LOG_TAG
import com.oeccsy.openending_ble.common.Signal
import com.oeccsy.openending_ble.common.UnityContext
import kotlinx.coroutines.CompletableDeferred
import java.nio.ByteBuffer

@SuppressLint("MissingPermission")
internal class Connector(private val onDataReceived: (deviceId: Int, packet: ByteArray) -> Unit, private val onSignalReceived: (deviceId: Int, value: ByteArray) -> Unit, private val onDisconnected: (deviceId: Int, status: Int) -> Unit) {
    private val handler = Handler(Looper.getMainLooper())

    private val gattCallbacks = mutableMapOf<BluetoothGatt, GattCallback>()
    private val connectingIds = mutableMapOf<BluetoothGatt, Int>()
    private val connectedIds = mutableMapOf<BluetoothGatt, Int>()
    private var nextAssignedDeviceId = BleEventListener.HOST_DEVICE_ID + 1

    // 검색 중에는 같은 기기가 여러 번 발견되므로 주소로 중복 연결을 막는다
    fun isConnectable(device: BluetoothDevice): Boolean = (connectingIds.keys + connectedIds.keys).none { it.device.address == device.address }
    fun isConnected(gatt: BluetoothGatt): Boolean = gatt in connectedIds
    fun deviceIdOf(gatt: BluetoothGatt): Int? = connectedIds[gatt]

    suspend fun connect(device: BluetoothDevice): BluetoothGatt? {
        val callback = GattCallback()
        val gatt = device.connectGatt(UnityContext.context, false, callback, BluetoothDevice.TRANSPORT_LE, BluetoothDevice.PHY_LE_1M_MASK, handler) ?: return null
        val deviceId = nextAssignedDeviceId++
        gattCallbacks[gatt] = callback
        connectingIds[gatt] = deviceId

        val isConnected = callback.connectResult.await()
        if (!isConnected) return null
        if (gatt !in connectingIds) return null

        connectingIds.remove(gatt)
        connectedIds[gatt] = deviceId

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

        val service = gatt.getService(GameProfile.GAME_SERVICE) ?: return false
        if (service.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA) == null) return false
        if (service.getCharacteristic(GameProfile.CHARACTERISTIC_SIGNAL) == null) return false

        return true
    }

    suspend fun enableIndications(gatt: BluetoothGatt): Boolean {
        val callback = gattCallbacks[gatt] ?: return false
        val service = gatt.getService(GameProfile.GAME_SERVICE) ?: return false

        for (characteristicUuid in GameProfile.INDICATION_CHARACTERISTICS) {
            val characteristic = service.getCharacteristic(characteristicUuid) ?: return false
            val descriptor = characteristic.getDescriptor(GameProfile.CLIENT_CHARACTERISTIC_CONFIG) ?: return false

            if (!gatt.setCharacteristicNotification(characteristic, true)) return false

            callback.descriptorWriteResult = CompletableDeferred()
            if (!writeDescriptor(gatt, descriptor, BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)) return false
            if (!callback.descriptorWriteResult.await()) return false
        }

        return true
    }

    suspend fun assignDeviceId(gatt: BluetoothGatt): Boolean {
        val deviceId = connectedIds[gatt] ?: return false

        val value = ByteBuffer.allocate(1 + Int.SIZE_BYTES)
        value.put(Signal.ASSIGN_ID.code)
        value.putInt(deviceId)

        return writeSignal(gatt, value.array())
    }

    suspend fun writeData(gatt: BluetoothGatt, packet: ByteArray): Boolean {
        val callback = gattCallbacks[gatt] ?: return false
        val characteristic = gatt.getService(GameProfile.GAME_SERVICE)?.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA) ?: return false

        callback.writeResult = CompletableDeferred()
        if (!writeCharacteristic(gatt, characteristic, packet)) return false

        return callback.writeResult.await()
    }

    suspend fun writeSignal(gatt: BluetoothGatt, value: ByteArray): Boolean {
        val callback = gattCallbacks[gatt] ?: return false
        val characteristic = gatt.getService(GameProfile.GAME_SERVICE)?.getCharacteristic(GameProfile.CHARACTERISTIC_SIGNAL) ?: return false

        callback.writeResult = CompletableDeferred()
        if (!writeCharacteristic(gatt, characteristic, value)) return false

        return callback.writeResult.await()
    }

    fun disconnect(gatt: BluetoothGatt, status: Int) {
        if (gattCallbacks.remove(gatt) == null) return

        connectingIds.remove(gatt)
        val deviceId = connectedIds.remove(gatt)
        gatt.disconnect()
        gatt.close()

        if (deviceId != null) onDisconnected(deviceId, status)
    }

    fun close() {
        for (gatt in gattCallbacks.keys) {
            gatt.disconnect()
            gatt.close()
        }

        gattCallbacks.clear()
        connectingIds.clear()
        connectedIds.clear()
    }

    @Suppress("DEPRECATION")
    private fun writeDescriptor(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, value: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val status = gatt.writeDescriptor(descriptor, value)
            return status == BluetoothStatusCodes.SUCCESS
        }

        descriptor.value = value
        return gatt.writeDescriptor(descriptor)
    }

    @Suppress("DEPRECATION")
    private fun writeCharacteristic(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val status = gatt.writeCharacteristic(characteristic, value, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
            return status == BluetoothStatusCodes.SUCCESS
        }

        characteristic.value = value
        characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
        return gatt.writeCharacteristic(characteristic)
    }

    private inner class GattCallback : BluetoothGattCallback() {
        val connectResult = CompletableDeferred<Boolean>()
        val mtuResult = CompletableDeferred<Int?>()
        val discoverResult = CompletableDeferred<Boolean>()
        var descriptorWriteResult = CompletableDeferred<Boolean>()
        var writeResult = CompletableDeferred<Boolean>()

        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            Log.i(LOG_TAG, "연결 상태 변경 (peripheral: ${gatt.device.address}, status: $status, state: $newState)")

            if (status == BluetoothGatt.GATT_SUCCESS && newState == BluetoothProfile.STATE_CONNECTED) {
                connectResult.complete(true)
            } else {
                connectResult.complete(false)
                mtuResult.complete(null)
                discoverResult.complete(false)
                descriptorWriteResult.complete(false)
                writeResult.complete(false)
                disconnect(gatt, status)
            }
        }

        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                mtuResult.complete(null)
            } else {
                mtuResult.complete(mtu)
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            discoverResult.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onDescriptorWrite(gatt: BluetoothGatt, descriptor: BluetoothGattDescriptor, status: Int) {
            descriptorWriteResult.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            writeResult.complete(status == BluetoothGatt.GATT_SUCCESS)
        }

        @Suppress("OVERRIDE_DEPRECATION", "DEPRECATION")
        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return

            val deviceId = connectedIds[gatt] ?: return

            when (characteristic.uuid) {
                GameProfile.CHARACTERISTIC_GAME_DATA -> onDataReceived(deviceId, characteristic.value)
                GameProfile.CHARACTERISTIC_SIGNAL -> onSignalReceived(deviceId, characteristic.value)
            }
        }

        override fun onCharacteristicChanged(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            val deviceId = connectedIds[gatt] ?: return

            when (characteristic.uuid) {
                GameProfile.CHARACTERISTIC_GAME_DATA -> onDataReceived(deviceId, value)
                GameProfile.CHARACTERISTIC_SIGNAL -> onSignalReceived(deviceId, value)
            }
        }
    }

    companion object {
        private const val REQUESTED_MTU = 517
    }
}
