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

    /** Throws on invalid/incomplete input; exhaustion returns no matches, never a partial result. */
    @JvmStatic fun find(source: String, input: List<Node>, maxOperations: Int, timeoutNanos: Long): IntArray {
        require(input.size in 1..300 && maxOperations in 1..50000 && timeoutNanos in 1..50000000)
        val nodes = input.toList()
        val children = Array(nodes.size) { mutableListOf<Int>() }
        val depths = IntArray(nodes.size)
        val indices = IntArray(nodes.size)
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
                indices[index] = children[node.parent].size
                children[node.parent].add(index)
            }
        }
        val refs = Array(nodes.size) { Ref(it) }
        val selector = program(source)
        val started = System.nanoTime()
        var operations = 0
        fun tick() { if (++operations > maxOperations || System.nanoTime() - started > timeoutNanos) throw Limit() }
        val adapter = object : NodeAdapter<Ref>() {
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
        val observer = object : SelectorObserver<Ref> {
            override val enabled = true
            override fun record(event: SelectorEvaluation<Ref>) { tick() }
        }
        return try {
            val targets = linkedSetOf<Int>()
            for (index in nodes.indices) { tick(); selector.match(refs[index], adapter, MatchOptions(false), observer)?.let { targets.add(it.index) } }
            targets.toIntArray()
        } catch (exhausted: Limit) { intArrayOf() }
    }
    private class Ref(val index: Int)
    private class Limit : RuntimeException()
}
