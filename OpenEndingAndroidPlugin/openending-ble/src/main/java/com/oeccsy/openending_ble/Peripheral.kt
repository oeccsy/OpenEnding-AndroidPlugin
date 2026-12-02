package com.oeccsy.openending_ble

import com.oeccsy.openending_ble.data.CentralInfo

class Peripheral(private val deviceId: Int, private val listener: BleEventListener) {
    private var central: CentralInfo? = null
    private val packetMerger = PacketMerger()
    private val packetSplitter = PacketSplitter()

    fun startAdvertise(): Unit = TODO()
    fun stopAdvertise(): Unit = TODO()
    fun send(data: ByteArray): Unit = TODO()
    fun close(): Unit = TODO()
}
