// SPDX-License-Identifier: GPL-3.0-only
package io.github.adkiller.selector

import li.gkd.selector.Selector

/** Full reference syntax diagnostics. Parsing does not authorize or imply runtime rule execution. */
object SelectorSyntax {
    @JvmStatic fun validate(source: String): String {
        require(source.length in 1..4096) { "Selector length must be 1–4096 characters" }
        // Bound parser recursion and expression size independently of quoting inside predicates.
        var depth = 0; var quoted: Char? = null; var escape = false; var units = 0
        for (c in source) {
            if (quoted != null) {
                if (escape) escape = false else if (c == '\\') escape = true else if (c == quoted) quoted = null
            } else when (c) {
                '\'', '"', '`' -> quoted = c
                '[', '(' -> { depth++; units++; require(depth <= 24 && units <= 128) { "Selector complexity limit" } }
                ']', ')' -> { depth--; require(depth >= 0) { "Unbalanced selector" } }
                '<', '>', '+', '-', '!', '&', '|', '@', '~' -> { units++; require(units <= 128) { "Selector complexity limit" } }
            }
        }
        require(depth == 0 && quoted == null) { "Unbalanced selector" }
        return Selector.compile(source).value.toString()
    }
}
