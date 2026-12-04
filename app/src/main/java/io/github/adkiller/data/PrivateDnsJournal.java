package io.github.adkiller.data;

import android.content.Context;
import android.content.SharedPreferences;
import io.github.adkiller.core.PrivateDnsRecovery;

/** Separate private write-ahead record: not in Config, exports, histories, or the ordinary reset. */
public final class PrivateDnsJournal implements PrivateDnsRecovery.Journal {
    private final SharedPreferences prefs;
    public PrivateDnsJournal(Context context){prefs=context.getSharedPreferences("private_dns_recovery",Context.MODE_PRIVATE);}
    public boolean exists(){return prefs.contains("record");}
    @Override public String read(){
        Object record=prefs.getAll().get("record");
        // A malformed existing value must still block writes, not masquerade as an absent backup.
        return record==null?null:record instanceof String?(String)record:"{}";
    }
    @Override public boolean write(String value){return prefs.edit().putString("record",value).commit();}
    @Override public boolean clear(){return prefs.edit().remove("record").commit();}
}
