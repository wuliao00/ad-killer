package io.github.adkiller.core;

/** Work-elision hints over an already scoped/enabled index, never authorization or positive matching.
 * Do not traverse the permissive main buffer if no native/legacy/video consumer can use it.
 * Reference L2 still captures its own fresh complete tree and revalidates before any action. */
public final class NodeScanPlan {
    public final boolean nativeL1,legacyL2,referenceL2,scene,video,needsMainTree,needsRoot;
    public NodeScanPlan(RuleIndex index,boolean startup,boolean builtin,boolean scene,boolean video){
        this(index,startup,builtin,scene,video,true);
    }
    public NodeScanPlan(RuleIndex index,boolean startup,boolean builtin,boolean scene,boolean video,boolean nodeActions){
        if(index==null)throw new IllegalArgumentException("Missing scoped rule index");
        nativeL1=startup && nodeActions && (builtin || !index.nativeRules.isEmpty());
        legacyL2=startup && nodeActions && !index.orderedSubscriptions && index.subscriptionRules.stream().anyMatch(rule->!rule.gkd.reference);
        referenceL2=startup && index.subscriptionRules.stream().anyMatch(rule->rule.gkd.reference || index.orderedSubscriptions);
        this.scene=scene;this.video=video;
        needsMainTree=nativeL1 || legacyL2 || video;
        needsRoot=needsMainTree || scene || referenceL2;
    }
}
