namespace Oeccsy.Connection
{
    /// <summary>
    /// 지금 플랫폼에 맞는 BLE 연결을 고른다. 플랫폼을 나누는 곳은 여기뿐이다.
    /// </summary>
    public static class BleConnection
    {
#if UNITY_ANDROID && !UNITY_EDITOR
        private static IBleConnection instance;

        // 처음 접근은 Unity 메인 스레드에서 해야 한다
        public static IBleConnection Instance => instance ??= new AndroidConnection();
#else
        // 에디터와 아직 구현이 없는 iOS는 연결할 수 없어 null을 준다
        public static IBleConnection Instance => null;
#endif
    }
}
