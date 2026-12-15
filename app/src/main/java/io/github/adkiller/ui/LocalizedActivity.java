package io.github.adkiller.ui;

import android.app.Activity;
import android.content.Context;

/** On API26–32 only Activities receive a local resource context; no process-global locale mutation. */
public abstract class LocalizedActivity extends Activity {
    @Override protected void attachBaseContext(Context base){super.attachBaseContext(AppLanguage.wrap(base));}
}
