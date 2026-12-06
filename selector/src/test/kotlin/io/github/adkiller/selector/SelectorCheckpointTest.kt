package io.github.adkiller.selector

import java.lang.reflect.Modifier
import kotlin.test.*

/** No real sleeps, warming or relaxed deadlines: exact original tick observations. */
class SelectorCheckpointTest {
    private val tree = listOf(SnapshotSelectors.Node(-1, mapOf(
        "id" to null, "vid" to null, "name" to "android.widget.Button", "text" to "跳过广告", "desc" to null,
        "clickable" to true, "focusable" to false, "checkable" to false, "checked" to false,
        "editable" to false, "longClickable" to false, "visibleToUser" to true,
        "left" to 800, "top" to 20, "right" to 950, "bottom" to 80, "width" to 150, "height" to 60,
    )))
    private fun run(ops: Int = 10000, timeout: Long = 10, clock: () -> Long) =
        SnapshotSelectors.matchRuleWithClock(listOf("[text='跳过广告']"), emptyList(), emptyList(), emptyList(),
            tree, ops, timeout, clock)

    @Test fun originalTimeRefusalCarriesExactObservationWithoutAnotherClockRead() {
        var reads = 0
        val failure = assertFailsWith<SnapshotSelectors.Limit> {
            run { when (++reads) { 1 -> 100L; 2 -> 111L; else -> error("Diagnostic re-read clock") } }
        }
        assertEquals(2, reads)
        assertEquals(SnapshotSelectors.LimitReason.TIME, failure.reason)
        assertEquals(1, failure.operations)
        assertEquals(11L, failure.elapsedNanos)
        assertEquals("Incomplete selector evaluation", failure.message)
    }
    @Test fun originalOperationFirstShortCircuitDoesNotReadClockOnRefusal() {
        var reads = 0
        val failure = assertFailsWith<SnapshotSelectors.Limit> {
            run(ops = 1) { ++reads; 100L }
        }
        assertEquals(SnapshotSelectors.LimitReason.OPERATIONS, failure.reason)
        assertEquals(2, failure.operations)
        assertEquals(-1L, failure.elapsedNanos)
        // One origin + one accepted tick. Rejected operation has no invented time sample.
        assertEquals(2, reads)
    }
    @Test fun exactDeadlineAndZeroElapsedPreserveSuccessfulResults() {
        var reads = 0
        assertEquals(0, run { if (++reads == 1) 100L else 110L })
        assertTrue(reads > 2)
        assertEquals(0, run { 0L })
    }
    @Test fun checkpointContainsOnlyFinalEnumsAndScalars() {
        val fields = SnapshotSelectors.Limit::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        assertEquals(setOf("reason", "operations", "elapsedNanos"), fields.map { it.name }.toSet())
        assertTrue(fields.all { Modifier.isFinal(it.modifiers) })
        assertTrue(fields.all { it.type.isPrimitive || it.type == SnapshotSelectors.LimitReason::class.java })
    }
    @Test fun legacyFindStillDiscardsPartialMatchesAndOrderedFindStillThrows() {
        assertTrue(SnapshotSelectors.find("*", tree, 1, 50000000).isEmpty())
        val failure = assertFailsWith<SnapshotSelectors.Limit> {
            SnapshotSelectors.findComplete("*", tree, 1, 50000000)
        }
        assertEquals(SnapshotSelectors.LimitReason.OPERATIONS, failure.reason)
    }
}
