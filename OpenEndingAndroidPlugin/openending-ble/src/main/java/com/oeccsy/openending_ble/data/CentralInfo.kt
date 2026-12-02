package com.oeccsy.openending_ble.data

import android.bluetooth.BluetoothDevice

internal data class CentralInfo(
    val deviceId: Int,
    val device: BluetoothDevice,
    val mtu: Int,
)
