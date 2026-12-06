package com.infobus.live;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/** Foreground trampoline: opens Android's installer for a downloaded update (apps may not start activities from the background). */
public final class InstallActivity extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        UpdateInstall.consumed(this);   // tapped the notification, or opened by showInstaller(): nothing left to show later
        String name = getIntent().getStringExtra("name");
        if (name != null) {
            Intent install = new Intent(Intent.ACTION_VIEW)
                    .setDataAndType(UpdateInstall.uriFor(name), "application/vnd.android.package-archive")
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
            try { startActivity(install); } catch (Exception ignore) {}
        }
        finish();
    }
}
