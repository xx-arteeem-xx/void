package com.voidmsg.android;

import android.content.*;

public final class Boot extends BroadcastReceiver {
  @Override
  public void onReceive(Context c, Intent i) {
    if (Intent.ACTION_BOOT_COMPLETED.equals(i.getAction())
        && c.getSharedPreferences("ui", 0).getBoolean("registered", false))
      c.startForegroundService(new Intent(c, LinkService.class));
  }
}
