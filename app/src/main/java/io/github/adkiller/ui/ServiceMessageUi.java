package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;

/** Text only, with the selected UI locale. Does not construct/show Toasts or request any operation. */
public final class ServiceMessageUi {
    private ServiceMessageUi(){}
    public static String captureReady(Context context){return AppLanguage.wrap(context).getString(R.string.service_capture_ready);}
    public static String backResult(Context context,boolean requested){
        return AppLanguage.wrap(context).getString(requested?R.string.service_back_requested:R.string.service_back_unconfirmed);
    }
}
