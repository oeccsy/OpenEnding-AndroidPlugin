using System;
using UnityEngine;

namespace Oeccsy.Connection
{
    public partial class AndroidConnection
    {
        public event Action<int> DeviceConnected;
        public event Action<int> DeviceIdReceived;
        public event Action<int> DeviceReady;
        public event Action<int, int> DeviceDisconnected;

        public event Action<int> ScanFailed;
        public event Action ScanTimeout;
        public event Action AdvertiseStarted;
        public event Action<int> AdvertiseFailed;
        public event Action AdvertiseTimeout;

        public event Action<int, byte[]> DataReceived;
        public event Action<int, int> SendFailed;
        public event Action<int> SendRecovered;

        // Android 메인 스레드 → Unity 메인 스레드
        private void PostToMain(Action action) => mainThread.Post(_ => action(), null);

        private static byte[] FromJavaBytes(sbyte[] javaBytes)
        {
            byte[] data = new byte[javaBytes.Length];
            Buffer.BlockCopy(javaBytes, 0, data, 0, javaBytes.Length);

            return data;
        }

        // Kotlin BleEventListener 구현. 메서드 이름은 Java 인터페이스와 같아야 한다
        private class BleEventListener : AndroidJavaProxy
        {
            private readonly AndroidConnection connection;

            public BleEventListener(AndroidConnection connection) : base($"{PackageName}.BleEventListener")
            {
                this.connection = connection;
            }

            public void onDeviceConnected(int deviceId) => connection.PostToMain(() => connection.DeviceConnected?.Invoke(deviceId));
            public void onDeviceIdReceived(int deviceId) => connection.PostToMain(() => connection.DeviceIdReceived?.Invoke(deviceId));
            public void onDeviceReady(int deviceId) => connection.PostToMain(() => connection.DeviceReady?.Invoke(deviceId));
            public void onDeviceDisconnected(int deviceId, int status) => connection.PostToMain(() => connection.DeviceDisconnected?.Invoke(deviceId, status));

            public void onScanFailed(int errorCode) => connection.PostToMain(() => connection.ScanFailed?.Invoke(errorCode));
            public void onScanTimeout() => connection.PostToMain(() => connection.ScanTimeout?.Invoke());
            public void onAdvertiseStarted() => connection.PostToMain(() => connection.AdvertiseStarted?.Invoke());
            public void onAdvertiseFailed(int errorCode) => connection.PostToMain(() => connection.AdvertiseFailed?.Invoke(errorCode));
            public void onAdvertiseTimeout() => connection.PostToMain(() => connection.AdvertiseTimeout?.Invoke());

            public void onDataReceived(int deviceId, sbyte[] data) => connection.PostToMain(() => connection.DataReceived?.Invoke(deviceId, FromJavaBytes(data)));
            public void onSendFailed(int deviceId, int failCount) => connection.PostToMain(() => connection.SendFailed?.Invoke(deviceId, failCount));
            public void onSendRecovered(int deviceId) => connection.PostToMain(() => connection.SendRecovered?.Invoke(deviceId));
        }
    }
}
