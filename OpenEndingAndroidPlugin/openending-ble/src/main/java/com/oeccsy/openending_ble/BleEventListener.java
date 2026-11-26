package com.oeccsy.openending_ble;

// 플러그인이 Unity에 알리는 이벤트 목록. C#이 AndroidJavaProxy로 구현해서 등록한다
public interface BleEventListener {
    void onDeviceConnected(String deviceName);
    // status는 끊긴 이유. 0이면 정상 종료, 그 밖은 안드로이드 GATT 에러 코드
    void onDeviceDisconnected(String deviceName, int status);
    void onDataReceived(String deviceName, byte[] data);

    void onScanFailed(int errorCode);
    void onAdvertiseFailed(int errorCode);
}
