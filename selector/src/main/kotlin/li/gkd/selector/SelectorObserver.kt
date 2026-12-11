// Derived from GKD 301e7e0 (GPL-3.0). Local adaptations including checkpoint-only observers: see selector/NOTICE.md.
package li.gkd.selector

/** Observes only conditions actually evaluated. No node/value is read again for explanation. */
public interface SelectorObserver<T : Any> {
    public val enabled: Boolean

    /** Local adaptation: budget observers need the same event checkpoints, not diagnostic objects.
     * Default false preserves upstream detailed observer behavior. Matching must not depend on this. */
    public val checkpointOnly: Boolean get() = false

    public fun checkpoint() { error("Checkpoint-only observer requires a checkpoint handler") }

    public fun record(event: SelectorEvaluation<T>)
}

/** Inline to avoid even a closure allocation on the budget-only branch. Callers retain the
 * original enabled guards and evaluate matching operands before invoking this helper. */
public inline fun <T : Any> SelectorObserver<T>.recordOrCheckpoint(event: () -> SelectorEvaluation<T>) {
    if (checkpointOnly) checkpoint() else record(event())
}

/** Diagnostic event kinds with stable names for external output. */
public enum class SelectorEvaluationKind(public val key: String) {
    Name("name"),
    Comparison("comparison"),
    Logical("logical"),
    Skipped("skipped"),
    FastQueryScope("fast_query_scope"),
    NoCandidates("no_candidates"),
    SelectorShortCircuit("selector_short_circuit"),
    SelectorNot("selector_not"),
    CachedFailure("cached_failure"),
    RelationExhausted("relation_exhausted"),
    RelationSearch("relation_search"),
    LimitReached("limit_reached"),
}

public data class SelectorEvaluation<T : Any>(
    public val node: T,
    /** Unit index, or null when the event has no specific unit. */
    public val unit: Int? = null,
    /** Property selector index, or null when the event has no specific property selector. */
    public val property: Int? = null,
    public val kind: SelectorEvaluationKind,
    public val expression: String,
    public val matched: Boolean?,
    public val left: Any? = null,
    public val right: Any? = null,
    public val operator: String? = null,
)
