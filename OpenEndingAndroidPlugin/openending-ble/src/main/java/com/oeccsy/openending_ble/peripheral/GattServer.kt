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
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import java.nio.ByteBuffer
import java.util.UUID

@SuppressLint("MissingPermission")
internal class GattServer(private val onConnected: (device: BluetoothDevice) -> Unit, private val onMtuChanged: (device: BluetoothDevice, mtu: Int) -> Unit, private val onAllIndicationsEnabled: (device: BluetoothDevice) -> Unit, private val onDataReceived: (device: BluetoothDevice, packet: ByteArray) -> Unit, private val onSignalReceived: (device: BluetoothDevice, value: ByteArray) -> Unit, private val onDisconnected: (device: BluetoothDevice, status: Int) -> Unit) {
    private val bluetoothManager = UnityContext.context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
    private val handler = Handler(Looper.getMainLooper())

    private val serverCallback = GattServerCallback()
    private var server: BluetoothGattServer? = null
    private val connectedDevices = mutableSetOf<BluetoothDevice>()
    private val subscriptions = mutableMapOf<BluetoothDevice, MutableSet<UUID>>()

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

    // 코드 1바이트 뒤의 번호 4바이트를 읽는다
    fun readDeviceId(value: ByteArray): Int? {
        if (value.size < 1 + Int.SIZE_BYTES) return null
        return ByteBuffer.wrap(value, 1, Int.SIZE_BYTES).int
    }

    suspend fun indicateData(device: BluetoothDevice, packet: ByteArray): Boolean {
        val gattServer = server ?: return false
        val characteristic = gattServer.getService(GameProfile.GAME_SERVICE)?.getCharacteristic(GameProfile.CHARACTERISTIC_GAME_DATA) ?: return false

        serverCallback.indicateResult = CompletableDeferred()
        if (!notifyCharacteristicChanged(gattServer, device, characteristic, packet)) return false

        return serverCallback.indicateResult.await()
    }

    suspend fun indicateSignal(device: BluetoothDevice, value: ByteArray): Boolean {
        val gattServer = server ?: return false
        val characteristic = gattServer.getService(GameProfile.GAME_SERVICE)?.getCharacteristic(GameProfile.CHARACTERISTIC_SIGNAL) ?: return false

        serverCallback.indicateResult = CompletableDeferred()
        if (!notifyCharacteristicChanged(gattServer, device, characteristic, value)) return false

        return serverCallback.indicateResult.await()
    }

    fun disconnect(device: BluetoothDevice, status: Int) {
        if (!connectedDevices.remove(device)) return

        subscriptions.remove(device)
        server?.cancelConnection(device)
        onDisconnected(device, status)
    }

    suspend fun close() {
        for (device in connectedDevices) {
            server?.cancelConnection(device)
        }

        withTimeoutOrNull(DISCONNECT_TIMEOUT_MILLIS) {
            while (connectedDevices.isNotEmpty()) {
                delay(DISCONNECT_CHECK_MILLIS)
            }
        }

        if (connectedDevices.isNotEmpty()) Log.w(LOG_TAG, "연결 종료 대기 시간 초과")

        connectedDevices.clear()
        subscriptions.clear()
        server?.close()
        server = null
        Log.i(LOG_TAG, "GATT Server Close")
    }

    private fun isAllIndicationsEnabled(device: BluetoothDevice): Boolean {
        return subscriptions[device].orEmpty().containsAll(GameProfile.INDICATION_CHARACTERISTICS)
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
            handler.post {
                if (device in connectedDevices) {
                    if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)

                    if (descriptor.uuid != GameProfile.CLIENT_CHARACTERISTIC_CONFIG) return@post
                    if (!value.contentEquals(BluetoothGattDescriptor.ENABLE_INDICATION_VALUE)) return@post

                    val subscribed = subscriptions.getOrPut(device) { mutableSetOf() }
                    subscribed.add(descriptor.characteristic.uuid)

                    if (isAllIndicationsEnabled(device)) onAllIndicationsEnabled(device)
                } else {
                    Log.w(LOG_TAG, "연결 거절된 기기의 구독 거절 (central: ${device.address})")
                    if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                }
            }
        }

        override fun onDescriptorReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, descriptor: BluetoothGattDescriptor) {
            server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onCharacteristicReadRequest(device: BluetoothDevice, requestId: Int, offset: Int, characteristic: BluetoothGattCharacteristic) {
            server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
        }

        override fun onCharacteristicWriteRequest(device: BluetoothDevice, requestId: Int, characteristic: BluetoothGattCharacteristic, preparedWrite: Boolean, responseNeeded: Boolean, offset: Int, value: ByteArray) {
            handler.post {
                if (isAllIndicationsEnabled(device)) {
                    if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)

                    when (characteristic.uuid) {
                        GameProfile.CHARACTERISTIC_GAME_DATA -> onDataReceived(device, value)
                        GameProfile.CHARACTERISTIC_SIGNAL -> onSignalReceived(device, value)
                    }
                } else {
                    Log.w(LOG_TAG, "Indication Disabled 기기의 쓰기 거절 (central: ${device.address})")
                    if (responseNeeded) server?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, offset, null)
                }
            }
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            handler.post { indicateResult.complete(status == BluetoothGatt.GATT_SUCCESS) }
        }
    }


    companion object {
        private const val DISCONNECT_TIMEOUT_MILLIS = 5 * 1000L
        private const val DISCONNECT_CHECK_MILLIS = 200L
    }
}
