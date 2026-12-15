package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;
import io.github.adkiller.core.EngineStatus;

/** Display adapter only. Does not write stored/IPC status, start engines or grant authorization. */
public final class EngineStatusUi {
    private EngineStatusUi(){}
    public static String text(Context context,String diagnostic){
        return context.getString(resource(EngineStatus.forDisplay(diagnostic)));
    }
    public static int resource(EngineStatus state){
        if(state==null)state=EngineStatus.UNKNOWN;
        switch(state){
            case NOT_STARTED: return R.string.engine_status_not_started;
            case SELECTED: return R.string.engine_status_selected;
            case MANUAL_START: return R.string.engine_status_manual_start;
            case CONNECTING: return R.string.engine_status_connecting;
            case RUNNING: return R.string.engine_status_running;
            case INCOMPATIBLE: return R.string.engine_status_incompatible;
            case BACK_FAILED: return R.string.engine_status_back_failed;
            case TIMEOUT: return R.string.engine_status_timeout;
            case BINDER_DEAD: return R.string.engine_status_binder_dead;
            case PERMISSION_LOST: return R.string.engine_status_permission_lost;
            case PROCESS_EXITED: return R.string.engine_status_process_exited;
            case CONNECTION_FAILED: return R.string.engine_status_connection_failed;
            case DISCONNECTED: return R.string.engine_status_disconnected;
            case PRIMARY_USER_ONLY: return R.string.engine_status_primary_user_only;
            case UNAVAILABLE: return R.string.engine_status_unavailable;
            case CONFIGURATION_FAILED: return R.string.engine_status_configuration_failed;
            case BIND_FAILED: return R.string.engine_status_bind_failed;
            case RELEASED: return R.string.engine_status_released;
            case UNKNOWN: return R.string.engine_status_unknown;
            default: return R.string.engine_status_unknown;
        }
    }
}
