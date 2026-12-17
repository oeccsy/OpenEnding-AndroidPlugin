using Oeccsy.UiAutoBind;
using UnityEngine;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// BleLab 화면의 다섯 영역을 묶고, SafeArea와 역할 탭에 따른 패널 전환을 맡는 클래스.
    /// </summary>
    public class BleLabUI : MonoBehaviour
    {
        [SerializeField] [UiBind] private RectTransform safeArea;
        [SerializeField] [UiBind] private StatusBarUI statusBar;
        [SerializeField] [UiBind] private LogPanelUI logPanel;
        [SerializeField] [UiBind] private RoleTabsUI roleTabs;
        [SerializeField] [UiBind] private HostPanelUI hostPanel;
        [SerializeField] [UiBind] private ClientPanelUI clientPanel;

        public StatusBarUI StatusBar => statusBar;
        public LogPanelUI LogPanel => logPanel;
        public RoleTabsUI RoleTabs => roleTabs;
        public HostPanelUI HostPanel => hostPanel;
        public ClientPanelUI ClientPanel => clientPanel;

        private void Awake()
        {
            ApplySafeArea();

            roleTabs.RoleSelected += ShowRolePanel;
            roleTabs.Select(BleLabRole.Host);
        }

        private void OnDestroy()
        {
            roleTabs.RoleSelected -= ShowRolePanel;
        }

        private void ShowRolePanel(BleLabRole role)
        {
            hostPanel.gameObject.SetActive(role == BleLabRole.Host);
            clientPanel.gameObject.SetActive(role == BleLabRole.Client);
        }

        // 노치와 제스처 바를 뺀 영역에 맞춘다
        private void ApplySafeArea()
        {
            Rect area = Screen.safeArea;
            Vector2 screenSize = new Vector2(Screen.width, Screen.height);

            safeArea.anchorMin = area.min / screenSize;
            safeArea.anchorMax = area.max / screenSize;
            safeArea.offsetMin = Vector2.zero;
            safeArea.offsetMax = Vector2.zero;
        }
    }
}
