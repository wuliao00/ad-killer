package io.github.adkiller.core;

/** Detached display-only observations. Never an execution/permission predicate or live-service proof.
 * No manufacturer/model/identifier, package list, page content, clocks or retained Config references.
 */
public final class DeviceDiagnostics {
    public enum Flag {
        YES, NO, UNKNOWN;
        public static Flag of(boolean value){return value?YES:NO;}
    }
    public enum ShizukuState { STOPPED, UNSUPPORTED, DENIED, AUTHORIZED, UNKNOWN }
    public enum NextStep { PAUSED, CONSENT, UNLOCK, CHECK_LOCK, ACCESSIBILITY, SHIZUKU, HOST, VERIFY_FIXTURE }
    public static final class App {
        public final boolean master,privileged;
        public final Flag consented;
        public final int selected,whitelisted,rules,video,advanced;
        public App(boolean master,boolean privileged,Flag consented,int selected,int whitelisted,int rules,int video,int advanced){
            if(selected<0 || whitelisted<0 || rules<0 || video<0 || advanced<0)throw new IllegalArgumentException("Negative diagnostic count");
            this.master=master;this.privileged=privileged;this.consented=known(consented);
            this.selected=selected;this.whitelisted=whitelisted;this.rules=rules;this.video=video;this.advanced=advanced;
        }
    }
    public final int api;
    public final App app;
    public final Flag accessibility,notifications,batteryExempt,locked,hostStarted,hostRunning;
    public final ShizukuState shizuku;
    public DeviceDiagnostics(int api,App app,Flag accessibility,ShizukuState shizuku,Flag notifications,
                             Flag batteryExempt,Flag locked,Flag hostStarted,Flag hostRunning){
        if(api<26 || app==null)throw new IllegalArgumentException("Invalid diagnostic observation");
        this.api=api;this.app=app;this.accessibility=known(accessibility);this.notifications=known(notifications);
        this.batteryExempt=known(batteryExempt);this.locked=known(locked);
        this.hostStarted=known(hostStarted);this.hostRunning=known(hostRunning);
        this.shizuku=shizuku==null?ShizukuState.UNKNOWN:shizuku;
    }
    private static Flag known(Flag flag){return flag==null?Flag.UNKNOWN:flag;}
    /** A suggested manual investigation, never a readiness verdict or authorization token. */
    public NextStep nextStep(){
        if(!app.master)return NextStep.PAUSED;
        if(app.consented!=Flag.YES)return NextStep.CONSENT;
        if(locked==Flag.YES)return NextStep.UNLOCK;
        if(locked==Flag.UNKNOWN)return NextStep.CHECK_LOCK;
        if(app.privileged){
            if(shizuku!=ShizukuState.AUTHORIZED)return NextStep.SHIZUKU;
            if(hostStarted!=Flag.YES || hostRunning!=Flag.YES)return NextStep.HOST;
        }else if(accessibility!=Flag.YES)return NextStep.ACCESSIBILITY;
        return NextStep.VERIFY_FIXTURE;
    }
}
