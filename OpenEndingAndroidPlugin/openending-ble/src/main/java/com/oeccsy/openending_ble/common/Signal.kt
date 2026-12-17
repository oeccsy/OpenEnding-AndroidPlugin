package com.oeccsy.openending_ble.common

internal enum class Signal(val code: Byte) {
    ASSIGN_ID(0x01),
    HEARTBEAT(0x02),
    LEAVE(0x03);

    companion object {
        fun from(value: ByteArray): Signal? = entries.firstOrNull { it.code == value.firstOrNull() }
    }
}
