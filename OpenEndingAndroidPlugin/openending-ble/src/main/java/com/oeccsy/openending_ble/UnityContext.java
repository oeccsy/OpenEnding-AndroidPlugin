package com.oeccsy.openending_ble;

import android.app.Activity;
import android.content.Context;

import com.unity3d.player.UnityPlayer;

// Unity 액티비티와 컨텍스트를 꺼내는 곳
public final class UnityContext {
    // static 메서드만 쓰므로 객체를 만들지 않는다
    private UnityContext() {
    }

    public static Activity getActivity() {
        return UnityPlayer.currentActivity;
    }

    public static Context getContext() {
        Activity activity = UnityPlayer.currentActivity;
        return activity.getApplicationContext();
    }
}
