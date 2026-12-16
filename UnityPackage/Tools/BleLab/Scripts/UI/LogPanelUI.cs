using System;
using System.Collections.Generic;
using Oeccsy.UiAutoBind;
using TMPro;
using UnityEngine;
using UnityEngine.UI;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// 시각이 붙은 로그를 최근 줄 수만큼 보여 주는 영역.
    /// </summary>
    public class LogPanelUI : MonoBehaviour
    {
        private const int MaxLines = 40;

        [SerializeField] [UiBind] private ScrollRect logScroll;
        [SerializeField] [UiBind] private TextMeshProUGUI logText;

        private readonly Queue<string> lines = new Queue<string>();

        private void Awake()
        {
            logText.text = string.Empty;
        }

        public void AddLog(string message)
        {
            AppendLine(message);
        }

        public void AddErrorLog(string message)
        {
            AppendLine($"<color=#{ColorUtility.ToHtmlStringRGB(BleLabStyle.LogError)}>{message}</color>");
        }

        private void AppendLine(string body)
        {
            string time = $"<color=#{ColorUtility.ToHtmlStringRGB(BleLabStyle.LogTime)}>{DateTime.Now:HH:mm:ss.fff}</color>";
            lines.Enqueue($"{time}  {body}");

            while (lines.Count > MaxLines)
            {
                lines.Dequeue();
            }

            logText.text = string.Join("\n", lines);

            // 새 줄의 높이를 반영한 뒤 맨 아래로 내린다
            Canvas.ForceUpdateCanvases();
            logScroll.verticalNormalizedPosition = 0f;
        }
    }
}
