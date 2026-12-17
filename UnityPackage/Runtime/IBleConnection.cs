using System;

namespace Oeccsy.Connection
{
    /// <summary>
    /// BLE 플러그인의 기능. 플러그인 스펙과 똑같이 맞추고, 플러그인에 없는 기능은 넣지 않는다.
    /// </summary>
    public interface IBleConnection
    {
        event Action<int> DeviceConnected;
        event Action<int> DeviceIdReceived;
        event Action<int> DeviceReady;
        event Action<int, int> DeviceDisconnected;

        event Action<int> ScanFailed;
        event Action ScanTimeout;
        event Action AdvertiseStarted;
        event Action<int> AdvertiseFailed;
        event Action AdvertiseTimeout;

        event Action<int, byte[]> DataReceived;
        event Action<int, int> SendFailed;
        event Action<int> SendRecovered;

        bool IsBluetoothSupported();
        bool IsBluetoothEnabled();
        bool IsPermissionGranted();
        void RequestPermission();

        void StartScan();
        void StopScan();
        void SendToClient(int deviceId, byte[] data);
        void Disconnect(int deviceId);

        void StartAdvertise();
        void StopAdvertise();
        void SendToHost(byte[] data);

        void Close();
    }
}
