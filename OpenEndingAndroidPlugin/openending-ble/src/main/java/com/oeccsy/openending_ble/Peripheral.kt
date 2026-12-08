package com.oeccsy.openending_ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.le.AdvertiseCallback
import com.oeccsy.openending_ble.data.CentralInfo
import com.oeccsy.openending_ble.packet.PacketMerger
import com.oeccsy.openending_ble.packet.PacketSplitter
import com.oeccsy.openending_ble.peripheral.Advertiser
import com.oeccsy.openending_ble.peripheral.GattServer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class Peripheral(private val listener: BleEventListener) {
    private var central: CentralInfo? = null
    private val advertiser = Advertiser(::onAdvertiseFailed, ::onAdvertiseTimeout)
    private val gattServer = GattServer(::onConnected, ::onMtuChanged, ::onReady, ::onDataReceived, ::onDisconnected)

    private val packetSplitter = PacketSplitter()
    private val packetMerger = PacketMerger()
    private val sendLock = Mutex()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun startAdvertise(deviceId: Int) {
        if (!BlePermission.isBluetoothEnabled()) return
        if (!BlePermission.isPermissionGranted()) return

        scope.launch { advertise(deviceId) }
    }

    fun stopAdvertise() {
        scope.launch { advertiser.stopAdvertise() }
    }

    fun send(data: ByteArray) {
        scope.launch { sendReliably(data) }
    }

    fun close() {
        scope.coroutineContext.cancelChildren()
        scope.launch {
            advertiser.stopAdvertise()
            gattServer.close()
            packetMerger.clear()
            central = null
        }
    }

    private suspend fun advertise(deviceId: Int) {
        if (central != null) return

        val isOpened = gattServer.open()
        if (!isOpened) return listener.onAdvertiseFailed(AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR)

        advertiser.startAdvertise(deviceId, ADVERTISE_TIMEOUT_MILLIS)
    }

    private fun onAdvertiseFailed(errorCode: Int) = listener.onAdvertiseFailed(errorCode)
    private fun onAdvertiseTimeout() = listener.onAdvertiseTimeout()

    private fun onConnected(device: BluetoothDevice) {
        if (central != null) return gattServer.disconnect(device, BluetoothGatt.GATT_SUCCESS)

        advertiser.stopAdvertise()
        packetMerger.clear()
        central = CentralInfo(BleEventListener.HOST_DEVICE_ID, device, DEFAULT_MTU)
        listener.onDeviceConnected(BleEventListener.HOST_DEVICE_ID)
    }

    private fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
        val connected = central ?: return
        if (device != connected.device) return

        central = connected.copy(mtu = mtu)
    }

    private fun onReady(device: BluetoothDevice) {
        if (device != central?.device) return

        listener.onDeviceReady(BleEventListener.HOST_DEVICE_ID)
    }

    private suspend fun sendReliably(data: ByteArray) {
        val connected = central ?: return
        val packets = packetSplitter.split(data, connected.mtu)
        if (packets.isEmpty()) return

        sendLock.withLock {
            for (packet in packets) {
                var isIndicated = gattServer.indicate(connected.device, packet)
                if (isIndicated) continue

                var failCount = 0
                do {
                    if (connected.device != central?.device) return

                    failCount++
                    listener.onSendFailed(BleEventListener.HOST_DEVICE_ID, failCount)
                    if (failCount > MAX_RETRY_COUNT) break

                    delay(RETRY_DELAY_MILLIS)
                    isIndicated = gattServer.indicate(connected.device, packet)
                } while (!isIndicated)

                if (isIndicated) {
                    listener.onSendRecovered(BleEventListener.HOST_DEVICE_ID)
                } else {
                    gattServer.disconnect(connected.device, BluetoothGatt.GATT_FAILURE)
                    return
                }
            }
        }
    }

    private fun onDataReceived(device: BluetoothDevice, packet: ByteArray) {
        if (device != central?.device) return

        val data = packetMerger.merge(packet) ?: return
        listener.onDataReceived(BleEventListener.HOST_DEVICE_ID, data)
    }

    private fun onDisconnected(device: BluetoothDevice, status: Int) {
        if (device != central?.device) return

        central = null
        packetMerger.clear()
        listener.onDeviceDisconnected(BleEventListener.HOST_DEVICE_ID, status)
    }

    companion object {
        private const val ADVERTISE_TIMEOUT_MILLIS = 30 * 1000L
        private const val DEFAULT_MTU = 23
        private const val MAX_RETRY_COUNT = 3
        private const val RETRY_DELAY_MILLIS = 500L
    }
}
