package io.github.adkiller.selector

import li.gkd.selector.*
import kotlin.random.Random
import kotlin.test.*

/** Differential target/read/checkpoint tests; no real-clock performance claims or prewarming. */
class CheckpointObserverTest {
    private class Stop : RuntimeException()
    private data class Trace(val targets: List<String>, val steps: List<String>, val stopped: Boolean, val events: Int)
    private fun trace(source: String, root: TestNode, budgetOnly: Boolean, fast: Boolean = false,
                      stopAt: Int = Int.MAX_VALUE, disableAt: Int = Int.MAX_VALUE, initiallyEnabled: Boolean = true): Trace {
        val steps = mutableListOf<String>()
        var events = 0
        fun step(value: String) { steps.add(value); if (steps.size == stopAt) throw Stop() }
        fun label(value: Any) = (value as? TestNode)?.key ?: value::class.java.simpleName
        val adapter = object : NodeAdapter<TestNode>() {
            override fun getAttr(target: Any, name: String): Any? {
                step("attr:${label(target)}:$name"); return TestNodeAdapter.getAttr(target, name)
            }
            override fun getInvoke(target: Any, name: String, args: List<Any>): Any? {
                step("invoke:${label(target)}:$name"); return TestNodeAdapter.getInvoke(target, name, args)
            }
            override fun getName(node: TestNode): String { step("name:${node.key}"); return node.name }
            override fun getChildCount(node: TestNode): Int { step("count:${node.key}"); return node.children.size }
            override fun getChild(node: TestNode, index: Int): TestNode? { step("child:${node.key}:$index"); return node.children.getOrNull(index) }
            override fun getParent(node: TestNode): TestNode? { step("parent:${node.key}"); return node.parent }
            override fun getNodeKey(node: TestNode): Any { step("key:${node.key}"); return node }
        }
        val observer = object : SelectorObserver<TestNode> {
            override var enabled = initiallyEnabled
            override val checkpointOnly = budgetOnly
            private fun accepted() { events++; step("event"); if (events == disableAt) enabled = false }
            override fun record(event: SelectorEvaluation<TestNode>) { check(!budgetOnly); accepted() }
            override fun checkpoint() { check(budgetOnly); accepted() }
        }
        val selector = Selector.compile(source).value
        return try {
            val targets = adapter.querySelectorAll(root, selector, MatchOptions(fast), observer).map { it.key }.toList()
            Trace(targets, steps, false, events)
        } catch (stopped: Stop) { Trace(emptyList(), steps, true, events) }
    }
    private val sources = listOf(
        "Button[text='Confirm'][clickable=true]", "[width>100 && text!='missing']", "[text~='Alpha[0-9]+']",
        "[text!~='Beta.*']", "[missing=null]", "[text=desc || clickable=true]", "!(Button[text='Confirm'])",
        "(Button[text='Confirm']) || (ImageView[desc='logo'])", "[false=true && text='never']", "[true=true || text='never']",
        "@Button[text='Confirm'] <n LinearLayout[childCount=3]", "Button[text='Confirm'] <n @LinearLayout",
        "Button[text='missing'] <n FrameLayout", "Button[text='Confirm'] + Button[text='Cancel']",
        "[text.substring(0,3)='Con']", "[parent.getChild(0).text='Title']", "[parent=null]", "[text='never']"
    )
    @Test fun checkpointBranchNeverEvaluatesTheEventFactory() {
        var checkpoints = 0
        val observer = object : SelectorObserver<String> {
            override val enabled = true
            override val checkpointOnly = true
            override fun checkpoint() { checkpoints++ }
            override fun record(event: SelectorEvaluation<String>) { error("Unexpected detailed event") }
        }
        repeat(100) { observer.recordOrCheckpoint { error("Diagnostic object/text must not be materialized") } }
        assertEquals(100, checkpoints)
    }
    @Test fun defaultObserverStillMaterializesExactlyOneUnchangedEvent() {
        var factories = 0
        val events = mutableListOf<SelectorEvaluation<String>>()
        val observer = object : SelectorObserver<String> {
            override val enabled = true
            override fun record(event: SelectorEvaluation<String>) { events.add(event) }
        }
        assertFalse(observer.checkpointOnly)
        val event = SelectorEvaluation("node", kind = SelectorEvaluationKind.Comparison, expression = "text='Skip'", matched = true)
        observer.recordOrCheckpoint { factories++; event }
        assertEquals(1, factories); assertEquals(listOf(event), events); assertSame(event, events.single())
    }
    @Test fun detailedAndCheckpointObserversHaveIdenticalTargetsReadsAndCharges() {
        val root = testTree()
        var observed = 0
        for (source in sources) for (fast in listOf(false, true)) {
            val detailed = trace(source, root, false, fast)
            val checkpoint = trace(source, root, true, fast)
            assertEquals(detailed, checkpoint, "$source fast=$fast")
            assertFalse(checkpoint.stopped); observed += checkpoint.events
        }
        assertTrue(observed > 0)
    }
    @Test fun everyTestedBudgetPrefixStopsAtTheSameReadOrCheckpoint() {
        val root = testTree()
        for (source in sources) for (budget in 1..80) {
            val detailed = trace(source, root, false, stopAt = budget)
            val checkpoint = trace(source, root, true, stopAt = budget)
            assertEquals(detailed, checkpoint, "$source budget=$budget")
            if (checkpoint.stopped) assertEquals(budget, checkpoint.steps.size)
        }
    }
    @Test fun disabledAndSelfDisablingObserversPreserveEvaluation() {
        val root = testTree()
        for (source in sources) {
            assertEquals(trace(source, root, false, initiallyEnabled = false), trace(source, root, true, initiallyEnabled = false))
            for (disable in listOf(1, 2, 3, 7))
                assertEquals(trace(source, root, false, disableAt = disable), trace(source, root, true, disableAt = disable), "$source disable=$disable")
        }
    }
    @Test fun seededTreesAndLogicalExpressionsKeepTargetsAndCheckpointOrder() {
        val random = Random(0xC0FFEE)
        repeat(120) { iteration ->
            val root = TestNode("root", "Root", children = (0 until 8).map { i ->
                TestNode("n$i", if (random.nextBoolean()) "Button" else "TextView", mapOf(
                    "text" to if (random.nextBoolean()) "Skip" else "Other", "clickable" to random.nextBoolean(),
                    "width" to random.nextInt(200)))
            })
            val source = listOf("Button[text='Skip' || clickable=true]", "[width>100 && !(text='Other')]",
                "([text='Skip']) || ([clickable=false])", "@Button <n Root[childCount=8]")[iteration % 4]
            assertEquals(trace(source, root, false), trace(source, root, true), "seed iteration=$iteration")
        }
    }
    @Test fun missingCheckpointHandlerFailsClosedWithoutConstructingAnEvent() {
        val observer = object : SelectorObserver<String> {
            override val enabled = true
            override val checkpointOnly = true
            override fun record(event: SelectorEvaluation<String>) { error("Unexpected detailed event") }
        }
        val failure = assertFailsWith<IllegalStateException> { observer.recordOrCheckpoint { error("Unexpected factory") } }
        assertEquals("Checkpoint-only observer requires a checkpoint handler", failure.message)
    }
}
