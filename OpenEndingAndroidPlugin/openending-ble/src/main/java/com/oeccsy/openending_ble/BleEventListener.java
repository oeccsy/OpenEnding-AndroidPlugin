package com.oeccsy.openending_ble;

// C#이 AndroidJavaProxy로 구현하는 이벤트 목록
public interface BleEventListener {
    // 호스트(Central)의 ID. 클라이언트는 1~255로 광고한다
    int HOST_DEVICE_ID = 0;

    void onDeviceConnected(int deviceId);
    // status : 끊긴 이유, 0이면 정상 종료
    void onDeviceDisconnected(int deviceId, int status);
    void onDataReceived(int deviceId, byte[] data);
    // 보내기가 실패할 때마다 알린다. 다시 보내기는 플러그인이 하므로 Unity는 다시 보내지 않는다
    void onSendFailed(int deviceId, int failCount);
    void onSendRecovered(int deviceId);

    void onScanFailed(int errorCode);
    void onScanTimeout();
    void onAdvertiseFailed(int errorCode);
    void onAdvertiseTimeout();
}
