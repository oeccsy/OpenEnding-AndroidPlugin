package com.oeccsy.openending_ble;

import android.app.Activity;
import android.content.Context;

import com.unity3d.player.UnityPlayer;

// Unity 액티비티와 컨텍스트를 꺼내는 곳
final class UnityContext {
    static Activity getActivity() {
        return UnityPlayer.currentActivity;
    }

    static Context getContext() {
        Activity activity = UnityPlayer.currentActivity;
        return activity.getApplicationContext();
    }
}
