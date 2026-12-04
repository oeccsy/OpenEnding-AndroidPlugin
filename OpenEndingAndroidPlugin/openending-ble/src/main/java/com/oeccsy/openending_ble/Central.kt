package com.oeccsy.openending_ble

import android.bluetooth.BluetoothDevice
import com.oeccsy.openending_ble.data.PeripheralInfo
import com.oeccsy.openending_ble.data.ScanEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class Central(private val listener: BleEventListener) {
    private val connectingIds = mutableSetOf<Int>()
    private val peripherals = mutableMapOf<Int, PeripheralInfo>()
    private val scanSystem = ScanSystem()
    private val connectSystem = CentralConnectSystem()
    private val packetMergers = mutableMapOf<Int, PacketMerger>()
    private val packetSplitter = PacketSplitter()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    fun startScan(): Unit = TODO()
    fun stopScan(): Unit = TODO()
    fun send(deviceId: Int, data: ByteArray): Unit = TODO()
    fun close(): Unit = TODO()

    private suspend fun scan() {
        val events = scanSystem.startScan(SCAN_TIMEOUT_MILLIS)

        while (true) {
            val event = events.receive()
            when (event) {
                is ScanEvent.Found -> scope.launch { connect(event.deviceId, event.device) }
                is ScanEvent.Failed -> return listener.onScanFailed(event.errorCode)
                is ScanEvent.Timeout -> return listener.onScanTimeout()
            }
        }
    }

    private suspend fun connect(deviceId: Int, device: BluetoothDevice) {
        if (deviceId in connectingIds || deviceId in peripherals) return
        connectingIds.add(deviceId)

        val gatt = connectSystem.connect(device)
        if (gatt == null) {
            connectingIds.remove(deviceId)
            return
        }
        listener.onDeviceConnected(deviceId)

        val mtu = connectSystem.requestMtu(gatt) ?: DEFAULT_MTU

        val isDiscovered = connectSystem.discoverServices(gatt)
        if (!isDiscovered) {
            connectingIds.remove(deviceId)
            connectSystem.disconnect(gatt)
            return listener.onDeviceDisconnected(deviceId, SETUP_FAILED_STATUS)
        }

        val isIndicationEnabled = connectSystem.enableIndication(gatt)
        if (!isIndicationEnabled) {
            connectingIds.remove(deviceId)
            connectSystem.disconnect(gatt)
            return listener.onDeviceDisconnected(deviceId, SETUP_FAILED_STATUS)
        }

        connectingIds.remove(deviceId)
        peripherals[deviceId] = PeripheralInfo(deviceId, gatt, mtu)
        packetMergers[deviceId] = PacketMerger()
        listener.onDeviceReady(deviceId)
    }

    companion object {
        private const val SCAN_TIMEOUT_MILLIS = 2 * 60 * 1000L
        private const val DEFAULT_MTU = 23
        private const val SETUP_FAILED_STATUS = 257
    }
}
