using System;
using Oeccsy.UiAutoBind;
using TMPro;
using UnityEngine;
using UnityEngine.UI;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 클라이언트 역할의 내 ID, 광고, 전송, 에코 영역.
    /// </summary>
    public class ClientPanelUI : MonoBehaviour
    {
        private const int SmallDataSize = 32;
        private const int MediumDataSize = 4 * 1024;
        private const int LargeDataSize = 64 * 1024;

        [SerializeField] [UiBind] private Button clientIdMinusButton;
        [SerializeField] [UiBind] private Button clientIdPlusButton;
        [SerializeField] [UiBind] private TextMeshProUGUI clientIdText;
        [SerializeField] [UiBind] private TextMeshProUGUI clientConnectionText;
        [SerializeField] [UiBind] private Button clientCloseButton;
        [SerializeField] [UiBind] private Button clientAdvertiseStartButton;
        [SerializeField] [UiBind] private Button clientAdvertiseStopButton;
        [SerializeField] [UiBind] private Button clientSend32ByteButton;
        [SerializeField] [UiBind] private Button clientSend4KbButton;
        [SerializeField] [UiBind] private Button clientSend64KbButton;
        [SerializeField] [UiBind] private Button clientEchoButton;
        [SerializeField] [UiBind] private TextMeshProUGUI clientEchoLabel;

        public event Action CloseClicked;
        public event Action AdvertiseStartClicked;
        public event Action AdvertiseStopClicked;
        public event Action<int> ClientIdChangeClicked;
        public event Action<int> SendClicked;
        public event Action EchoClicked;

        private void Awake()
        {
            clientIdMinusButton.onClick.AddListener(() => ClientIdChangeClicked?.Invoke(-1));
            clientIdPlusButton.onClick.AddListener(() => ClientIdChangeClicked?.Invoke(1));
            clientCloseButton.onClick.AddListener(() => CloseClicked?.Invoke());
            clientAdvertiseStartButton.onClick.AddListener(() => AdvertiseStartClicked?.Invoke());
            clientAdvertiseStopButton.onClick.AddListener(() => AdvertiseStopClicked?.Invoke());
            clientSend32ByteButton.onClick.AddListener(() => SendClicked?.Invoke(SmallDataSize));
            clientSend4KbButton.onClick.AddListener(() => SendClicked?.Invoke(MediumDataSize));
            clientSend64KbButton.onClick.AddListener(() => SendClicked?.Invoke(LargeDataSize));
            clientEchoButton.onClick.AddListener(() => EchoClicked?.Invoke());
        }

        public void SetClientId(int id)
        {
            clientIdText.text = id.ToString();
        }

        public void SetClientIdEditable(bool isEditable)
        {
            clientIdMinusButton.interactable = isEditable;
            clientIdPlusButton.interactable = isEditable;
            clientIdMinusButton.image.color = isEditable ? BleLabStyle.Secondary : BleLabStyle.DisabledFill;
            clientIdPlusButton.image.color = isEditable ? BleLabStyle.Secondary : BleLabStyle.DisabledFill;
        }

        public void SetConnection(LinkState state)
        {
            BleLabStyle.PaintLinkText(clientConnectionText, state, FindConnectionLabel(state));
            BleLabStyle.PaintCloseButton(clientCloseButton, state == LinkState.Preparing || state == LinkState.Ready);
        }

        public void SetAdvertiseButtons(bool isAdvertising, bool isConnected)
        {
            BleLabStyle.PaintStartButton(clientAdvertiseStartButton, isAdvertising, !isConnected, "광고 시작", "광고 중");
            BleLabStyle.PaintStopButton(clientAdvertiseStopButton, isAdvertising);
        }

        public void SetSendable(bool isSendable)
        {
            BleLabStyle.PaintSendButton(clientSend32ByteButton, isSendable);
            BleLabStyle.PaintSendButton(clientSend4KbButton, isSendable);
            BleLabStyle.PaintSendButton(clientSend64KbButton, isSendable);
        }

        public void SetEcho(bool isOn)
        {
            BleLabStyle.PaintEchoButton(clientEchoButton, clientEchoLabel, isOn);
        }

        private static string FindConnectionLabel(LinkState state)
        {
            if (state == LinkState.Waiting) return "연결 대기";
            if (state == LinkState.Connecting) return "연결 중";
            if (state == LinkState.Preparing) return "연결됨 · 준비 중";
            if (state == LinkState.Ready) return "연결됨";

            return "연결 없음";
        }
    }
}
