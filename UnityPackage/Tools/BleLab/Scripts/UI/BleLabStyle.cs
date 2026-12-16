using TMPro;
using UnityEngine;
using UnityEngine.UI;

namespace Oeccsy.BleLab
{
    /// <summary>
    /// BleLab 화면의 색과 버튼 상태별 모양을 모아 두는 곳.
    /// </summary>
    internal static class BleLabStyle
    {
        public static readonly Color Ink = new Color32(0x25, 0x30, 0x27, 0xFF);
        public static readonly Color Muted = new Color32(0x5C, 0x68, 0x59, 0xFF);
        public static readonly Color On = new Color32(0x3E, 0x65, 0x40, 0xFF);
        public static readonly Color OnFill = new Color32(0xE5, 0xED, 0xDB, 0xFF);
        public static readonly Color Off = new Color32(0x99, 0x4A, 0x3D, 0xFF);
        public static readonly Color Connecting = new Color32(0x80, 0x5C, 0x27, 0xFF);
        public static readonly Color Primary = new Color32(0xD7, 0xEE, 0xA5, 0xFF);
        public static readonly Color Secondary = new Color32(0xE8, 0xEC, 0xE4, 0xFF);
        public static readonly Color Outline =new Color32(0x87, 0x91, 0x7E, 0xFF);
        public static readonly Color CloseOutline = new Color32(0xA9, 0xB3, 0x9F, 0xFF);
        public static readonly Color DisabledFill = new Color32(0xEA, 0xEE, 0xE6, 0xFF);
        public static readonly Color DisabledText = new Color32(0x7B, 0x87, 0x74, 0xFF);
        public static readonly Color DisabledOutline = new Color32(0xD4, 0xDC, 0xCD, 0xFF);
        public static readonly Color LogTime = new Color32(0xA7, 0xB3, 0xA0, 0xFF);
        public static readonly Color LogError = new Color32(0xFF, 0xB8, 0xA4, 0xFF);
        public static readonly Color Clear = new Color(1f, 1f, 1f, 0f);

        public static void PaintStartButton(Button button, bool isRunning, bool isEnabled, string idleLabel, string runningLabel)
        {
            button.interactable = !isRunning && isEnabled;

            if (isRunning)
            {
                PaintButton(button, OnFill, On, runningLabel);
                return;
            }

            if (!isEnabled)
            {
                PaintButton(button, DisabledFill, DisabledText, idleLabel);
                return;
            }

            PaintButton(button, Ink, Color.white, idleLabel);
        }

        public static void PaintStopButton(Button button, bool isEnabled)
        {
            button.interactable = isEnabled;
            PaintOutline(button, isEnabled ? Outline : DisabledOutline, isEnabled ? Ink : DisabledText);
        }

        public static void PaintCloseButton(Button button, bool isEnabled)
        {
            button.interactable = isEnabled;
            PaintOutline(button, isEnabled ? CloseOutline : DisabledOutline, isEnabled ? Ink : DisabledText);
        }

        public static void PaintSendButton(Button button, bool isEnabled)
        {
            button.interactable = isEnabled;
            button.image.color = isEnabled ? Primary : DisabledFill;
            FindLabel(button).color = isEnabled ? Ink : DisabledText;
        }

        public static void PaintEchoButton(Button button, TextMeshProUGUI label, bool isOn)
        {
            button.image.color = isOn ? OnFill : Clear;
            PaintOutline(button, isOn ? On : Outline, isOn ? On : Ink);
            label.text = isOn ? "✓ 에코" : "− 에코";
        }

        public static void PaintLinkText(TextMeshProUGUI text, LinkState state, string label)
        {
            text.text = label;
            text.color = FindLinkColor(state);
        }

        private static Color FindLinkColor(LinkState state)
        {
            if (state == LinkState.Connecting) return Connecting;
            if (state == LinkState.Preparing) return On;
            if (state == LinkState.Ready) return On;

            return Muted;
        }

        private static void PaintButton(Button button, Color fill, Color text, string label)
        {
            button.image.color = fill;

            TextMeshProUGUI labelText = FindLabel(button);
            labelText.color = text;
            labelText.text = label;
        }

        private static void PaintOutline(Button button, Color outline, Color text)
        {
            // 테두리는 버튼 자식의 Image, 첫 번째는 버튼 자신의 Image
            Image[] images = button.GetComponentsInChildren<Image>(true);
            images[1].color = outline;
            FindLabel(button).color = text;
        }

        private static TextMeshProUGUI FindLabel(Button button) => button.GetComponentInChildren<TextMeshProUGUI>(true);
    }
}
