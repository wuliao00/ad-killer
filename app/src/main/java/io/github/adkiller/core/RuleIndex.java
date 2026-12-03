package io.github.adkiller.core;

import java.util.*;

/** Immutable per-package/revision index. Query hints never grant authorization. */
public final class RuleIndex {
    public final List<Rule> nativeRules, subscriptionRules;
    public final List<String> ids, texts;
    public RuleIndex(String pkg,Collection<Rule> source) {
        List<Rule> local=new ArrayList<>(),remote=new ArrayList<>();
        Set<String> ids=new LinkedHashSet<>(),texts=new LinkedHashSet<>();
        for(Rule rule:source)if(rule.enabled && rule.packageName.equals(pkg)){
            if(rule.gkd!=null)remote.add(rule);
            else {local.add(rule);if(!rule.viewId.isEmpty())ids.add(rule.viewId);else texts.add(rule.label);}
        }
        nativeRules=Collections.unmodifiableList(local);subscriptionRules=Collections.unmodifiableList(remote);
        this.ids=Collections.unmodifiableList(new ArrayList<>(ids));this.texts=Collections.unmodifiableList(new ArrayList<>(texts));
    }
    public String local(String pkg,String text,String desc,String id,boolean builtin) {
        return Policy.matchingNodeRule(pkg,text,desc,id,builtin,nativeRules);
    }
}
