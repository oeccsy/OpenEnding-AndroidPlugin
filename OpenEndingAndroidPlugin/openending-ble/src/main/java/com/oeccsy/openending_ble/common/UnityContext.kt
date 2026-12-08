package com.oeccsy.openending_ble.common

import android.app.Activity
import android.content.Context
import com.unity3d.player.UnityPlayer

// Unity 액티비티와 컨텍스트를 꺼내는 곳
internal object UnityContext {
    val activity: Activity
        get() = UnityPlayer.currentActivity

    val context: Context
        get() = activity.applicationContext
}
