package com.oeccsy.openending_ble.data

import android.bluetooth.BluetoothGatt

internal data class PeripheralInfo(
    val deviceId: Int,
    val gatt: BluetoothGatt,
    val mtu: Int,
)
