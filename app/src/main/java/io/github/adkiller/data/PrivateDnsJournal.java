package io.github.adkiller.data;

import android.content.Context;
import android.content.SharedPreferences;
import io.github.adkiller.core.PrivateDnsRecovery;

/** Separate private write-ahead record: not in Config, exports, histories, or the ordinary reset. */
public final class PrivateDnsJournal implements PrivateDnsRecovery.Journal {
    private final SharedPreferences prefs;
    public PrivateDnsJournal(Context context){prefs=context.getSharedPreferences("private_dns_recovery",Context.MODE_PRIVATE);}
    public boolean exists(){return prefs.contains("record");}
    @Override public String read(){return prefs.getString("record",null);}
    @Override public boolean write(String value){return prefs.edit().putString("record",value).commit();}
    @Override public boolean clear(){return prefs.edit().remove("record").commit();}
}
