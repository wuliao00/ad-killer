package io.github.adkiller.ui;

import android.content.Context;
import io.github.adkiller.R;
import io.github.adkiller.core.HistoryLog;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/** Read-only presentation. Package identifiers and recorded times are data, never translated rules. */
public final class HistoryUi {
    private HistoryUi(){}
    public static String text(Context context,HistoryLog.Result history){
        if(history==null || !history.readable)return context.getString(R.string.history_unreadable);
        if(history.entries.isEmpty())return context.getString(R.string.history_empty);
        Locale locale=context.getResources().getConfiguration().getLocales().get(0);
        DateFormat time=DateFormat.getDateTimeInstance(DateFormat.SHORT,DateFormat.MEDIUM,locale);
        StringBuilder result=new StringBuilder(context.getString(R.string.history_verification_hint));
        for(HistoryLog.Entry entry:history.entries){
            result.append("\n\n").append(context.getString(R.string.history_entry,
                    time.format(new Date(entry.time)),context.getString(resource(entry.outcome)),entry.packageName));
        }
        return result.toString();
    }
    public static int resource(HistoryLog.Outcome outcome){
        if(outcome==null)return R.string.history_outcome_unknown;
        switch(outcome){
            case CONFIRMED: return R.string.history_outcome_confirmed;
            case UNCONFIRMED: return R.string.history_outcome_unconfirmed;
            case LEGACY_ACCEPTED: return R.string.history_outcome_legacy_accepted;
            case LEGACY_REJECTED: return R.string.history_outcome_legacy_rejected;
            default: return R.string.history_outcome_unknown;
        }
    }
}
