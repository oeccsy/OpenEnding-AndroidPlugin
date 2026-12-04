package com.oeccsy.openending_ble.data

import android.bluetooth.BluetoothDevice

internal sealed class ScanEvent {
    data class Found(val deviceId: Int, val device: BluetoothDevice) : ScanEvent()
    data class Failed(val errorCode: Int) : ScanEvent()
    data object Timeout : ScanEvent()
}
