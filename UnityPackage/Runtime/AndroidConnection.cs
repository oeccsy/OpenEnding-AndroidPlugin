using System;
using System.Threading;
using UnityEngine;

namespace Oeccsy.Connection
{
    /// <summary>
    /// Android BLE 플러그인을 감싸 Central, Peripheral, 권한 기능을 C#에서 쓰게 하는 클래스.
    /// </summary>
    public partial class AndroidConnection
    {
        private const string PackageName = "com.oeccsy.openending_ble";

        private static AndroidConnection instance;

        private readonly SynchronizationContext mainThread;
        private readonly BleEventListener eventListener;
        private readonly AndroidJavaClass blePermission;
        private readonly AndroidJavaObject central;
        private readonly AndroidJavaObject peripheral;

        // 처음 접근은 Unity 메인 스레드에서 해야 한다
        public static AndroidConnection Instance => instance ??= new AndroidConnection();

        private AndroidConnection()
        {
            mainThread = SynchronizationContext.Current;
            eventListener = new BleEventListener(this);

            blePermission = new AndroidJavaClass($"{PackageName}.BlePermission");
            central = new AndroidJavaObject($"{PackageName}.Central", eventListener);
            peripheral = new AndroidJavaObject($"{PackageName}.Peripheral", eventListener);
        }

        public bool IsBluetoothSupported() => blePermission.CallStatic<bool>("isBluetoothSupported");
        public bool IsBluetoothEnabled() => blePermission.CallStatic<bool>("isBluetoothEnabled");
        public bool IsPermissionGranted() => blePermission.CallStatic<bool>("isPermissionGranted");
        public void RequestPermission() => blePermission.CallStatic("requestPermission");

        public void StartScan() => central.Call("startScan");
        public void StopScan() => central.Call("stopScan");
        public void SendToClient(int deviceId, byte[] data) => central.Call("send", deviceId, ToJavaBytes(data));

        public void StartAdvertise(int deviceId) => peripheral.Call("startAdvertise", deviceId);
        public void StopAdvertise() => peripheral.Call("stopAdvertise");
        public void SendToHost(byte[] data) => peripheral.Call("send", ToJavaBytes(data));

        public void Close()
        {
            central.Call("close");
            peripheral.Call("close");
        }

        // Unity JNI는 Java byte를 sbyte로 다루므로 byte[]를 그대로 넘기면 변환 경고가 난다
        private static sbyte[] ToJavaBytes(byte[] data)
        {
            sbyte[] javaBytes = new sbyte[data.Length];
            Buffer.BlockCopy(data, 0, javaBytes, 0, data.Length);

            return javaBytes;
        }
    }
}
