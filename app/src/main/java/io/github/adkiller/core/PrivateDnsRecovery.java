package io.github.adkiller.core;

import org.json.*;

/** App-side write-ahead recovery record. Kept outside rule exports/reset and never auto-applied. */
public final class PrivateDnsRecovery {
    public final PrivateDnsState before,target;
    public PrivateDnsRecovery(PrivateDnsState before,PrivateDnsState target){
        if(before==null || target==null || !"hostname".equals(target.mode) || !PrivateDnsState.validHost(target.host))
            throw new IllegalArgumentException("Invalid DNS recovery target");
        this.before=before;this.target=target;
    }
    public boolean owns(PrivateDnsState current){return before.equals(current) || target.equals(current)
            || before.intermediate(target).equals(current) || target.intermediate(before).equals(current);}
    public String encode()throws JSONException{return new JSONObject().put("version",1).put("before",before.json()).put("target",target.json()).toString();}
    public static PrivateDnsRecovery parse(String text)throws JSONException{
        if(text==null || text.length()>4096)throw new IllegalArgumentException("DNS recovery record too large");
        JSONObject j=new JSONObject(text);
        if(j.length()!=3 || !GkdSpec.keys(j,"version","before","target") || !Integer.valueOf(1).equals(j.get("version")))
            throw new IllegalArgumentException("Unknown DNS recovery version");
        return new PrivateDnsRecovery(PrivateDnsState.parse(j.getJSONObject("before").toString()),PrivateDnsState.parse(j.getJSONObject("target").toString()));
    }
    public interface Journal {
        String read();
        boolean write(String value);
        boolean clear();
    }
    public interface Remote {
        PrivateDnsState read()throws Exception;
        PrivateDnsTransaction.Result change(PrivateDnsState expected,PrivateDnsState target)throws Exception;
    }
    public static synchronized PrivateDnsTransaction.Result apply(Journal journal,Remote remote,PrivateDnsState displayed,String host)throws Exception{
        if(journal.read()!=null)throw new IllegalStateException("Restore the saved DNS settings first");
        PrivateDnsState target=PrivateDnsState.enabled(host),current=remote.read();
        if(!current.equals(displayed))return new PrivateDnsTransaction.Result(PrivateDnsTransaction.Status.CONFLICT,current);
        if(current.equals(target))return new PrivateDnsTransaction.Result(PrivateDnsTransaction.Status.UNCHANGED,current);
        PrivateDnsRecovery record=new PrivateDnsRecovery(current,target);
        // Durable commit MUST succeed before the first privileged write. Transport failures keep this record.
        if(!journal.write(record.encode()))throw new IllegalStateException("Cannot save DNS recovery record; no settings changed");
        PrivateDnsTransaction.Result result=remote.change(current,target);
        if(current.equals(result.actual) && !journal.clear())throw new IllegalStateException("Settings unchanged, but recovery record could not be cleared");
        return result;
    }
    /** Explicit abandonment only: no system write, never called by reset/reconnect or automatically on conflict. */
    public static synchronized boolean forget(Journal journal,Remote remote,String expectedRecord,PrivateDnsState displayed)throws Exception{
        if(expectedRecord==null || !expectedRecord.equals(journal.read()) || !remote.read().equals(displayed))return false;
        return journal.clear();
    }
    public static synchronized PrivateDnsTransaction.Result restore(Journal journal,Remote remote,PrivateDnsState displayed)throws Exception{
        PrivateDnsRecovery record=parse(journal.read());
        PrivateDnsState current=remote.read();
        if(!current.equals(displayed) || !record.owns(current))return new PrivateDnsTransaction.Result(PrivateDnsTransaction.Status.CONFLICT,current);
        PrivateDnsTransaction.Result result=current.equals(record.before)
            ?new PrivateDnsTransaction.Result(PrivateDnsTransaction.Status.UNCHANGED,current):remote.change(current,record.before);
        if(record.before.equals(result.actual) && !journal.clear())throw new IllegalStateException("Restored, but recovery record could not be cleared");
        return result;
    }
}
