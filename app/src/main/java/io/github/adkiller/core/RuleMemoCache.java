package io.github.adkiller.core;

import java.util.*;

/** Only safe skip labels and node query hints, private process memory; no screenshot/path/coordinate action. */
public final class RuleMemoCache {
    private static final int CAPACITY=32;
    private final List<RuleMemo> hints=new ArrayList<>();
    private long generation;
    public long generation(){return generation;}
    /** Publication after asynchronous confirmation cannot undo a clear/reset. */
    public boolean remember(RuleMemo memo,long expectedGeneration){
        if(expectedGeneration!=generation || memo==null || memo.scope==null)return false;
        remember(memo);return true;
    }
    public void remember(RuleMemo memo){
        if(memo==null)throw new IllegalArgumentException("Missing memo");
        hints.removeIf(old->old.sameKey(memo));hints.add(0,memo);
        if(hints.size()>CAPACITY)hints.remove(hints.size()-1);
    }
    public List<RuleMemo> hints(String pkg,String activity,long version,int width,int height){
        List<RuleMemo> matches=new ArrayList<>();
        for(RuleMemo memo:hints)if(memo.context(pkg,activity,version,width,height))matches.add(memo);
        return matches;
    }
    public List<RuleMemo> hints(String pkg,String activity,AppVersion version,int windowLeft,int windowTop,int width,int height){
        List<RuleMemo> matches=new ArrayList<>();
        for(RuleMemo memo:hints)if(memo.context(pkg,activity,version,windowLeft,windowTop,width,height))matches.add(memo);
        return matches;
    }
    public void clear(){hints.clear();generation++;}
}
