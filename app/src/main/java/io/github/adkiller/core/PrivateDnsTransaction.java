package io.github.adkiller.core;

import org.json.*;

/** Two-key provider writes are NOT atomic. Compare each stage and never roll back an unknown value.
 * Serializes our writes only; Android Settings cannot CAS against other apps across both keys. */
public final class PrivateDnsTransaction {
    private PrivateDnsTransaction(){}
    public interface Backend {
        PrivateDnsState read()throws Exception;
        void host(String value)throws Exception;
        void mode(String value)throws Exception;
    }
    public enum Status { APPLIED, UNCHANGED, CONFLICT, ROLLED_BACK, UNCERTAIN }
    public static final class Result {
        public final Status status;
        public final PrivateDnsState actual;
        public Result(Status status,PrivateDnsState actual){this.status=status;this.actual=actual;}
        public String encode()throws JSONException{return new JSONObject().put("status",status.name())
                .put("actual",actual==null?JSONObject.NULL:actual.json()).toString();}
        public static Result parse(String text)throws JSONException{
            if(text==null || text.length()>2048)throw new IllegalArgumentException("DNS result too large");
            JSONObject j=new JSONObject(text);
            if(j.length()!=2 || !GkdSpec.keys(j,"status","actual"))throw new IllegalArgumentException("Invalid DNS result");
            return new Result(Status.valueOf(j.getString("status")),j.isNull("actual")?null:PrivateDnsState.parse(j.getJSONObject("actual").toString()));
        }
    }
    public static Result change(Backend store,PrivateDnsState expected,PrivateDnsState target){
        PrivateDnsState intermediate=expected.intermediate(target);
        boolean wrote=false;
        try{
            PrivateDnsState actual=store.read();
            if(!expected.equals(actual))return new Result(Status.CONFLICT,actual);
            if(expected.equals(target))return new Result(Status.UNCHANGED,actual);
            wrote=true;store.host(target.host);
            actual=store.read();
            if(!intermediate.equals(actual))return new Result(Status.CONFLICT,actual);
            store.mode(target.mode);
            actual=store.read();
            return new Result(target.equals(actual)?Status.APPLIED:Status.CONFLICT,actual);
        }catch(Exception failure){
            // An IPC can fail after writing. Read back instead of assuming no change happened.
            PrivateDnsState actual=safeRead(store);
            if(!wrote || actual==null)return new Result(Status.UNCERTAIN,actual);
            if(expected.equals(actual))return new Result(Status.ROLLED_BACK,actual);
            if(!intermediate.equals(actual) && !target.equals(actual))return new Result(Status.CONFLICT,actual);
            try{
                // One guarded rollback, never a retry loop. Compare after each provider operation.
                PrivateDnsState rollbackStage=actual.intermediate(expected);
                store.host(expected.host);
                actual=store.read();
                if(!rollbackStage.equals(actual))return new Result(Status.CONFLICT,actual);
                store.mode(expected.mode);
                actual=store.read();
                return new Result(expected.equals(actual)?Status.ROLLED_BACK:Status.CONFLICT,actual);
            }catch(Exception rollbackFailed){return new Result(Status.UNCERTAIN,safeRead(store));}
        }
    }
    private static PrivateDnsState safeRead(Backend backend){try{return backend.read();}catch(Exception failure){return null;}}
}
