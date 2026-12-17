package com.oeccsy.openending_ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.le.AdvertiseCallback
import android.util.Log
import com.oeccsy.openending_ble.common.LOG_TAG
import com.oeccsy.openending_ble.common.Signal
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
    private val advertiser = Advertiser(::onAdvertiseStarted, ::onAdvertiseFailed, ::onAdvertiseTimeout)
    private val gattServer = GattServer(::onConnected, ::onMtuChanged, ::onAllIndicationsEnabled, ::onDataReceived, ::onSignalReceived, ::onDisconnected)

    private val packetSplitter = PacketSplitter()
    private val packetMerger = PacketMerger()
    private val sendLock = Mutex()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun startAdvertise() {
        if (!BlePermission.isBluetoothEnabled()) return
        if (!BlePermission.isPermissionGranted()) return

        scope.launch { advertise() }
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

            val connected = central
            if (connected != null) {
                Log.i(LOG_TAG, "연결 끊기 요청 (central: ${connected.device.address})")
                sendLock.withLock {
                    gattServer.indicateSignal(connected.device, byteArrayOf(Signal.LEAVE.code))
                }
            }

            gattServer.close()
            packetMerger.clear()
            central = null
        }
    }

    private suspend fun advertise() {
        if (central != null) return onAdvertiseFailed(BleEventListener.ADVERTISE_FAILED_ALREADY_CONNECTED)

        val isOpened = gattServer.open()
        Log.i(LOG_TAG, "GATT Server Open 결과 (isOpened: $isOpened)")
        if (!isOpened) return onAdvertiseFailed(AdvertiseCallback.ADVERTISE_FAILED_INTERNAL_ERROR)

        advertiser.startAdvertise(ADVERTISE_TIMEOUT_MILLIS)
    }

    private fun onAdvertiseStarted() {
        Log.i(LOG_TAG, "Advertise 시작됨")
        listener.onAdvertiseStarted()
    }
    private fun onAdvertiseFailed(errorCode: Int) {
        Log.w(LOG_TAG, "Advertise 실패 (errorCode: $errorCode)")
        listener.onAdvertiseFailed(errorCode)
    }
    private fun onAdvertiseTimeout() {
        Log.i(LOG_TAG, "Advertise 시간 초과")
        listener.onAdvertiseTimeout()
    }

    private fun onConnected(device: BluetoothDevice) {
        if (central != null) {
            Log.i(LOG_TAG, "추가 연결 거절: 이미 호스트에 연결됨 (central: ${device.address})")
            return gattServer.disconnect(device, BluetoothGatt.GATT_SUCCESS)
        }

        advertiser.stopAdvertise()
        packetMerger.clear()
        central = CentralInfo(BleEventListener.HOST_DEVICE_ID, device, DEFAULT_MTU)
        Log.i(LOG_TAG, "연결 성공 (central: ${device.address})")
        listener.onDeviceConnected(BleEventListener.HOST_DEVICE_ID)
    }

    private fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
        val connected = central ?: return
        if (device != connected.device) return

        Log.i(LOG_TAG, "MTU 설정 완료 (central: ${device.address}, mtu: $mtu)")
        central = connected.copy(mtu = mtu)
    }

    private fun onAllIndicationsEnabled(device: BluetoothDevice) {
        if (device != central?.device) return

        Log.i(LOG_TAG, "구독 완료, ID 부여 대기 (central: ${device.address})")
    }

    private fun onDeviceIdReceived(device: BluetoothDevice, deviceId: Int) {
        Log.i(LOG_TAG, "ID 받음 (central: ${device.address}, deviceId: $deviceId)")
        listener.onDeviceIdReceived(deviceId)
        Log.i(LOG_TAG, "통신 준비 완료 (central: ${device.address})")
        listener.onDeviceReady(BleEventListener.HOST_DEVICE_ID)
    }

    private suspend fun sendReliably(data: ByteArray) {
        val connected = central ?: return
        val packets = packetSplitter.split(data, connected.mtu)
        if (packets.isEmpty()) return

        sendLock.withLock {
            for (packet in packets) {
                var isIndicated = gattServer.indicateData(connected.device, packet)
                if (isIndicated) continue

                var failCount = 0
                do {
                    if (connected.device != central?.device) return

                    failCount++
                    Log.w(LOG_TAG, "전송 실패 (central: ${connected.device.address}, failCount: $failCount)")
                    listener.onSendFailed(BleEventListener.HOST_DEVICE_ID, failCount)
                    if (failCount > MAX_RETRY_COUNT) break

                    delay(RETRY_DELAY_MILLIS)
                    isIndicated = gattServer.indicateData(connected.device, packet)
                } while (!isIndicated)

                if (isIndicated) {
                    Log.i(LOG_TAG, "전송 복구 (central: ${connected.device.address})")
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
        Log.i(LOG_TAG, "데이터 수신 (central: ${device.address}, size: ${data.size})")
        listener.onDataReceived(BleEventListener.HOST_DEVICE_ID, data)
    }

    private fun onSignalReceived(device: BluetoothDevice, value: ByteArray) {
        if (device != central?.device) return

        when (Signal.from(value)) {
            Signal.ASSIGN_ID -> onDeviceIdReceived(device, gattServer.readDeviceId(value) ?: return)
            Signal.HEARTBEAT -> return
            Signal.LEAVE -> return
            null -> return
        }
    }

    private fun onDisconnected(device: BluetoothDevice, status: Int) {
        if (device != central?.device) return

        central = null
        packetMerger.clear()
        Log.i(LOG_TAG, "연결 끊김 (central: ${device.address}, status: $status)")
        listener.onDeviceDisconnected(BleEventListener.HOST_DEVICE_ID, status)
    }

    companion object {
        private const val ADVERTISE_TIMEOUT_MILLIS = 30 * 1000L
        private const val DEFAULT_MTU = 23
        private const val MAX_RETRY_COUNT = 3
        private const val RETRY_DELAY_MILLIS = 500L
    }
}
