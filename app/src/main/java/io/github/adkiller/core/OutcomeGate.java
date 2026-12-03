package io.github.adkiller.core;

/** A click return value is not success. Only two valid consecutive target-absence observations confirm. */
public final class OutcomeGate {
    private int absent;
    public boolean observe(boolean validWindow, boolean present) {
        if(!validWindow || present) {absent=0;return false;}
        return ++absent>=2;
    }
}
