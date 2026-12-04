package io.github.adkiller.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import org.json.JSONArray;
import org.json.JSONObject;

/** Read-only bounded decoding of existing history. No localization, counters, migration or writes. */
public final class HistoryLog {
    private static final int MAX_CHARS=65536,MAX_ENTRIES=100;
    public enum Outcome { CONFIRMED, UNCONFIRMED, LEGACY_ACCEPTED, LEGACY_REJECTED, UNKNOWN }
    public static final class Entry {
        public final long time;
        public final String packageName;
        public final Outcome outcome;
        private Entry(long time,String pkg,Outcome outcome){this.time=time;packageName=pkg;this.outcome=outcome;}
    }
    public static final class Result {
        public final boolean readable;
        public final List<Entry> entries;
        private Result(boolean readable,List<Entry> entries){
            this.readable=readable;this.entries=Collections.unmodifiableList(new ArrayList<>(entries));
        }
    }
    private HistoryLog(){}
    /** Limit nesting before JSON-java recursion, and reject trailing documents/data. */
    private static boolean boundedJson(String source){
        int depth=0;char quote=0;boolean escaped=false,started=false,ended=false;
        for(int i=0;i<source.length();i++){
            char c=source.charAt(i);
            if(quote!=0){
                if(escaped)escaped=false;
                else if(c=='\\')escaped=true;
                else if(c==quote)quote=0;
                continue;
            }
            if(Character.isWhitespace(c))continue;
            if(ended)return false;
            if(!started){if(c!='[')return false;started=true;}
            if(c=='"' || c=='\'')quote=c;
            else if(c=='[' || c=='{'){if(++depth>8)return false;}
            else if(c==']' || c=='}'){if(--depth<0)return false;if(depth==0)ended=true;}
        }
        return started && ended && depth==0 && quote==0;
    }
    public static Result read(String source){
        if(source==null)source="[]";
        if(source.length()>MAX_CHARS || !boundedJson(source))return new Result(false,Collections.emptyList());
        List<Entry> entries=new ArrayList<>();
        try{
            JSONArray data=new JSONArray(source);
            if(data.length()>MAX_ENTRIES)throw new IllegalArgumentException("History capacity");
            for(int i=0;i<data.length();i++){
                JSONObject row=data.getJSONObject(i);
                Object time=row.get("time"),pkg=row.get("package"),success=row.get("success");
                if(!(time instanceof Long || time instanceof Integer) || ((Number)time).longValue()<0
                        || ((Number)time).longValue()>253402300799999L || !(pkg instanceof String)
                        || !Rule.validPackage((String)pkg) || !(success instanceof Boolean))
                    throw new IllegalArgumentException("Invalid history entry");
                boolean accepted=(Boolean)success;Outcome outcome;
                if(!row.has("verification"))outcome=accepted?Outcome.LEGACY_ACCEPTED:Outcome.LEGACY_REJECTED;
                else if("two-absence-v1".equals(row.get("verification")))outcome=accepted?Outcome.CONFIRMED:Outcome.UNCONFIRMED;
                else outcome=Outcome.UNKNOWN; // Future/unrecognized schemes must not claim confirmation.
                entries.add(new Entry(((Number)time).longValue(),(String)pkg,outcome));
            }
            return new Result(true,entries);
        }catch(Exception invalid){return new Result(false,Collections.emptyList());}
    }
}
