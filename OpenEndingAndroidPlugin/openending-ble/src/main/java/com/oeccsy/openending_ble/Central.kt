package com.oeccsy.openending_ble

import android.bluetooth.BluetoothDevice
import com.oeccsy.openending_ble.data.PeripheralInfo
import com.oeccsy.openending_ble.data.ScanEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class Central(private val listener: BleEventListener) {
    private val scanner = Scanner()
    private val connector = Connector()
    private val packetSplitter = PacketSplitter()
    private val packetMergers = mutableMapOf<Int, PacketMerger>()

    private val peripherals = mutableMapOf<Int, PeripheralInfo>()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var scanJob: Job? = null

    fun startScan() {
        if (!BlePermission.isBluetoothEnabled()) return
        if (scanJob?.isActive == true) return
        
        scanJob = scope.launch { scan() }
    }

    fun stopScan() {
        scanJob?.cancel()
        scope.launch { scanner.stopScan() }
    }

    fun send(deviceId: Int, data: ByteArray): Unit = TODO()
    fun close(): Unit = TODO()

    private suspend fun scan() {
        val events = scanner.startScan(SCAN_TIMEOUT_MILLIS)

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
        if (!connector.isConnectable(deviceId)) return

        val gatt = connector.connect(deviceId, device) ?: return
        listener.onDeviceConnected(deviceId)

        val mtu = connector.requestMtu(gatt) ?: DEFAULT_MTU

        val isDiscovered = connector.discoverServices(gatt)
        if (!isDiscovered) {
            connector.disconnect(gatt)
            return listener.onDeviceDisconnected(deviceId, SETUP_FAILED_STATUS)
        }

        val isIndicationEnabled = connector.enableIndication(gatt)
        if (!isIndicationEnabled) {
            connector.disconnect(gatt)
            return listener.onDeviceDisconnected(deviceId, SETUP_FAILED_STATUS)
        }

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
