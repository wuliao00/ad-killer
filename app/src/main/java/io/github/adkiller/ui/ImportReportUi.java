package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;
import io.github.adkiller.core.ImportReportDisplay;
import java.util.Map;

/** Text-only presentation. No import, persistence, permissions, rule matching or execution. */
public final class ImportReportUi {
    private ImportReportUi(){}
    public static String text(Context context,ImportReportDisplay.Result report){
        if(report==null || report.state==ImportReportDisplay.State.UNREADABLE)return context.getString(R.string.report_unreadable);
        if(report.state==ImportReportDisplay.State.ABSENT)return context.getString(R.string.tools_no_report);
        StringBuilder result=new StringBuilder(context.getString(R.string.report_notice));
        result.append("\n\n").append(context.getString(R.string.report_source,
                report.sourceName.isEmpty()?context.getString(R.string.report_source_unspecified):report.sourceName,report.sourceVersion));
        result.append("\n").append(context.getString(R.string.report_format,context.getString(formatResource(report.format))));
        result.append("\n").append(context.getString(R.string.report_filter,context.getString(filterResource(report.filter))));
        result.append("\n\n").append(context.getString(R.string.report_counts,report.apps,report.groups,report.considered,report.converted,report.skipped));
        result.append("\n\n").append(context.getString(R.string.report_reasons));
        if(report.reasons.isEmpty())result.append("\n").append(context.getString(R.string.report_no_reasons));
        for(Map.Entry<ImportReportDisplay.Reason,Integer> entry:report.reasons.entrySet())
            result.append("\n").append(context.getString(R.string.report_count,context.getString(reasonResource(entry.getKey())),entry.getValue()));
        if(!report.packages.isEmpty()){
            result.append("\n\n").append(context.getString(R.string.report_packages));
            for(Map.Entry<String,Integer> entry:report.packages.entrySet())
                result.append("\n").append(context.getString(R.string.report_count,entry.getKey(),entry.getValue()));
        }
        return result.toString();
    }
    public static int reasonResource(ImportReportDisplay.Reason reason){
        if(reason==null)return R.string.report_reason_unknown;
        switch(reason){
            case GLOBAL:return R.string.report_reason_global;
            case PACKAGE:return R.string.report_reason_package;
            case NOT_LAUNCHABLE:return R.string.report_reason_not_launchable;
            case FIELDS:return R.string.report_reason_fields;
            case SCHEDULING:return R.string.report_reason_scheduling;
            case ACTION:return R.string.report_reason_action;
            case COMPOUND:return R.string.report_reason_compound;
            case CAPACITY:return R.string.report_reason_capacity;
            case SELECTOR:return R.string.report_reason_selector;
            case SHARING:return R.string.report_reason_sharing;
            case LTT_HASH:return R.string.report_reason_ltt_hash;
            case LTT_SETTINGS:return R.string.report_reason_ltt_settings;
            case LTT_POPUP:return R.string.report_reason_ltt_popup;
            case LTT_LITERAL:return R.string.report_reason_ltt_literal;
            default:return R.string.report_reason_unknown;
        }
    }
    public static int formatResource(ImportReportDisplay.Format format){
        if(format==null)return R.string.report_unknown;
        switch(format){
            case NATIVE:return R.string.report_format_native;
            case LTT:return R.string.report_format_ltt;
            case GKD_LEGACY:return R.string.report_format_gkd_legacy;
            case GKD_REFERENCE:return R.string.report_format_gkd_reference;
            default:return R.string.report_unknown;
        }
    }
    public static int filterResource(ImportReportDisplay.Filter filter){
        if(filter==null)return R.string.report_unknown;
        switch(filter){
            case ALL_STATIC:return R.string.report_filter_all;
            case LAUNCHABLE:return R.string.report_filter_launchable;
            default:return R.string.report_unknown;
        }
    }
}
