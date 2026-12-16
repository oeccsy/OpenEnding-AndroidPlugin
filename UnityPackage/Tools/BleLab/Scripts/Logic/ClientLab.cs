using System;
using System.Collections.Generic;
using Oeccsy.Connection;
using UnityEngine;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 클라이언트 역할의 시험 로직. 내 ID, 광고, 호스트 전송, 에코를 다루고 ClientPanelUI에 반영한다.
    /// </summary>
    public class ClientLab
    {
        private const int MinClientId = 1;
        private const int MaxClientId = 255;

        private readonly AndroidConnection connection;
        private readonly ClientPanelUI panel;
        private readonly Action<string> log;
        private readonly Action<string> logError;

        private readonly Dictionary<int, float> sendTimes = new Dictionary<int, float>();

        private int clientId = MinClientId;
        private bool isAdvertising;
        private bool isConnected;
        private bool isReady;
        private bool isEchoOn = true;
        private int nextSequence;

        // connection이 null이면 화면만 표시하고 버튼은 동작하지 않는다
        public ClientLab(AndroidConnection connection, ClientPanelUI panel, Action<string> log, Action<string> logError)
        {
            this.connection = connection;
            this.panel = panel;
            this.log = log;
            this.logError = logError;

            panel.ClientIdChangeClicked += ChangeClientId;
            panel.AdvertiseStartClicked += StartAdvertise;
            panel.AdvertiseStopClicked += StopAdvertise;
            panel.SendClicked += SendToHost;
            panel.EchoClicked += ToggleEcho;

            RefreshPanel();
        }

        // 연결 이벤트
        public void OnHostConnected()
        {
            isConnected = true;
            isAdvertising = false;
            log("연결 : 호스트");
            RefreshPanel();
        }

        public void OnHostReady()
        {
            isReady = true;
            log("준비 완료 : 호스트");
            RefreshPanel();
        }

        public void OnHostDisconnected(int status)
        {
            isConnected = false;
            isReady = false;
            log($"끊김 : 호스트 (상태 {status})");
            RefreshPanel();
        }

        public void OnAdvertiseStarted()
        {
            isAdvertising = true;
            RefreshPanel();
        }

        public void OnAdvertiseFailed(int errorCode)
        {
            isAdvertising = false;
            logError($"광고 실패 : {errorCode}");
            RefreshPanel();
        }

        public void OnAdvertiseTimeout()
        {
            isAdvertising = false;
            log("광고 시간 초과");
            RefreshPanel();
        }

        public void OnHostDataReceived(byte[] data)
        {
            if (!BleLabPayload.IsValid(data))
            {
                logError($"수신 손상 : 호스트, {data.Length}B");
                return;
            }

            int sequence = BleLabPayload.ReadSequence(data);

            if (BleLabPayload.IsEcho(data))
            {
                LogRoundTrip(sequence, data.Length);
                return;
            }

            log($"수신 : 호스트, {data.Length}B, #{sequence}");

            if (!isEchoOn) return;

            BleLabPayload.MarkEcho(data);
            connection.SendToHost(data);
        }

        // 연결 종료 뒤 상태를 처음으로 되돌린다
        public void ResetState()
        {
            sendTimes.Clear();
            isAdvertising = false;
            isConnected = false;
            isReady = false;
            RefreshPanel();
        }

        // 버튼 동작
        private void ChangeClientId(int delta)
        {
            clientId = Mathf.Clamp(clientId + delta, MinClientId, MaxClientId);
            RefreshPanel();
        }

        private void StartAdvertise()
        {
            if (connection == null) return;

            connection.StartAdvertise(clientId);
            isAdvertising = true;
            log($"광고 시작 : {clientId}");
            RefreshPanel();
        }

        private void StopAdvertise()
        {
            if (connection == null) return;

            connection.StopAdvertise();
            isAdvertising = false;
            log("광고 중지");
            RefreshPanel();
        }

        private void SendToHost(int size)
        {
            if (connection == null) return;

            int sequence = nextSequence++;
            sendTimes[sequence] = Time.realtimeSinceStartup;
            connection.SendToHost(BleLabPayload.Create(sequence, size));
            log($"전송 : {size}B → 호스트 (#{sequence})");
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
            panel.SetClientId(clientId);
            panel.SetClientIdEditable(!isAdvertising && !isConnected);
            panel.SetConnection(EvaluateLinkState());
            panel.SetAdvertiseButtons(isAdvertising, isConnected);
            panel.SetSendable(isReady);
            panel.SetEcho(isEchoOn);
        }

        private LinkState EvaluateLinkState()
        {
            if (isReady) return LinkState.Ready;
            if (isConnected) return LinkState.Preparing;
            if (isAdvertising) return LinkState.Waiting;

            return LinkState.None;
        }

        private void LogRoundTrip(int sequence, int length)
        {
            if (!sendTimes.Remove(sequence, out float sentTime))
            {
                log($"에코 수신 : 호스트, {length}B, #{sequence}");
                return;
            }

            float roundTripMillis = (Time.realtimeSinceStartup - sentTime) * 1000f;
            log($"에코 수신 : 호스트, {length}B, #{sequence}, 왕복 {roundTripMillis:F0}ms");
        }
    }
}
