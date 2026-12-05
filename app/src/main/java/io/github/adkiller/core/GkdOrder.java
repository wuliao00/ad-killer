package io.github.adkiller.core;

import org.json.*;

/** Static GKD order only, not priorityTime/forcedTime or a multi-action scheduler. */
public final class GkdOrder {
    private final JSONArray data;
    public final int value;
    public GkdOrder(JSONArray input)throws JSONException{
        if(input.length()!=2)throw new IllegalArgumentException("排序需要组与规则两层");
        data=new JSONArray(input.toString());
        for(int i=0;i<2;i++){
            JSONObject layer=data.getJSONObject(i);
            if(!GkdSpec.keys(layer,"order"))throw new IllegalArgumentException("未知排序条件");
            if(layer.has("order"))integer(layer.get("order"));
        }
        JSONObject group=data.getJSONObject(0),rule=data.getJSONObject(1);
        value=rule.has("order")?integer(rule.get("order")):group.has("order")?integer(group.get("order")):0;
    }
    static int integer(Object value){
        if(!(value instanceof Number))throw new IllegalArgumentException("排序必须为整数");
        long n=((Number)value).longValue();
        if(n<Integer.MIN_VALUE || n>Integer.MAX_VALUE || ((Number)value).doubleValue()!=n)
            throw new IllegalArgumentException("排序超出范围");
        return (int)n;
    }
    public JSONArray json()throws JSONException{return new JSONArray(data.toString());}
}
