package com.hansara.thumbshare;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;

/**
 * Dedicated Activity for ACTION_VIEW (Open With) intents so it can be enabled/disabled
 * independently via PackageManager.setComponentEnabledSetting without affecting
 * ChooserActivity (Share menu) or its system defaults.
 */
public class OpenWithActivity extends Activity {
    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        Intent src = getIntent();
        if (src == null) {
            finish();
            return;
        }
        Prefs prefs = new Prefs(this);
        if (!prefs.isOpenWithEnabled()) {
            IntentForwarder.forwardToSystemChooser(this, src, null);
            finish();
            overridePendingTransition(0, 0);
            return;
        }
        Intent forward = new Intent(src);
        forward.setClass(this, ChooserActivity.class);
        forward.addFlags(Intent.FLAG_ACTIVITY_FORWARD_RESULT);
        startActivity(forward);
        finish();
        overridePendingTransition(0, 0);
    }
}
