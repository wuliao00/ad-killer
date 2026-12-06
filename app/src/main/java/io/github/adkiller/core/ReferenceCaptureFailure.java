package io.github.adkiller.core;

/** Anonymous data from an already rejected complete-tree capture. Not a budget or clock.
 * No node, text, package, selector, callback, cause or clock retained in declared fields.
 * The caller keeps its original refusal checks; this type cannot allow or retry a capture. */
public final class ReferenceCaptureFailure extends IllegalArgumentException {
    public enum Reason { TIME, INPUT }
    public final Reason reason;
    public final long elapsedNs;
    private ReferenceCaptureFailure(Reason reason,long elapsedNs){
        super("Unsafe or incomplete reference tree");this.reason=reason;this.elapsedNs=elapsedNs;
    }
    /** Use only the elapsed-millisecond sample at the original deadline refusal. */
    public static ReferenceCaptureFailure time(long observedElapsedMs){
        long nanos=observedElapsedMs<0 || observedElapsedMs>Long.MAX_VALUE/1000000L?-1:observedElapsedMs*1000000L;
        return new ReferenceCaptureFailure(Reason.TIME,nanos);
    }
    /** Input rejection had no deadline sample of its own: do not invent a time. */
    public static ReferenceCaptureFailure input(){return new ReferenceCaptureFailure(Reason.INPUT,-1);}
}
