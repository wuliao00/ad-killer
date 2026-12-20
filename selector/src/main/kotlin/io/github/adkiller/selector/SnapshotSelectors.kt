// SPDX-License-Identifier: GPL-3.0-only
package io.github.adkiller.selector

import li.gkd.selector.*
import java.util.Collections

/** Runtime bridge over complete, immutable, bounded snapshots. Never reads live Android nodes. */
object SnapshotSelectors {
    class Node(val parent: Int, attributes: Map<String, Any?>) {
        internal val attrs: Map<String, Any?> = Collections.unmodifiableMap(LinkedHashMap(attributes))
    }
    private val strings = setOf("id", "vid", "name", "text", "desc")
    private val booleans = setOf("clickable", "focusable", "checkable", "checked", "editable", "longClickable", "visibleToUser")
    private val integers = setOf("left", "top", "right", "bottom", "width", "height")
    private val required = strings + booleans + integers
    private val cache = object : LinkedHashMap<String, Selector>(64, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Selector>?): Boolean = size > 64
    }
    @Synchronized private fun program(source: String): Selector = try { cache.getOrPut(source) {
        SelectorSyntax.validate(source)
        Selector.compile(source).value.also {
            require(it.getTypeErrors(createDefaultSelectorTypeModel()).isEmpty()) { "Unsupported runtime attribute or function" }
        }
    }
    } catch (invalid: Exception) { throw IllegalArgumentException("Invalid or unsupported reference selector") }
    @JvmStatic fun validate(source: String) { program(source) }

    /** Legacy v1: exhaustion yields no positive matches. Never use this API to prove absence. */
    @JvmStatic fun find(source: String, input: List<Node>, maxOperations: Int, timeoutNanos: Long): IntArray {
        val selector = program(source)
        return try { Evaluation(SnapshotIndex(input), maxOperations, timeoutNanos).all(selector) }
        catch (exhausted: Limit) { intArrayOf() }
    }

    /** Ordered evaluation must distinguish an incomplete earlier rule from a complete miss. */
    @JvmStatic fun findComplete(source: String, input: List<Node>, maxOperations: Int, timeoutNanos: Long): IntArray {
        val selector = program(source)
        return Evaluation(SnapshotIndex(input), maxOperations, timeoutNanos).all(selector)
    }

    /** v2: shared tree/budget and first-query-target semantics. A missing exclusion must be PROVEN;
     * incomplete evaluation throws IllegalStateException and must never be treated as a miss. */
    @JvmStatic fun matchRule(matches: List<String>, anyMatches: List<String>, excludeMatches: List<String>,
                             excludeAllMatches: List<String>, input: List<Node>, maxOperations: Int, timeoutNanos: Long): Int =
        matchRuleWithClock(matches, anyMatches, excludeMatches, excludeAllMatches, input, maxOperations, timeoutNanos, System::nanoTime)

    @JvmStatic fun matchRuleCached(matches: List<String>, anyMatches: List<String>, excludeMatches: List<String>,
                                   excludeAllMatches: List<String>, index: SnapshotIndex, maxOperations: Int, timeoutNanos: Long): Int =
        matchRuleWithIndex(matches, anyMatches, excludeMatches, excludeAllMatches, index, maxOperations, timeoutNanos, System::nanoTime)

    /** Deterministic clock seam for JVM tests only; the Android entry point always uses System.nanoTime. */
    internal fun matchRuleWithClock(matches: List<String>, anyMatches: List<String>, excludeMatches: List<String>,
                                   excludeAllMatches: List<String>, input: List<Node>, maxOperations: Int,
                                   timeoutNanos: Long, now: () -> Long): Int =
        matchRuleWithIndex(matches, anyMatches, excludeMatches, excludeAllMatches, SnapshotIndex(input), maxOperations, timeoutNanos, now)

    internal fun matchRuleWithIndex(matches: List<String>, anyMatches: List<String>, excludeMatches: List<String>,
                                   excludeAllMatches: List<String>, index: SnapshotIndex, maxOperations: Int,
                                   timeoutNanos: Long, now: () -> Long): Int {
        val lists = listOf(matches, anyMatches, excludeMatches, excludeAllMatches)
        require(matches.isNotEmpty() || anyMatches.isNotEmpty()) { "No positive selector" }
        require(lists.sumOf { it.size } <= 16 && lists.sumOf { list -> list.sumOf { it.length } } <= 16384)
        require(lists.all { list -> list.all { it.length in 1..4096 } })
        val evaluation = Evaluation(index, maxOperations, timeoutNanos, now)
        var target: Ref? = null
        if (anyMatches.isNotEmpty()) {
            for (source in anyMatches) {
                target = evaluation.first(program(source))
                if (target != null) break
            }
            if (target == null) return -1
        }
        for (source in matches) {
            target = evaluation.first(program(source)) ?: return -1
        }
        // Pinned upstream 301e7e0 rejects on ANY hit in either exclusion list (including excludeAllMatches).
        for (list in listOf(excludeMatches, excludeAllMatches)) {
            for (source in list) if (evaluation.first(program(source)) != null) return -1
        }
        evaluation.checkComplete()
        return target?.index ?: -1
    }

    @JvmStatic fun findCached(source: String, index: SnapshotIndex, maxOperations: Int, timeoutNanos: Long): IntArray {
        val selector = program(source)
        return try { Evaluation(index, maxOperations, timeoutNanos).all(selector) }
        catch (exhausted: Limit) { intArrayOf() }
    }

    @JvmStatic fun findCompleteCached(source: String, index: SnapshotIndex, maxOperations: Int, timeoutNanos: Long): IntArray {
        val selector = program(source)
        return Evaluation(index, maxOperations, timeoutNanos).all(selector)
    }

    /** Validated immutable snapshot index: build it once per GkdTree and reuse across rules. */
    class SnapshotIndex internal constructor(input: List<Node>) {
        internal val nodes = input.toList()
        internal val children: Array<List<Int>>
        internal val depths = IntArray(nodes.size)
        internal val indices = IntArray(nodes.size)
        internal val refs = Array(nodes.size) { Ref(it) }
        init {
            require(nodes.size in 1..300) { "Snapshot size out of range" }
            val childLists = Array(nodes.size) { mutableListOf<Int>() }
            var chars = 0
            val seen = java.util.IdentityHashMap<Node, Boolean>()
            nodes.forEachIndexed { index, node ->
                require(seen.put(node, true) == null) { "Duplicate logical node" }
                require(if (index == 0) node.parent == -1 else node.parent in 0 until index) { "Incomplete or cyclic tree" }
                require(node.attrs.keys == required) { "Incomplete runtime attributes" }
                for ((key, value) in node.attrs) {
                    require(when (key) {
                        in strings -> value == null || value is String && value.length <= 1024
                        in booleans -> value is Boolean
                        in integers -> value is Int
                        else -> false
                    }) { "Invalid runtime attribute" }
                    if (value is String) chars += value.length
                }
                require(node.attrs["name"] is String && chars <= 65536)
                if (index > 0) {
                    depths[index] = depths[node.parent] + 1
                    require(depths[index] <= 32)
                    indices[index] = childLists[node.parent].size
                    childLists[node.parent].add(index)
                }
            }
            children = Array(nodes.size) { childLists[it].toList() }
        }
        companion object {
            @JvmStatic fun of(input: List<Node>): SnapshotIndex = SnapshotIndex(input)
        }
    }

    private class Evaluation(private val index: SnapshotIndex, private val maxOperations: Int, private val timeoutNanos: Long,
                             private val now: () -> Long = System::nanoTime) {
        private val started = now()
        private var operations = 0
        private val nodes = index.nodes
        private val children = index.children
        private val depths = index.depths
        private val indices = index.indices
        private val refs = index.refs
        init { require(maxOperations in 1..50000 && timeoutNanos in 1..50000000) }
        private fun tick() {
            // Preserve the original operation-first short circuit and exactly one existing clock
            // read on the time branch. Diagnostics never sample again or recharge the budget.
            if (++operations > maxOperations) throw Limit(LimitReason.OPERATIONS, operations, -1)
            val elapsed = now() - started
            if (elapsed > timeoutNanos) throw Limit(LimitReason.TIME, operations, elapsed)
        }
        fun checkComplete() { tick() }
        private val adapter = object : NodeAdapter<Ref>() {
            override fun getAttr(target: Any, name: String): Any? {
                tick(); val index = (target as? Ref)?.index ?: return null
                return when (name) {
                    "parent" -> nodes[index].parent.takeIf { it >= 0 }?.let { refs[it] }
                    "depth" -> depths[index]
                    "index" -> indices[index]
                    "childCount" -> children[index].size
                    else -> nodes[index].attrs[name]
                }
            }
            override fun getInvoke(target: Any, name: String, args: List<Any>): Any? {
                tick(); val index = (target as? Ref)?.index ?: return null
                return if (name == "getChild") children[index].getOrNull(args.firstOrNull() as? Int ?: -1)?.let { refs[it] } else null
            }
            override fun getName(node: Ref): String { tick(); return nodes[node.index].attrs["name"] as String }
            override fun getChildCount(node: Ref): Int { tick(); return children[node.index].size }
            override fun getChild(node: Ref, index: Int): Ref? { tick(); return children[node.index].getOrNull(index)?.let { refs[it] } }
            override fun getParent(node: Ref): Ref? { tick(); return nodes[node.index].parent.takeIf { it >= 0 }?.let { refs[it] } }
            override fun getNodeKey(node: Ref): Any { tick(); return node }
        }
        private val observer = object : SelectorObserver<Ref> {
            override val enabled = true
            override val checkpointOnly = true
            override fun checkpoint() { tick() }
            override fun record(event: SelectorEvaluation<Ref>) { tick() }
        }
        fun first(selector: Selector): Ref? {
            tick()
            val result = selector.match(refs[0], adapter, MatchOptions(false), observer)
            if (result != null || selector.isMatchRoot) { tick(); return result }
            val descendant = adapter.querySelector(refs[0], selector, MatchOptions(false), observer)
            tick(); return descendant
        }
        fun all(selector: Selector): IntArray {
            val targets = linkedSetOf<Int>()
            for (index in nodes.indices) {
                tick(); selector.match(refs[index], adapter, MatchOptions(false), observer)?.let { targets.add(it.index) }
            }
            tick(); return targets.toIntArray()
        }
    }
    internal class Ref(val index: Int)
    enum class LimitReason { OPERATIONS, TIME }
    /** Anonymous values from the original refusal checkpoint; no nodes, program or clock retained. */
    class Limit internal constructor(val reason: LimitReason, val operations: Int, val elapsedNanos: Long) :
        IllegalStateException("Incomplete selector evaluation")
}
