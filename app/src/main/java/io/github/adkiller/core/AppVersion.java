package io.github.adkiller.core;

import java.util.Objects;

/** One package-manager observation, private to an engine context. No package lookup or persistence. */
public final class AppVersion {
    public static final AppVersion UNKNOWN=new AppVersion(-1,null);
    public final long code;
    public final String name;
    public AppVersion(long code,String name){
        this.code=code<0?-1:code;
        this.name=code<0 || name==null || name.length()>256?null:name;
    }
    public boolean same(AppVersion other){return other!=null && code==other.code && Objects.equals(name,other.name);}
}
