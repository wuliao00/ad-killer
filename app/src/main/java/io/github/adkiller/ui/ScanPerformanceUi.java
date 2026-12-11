package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;
import io.github.adkiller.core.PerformanceWindow;
import java.text.NumberFormat;

/** Pure presentation of detached anonymous summaries. No engine, clock, IPC, store or clear calls. */
public final class ScanPerformanceUi {
    private ScanPerformanceUi(){}
    public static String text(Context context,PerformanceWindow.Snapshot ordinary,PerformanceWindow.Snapshot privileged){
        NumberFormat integer=NumberFormat.getIntegerInstance(context.getResources().getConfiguration().getLocales().get(0));
        integer.setGroupingUsed(false);
        NumberFormat decimal=NumberFormat.getNumberInstance(context.getResources().getConfiguration().getLocales().get(0));
        decimal.setGroupingUsed(false);decimal.setMinimumFractionDigits(0);decimal.setMaximumFractionDigits(2);
        StringBuilder text=new StringBuilder(context.getString(R.string.scan_metrics_notice));
        append(text,context,integer,decimal,R.string.scan_metrics_ordinary,ordinary);
        append(text,context,integer,decimal,R.string.scan_metrics_privileged,privileged);
        return text.toString();
    }
    private static void append(StringBuilder text,Context context,NumberFormat integer,NumberFormat decimal,int label,PerformanceWindow.Snapshot snapshot){
        text.append("\n\n").append(context.getString(label));
        // An unavailable snapshot must not impersonate an empty window or a live service.
        if(snapshot==null){text.append("\n").append(context.getString(R.string.scan_metrics_unavailable));return;}
        text.append("\n").append(context.getString(R.string.scan_metrics_samples,integer.format(snapshot.samples),integer.format(PerformanceWindow.CAPACITY)));
        text.append("\n").append(context.getString(R.string.scan_metrics_counters,integer.format(snapshot.nodesObserved),integer.format(snapshot.queries),integer.format(snapshot.memoHits)));
        text.append("\n").append(context.getString(R.string.scan_metrics_events,integer.format(snapshot.eventCountAtLastPass),integer.format(snapshot.rejectedAtLastPass)));
        for(PerformanceWindow.Path path:snapshot.paths){
            text.append("\n\n").append(context.getString(R.string.scan_metrics_path,integer.format(path.tier),integer.format(path.samples),
                    duration(context,decimal,path.wallP50Ms),duration(context,decimal,path.wallP95Ms),
                    duration(context,decimal,path.cpuP50Ms),duration(context,decimal,path.cpuP95Ms)));
        }
        text.append("\n").append(context.getString(R.string.scan_metrics_not_measured));
    }
    private static String duration(Context context,NumberFormat number,Double value){
        return value==null?context.getString(R.string.scan_metrics_unknown):number.format(value);
    }
}
