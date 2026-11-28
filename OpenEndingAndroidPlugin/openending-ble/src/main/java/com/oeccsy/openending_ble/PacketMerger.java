package com.oeccsy.openending_ble;

import android.util.Log;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;

// 나뉘어 도착한 패킷을 모아 원래 데이터로 합친다
public final class PacketMerger {

    private static final String TAG = "OpenEnding";

    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private int messageId = -1;
    private int nextIndex;

    // 다 모이면 원래 데이터를, 아직이면 null을 돌려준다
    public byte[] add(byte[] packet) {
        if (packet.length < PacketSplitter.HEADER_SIZE) {
            Log.i(TAG, "패킷 버림, 머리보다 짧음 : " + packet.length);
            return null;
        }

        ByteBuffer reader = ByteBuffer.wrap(packet);
        int packetMessageId = reader.get() & 0xFF;
        int index = reader.getShort() & 0xFFFF;
        int packetCount = reader.getShort() & 0xFFFF;

        // 새 메시지가 시작되면 덜 모인 이전 메시지는 버린다
        if (index == 0) {
            clear();
            messageId = packetMessageId;
        }

        if (packetMessageId != messageId || index != nextIndex) {
            Log.i(TAG, "메시지 버림, 빠진 패킷 있음 : " + packetMessageId + " / " + index);
            clear();
            return null;
        }

        buffer.write(packet, PacketSplitter.HEADER_SIZE, packet.length - PacketSplitter.HEADER_SIZE);
        nextIndex++;
        if (nextIndex < packetCount) return null;

        byte[] data = buffer.toByteArray();
        clear();
        return data;
    }

    public void clear() {
        buffer.reset();
        messageId = -1;
        nextIndex = 0;
    }
}
