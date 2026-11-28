package com.oeccsy.openending_ble;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

// 큰 데이터를 BLE로 한 번에 보낼 수 있는 크기의 패킷으로 나눈다
public final class PacketSplitter {

    // 메시지 번호 1 + 패킷 순서 2 + 전체 패킷 수 2
    public static final int HEADER_SIZE = 5;

    private static final int ATT_HEADER_SIZE = 3;
    // BLE 값 하나의 최대 길이
    private static final int MAX_PACKET_SIZE = 512;
    private static final int MAX_PACKET_COUNT = 0xFFFF;

    private int nextMessageId;

    // 데이터가 너무 커서 나눌 수 없으면 빈 목록을 돌려준다
    public List<byte[]> split(byte[] data, int mtu) {
        int chunkSize = getMaxPacketSize(mtu) - HEADER_SIZE;
        int packetCount = Math.max(1, (data.length + chunkSize - 1) / chunkSize);
        List<byte[]> packets = new ArrayList<>();
        if (packetCount > MAX_PACKET_COUNT) return packets;

        int messageId = nextMessageId;
        nextMessageId = (nextMessageId + 1) % 256;

        for (int index = 0; index < packetCount; index++) {
            int start = index * chunkSize;
            int length = Math.min(chunkSize, data.length - start);

            ByteBuffer packet = ByteBuffer.allocate(HEADER_SIZE + length);
            packet.put((byte) messageId);
            packet.putShort((short) index);
            packet.putShort((short) packetCount);
            packet.put(data, start, length);
            packets.add(packet.array());
        }
        return packets;
    }

    private int getMaxPacketSize(int mtu) {
        return Math.min(mtu - ATT_HEADER_SIZE, MAX_PACKET_SIZE);
    }
}
