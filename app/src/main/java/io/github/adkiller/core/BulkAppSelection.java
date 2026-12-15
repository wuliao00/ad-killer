package io.github.adkiller.core;

import io.github.adkiller.data.Config;
import java.util.*;

/** Explicit user-confirmed snapshot of visible launcher apps; no package discovery or engine calls. */
public final class BulkAppSelection {
    private BulkAppSelection(){}
    public static Set<String> additions(Collection<String> visible,String own,Config config){
        if(visible==null || config==null || !Rule.validPackage(own))throw new IllegalArgumentException("Missing app snapshot");
        Set<String> candidates=new HashSet<>();
        for(String pkg:visible){
            if(!Rule.validPackage(pkg))throw new IllegalArgumentException("Invalid visible package");
            candidates.add(pkg);
            if(candidates.size()>1000)throw new IllegalArgumentException("App snapshot exceeds capacity");
        }
        Set<String> result=new TreeSet<>();
        for(String pkg:candidates)if(Policy.allowedPackage(pkg,own,candidates,config.whitelist) && !config.enabledApps.contains(pkg))result.add(pkg);
        Set<String> combined=new HashSet<>(config.enabledApps);combined.addAll(result);
        if(combined.size()>1000)throw new IllegalArgumentException("Selected app capacity exceeded");
        return Collections.unmodifiableSet(result);
    }
    /** Call only after explicit confirmation using the same detached, revision-checked snapshot.
     * Revalidates whitelist/capacity. Does not enable master, imported rules, advanced or privileges.
     */
    public static void apply(Collection<String> visible,String own,Config config){
        Set<String> additions=additions(visible,own,config);
        config.enabledApps.addAll(additions);config.builtin=true;config.bulkScopeConfirmed=true;
        config.master=false;
    }
}
