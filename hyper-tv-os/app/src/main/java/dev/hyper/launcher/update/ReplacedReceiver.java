package dev.hyper.launcher.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Runs in the new version once it has replaced the old one. */
public final class ReplacedReceiver extends BroadcastReceiver {
    @Override public void onReceive(Context c, Intent i) {
        if (Intent.ACTION_MY_PACKAGE_REPLACED.equals(i.getAction())) Updates.returnHome(c);
    }
}
