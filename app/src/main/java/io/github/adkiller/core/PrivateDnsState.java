package io.github.adkiller.core;

import org.json.*;
import java.util.Objects;

/** Exact two-setting snapshot, including null vs empty; never performs DNS/network lookups. */
public final class PrivateDnsState {
    public final String mode,host;
    public PrivateDnsState(String mode,String host){
        if(mode!=null && !mode.equals("off") && !mode.equals("opportunistic") && !mode.equals("hostname"))
            throw new IllegalArgumentException("Unsupported private DNS mode");
        if(host!=null && !host.isEmpty() && !validHost(host))throw new IllegalArgumentException("Unsupported DNS hostname");
        this.mode=mode;this.host=host;
    }
    public static boolean validHost(String host){
        if(host==null || host.length()<3 || host.length()>253 || !host.equals(host.toLowerCase(java.util.Locale.ROOT))
                || !host.contains(".") || host.matches("[0-9.]+"))return false;
        for(String part:host.split("\\.",-1))if(!part.matches("[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?"))return false;
        return true;
    }
    public JSONObject json()throws JSONException{
        return new JSONObject().put("mode",mode==null?JSONObject.NULL:mode).put("host",host==null?JSONObject.NULL:host);
    }
    public static PrivateDnsState parse(String text)throws JSONException{
        if(text==null || text.length()>1024)throw new IllegalArgumentException("DNS snapshot too large");
        JSONObject j=new JSONObject(text);if(j.length()!=2 || !GkdSpec.keys(j,"mode","host"))throw new IllegalArgumentException("Invalid DNS snapshot");
        return new PrivateDnsState(string(j,"mode"),string(j,"host"));
    }
    private static String string(JSONObject j,String key)throws JSONException{
        Object value=j.get(key);if(value==JSONObject.NULL)return null;
        if(!(value instanceof String))throw new IllegalArgumentException("Invalid DNS setting type");return (String)value;
    }
    public static PrivateDnsState enabled(String host){
        if(!validHost(host))throw new IllegalArgumentException("Use a lowercase DNS-over-TLS hostname, not an IP or URL");
        return new PrivateDnsState("hostname",host);
    }
    public PrivateDnsState intermediate(PrivateDnsState target){
        // Preserve even temporarily incomplete provider pairs for crash recovery; enabled() validates targets.
        return new PrivateDnsState(mode,target.host);
    }
    @Override public boolean equals(Object other){return other instanceof PrivateDnsState
            && Objects.equals(mode,((PrivateDnsState)other).mode) && Objects.equals(host,((PrivateDnsState)other).host);}
    @Override public int hashCode(){return Objects.hash(mode,host);}
}
