using System;
using System.Collections.Generic;
using System.Linq;
using Oeccsy.Connection;
using UnityEngine;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 호스트 역할의 시험 로직. 연결 기기, 스캔, 클라이언트 전송, 에코를 다루고 HostPanelUI에 반영한다.
    /// </summary>
    public class HostLab
    {
        private readonly AndroidConnection connection;
        private readonly HostPanelUI panel;
        private readonly Action<string> log;
        private readonly Action<string> logError;

        private readonly Dictionary<int, bool> isReadyById = new Dictionary<int, bool>();
        private readonly Dictionary<(int deviceId, int sequence), float> sendTimes = new Dictionary<(int deviceId, int sequence), float>();

        private bool isScanning;
        private bool isEchoOn = true;
        private int nextSequence;

        // connection이 null이면 화면만 표시하고 버튼은 동작하지 않는다
        public HostLab(AndroidConnection connection, HostPanelUI panel, Action<string> log, Action<string> logError)
        {
            this.connection = connection;
            this.panel = panel;
            this.log = log;
            this.logError = logError;

            panel.ScanStartClicked += StartScan;
            panel.ScanStopClicked += StopScan;
            panel.SendClicked += SendToReadyClients;
            panel.EchoClicked += ToggleEcho;

            RefreshPanel();
        }

        // 연결 이벤트
        public void OnClientConnected(int deviceId)
        {
            isReadyById[deviceId] = false;
            log($"연결 : {deviceId}");
            RefreshPanel();
        }

        public void OnClientReady(int deviceId)
        {
            isReadyById[deviceId] = true;
            log($"준비 완료 : {deviceId}");
            RefreshPanel();
        }

        public void OnClientDisconnected(int deviceId, int status)
        {
            isReadyById.Remove(deviceId);
            log($"끊김 : {deviceId} (상태 {status})");
            RefreshPanel();
        }

        public void OnScanFailed(int errorCode)
        {
            isScanning = false;
            logError($"스캔 실패 : {errorCode}");
            RefreshPanel();
        }

        public void OnScanTimeout()
        {
            isScanning = false;
            log("스캔 시간 초과");
            RefreshPanel();
        }

        public void OnClientDataReceived(int deviceId, byte[] data)
        {
            if (!BleLabPayload.IsValid(data))
            {
                logError($"수신 손상 : {deviceId}, {data.Length}B");
                return;
            }

            int sequence = BleLabPayload.ReadSequence(data);

            if (BleLabPayload.IsEcho(data))
            {
                LogRoundTrip(deviceId, sequence, data.Length);
                return;
            }

            log($"수신 : {deviceId}, {data.Length}B, #{sequence}");

            if (!isEchoOn) return;

            BleLabPayload.MarkEcho(data);
            connection.SendToClient(deviceId, data);
        }

        // 연결 종료 뒤 상태를 처음으로 되돌린다
        public void ResetState()
        {
            isReadyById.Clear();
            sendTimes.Clear();
            isScanning = false;
            RefreshPanel();
        }

        // 버튼 동작
        private void StartScan()
        {
            if (connection == null) return;

            connection.StartScan();
            isScanning = true;
            log("스캔 시작");
            RefreshPanel();
        }

        private void StopScan()
        {
            if (connection == null) return;

            connection.StopScan();
            isScanning = false;
            log("스캔 중지");
            RefreshPanel();
        }

        private void SendToReadyClients(int size)
        {
            if (connection == null) return;

            int sequence = nextSequence++;
            List<int> readyIds = isReadyById.Where(device => device.Value).Select(device => device.Key).ToList();

            foreach (int deviceId in readyIds)
            {
                sendTimes[(deviceId, sequence)] = Time.realtimeSinceStartup;
                connection.SendToClient(deviceId, BleLabPayload.Create(sequence, size));
            }

            log($"전송 : {size}B → 클라이언트 {readyIds.Count}대 (#{sequence})");
        }

        private void ToggleEcho()
        {
            isEchoOn = !isEchoOn;
            log(isEchoOn ? "에코 켜짐" : "에코 꺼짐");
            RefreshPanel();
        }

        // 화면 반영
        private void RefreshPanel()
        {
            panel.SetDevices(isReadyById);
            panel.SetConnection(EvaluateLinkState(), isReadyById.Count);
            panel.SetScanButtons(isScanning);
            panel.SetSendable(isReadyById.ContainsValue(true));
            panel.SetEcho(isEchoOn);
        }

        private LinkState EvaluateLinkState()
        {
            if (isReadyById.Count > 0 && !isReadyById.ContainsValue(false)) return LinkState.Ready;
            if (isReadyById.Count > 0) return LinkState.Preparing;
            if (isScanning) return LinkState.Waiting;

            return LinkState.None;
        }

        private void LogRoundTrip(int deviceId, int sequence, int length)
        {
            if (!sendTimes.Remove((deviceId, sequence), out float sentTime))
            {
                log($"에코 수신 : {deviceId}, {length}B, #{sequence}");
                return;
            }

            float roundTripMillis = (Time.realtimeSinceStartup - sentTime) * 1000f;
            log($"에코 수신 : {deviceId}, {length}B, #{sequence}, 왕복 {roundTripMillis:F0}ms");
        }
    }
}
