package com.oeccsy.openending_ble

import android.bluetooth.BluetoothDevice
import com.oeccsy.openending_ble.data.PeripheralInfo
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.launch

class Central(private val listener: BleEventListener) {
    private val scanner = Scanner(::onFound, ::onScanFailed, ::onScanTimeout)
    private val connector = Connector(::onDataReceived, ::onDisconnected)
    private val packetMergers = mutableMapOf<Int, PacketMerger>()
    private val packetSplitter = PacketSplitter()

    private val peripherals = mutableMapOf<Int, PeripheralInfo>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun startScan() {
        if (!BlePermission.isBluetoothEnabled()) return
        if (!BlePermission.isPermissionGranted()) return

        scope.launch { scanner.startScan(SCAN_TIMEOUT_MILLIS) }
    }

    fun stopScan() {
        scope.launch { scanner.stopScan() }
    }

    fun send(deviceId: Int, data: ByteArray): Unit = TODO()

    fun close() {
        scope.coroutineContext.cancelChildren()
        scope.launch {
            scanner.stopScan()
            connector.close()
            packetMergers.clear()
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
        if (!isDiscovered) return connector.disconnect(gatt, SETUP_FAILED_STATUS)

        val isIndicationEnabled = connector.enableIndication(gatt)
        if (!isIndicationEnabled) return connector.disconnect(gatt, SETUP_FAILED_STATUS)

        if (!connector.isConnected(gatt)) return
        packetMergers[deviceId] = PacketMerger()
        peripherals[deviceId] = PeripheralInfo(deviceId, gatt, mtu)
        listener.onDeviceReady(deviceId)
    }

    private fun onDataReceived(deviceId: Int, packet: ByteArray) {
        val data = packetMergers[deviceId]?.add(packet) ?: return
        listener.onDataReceived(deviceId, data)
    }

    private fun onDisconnected(deviceId: Int, status: Int) {
        packetMergers.remove(deviceId)
        peripherals.remove(deviceId)
        listener.onDeviceDisconnected(deviceId, status)
    }

    companion object {
        private const val SCAN_TIMEOUT_MILLIS = 2 * 60 * 1000L
        private const val DEFAULT_MTU = 23
        private const val SETUP_FAILED_STATUS = 257
    }
}
