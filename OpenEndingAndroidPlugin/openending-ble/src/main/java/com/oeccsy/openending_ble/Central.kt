package com.oeccsy.openending_ble

class Central(private val listener: BleEventListener) {
    fun startScan(): Unit = TODO()
    fun stopScan(): Unit = TODO()
    fun send(deviceId: Int, data: ByteArray): Unit = TODO()
    fun close(): Unit = TODO()
}
