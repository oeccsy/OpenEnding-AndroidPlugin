using System;
using Oeccsy.UiAutoBind;
using TMPro;
using UnityEngine;
using UnityEngine.UI;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 상단의 BLE 지원·켜짐·권한 상태와 권한 요청 버튼.
    /// </summary>
    public class StatusBarUI : MonoBehaviour
    {
        [SerializeField] [UiBind] private Image supportStatusDot;
        [SerializeField] [UiBind] private Image bluetoothStatusDot;
        [SerializeField] [UiBind] private Image permissionStatusDot;
        [SerializeField] [UiBind] private TextMeshProUGUI supportStatusText;
        [SerializeField] [UiBind] private TextMeshProUGUI bluetoothStatusText;
        [SerializeField] [UiBind] private TextMeshProUGUI permissionStatusText;
        [SerializeField] [UiBind] private Button permissionButton;

        public event Action PermissionRequestClicked;

        private void Awake()
        {
            permissionButton.onClick.AddListener(() => PermissionRequestClicked?.Invoke());
        }

        public void SetBleStatus(bool isSupported, bool isEnabled, bool isPermissionGranted)
        {
            PaintStatus(supportStatusDot, supportStatusText, isSupported, isSupported ? "BLE 지원" : "BLE 미지원");
            PaintStatus(bluetoothStatusDot, bluetoothStatusText, isEnabled, isEnabled ? "블루투스 켜짐" : "블루투스 꺼짐");
            PaintStatus(permissionStatusDot, permissionStatusText, isPermissionGranted, isPermissionGranted ? "권한 허용" : "권한 미허용");

            permissionButton.interactable = !isPermissionGranted;
            permissionButton.image.color = isPermissionGranted ? BleLabStyle.DisabledFill : BleLabStyle.Ink;
            permissionButton.GetComponentInChildren<TextMeshProUGUI>(true).color = isPermissionGranted ? BleLabStyle.DisabledText : Color.white;
        }

        private static void PaintStatus(Image dot, TextMeshProUGUI text, bool isOn, string label)
        {
            Color color = isOn ? BleLabStyle.On : BleLabStyle.Off;

            dot.color = color;
            text.color = color;
            text.text = label;
        }
    }
}
