// Derived from GKD 301e7e0 (GPL-3.0). JVM-only adaptation: JS annotations removed; see selector/NOTICE.md.
package li.gkd.selector.engine

import li.gkd.selector.LogicalOperator
import li.gkd.selector.SourceMapped
import li.gkd.selector.property.PropertySelector
import li.gkd.selector.relation.RelationSelector

internal sealed class SelectorExpression : SourceMapped

internal class UnitSelectorExpression(
    val propertySelectors: List<PropertySelector>,
    val relations: List<RelationSelector>,
) : SelectorExpression()

internal class LogicalSelectorExpression(
    val left: SelectorExpression,
    val operator: LogicalOperator,
    val right: SelectorExpression,
) : SelectorExpression()

internal class NotSelectorExpression(
    val expression: SelectorExpression,
) : SelectorExpression()
