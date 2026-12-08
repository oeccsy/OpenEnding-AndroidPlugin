package com.oeccsy.openending_ble

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import com.oeccsy.openending_ble.central.Connector
import com.oeccsy.openending_ble.central.Scanner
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
    private val connector = Connector(::onDataReceived, ::onDisconnected)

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

    private fun onFound(deviceId: Int, device: BluetoothDevice) {
        scope.launch { connect(deviceId, device) }
    }
    private fun onScanFailed(errorCode: Int) = listener.onScanFailed(errorCode)
    private fun onScanTimeout() = listener.onScanTimeout()

    private suspend fun connect(deviceId: Int, device: BluetoothDevice) {
        if (!connector.isConnectable(deviceId)) return

        val gatt = connector.connect(deviceId, device) ?: return
        listener.onDeviceConnected(deviceId)

        val mtu = connector.requestMtu(gatt) ?: DEFAULT_MTU

        val isDiscovered = connector.discoverServices(gatt)
        if (!isDiscovered) return connector.disconnect(gatt, BluetoothGatt.GATT_FAILURE)

        val isIndicationEnabled = connector.enableIndication(gatt)
        if (!isIndicationEnabled) return connector.disconnect(gatt, BluetoothGatt.GATT_FAILURE)

        if (!connector.isConnected(gatt)) return
        packetMergers[deviceId] = PacketMerger()
        sendLocks[deviceId] = Mutex()
        peripherals[deviceId] = PeripheralInfo(deviceId, gatt, mtu)
        listener.onDeviceReady(deviceId)
    }

    private suspend fun sendReliably(deviceId: Int, data: ByteArray) {
        val peripheral = peripherals[deviceId] ?: return
        val packets = packetSplitter.split(data, peripheral.mtu)
        if (packets.isEmpty()) return

        sendLocks[deviceId]?.withLock {
            for (packet in packets) {
                var isWritten = connector.write(peripheral.gatt, packet)
                if (isWritten) continue

                var failCount = 0
                do {
                    if (!connector.isConnected(peripheral.gatt)) return

                    failCount++
                    listener.onSendFailed(deviceId, failCount)
                    if (failCount > MAX_RETRY_COUNT) break

                    delay(RETRY_DELAY_MILLIS)
                    isWritten = connector.write(peripheral.gatt, packet)
                } while (!isWritten)

                if (isWritten) {
                    listener.onSendRecovered(deviceId)
                } else {
                    connector.disconnect(peripheral.gatt, BluetoothGatt.GATT_FAILURE)
                    return
                }
            }
        }
    }

    private fun onDataReceived(deviceId: Int, packet: ByteArray) {
        val data = packetMergers[deviceId]?.merge(packet) ?: return
        listener.onDataReceived(deviceId, data)
    }

    private fun onDisconnected(deviceId: Int, status: Int) {
        packetMergers.remove(deviceId)
        sendLocks.remove(deviceId)
        peripherals.remove(deviceId)
        listener.onDeviceDisconnected(deviceId, status)
    }

    companion object {
        private const val SCAN_TIMEOUT_MILLIS = 2 * 60 * 1000L
        private const val DEFAULT_MTU = 23
        private const val MAX_RETRY_COUNT = 3
        private const val RETRY_DELAY_MILLIS = 500L
    }
}
