using System;
using Oeccsy.UiAutoBind;
using TMPro;
using UnityEngine;
using UnityEngine.UI;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 호스트·클라이언트 역할 탭.
    /// </summary>
    public class RoleTabsUI : MonoBehaviour
    {
        [SerializeField] [UiBind] private Button hostTabButton;
        [SerializeField] [UiBind] private Button clientTabButton;
        [SerializeField] [UiBind] private TextMeshProUGUI hostTabLabel;
        [SerializeField] [UiBind] private TextMeshProUGUI clientTabLabel;

        public event Action<BleLabRole> RoleSelected;

        private void Awake()
        {
            hostTabButton.onClick.AddListener(() => Select(BleLabRole.Host));
            clientTabButton.onClick.AddListener(() => Select(BleLabRole.Client));
        }

        public void Select(BleLabRole role)
        {
            PaintTab(hostTabButton, hostTabLabel, role == BleLabRole.Host);
            PaintTab(clientTabButton, clientTabLabel, role == BleLabRole.Client);

            RoleSelected?.Invoke(role);
        }

        private static void PaintTab(Button button, TextMeshProUGUI label, bool isSelected)
        {
            button.image.color = isSelected ? BleLabStyle.Ink : BleLabStyle.Clear;
            label.color = isSelected ? Color.white : BleLabStyle.Muted;
        }
    }
}
