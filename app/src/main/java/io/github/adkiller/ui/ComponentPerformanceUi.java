package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;
import io.github.adkiller.core.ComponentPerformanceWindow;
import io.github.adkiller.core.RoiComponents;
import java.text.NumberFormat;

/** Display-only anonymous metrics. Never changes a worker, deadline, rule, permission or engine. */
public final class ComponentPerformanceUi {
    private ComponentPerformanceUi(){}
    public static String text(Context context,ComponentPerformanceWindow.Snapshot snapshot){
        NumberFormat number=NumberFormat.getNumberInstance(context.getResources().getConfiguration().getLocales().get(0));
        number.setGroupingUsed(false);number.setMinimumFractionDigits(0);number.setMaximumFractionDigits(2);
        StringBuilder text=new StringBuilder(context.getString(R.string.component_metrics_notice));
        text.append("\n\n").append(context.getString(R.string.component_metrics_counts,snapshot.all.samples,
                snapshot.callbackEligible,snapshot.all.samples-snapshot.callbackEligible));
        append(text,context,number,R.string.component_metrics_all,snapshot.all);
        append(text,context,number,R.string.component_metrics_complete,snapshot.complete);
        append(text,context,number,R.string.component_metrics_incomplete,snapshot.incomplete);
        text.append("\n\n").append(context.getString(R.string.component_metrics_outcomes));
        for(RoiComponents.Failure failure:RoiComponents.Failure.values())
            text.append("\n").append(context.getString(R.string.component_metrics_outcome_count,context.getString(resource(failure)),snapshot.outcomes.get(failure)));
        text.append("\n").append(context.getString(R.string.component_metrics_outcome_count,context.getString(R.string.component_metrics_unavailable),snapshot.unavailable));
        return text.toString();
    }
    private static void append(StringBuilder text,Context context,NumberFormat number,int label,ComponentPerformanceWindow.Summary summary){
        text.append("\n\n").append(context.getString(R.string.component_metrics_summary,context.getString(label),summary.samples,
                summary.wallSamples,summary.cpuSamples,format(context,number,summary.wallP50Ms),format(context,number,summary.wallP95Ms),
                format(context,number,summary.cpuP50Ms),format(context,number,summary.cpuP95Ms)));
    }
    private static String format(Context context,NumberFormat number,Double value){
        return value==null?context.getString(R.string.component_metrics_unknown):number.format(value);
    }
    public static int resource(RoiComponents.Failure failure){
        if(failure==null)return R.string.component_metrics_unavailable;
        switch(failure){
            case NONE:return R.string.component_metrics_none;
            case READ:return R.string.component_metrics_read;
            case OPERATIONS:return R.string.component_metrics_operations;
            case TIME:return R.string.component_metrics_time;
            case CLOCK:return R.string.component_metrics_clock;
            case INTERRUPTED:return R.string.component_metrics_interrupted;
            case CAPACITY:return R.string.component_metrics_capacity;
            default:return R.string.component_metrics_unavailable;
        }
    }
}
