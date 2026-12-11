// Derived from GKD 301e7e0 (GPL-3.0). JVM-only adaptation: JS annotations removed; see selector/NOTICE.md.
package li.gkd.selector

internal enum class LogicalOperator(val key: String, val precedence: Int) {
    And("&&", 2),
    Or("||", 1);

    companion object {
        val parseOrder: List<LogicalOperator> by lazy {
            entries.sortedByDescending { it.key.length }
        }
    }
}
