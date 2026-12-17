package com.oeccsy.openending_ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.util.Log
import com.oeccsy.openending_ble.central.Connector
import com.oeccsy.openending_ble.central.Scanner
import com.oeccsy.openending_ble.common.LOG_TAG
import com.oeccsy.openending_ble.common.Signal
import com.oeccsy.openending_ble.data.PeripheralInfo
import com.oeccsy.openending_ble.packet.PacketMerger
import com.oeccsy.openending_ble.packet.PacketSplitter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class Central(private val listener: BleEventListener) {
    private val peripherals = mutableMapOf<Int, PeripheralInfo>()
    private val scanner = Scanner(::onFound, ::onScanFailed, ::onScanTimeout)
    private val connector = Connector(::onDataReceived, ::onSignalReceived, ::onDisconnected)

    private val packetSplitter = PacketSplitter()
    private val packetMergers = mutableMapOf<Int, PacketMerger>()
    private val sendLocks = mutableMapOf<Int, Mutex>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun startScan() {
        if (!BlePermission.isBluetoothEnabled()) return
        if (!BlePermission.isPermissionGranted()) return

        scope.launch { scanner.startScan(SCAN_TIMEOUT_MILLIS) }
    }

    fun stopScan() {
        scope.launch { scanner.stopScan() }
    }

    fun send(deviceId: Int, data: ByteArray) {
        scope.launch { sendReliably(deviceId, data) }
    }

    fun disconnect(deviceId: Int) {
        scope.launch {
            val peripheral = peripherals[deviceId] ?: return@launch
            Log.i(LOG_TAG, "연결 끊기 (deviceId: $deviceId)")
            connector.disconnect(peripheral.gatt, BluetoothGatt.GATT_SUCCESS)
        }
    }

    fun close() {
        scope.coroutineContext.cancelChildren()
        scope.launch {
            scanner.stopScan()
            connector.close()
            packetMergers.clear()
            sendLocks.clear()
            peripherals.clear()
        }
    }

    private fun onFound(device: BluetoothDevice) {
        scope.launch { connect(device) }
    }
    private fun onScanFailed(errorCode: Int) {
        Log.w(LOG_TAG, "Scan 실패 (errorCode: $errorCode)")
        listener.onScanFailed(errorCode)
    }
    private fun onScanTimeout() {
        Log.i(LOG_TAG, "Scan 시간 초과")
        listener.onScanTimeout()
    }

    private suspend fun connect(device: BluetoothDevice) {
        if (!connector.isConnectable(device)) return
        Log.i(LOG_TAG, "연결 요청 (peripheral: ${device.address})")

        val gatt = connector.connect(device) ?: return
        val deviceId = connector.deviceIdOf(gatt) ?: return
        Log.i(LOG_TAG, "연결 성공 (deviceId: $deviceId)")
        listener.onDeviceConnected(deviceId)

        val mtu = connector.requestMtu(gatt) ?: DEFAULT_MTU
        Log.i(LOG_TAG, "MTU 설정 완료 (deviceId: $deviceId, mtu: $mtu)")

        val isDiscovered = connector.discoverServices(gatt)
        if (!isDiscovered) return connector.disconnect(gatt, BluetoothGatt.GATT_FAILURE)

        val isIndicationEnabled = connector.enableIndications(gatt)
        if (!isIndicationEnabled) return connector.disconnect(gatt, BluetoothGatt.GATT_FAILURE)

        if (!connector.isConnected(gatt)) return
        packetMergers[deviceId] = PacketMerger()
        sendLocks[deviceId] = Mutex()
        peripherals[deviceId] = PeripheralInfo(deviceId, gatt, mtu)

        // ID를 받은 기기는 바로 준비 완료 되므로, 준비를 마친 뒤에 ID를 보낸다
        val isIdAssigned = sendLocks[deviceId]?.withLock { connector.assignDeviceId(gatt) } ?: false
        if (!isIdAssigned) return connector.disconnect(gatt, BluetoothGatt.GATT_FAILURE)

        Log.i(LOG_TAG, "통신 준비 완료 (deviceId: $deviceId)")
        listener.onDeviceReady(deviceId)

        scope.launch { checkAlive(deviceId, gatt) }
    }

    private suspend fun sendReliably(deviceId: Int, data: ByteArray) {
        val peripheral = peripherals[deviceId] ?: return
        val packets = packetSplitter.split(data, peripheral.mtu)
        if (packets.isEmpty()) return

        sendLocks[deviceId]?.withLock {
            for (packet in packets) {
                var isWritten = connector.writeData(peripheral.gatt, packet)
                if (isWritten) continue

                var failCount = 0
                do {
                    if (!connector.isConnected(peripheral.gatt)) return

                    failCount++
                    Log.w(LOG_TAG, "전송 실패 (deviceId: $deviceId, failCount: $failCount)")
                    listener.onSendFailed(deviceId, failCount)
                    if (failCount > MAX_RETRY_COUNT) break

                    delay(RETRY_DELAY_MILLIS)
                    isWritten = connector.writeData(peripheral.gatt, packet)
                } while (!isWritten)

                if (isWritten) {
                    Log.i(LOG_TAG, "전송 복구 (deviceId: $deviceId)")
                    listener.onSendRecovered(deviceId)
                } else {
                    connector.disconnect(peripheral.gatt, BluetoothGatt.GATT_FAILURE)
                    return
                }
            }
        }
    }

    private suspend fun checkAlive(deviceId: Int, gatt: BluetoothGatt) {
        while (connector.isConnected(gatt)) {
            delay(HEARTBEAT_INTERVAL_MILLIS)
            val sendLock = sendLocks[deviceId] ?: return

            var isWritten = sendLock.withLock { connector.writeSignal(gatt, byteArrayOf(Signal.HEARTBEAT.code)) }
            if (isWritten) continue

            var failCount = 0
            do {
                if (!connector.isConnected(gatt)) return

                failCount++
                Log.w(LOG_TAG, "생존 확인 실패 (deviceId: $deviceId, failCount: $failCount)")
                if (failCount > MAX_RETRY_COUNT) break

                delay(RETRY_DELAY_MILLIS)
                isWritten = sendLock.withLock { connector.writeSignal(gatt, byteArrayOf(Signal.HEARTBEAT.code)) }
            } while (!isWritten)

            if (isWritten) {
                Log.i(LOG_TAG, "생존 확인 복구 (deviceId: $deviceId)")
            } else {
                connector.disconnect(gatt, BluetoothGatt.GATT_FAILURE)
                return
            }
        }
    }

    private fun onDataReceived(deviceId: Int, packet: ByteArray) {
        val data = packetMergers[deviceId]?.merge(packet) ?: return
        Log.i(LOG_TAG, "데이터 수신 (deviceId: $deviceId, size: ${data.size})")
        listener.onDataReceived(deviceId, data)
    }

    private fun onSignalReceived(deviceId: Int, value: ByteArray) {
        val peripheral = peripherals[deviceId] ?: return

        when (Signal.from(value)) {
            Signal.ASSIGN_ID -> return
            Signal.HEARTBEAT -> return
            Signal.LEAVE -> {
                Log.i(LOG_TAG, "연결 끊기 요청 수신 (deviceId: $deviceId)")
                connector.disconnect(peripheral.gatt, BluetoothGatt.GATT_SUCCESS)
            }
            null -> return
        }
    }

    private fun onDisconnected(deviceId: Int, status: Int) {
        packetMergers.remove(deviceId)
        sendLocks.remove(deviceId)
        peripherals.remove(deviceId)
        Log.i(LOG_TAG, "연결 끊김 (deviceId: $deviceId, status: $status)")
        listener.onDeviceDisconnected(deviceId, status)
    }

    companion object {
        private const val SCAN_TIMEOUT_MILLIS = 2 * 60 * 1000L
        private const val DEFAULT_MTU = 23
        private const val MAX_RETRY_COUNT = 3
        private const val RETRY_DELAY_MILLIS = 500L
        private const val HEARTBEAT_INTERVAL_MILLIS = 3000L
    }
}
