package com.oeccsy.openending_ble;

import java.util.ArrayDeque;
import java.util.Queue;

// 앞 전송이 끝나야 다음을 보내는 대기열. 실패하면 같은 조각을 다시 보내려고 지금 조각을 들고 있다
public final class SendQueue {
    private static final int MAX_RETRY_COUNT = 3;

    private final Queue<byte[]> pending = new ArrayDeque<>();
    private byte[] current;
    private int failCount;

    public void add(byte[] data) {
        pending.add(data);
    }

    // 다음 조각을 꺼낸다. 비었으면 null을 돌려주고 전송 중 상태가 풀린다
    public byte[] poll() {
        current = pending.poll();
        failCount = 0;
        return current;
    }

    public byte[] getCurrent() {
        return current;
    }

    public int getFailCount() {
        return failCount;
    }

    // 실패를 세고, 아직 다시 보낼 수 있으면 true
    public boolean tryRetry() {
        failCount++;
        return failCount <= MAX_RETRY_COUNT;
    }

    public boolean isSending() {
        return current != null;
    }

    public void clear() {
        pending.clear();
        current = null;
        failCount = 0;
    }
}
