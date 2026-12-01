package com.oeccsy.openending_ble;

// C#이 AndroidJavaProxy로 구현하는 이벤트 목록
public interface BleEventListener {
    // 호스트(Central)의 ID. 클라이언트는 1~255로 광고한다
    int HOST_DEVICE_ID = 0;

    void onDeviceConnected(int deviceId);
    // status : 끊긴 이유, 0이면 정상 종료
    void onDeviceDisconnected(int deviceId, int status);
    void onDataReceived(int deviceId, byte[] data);

    void onScanFailed(int errorCode);
    void onScanTimeout();
    void onAdvertiseFailed(int errorCode);
    void onAdvertiseTimeout();
}
