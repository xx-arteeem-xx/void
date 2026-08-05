package com.voidmsg

import android.app.Application
import android.content.pm.ApplicationInfo
import com.voidmsg.core.common.SecureLog
import dagger.hilt.android.HiltAndroidApp

@HiltAndroidApp
class VoidApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        // Debug-only log sink for NON-sensitive metadata (FSM state, public onion).
        // Release builds leave the sink null → SecureLog is a no-op (07 §7.4).
        if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) {
            SecureLog.sink = SecureLog.Sink { level, tag, message ->
                android.util.Log.d("VOID/$tag", "[$level] $message")
            }
        }
    }
}
