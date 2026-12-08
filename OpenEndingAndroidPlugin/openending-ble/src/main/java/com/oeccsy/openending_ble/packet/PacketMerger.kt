package com.oeccsy.openending_ble.packet

import android.util.Log
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer

// 나뉘어 도착한 패킷을 모아 원래 데이터로 합친다
internal class PacketMerger {
    private val buffer = ByteArrayOutputStream()
    private var messageId = -1
    private var nextIndex = 0

    // 다 모이면 원래 데이터를, 아직이면 null을 돌려준다
    fun merge(packet: ByteArray): ByteArray? {
        if (packet.size < PacketSplitter.PACKET_HEADER_SIZE) {
            Log.i(TAG, "패킷 폐기: 헤더 길이 미달 (길이: ${packet.size})")
            return null
        }

        val reader = ByteBuffer.wrap(packet)
        val packetMessageId = reader.get().toInt() and 0xFF
        val index = reader.short.toInt() and 0xFFFF
        val packetCount = reader.short.toInt() and 0xFFFF

        // 다른 메시지가 오면 덜 모인 이전 메시지는 폐기
        if ((packetMessageId != messageId) && (nextIndex > 0)) {
            Log.i(TAG, "메시지 폐기: 수신 미완료 (메시지: $messageId, 수신 패킷: $nextIndex)")
            clear()
        }

        // 모으는 중이 아니면 이 패킷의 메시지로 시작
        if (nextIndex == 0) messageId = packetMessageId

        // 순서 확인
        if (index != nextIndex) {
            Log.i(TAG, "메시지 폐기: 패킷 누락 (메시지: $packetMessageId, 순서: $index)")
            clear()
            return null
        }

        buffer.write(packet, PacketSplitter.PACKET_HEADER_SIZE, packet.size - PacketSplitter.PACKET_HEADER_SIZE)

        nextIndex++
        if (nextIndex < packetCount) return null

        val data = buffer.toByteArray()
        clear()

        return data
    }

    fun clear() {
        buffer.reset()
        messageId = -1
        nextIndex = 0
    }

    companion object {
        private const val TAG = "OpenEnding"
    }
}
