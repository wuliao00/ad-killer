package io.github.adkiller.core;

import java.util.HashSet;
import java.util.Set;

/** L0 window epochs, not content-change polling. Every admitted window gets at most three passes. */
public final class WindowGate {
    public static final int STATE = 0x20, WINDOWS = 0x400000;
    public static final int RELEVANT_CHANGES = 1 | 2 | 32 | 64 | 1024;
    private static final long[] DELAYS = {150, 600, 1500};
    private final Set<String> windows = new HashSet<>();
    private String foreground;
    private long revision;
    public static boolean relevant(int type,int changes) {
        return type==STATE || type==WINDOWS && (changes & RELEVANT_CHANGES)!=0;
    }
    public static long delay(int index) {
        if(index<0 || index>=DELAYS.length)throw new IllegalArgumentException("Invalid pass");
        return DELAYS[index];
    }
    /** A delayed Binder read must not cause back-to-back catch-up passes and exhaust ScanBudget. */
    public static long followupDelay(int index,long epoch,long previousStart,long now){
        if(index<1 || index>=DELAYS.length)throw new IllegalArgumentException("Invalid followup pass");
        return Math.max(1,Math.max(epoch+delay(index),previousStart+ScanBudget.INTERVAL_MS)-now);
    }
    public static int passes(){return DELAYS.length;}
    public void foreground(String pkg,long configRevision) {
        if(!java.util.Objects.equals(pkg,foreground) || revision!=configRevision){windows.clear();foreground=pkg;revision=configRevision;}
    }
    public boolean admit(int windowId) {return admit(windowId,null);}
    public boolean admit(int windowId,String activity) {
        if(windowId<0 || windows.size()>=16)return false;
        return windows.add(windowId+":"+(activity==null?"":activity));
    }
    public void reset(){foreground=null;windows.clear();}
}
