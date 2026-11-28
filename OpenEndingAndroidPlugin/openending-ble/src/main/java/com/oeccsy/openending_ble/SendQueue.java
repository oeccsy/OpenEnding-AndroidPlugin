package com.oeccsy.openending_ble;

import java.util.ArrayDeque;
import java.util.Queue;

// 앞 전송이 끝나야 다음을 보내는 대기열
public final class SendQueue {
    private final Queue<byte[]> pending = new ArrayDeque<>();
    private boolean isSending;

    public void add(byte[] data) {
        pending.add(data);
    }

    // 비었으면 null을 돌려주고 전송 중 상태가 풀린다
    public byte[] poll() {
        byte[] data = pending.poll();
        isSending = data != null;
        return data;
    }

    public boolean isSending() {
        return isSending;
    }

    public void clear() {
        pending.clear();
        isSending = false;
    }
}
