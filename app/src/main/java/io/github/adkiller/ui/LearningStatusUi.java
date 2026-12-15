package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;
import io.github.adkiller.core.LearningStatus;

/** Display only. No capture, arming, permission, stored diagnostic or lifetime mutation. */
public final class LearningStatusUi {
    private LearningStatusUi(){}
    public static String text(Context context,String diagnostic){return context.getString(resource(LearningStatus.forDisplay(diagnostic)));}
    public static int resource(LearningStatus state){
        if(state==null)state=LearningStatus.UNKNOWN;
        switch(state){
            case NOT_CAPTURED:return R.string.learning_status_not_captured;
            case ARM_TIMEOUT:return R.string.learning_status_arm_timeout;
            case READY:return R.string.learning_status_ready;
            case UNSUPPORTED_ARM:return R.string.learning_status_unsupported_arm;
            case DISCLOSURE_REQUIRED:return R.string.learning_status_disclosure_required;
            case APP_OR_UNLOCK_REQUIRED:return R.string.learning_status_app_or_unlock_required;
            case PREPARING:return R.string.learning_status_preparing;
            case ARMED:return R.string.learning_status_armed;
            case CONFIG_CHANGED:return R.string.learning_status_config_changed;
            case WORKER_STOPPED:return R.string.learning_status_worker_stopped;
            case WINDOW_UNREADABLE:return R.string.learning_status_window_unreadable;
            case GUARD_CHANGED:return R.string.learning_status_guard_changed;
            case CURRENT_WINDOW_UNREADABLE:return R.string.learning_status_current_window_unreadable;
            case UNSAFE_TREE:return R.string.learning_status_unsafe_tree;
            case SYSTEM_DENIED:return R.string.learning_status_system_denied;
            case SYSTEM_UNSUPPORTED:return R.string.learning_status_system_unsupported;
            case CONTEXT_CHANGED:return R.string.learning_status_context_changed;
            case WINDOW_NO_LONGER_READABLE:return R.string.learning_status_window_no_longer_readable;
            case WINDOW_REPLACED:return R.string.learning_status_window_replaced;
            case BOUNDS_CHANGED:return R.string.learning_status_bounds_changed;
            case CANDIDATE_COUNT_CHANGED:return R.string.learning_status_candidate_count_changed;
            case CANDIDATE_BOUNDS_CHANGED:return R.string.learning_status_candidate_bounds_changed;
            case CANDIDATE_IDENTITY_CHANGED:return R.string.learning_status_candidate_identity_changed;
            case CAPTURED:return R.string.learning_status_captured;
            case VALIDATION_FAILED:return R.string.learning_status_validation_failed;
            case MEMORY:return R.string.learning_status_memory;
            case SERVICE_STOPPED:return R.string.learning_status_service_stopped;
            case SCREEN_OFF:return R.string.learning_status_screen_off;
            case CLEARED:return R.string.learning_status_cleared;
            case SERVICE_INTERRUPTED:return R.string.learning_status_service_interrupted;
            case SERVICE_UNAVAILABLE:return R.string.learning_status_service_unavailable;
            case UNSUPPORTED_STATUS:return R.string.learning_status_unsupported_status;
            case NOT_INITIALIZED:return R.string.learning_status_not_initialized;
            case DIMENSION_MISMATCH:return R.string.learning_status_dimension_mismatch;
            default:return R.string.learning_status_unknown;
        }
    }
}
