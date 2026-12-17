using System.Collections;
using Oeccsy.Connection;
using UnityEngine;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// BleLab 씬의 진입점. 화면과 로직 객체를 만들고 서로 잇는다.
    /// </summary>
    public class BleLabScene : MonoBehaviour
    {
        private const int HostDeviceId = 0;
        private const float StatusRefreshSeconds = 1f;

        [SerializeField]
        private BleLabUI ui;

        private IBleConnection connection;
        private HostLab hostLab;
        private ClientLab clientLab;

        private void Start()
        {
            connection = BleConnection.Instance;

            hostLab = new HostLab(connection, ui.HostPanel, AddLog, AddErrorLog);
            clientLab = new ClientLab(connection, ui.ClientPanel, AddLog, AddErrorLog);

            if (connection == null)
            {
                ui.StatusBar.SetBleStatus(false, false, false);
                AddLog("연결할 수 없는 플랫폼 : 화면만 표시");
                return;
            }

            SubscribeConnection();
            SubscribeButtons();

            StartCoroutine(RefreshBleStatusRoutine());
        }

        private void OnDestroy()
        {
            if (connection == null) return;

            UnsubscribeConnection();
        }

        // BLE 연결은 씬보다 오래 살아서 씬이 끝날 때 구독을 풀어야 한다
        private void SubscribeConnection()
        {
            connection.DeviceConnected += OnDeviceConnected;
            connection.DeviceIdReceived += clientLab.OnDeviceIdReceived;
            connection.DeviceReady += OnDeviceReady;
            connection.DeviceDisconnected += OnDeviceDisconnected;
            connection.DataReceived += OnDataReceived;
            connection.SendFailed += OnSendFailed;
            connection.SendRecovered += OnSendRecovered;
            connection.ScanFailed += hostLab.OnScanFailed;
            connection.ScanTimeout += hostLab.OnScanTimeout;
            connection.AdvertiseStarted += clientLab.OnAdvertiseStarted;
            connection.AdvertiseFailed += clientLab.OnAdvertiseFailed;
            connection.AdvertiseTimeout += clientLab.OnAdvertiseTimeout;
        }

        private void UnsubscribeConnection()
        {
            connection.DeviceConnected -= OnDeviceConnected;
            connection.DeviceIdReceived -= clientLab.OnDeviceIdReceived;
            connection.DeviceReady -= OnDeviceReady;
            connection.DeviceDisconnected -= OnDeviceDisconnected;
            connection.DataReceived -= OnDataReceived;
            connection.SendFailed -= OnSendFailed;
            connection.SendRecovered -= OnSendRecovered;
            connection.ScanFailed -= hostLab.OnScanFailed;
            connection.ScanTimeout -= hostLab.OnScanTimeout;
            connection.AdvertiseStarted -= clientLab.OnAdvertiseStarted;
            connection.AdvertiseFailed -= clientLab.OnAdvertiseFailed;
            connection.AdvertiseTimeout -= clientLab.OnAdvertiseTimeout;
        }

        private void SubscribeButtons()
        {
            ui.StatusBar.PermissionRequestClicked += RequestPermission;
            ui.HostPanel.CloseClicked += CloseConnection;
            ui.ClientPanel.CloseClicked += CloseConnection;
        }

        // 기기 ID 0은 호스트이므로 클라이언트 로직으로, 나머지는 호스트 로직으로 보낸다
        private void OnDeviceConnected(int deviceId)
        {
            if (deviceId == HostDeviceId)
            {
                clientLab.OnHostConnected();
            }
            else
            {
                hostLab.OnClientConnected(deviceId);
            }
        }

        private void OnDeviceReady(int deviceId)
        {
            if (deviceId == HostDeviceId)
            {
                clientLab.OnHostReady();
            }
            else
            {
                hostLab.OnClientReady(deviceId);
            }
        }

        private void OnDeviceDisconnected(int deviceId, int status)
        {
            if (deviceId == HostDeviceId)
            {
                clientLab.OnHostDisconnected(status);
            }
            else
            {
                hostLab.OnClientDisconnected(deviceId, status);
            }
        }

        private void OnDataReceived(int deviceId, byte[] data)
        {
            if (deviceId == HostDeviceId)
            {
                clientLab.OnHostDataReceived(data);
            }
            else
            {
                hostLab.OnClientDataReceived(deviceId, data);
            }
        }

        private void OnSendFailed(int deviceId, int failCount) => AddErrorLog($"송신 실패 : {deviceId} ({failCount}회)");
        private void OnSendRecovered(int deviceId) => AddLog($"송신 복구 : {deviceId}");

        // 공통 동작
        private void RequestPermission()
        {
            connection.RequestPermission();
            AddLog("권한 요청");
        }

        private void CloseConnection()
        {
            connection.Close();
            hostLab.ResetState();
            clientLab.ResetState();
            AddLog("연결 종료");
        }

        private IEnumerator RefreshBleStatusRoutine()
        {
            WaitForSecondsRealtime interval = new WaitForSecondsRealtime(StatusRefreshSeconds);

            while (true)
            {
                RefreshBleStatus();
                yield return interval;
            }
        }

        private void RefreshBleStatus()
        {
            ui.StatusBar.SetBleStatus(connection.IsBluetoothSupported(), connection.IsBluetoothEnabled(), connection.IsPermissionGranted());
        }

        // 로그
        private void AddLog(string message)
        {
            Debug.Log($"[BleLab] {message}");
            ui.LogPanel.AddLog(message);
        }

        private void AddErrorLog(string message)
        {
            Debug.LogWarning($"[BleLab] {message}");
            ui.LogPanel.AddErrorLog(message);
        }
    }
}
