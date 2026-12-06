package io.github.adkiller.core;

import java.util.*;

/** Immutable per-package/revision index. Query hints never grant authorization. */
public final class RuleIndex {
    public final List<Rule> nativeRules, subscriptionRules;
    public final boolean orderedSubscriptions;
    public final List<String> ids, texts;
    private final Map<String,List<Rule>> byLabel;
    public RuleIndex(String pkg,Collection<Rule> source) {
        List<Rule> local=new ArrayList<>(),remote=new ArrayList<>();
        Map<String,List<Rule>> labels=new HashMap<>();
        Set<String> ids=new LinkedHashSet<>(),texts=new LinkedHashSet<>();
        for(Rule rule:source)if(rule.enabled && rule.packageName.equals(pkg)){
            if(rule.gkd!=null)remote.add(rule);
            else {local.add(rule);labels.computeIfAbsent(rule.label,ignored->new ArrayList<>()).add(rule);if(!rule.viewId.isEmpty())ids.add(rule.viewId);else texts.add(rule.label);}
        }
        labels.replaceAll((label,rules)->Collections.unmodifiableList(rules));byLabel=Collections.unmodifiableMap(labels);
        orderedSubscriptions=remote.stream().anyMatch(rule->rule.gkd.order!=null);
        // List.sort is stable. Integer.compare (via comparingInt) cannot overflow at signed extremes.
        if(orderedSubscriptions)remote.sort(Comparator.comparingInt(rule->rule.gkd.order==null?0:rule.gkd.order.value));
        nativeRules=Collections.unmodifiableList(local);subscriptionRules=Collections.unmodifiableList(remote);
        this.ids=Collections.unmodifiableList(new ArrayList<>(ids));this.texts=Collections.unmodifiableList(new ArrayList<>(texts));
    }
    public String local(String pkg,String text,String desc,String id,boolean builtin) {
        String label=text==null || text.trim().isEmpty()?desc:text;
        List<Rule> candidates=label==null?Collections.emptyList():byLabel.getOrDefault(label.trim(),Collections.emptyList());
        return Policy.matchingNodeRule(pkg,text,desc,id,builtin,candidates);
    }
}
