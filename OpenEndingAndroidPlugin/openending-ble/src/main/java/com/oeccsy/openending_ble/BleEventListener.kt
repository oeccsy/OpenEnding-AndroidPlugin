package com.oeccsy.openending_ble

interface BleEventListener {
    fun onDeviceConnected(deviceId: Int)
    fun onDeviceIdReceived(deviceId: Int)
    fun onDeviceReady(deviceId: Int)
    fun onDeviceDisconnected(deviceId: Int, status: Int)

    fun onScanFailed(errorCode: Int)
    fun onScanTimeout()
    fun onAdvertiseStarted()
    fun onAdvertiseFailed(errorCode: Int)
    fun onAdvertiseTimeout()

    fun onDataReceived(deviceId: Int, data: ByteArray)
    fun onSendFailed(deviceId: Int, failCount: Int)
    fun onSendRecovered(deviceId: Int)

    companion object {
        const val HOST_DEVICE_ID: Int = 0
        const val ADVERTISE_FAILED_ALREADY_CONNECTED: Int = 100
    }
}
