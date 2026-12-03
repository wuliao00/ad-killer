// JVM adaptation of GKD's platform hook, GPL-3.0. RE2/J avoids backtracking regex hangs.
package li.gkd.selector.property

import com.google.re2j.Pattern

internal fun String.compilePlatformRegex(): RegexCompileResult {
    if (length > 2048) return RegexCompileResult.Failure("Regex exceeds 2048 characters")
    val regex = try { Pattern.compile(this) }
    catch (error: com.google.re2j.PatternSyntaxException) {
        return RegexCompileResult.Failure("Unsupported or invalid bounded regex")
    }
    return RegexCompileResult.Success { input ->
        input.length <= 4096 && regex.matcher(input).matches()
    }
}
