package com.oeccsy.openending_ble

import com.oeccsy.openending_ble.data.PeripheralInfo

class Central(private val listener: BleEventListener) {
    private val peripherals = mutableMapOf<Int, PeripheralInfo>()
    private val packetMergers = mutableMapOf<Int, PacketMerger>()
    private val packetSplitter = PacketSplitter()

    fun startScan(): Unit = TODO()
    fun stopScan(): Unit = TODO()
    fun send(deviceId: Int, data: ByteArray): Unit = TODO()
    fun close(): Unit = TODO()
}
