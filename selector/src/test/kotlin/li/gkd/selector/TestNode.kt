// GPL-3.0: derived from pinned GKD upstream. See selector/NOTICE.md for fixture adaptations.
package li.gkd.selector

internal class TestNode
constructor(
    val key: String,
    val name: String,
    val attributes: Map<String, Any?> = emptyMap(),
    val children: List<TestNode> = emptyList(),
) {
    var parent: TestNode? = null
        private set

    init {
        children.forEach { it.parent = this }
    }

    fun find(key: String): TestNode = sequence {
        val stack = mutableListOf(this@TestNode)
        while (stack.isNotEmpty()) {
            val node = stack.removeAt(stack.lastIndex)
            yield(node)
            for (index in node.children.lastIndex downTo 0) stack.add(node.children[index])
        }
    }
        .first { it.key == key }

    override fun toString(): String = key
}

internal object TestNodeAdapter : NodeAdapter<TestNode>() {
    var parentCallCount = 0

    fun resetCounters() {
        parentCallCount = 0
    }

    override fun getAttr(target: Any, name: String): Any? =
        when (target) {
            is TestNode ->
                target.attributes[name]
                    ?: when (name) {
                        "parent" -> target.parent
                        "childCount" -> target.children.size
                        "index" -> target.parent?.children?.indexOf(target) ?: 0
                        "depth" -> generateSequence(target.parent) { it.parent }.count()
                        else -> null
                    }

            else -> null
        }

    override fun getInvoke(target: Any, name: String, args: List<Any>): Any? =
        when (target) {
            is TestNode ->
                when (name) {
                    "getChild" -> target.children.getOrNull(args.first() as Int)
                    "identity" -> args.firstOrNull()
                    else -> null
                }

            else -> null
        }

    override fun getName(node: TestNode): String = node.name

    override fun getChildCount(node: TestNode): Int = node.children.size

    override fun getChild(node: TestNode, index: Int): TestNode? = node.children.getOrNull(index)

    override fun getParent(node: TestNode): TestNode? {
        parentCallCount++
        return node.parent
    }

    override fun getNodeKey(node: TestNode): Any = node

    override fun getFastQueryDescendants(
        node: TestNode,
        fastQueryList: List<FastQuery>,
    ): Sequence<TestNode> =
        getDescendants(node).filter { candidate ->
            fastQueryList.any { query ->
                query.acceptValue(candidate.attributes[query.attributeName])
            }
        }
}

