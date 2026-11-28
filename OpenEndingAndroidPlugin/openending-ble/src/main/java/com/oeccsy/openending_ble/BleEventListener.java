package com.oeccsy.openending_ble;

// C#이 AndroidJavaProxy로 구현하는 이벤트 목록
public interface BleEventListener {
    void onDeviceConnected(String deviceName);
    // status : 끊긴 이유, 0이면 정상 종료
    void onDeviceDisconnected(String deviceName, int status);
    void onDataReceived(String deviceName, byte[] data);

    void onScanFailed(int errorCode);
    void onAdvertiseFailed(int errorCode);
}
