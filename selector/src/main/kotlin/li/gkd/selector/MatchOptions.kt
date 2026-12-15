// Derived from GKD 301e7e0 (GPL-3.0). JVM-only adaptation: JS annotations removed; see selector/NOTICE.md.
package li.gkd.selector

public data class MatchOptions(
    val fastQuery: Boolean = false,
) {
    public companion object {
        public val default: MatchOptions = MatchOptions()
    }
}
