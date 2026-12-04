package dev.hyper.launcher.update;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Follows an install: shows Android's confirmation and reports failures. */
public final class InstallReceiver extends BroadcastReceiver {

    interface Listener {
        void done(boolean succeeded);
    }

    /** Set while the update screen is showing. Main thread only. */
    static Listener listener;

    @SuppressWarnings("deprecation")
    @Override public void onReceive(Context c, Intent i) {
        int status = i.getIntExtra(PackageInstaller.EXTRA_STATUS,
                PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = i.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) c.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            return;
        }
        boolean succeeded = status == PackageInstaller.STATUS_SUCCESS;
        InstallHelper.disarm();
        if (listener != null) listener.done(succeeded);
        if (!succeeded && status != PackageInstaller.STATUS_FAILURE_ABORTED) {
            android.util.Log.w("HyperUpdate", "Install failed: "
                    + i.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE));
            Toast.makeText(c, "Update couldn't be installed. The current version is unchanged.",
                    Toast.LENGTH_LONG).show();
        }
    }
}
