package com.oeccsy.openending_ble;

// 플러그인이 Unity에 알리는 이벤트 목록. C#이 AndroidJavaProxy로 구현해서 등록한다
public interface BleEventListener {
    void onDeviceConnected(String deviceName);
    void onDeviceDisconnected(String deviceName);
    void onDataReceived(String deviceName, byte[] data);
}
