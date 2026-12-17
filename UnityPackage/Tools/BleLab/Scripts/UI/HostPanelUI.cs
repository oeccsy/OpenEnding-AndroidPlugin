using System;
using System.Collections.Generic;
using System.Linq;
using Oeccsy.UiAutoBind;
using TMPro;
using UnityEngine;
using UnityEngine.UI;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 호스트 역할의 연결 기기, 스캔, 전송, 에코 영역.
    /// </summary>
    public class HostPanelUI : MonoBehaviour
    {
        private const int SmallDataSize = 32;
        private const int MediumDataSize = 4 * 1024;
        private const int LargeDataSize = 64 * 1024;

        [SerializeField] [UiBind] private TextMeshProUGUI deviceListText;
        [SerializeField] [UiBind] private TextMeshProUGUI hostConnectionText;
        [SerializeField] [UiBind] private Button hostCloseButton;
        [SerializeField] [UiBind] private Button hostScanStartButton;
        [SerializeField] [UiBind] private Button hostScanStopButton;
        [SerializeField] [UiBind] private Button hostSend32ByteButton;
        [SerializeField] [UiBind] private Button hostSend4KbButton;
        [SerializeField] [UiBind] private Button hostSend64KbButton;
        [SerializeField] [UiBind] private Button hostEchoButton;
        [SerializeField] [UiBind] private TextMeshProUGUI hostEchoLabel;

        public event Action CloseClicked;
        public event Action ScanStartClicked;
        public event Action ScanStopClicked;
        public event Action<int> SendClicked;
        public event Action EchoClicked;

        private void Awake()
        {
            hostCloseButton.onClick.AddListener(() => CloseClicked?.Invoke());
            hostScanStartButton.onClick.AddListener(() => ScanStartClicked?.Invoke());
            hostScanStopButton.onClick.AddListener(() => ScanStopClicked?.Invoke());
            hostSend32ByteButton.onClick.AddListener(() => SendClicked?.Invoke(SmallDataSize));
            hostSend4KbButton.onClick.AddListener(() => SendClicked?.Invoke(MediumDataSize));
            hostSend64KbButton.onClick.AddListener(() => SendClicked?.Invoke(LargeDataSize));
            hostEchoButton.onClick.AddListener(() => EchoClicked?.Invoke());
        }

        public void SetDevices(IReadOnlyDictionary<int, bool> isReadyById)
        {
            if (isReadyById.Count == 0)
            {
                deviceListText.text = $"<color=#{ColorUtility.ToHtmlStringRGB(BleLabStyle.Muted)}>연결된 기기 없음</color>";
                return;
            }

            string readyColor = ColorUtility.ToHtmlStringRGB(BleLabStyle.On);
            IEnumerable<string> entries = isReadyById.OrderBy(device => device.Key).Select(device => device.Value ? $"<color=#{readyColor}>ID {device.Key} 준비됨</color>" : $"ID {device.Key} 연결됨");

            deviceListText.text = string.Join(", ", entries);
        }

        public void SetConnection(LinkState state, int deviceCount)
        {
            BleLabStyle.PaintLinkText(hostConnectionText, state, FindConnectionLabel(state, deviceCount));
            BleLabStyle.PaintCloseButton(hostCloseButton, state == LinkState.Preparing || state == LinkState.Ready);
        }

        public void SetScanButtons(bool isScanning)
        {
            BleLabStyle.PaintStartButton(hostScanStartButton, isScanning, true, "스캔 시작", "스캔 중");
            BleLabStyle.PaintStopButton(hostScanStopButton, isScanning);
        }

        public void SetSendable(bool isSendable)
        {
            BleLabStyle.PaintSendButton(hostSend32ByteButton, isSendable);
            BleLabStyle.PaintSendButton(hostSend4KbButton, isSendable);
            BleLabStyle.PaintSendButton(hostSend64KbButton, isSendable);
        }

        public void SetEcho(bool isOn)
        {
            BleLabStyle.PaintEchoButton(hostEchoButton, hostEchoLabel, isOn);
        }

        private static string FindConnectionLabel(LinkState state, int deviceCount)
        {
            if (state == LinkState.Waiting) return "검색 중";
            if (state == LinkState.Connecting) return "연결 중";
            if (state == LinkState.Preparing) return "연결됨 · 준비 중";
            if (state == LinkState.Ready) return $"연결됨 · {deviceCount}대";

            return "연결 없음";
        }
    }
}
