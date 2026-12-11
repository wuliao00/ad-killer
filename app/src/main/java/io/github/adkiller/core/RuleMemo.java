package io.github.adkiller.core;

import org.json.*;

/** A successful node-query hint, NOT a rule and NEVER coordinate authorization. */
public final class RuleMemo {
    public final String pkg,activity,viewId,label;
    public final long version;
    public final int width,height,left,top,right,bottom;
    public enum Source { TEXT, DESCRIPTION }
    /** Exact observed context, not an Android object, window ID, arbitrary text or image. */
    public static final class Scope {
        public final String versionName;
        public final int windowLeft,windowTop;
        public final Source source;
        public Scope(String versionName,int windowLeft,int windowTop,Source source){
            if(versionName==null || versionName.length()>256 || windowLeft < -32768 || windowLeft>32768
                    || windowTop < -32768 || windowTop>32768 || source==null)throw new IllegalArgumentException("Invalid memo scope");
            this.versionName=versionName;this.windowLeft=windowLeft;this.windowTop=windowTop;this.source=source;
        }
        private boolean same(Scope other){return other!=null && versionName.equals(other.versionName)
                && windowLeft==other.windowLeft && windowTop==other.windowTop && source==other.source;}
    }
    public final Scope scope;
    public RuleMemo(String pkg,String activity,long version,String viewId,String label,int width,int height,int left,int top,int right,int bottom) {
        this(pkg,activity,version,viewId,label,width,height,left,top,right,bottom,null);
    }
    public RuleMemo(String pkg,String activity,long version,String viewId,String label,int width,int height,int left,int top,int right,int bottom,Scope scope) {
        new Rule("memo-validation",pkg,label,viewId,false);
        if(activity==null || activity.length()>250 || !activity.matches("[A-Za-z_$][A-Za-z0-9_.$]*") || version<0
                || viewId==null || viewId.isEmpty() || !Policy.builtInMatches(label)
                || width<1 || height<1 || width>32768 || height>32768
                || !Policy.safeBounds(left,top,right,bottom,0,0,10000,10000))throw new IllegalArgumentException("Invalid memo hint");
        this.pkg=pkg;this.activity=activity;this.version=version;this.viewId=viewId;this.label=label;
        this.scope=scope;this.width=width;this.height=height;this.left=left;this.top=top;this.right=right;this.bottom=bottom;
    }
    public boolean context(String pkg,String activity,long version,int width,int height) {
        return scope==null && baseContext(pkg,activity,version,width,height);
    }
    private boolean baseContext(String pkg,String activity,long version,int width,int height){
        return this.pkg.equals(pkg) && this.activity.equals(activity) && this.version==version && this.width==width && this.height==height;
    }
    /** Production lookups never reuse a legacy v1 hint or metadata with an unknown name. */
    public boolean context(String pkg,String activity,AppVersion version,int windowLeft,int windowTop,int width,int height){
        return scope!=null && version!=null && baseContext(pkg,activity,version.code,width,height)
                && scope.versionName.equals(version.name) && scope.windowLeft==windowLeft && scope.windowTop==windowTop;
    }
    public boolean candidate(String text,String desc,String id){
        if(scope==null || !viewId.equals(id))return false;
        boolean fromText=text!=null && !text.trim().isEmpty();
        String selected=fromText?text:desc;
        return selected!=null && resolvedCandidate(selected.trim(),fromText?Source.TEXT:Source.DESCRIPTION,id);
    }
    public boolean resolvedCandidate(String label,Source source,String id){
        return scope!=null && scope.source==source && viewId.equals(id) && this.label.equals(label);
    }
    public boolean geometry(int left,int top,int right,int bottom) {
        return Math.abs((long)this.left-left)<=200 && Math.abs((long)this.top-top)<=200
                && Math.abs((long)this.right-right)<=200 && Math.abs((long)this.bottom-bottom)<=200;
    }
    public boolean sameKey(RuleMemo other) {return other!=null && baseContext(other.pkg,other.activity,other.version,other.width,other.height)
            && (scope==null?other.scope==null:scope.same(other.scope)) && viewId.equals(other.viewId) && label.equals(other.label);}
    public JSONObject json() throws JSONException {
        JSONObject value=new JSONObject().put("v",scope==null?1:2).put("pkg",pkg).put("activity",activity).put("version",version).put("id",viewId).put("label",label)
                .put("w",width).put("h",height).put("l",left).put("t",top).put("r",right).put("b",bottom);
        if(scope!=null)value.put("scope",new JSONObject().put("name",scope.versionName).put("x",scope.windowLeft).put("y",scope.windowTop).put("source",scope.source.name()));
        return value;
    }
    public static RuleMemo parse(String text) throws JSONException {
        if(text==null || text.length()>2048)throw new IllegalArgumentException("Memo budget exceeded");
        JSONObject o=new JSONObject(text);
        int schema=o.getInt("v");
        if(schema!=1 && schema!=2 || !(schema==1?GkdSpec.keys(o,"v","pkg","activity","version","id","label","w","h","l","t","r","b")
                :GkdSpec.keys(o,"v","pkg","activity","version","id","label","w","h","l","t","r","b","scope")))throw new IllegalArgumentException("Unknown memo schema");
        for(String k:new String[]{"pkg","activity","id","label"})if(!(o.get(k) instanceof String))throw new IllegalArgumentException("Invalid memo text");
        for(String k:new String[]{"v","version","w","h","l","t","r","b"}){
            Object n=o.get(k);if(!(n instanceof Number) || ((Number)n).doubleValue()!=((Number)n).longValue())throw new IllegalArgumentException("Invalid memo number");
            if(!k.equals("version") && (((Number)n).longValue()<Integer.MIN_VALUE || ((Number)n).longValue()>Integer.MAX_VALUE))throw new IllegalArgumentException("Invalid memo range");
        }
        Scope scope=null;
        if(schema==2){
            JSONObject c=o.getJSONObject("scope");
            if(!GkdSpec.keys(c,"name","x","y","source") || !(c.get("name") instanceof String) || !(c.get("source") instanceof String))
                throw new IllegalArgumentException("Invalid memo scope");
            for(String key:new String[]{"x","y"}){
                Object n=c.get(key);
                if(!(n instanceof Number) || ((Number)n).doubleValue()!=((Number)n).longValue()
                        || ((Number)n).longValue() < -32768 || ((Number)n).longValue()>32768)throw new IllegalArgumentException("Invalid memo origin");
            }
            scope=new Scope(c.getString("name"),c.getInt("x"),c.getInt("y"),Source.valueOf(c.getString("source")));
        }
        return new RuleMemo(o.getString("pkg"),o.getString("activity"),o.getLong("version"),o.getString("id"),o.getString("label"),
                o.getInt("w"),o.getInt("h"),o.getInt("l"),o.getInt("t"),o.getInt("r"),o.getInt("b"),scope);
    }
}
