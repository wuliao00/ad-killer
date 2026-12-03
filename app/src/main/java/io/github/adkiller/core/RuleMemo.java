package io.github.adkiller.core;

import org.json.*;

/** A successful node-query hint, NOT a rule and NEVER coordinate authorization. */
public final class RuleMemo {
    public final String pkg,activity,viewId,label;
    public final long version;
    public final int width,height,left,top,right,bottom;
    public RuleMemo(String pkg,String activity,long version,String viewId,String label,int width,int height,int left,int top,int right,int bottom) {
        new Rule("memo-validation",pkg,label,viewId,false);
        if(activity==null || activity.length()>250 || !activity.matches("[A-Za-z_$][A-Za-z0-9_.$]*") || version<0
                || viewId==null || viewId.isEmpty() || !Policy.builtInMatches(label)
                || width<1 || height<1 || width>32768 || height>32768
                || !Policy.safeBounds(left,top,right,bottom,0,0,10000,10000))throw new IllegalArgumentException("Invalid memo hint");
        this.pkg=pkg;this.activity=activity;this.version=version;this.viewId=viewId;this.label=label;
        this.width=width;this.height=height;this.left=left;this.top=top;this.right=right;this.bottom=bottom;
    }
    public boolean context(String pkg,String activity,long version,int width,int height) {
        return this.pkg.equals(pkg) && this.activity.equals(activity) && this.version==version && this.width==width && this.height==height;
    }
    public boolean geometry(int left,int top,int right,int bottom) {
        return Math.abs((long)this.left-left)<=200 && Math.abs((long)this.top-top)<=200
                && Math.abs((long)this.right-right)<=200 && Math.abs((long)this.bottom-bottom)<=200;
    }
    public boolean sameKey(RuleMemo other) {return context(other.pkg,other.activity,other.version,other.width,other.height)
            && viewId.equals(other.viewId) && label.equals(other.label);}
    public JSONObject json() throws JSONException {
        return new JSONObject().put("v",1).put("pkg",pkg).put("activity",activity).put("version",version).put("id",viewId).put("label",label)
                .put("w",width).put("h",height).put("l",left).put("t",top).put("r",right).put("b",bottom);
    }
    public static RuleMemo parse(String text) throws JSONException {
        if(text==null || text.length()>2048)throw new IllegalArgumentException("Memo budget exceeded");
        JSONObject o=new JSONObject(text);
        if(!GkdSpec.keys(o,"v","pkg","activity","version","id","label","w","h","l","t","r","b") || o.getInt("v")!=1)throw new IllegalArgumentException("Unknown memo schema");
        for(String k:new String[]{"pkg","activity","id","label"})if(!(o.get(k) instanceof String))throw new IllegalArgumentException("Invalid memo text");
        for(String k:new String[]{"v","version","w","h","l","t","r","b"}){
            Object n=o.get(k);if(!(n instanceof Number) || ((Number)n).doubleValue()!=((Number)n).longValue())throw new IllegalArgumentException("Invalid memo number");
            if(!k.equals("version") && (((Number)n).longValue()<Integer.MIN_VALUE || ((Number)n).longValue()>Integer.MAX_VALUE))throw new IllegalArgumentException("Invalid memo range");
        }
        return new RuleMemo(o.getString("pkg"),o.getString("activity"),o.getLong("version"),o.getString("id"),o.getString("label"),
                o.getInt("w"),o.getInt("h"),o.getInt("l"),o.getInt("t"),o.getInt("r"),o.getInt("b"));
    }
}
