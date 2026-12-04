package io.github.adkiller.ui;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import io.github.adkiller.core.ExternalControl;
import io.github.adkiller.data.Store;

/** Public Activity-only automation API. No extras or URIs are read, and no sensitive results returned. */
public final class ControlActivity extends LocalizedActivity {
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        setResult(RESULT_CANCELED);
        if (state != null) { finish(); return; }
        ExternalControl.Request request = ExternalControl.parse(getIntent().getAction(), getIntent().getData() != null);
        if (request == ExternalControl.Request.PAUSE) {
            new Store(this).setMaster(false);
            setResult(RESULT_OK);
        } else if (request == ExternalControl.Request.OPEN) {
            // A new, explicit Intent prevents arbitrary extras/flags from being forwarded into app controls.
            startActivity(new Intent(this, MainActivity.class));
            setResult(RESULT_OK);
        }
        finish();
    }
}
