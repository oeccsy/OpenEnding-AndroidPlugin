package com.oeccsy.openending_ble

class Peripheral(private val deviceId: Int, private val listener: BleEventListener) {
    fun startAdvertise(): Unit = TODO()
    fun stopAdvertise(): Unit = TODO()
    fun send(data: ByteArray): Unit = TODO()
    fun close(): Unit = TODO()
}
