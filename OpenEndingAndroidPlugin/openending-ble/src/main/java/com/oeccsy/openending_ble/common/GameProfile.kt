package com.oeccsy.openending_ble.common

import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattService
import java.util.UUID

internal object GameProfile {
    val GAME_SERVICE: UUID = UUID.fromString("8675a500-03b6-4835-8e90-4cc820199949")
    val CHARACTERISTIC_GAME_DATA: UUID = UUID.fromString("8675a501-03b6-4835-8e90-4cc820199949")

    val CLIENT_CHARACTERISTIC_CONFIG: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    val service: BluetoothGattService by lazy {
        val gameDataCharacteristic = BluetoothGattCharacteristic(
            CHARACTERISTIC_GAME_DATA,
            BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE,
            BluetoothGattCharacteristic.PERMISSION_READ or BluetoothGattCharacteristic.PERMISSION_WRITE
        )

        val configDescriptor = BluetoothGattDescriptor(
            CLIENT_CHARACTERISTIC_CONFIG,
            BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE
        )

        gameDataCharacteristic.addDescriptor(configDescriptor)

        BluetoothGattService(GAME_SERVICE, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
            addCharacteristic(gameDataCharacteristic)
        }
    }
}
