package io.github.adkiller.core;

import org.json.*;

/** Lossless group/rule matchRoot metadata. It chooses the query start, NOT root-only matching.
 * The bounded Android runtime always queries a complete window-root snapshot, including descendants. */
public final class GkdQueryScope {
    private final JSONArray data;
    public final boolean matchRoot;
    public GkdQueryScope(JSONArray input)throws JSONException{
        if(input.length()!=2)throw new IllegalArgumentException("查询起点需要组与规则两层");
        data=new JSONArray(input.toString());
        for(int i=0;i<2;i++){
            JSONObject layer=data.getJSONObject(i);
            if(!GkdSpec.keys(layer,"matchRoot"))throw new IllegalArgumentException("未知查询起点条件");
            if(layer.has("matchRoot") && !(layer.get("matchRoot") instanceof Boolean))
                throw new IllegalArgumentException("matchRoot 必须为布尔值");
        }
        JSONObject group=data.getJSONObject(0),rule=data.getJSONObject(1);
        matchRoot=rule.has("matchRoot")?rule.getBoolean("matchRoot"):group.has("matchRoot") && group.getBoolean("matchRoot");
    }
    public JSONArray json()throws JSONException{return new JSONArray(data.toString());}
}
