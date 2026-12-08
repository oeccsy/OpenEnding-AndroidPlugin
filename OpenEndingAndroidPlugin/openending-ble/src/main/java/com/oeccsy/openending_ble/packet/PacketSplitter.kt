package com.oeccsy.openending_ble.packet

import java.nio.ByteBuffer

// 큰 데이터를 BLE로 한 번에 보낼 수 있는 크기의 패킷으로 나눈다
internal class PacketSplitter {
    private var nextMessageId = 0

    // 데이터가 너무 커서 나눌 수 없으면 빈 목록을 돌려준다
    fun split(data: ByteArray, mtu: Int): List<ByteArray> {
        val chunkSize = getMaxPacketSize(mtu) - PACKET_HEADER_SIZE
        val packetCount = maxOf(1, (data.size + chunkSize - 1) / chunkSize)
        if (packetCount > MAX_PACKET_COUNT) return emptyList()

        val messageId = nextMessageId
        nextMessageId = (nextMessageId + 1) % 256

        val packets = mutableListOf<ByteArray>()
        for (index in 0 until packetCount) {
            val start = index * chunkSize
            val length = minOf(chunkSize, data.size - start)

            val packet = ByteBuffer.allocate(PACKET_HEADER_SIZE + length)
            packet.put(messageId.toByte())
            packet.putShort(index.toShort())
            packet.putShort(packetCount.toShort())
            packet.put(data, start, length)
            packets.add(packet.array())
        }

        return packets
    }

    private fun getMaxPacketSize(mtu: Int): Int = minOf(mtu - ATT_HEADER_SIZE, MAX_PACKET_SIZE)

    companion object {
        // 메시지 번호 1 + 패킷 순서 2 + 전체 패킷 수 2
        const val PACKET_HEADER_SIZE = 5

        private const val ATT_HEADER_SIZE = 3

        // BLE 값 하나의 최대 길이
        private const val MAX_PACKET_SIZE = 512
        private const val MAX_PACKET_COUNT = 0xFFFF
    }
}
