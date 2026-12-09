package io.github.adkiller.core;

/** Display/navigation plan only. Never an authorization result or replacement for action gates.
 * Planning never enables rules, grants consent, chooses apps or starts either engine.
 */
public final class QuickStartPlan {
    public enum Step { PAUSE, CHOOSE_APPS, CHOOSE_RULES, CONSENT, AUTHORIZE, START }
    private QuickStartPlan(){}
    public static Step next(boolean master,int effectiveApps,boolean enabledRules,boolean consented,boolean authorized){
        if(effectiveApps<0)throw new IllegalArgumentException("Invalid application count");
        if(master)return Step.PAUSE;
        if(effectiveApps==0)return Step.CHOOSE_APPS;
        if(!enabledRules)return Step.CHOOSE_RULES;
        if(!consented)return Step.CONSENT;
        if(!authorized)return Step.AUTHORIZE;
        return Step.START;
    }
}
