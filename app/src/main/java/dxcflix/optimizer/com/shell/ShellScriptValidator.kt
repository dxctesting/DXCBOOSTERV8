package dxcflix.optimizer.com.shell

enum class IssueSeverity { ERROR, WARNING, INFO }

data class ScriptIssue(
    val line: Int,
    val severity: IssueSeverity,
    val message: String
)

data class ScriptValidationReport(
    val validSyntax: Boolean,
    val lineCount: Int,
    val byteSize: Int,
    val hasShebang: Boolean,
    val requiresRootLikely: Boolean,
    val hasDangerousPatterns: Boolean,
    val issues: List<ScriptIssue>
) {
    val summary: String
        get() = when {
            !validSyntax -> "Syntax errors detected (${issues.count { it.severity == IssueSeverity.ERROR }})"
            hasDangerousPatterns -> "Valid syntax · High-risk commands detected"
            requiresRootLikely -> "Valid syntax · Contains root-only commands (may fail on Shizuku UID 2000)"
            else -> "Syntax OK · Ready for reviewed execution"
        }
}

/**
 * Pure static shell script validator. Inspects syntax balance, quoting, root-only commands,
 * and dangerous destructive patterns WITHOUT executing any script content.
 */
object ShellScriptValidator {

    private val ROOT_PATTERN = Regex(
        "(^|[\\s;&|])(su|magisk|ksud|mount|umount|insmod|rmmod|setenforce|iptables|ip6tables)([\\s;&|]|$)|" +
            "/sys/devices/system/cpu/.*/scaling_governor|/sys/class/kgsl/|/sys/class/thermal/"
    )

    private val DANGEROUS_PATTERN = Regex(
        "rm\\s+-[a-zA-Z]*r[a-zA-Z]*f[a-zA-Z]*\\s+/(\\s|$|\\*)|" +
            "rm\\s+-[a-zA-Z]*f[a-zA-Z]*r[a-zA-Z]*\\s+/(\\s|$|\\*)|" +
            "\\bdd\\s+if=|\\bmkfs(\\.[a-z0-9]+)?\\b|\\breboot\\s+(bootloader|recovery|edl)\\b|:\\(\\)\\{\\s*:\\|:\\s*&\\s*\\};:"
    )

    private val BASHISM_PATTERN = Regex("\\[\\[|\\bfunction\\s+[A-Za-z_]")

    fun validate(content: String): ScriptValidationReport {
        val bytes = content.toByteArray(Charsets.UTF_8).size
        val issues = mutableListOf<ScriptIssue>()

        if (content.isBlank()) {
            issues += ScriptIssue(1, IssueSeverity.ERROR, "Script is empty.")
            return ScriptValidationReport(false, 0, bytes, false, false, false, issues)
        }

        if (content.indexOf('\u0000') >= 0) {
            issues += ScriptIssue(1, IssueSeverity.ERROR, "File appears to be binary (contains NUL bytes), not a text shell script.")
            return ScriptValidationReport(false, 0, bytes, false, false, false, issues)
        }

        val lines = content.replace("\r\n", "\n").split("\n")
        val hasShebang = lines.firstOrNull()?.startsWith("#!") == true
        if (!hasShebang) {
            issues += ScriptIssue(1, IssueSeverity.INFO, "No shebang found (e.g. #!/system/bin/sh). Will run under Android sh.")
        }

        var inSingle = false
        var inDouble = false
        var ifDepth = 0
        var loopDepth = 0
        var caseDepth = 0
        var rootLikely = false
        var dangerous = false

        lines.forEachIndexed { idx, rawLine ->
            val lineNum = idx + 1
            val stripped = stripCommentsAndCheckQuotes(rawLine, inSingle, inDouble)
            inSingle = stripped.inSingle
            inDouble = stripped.inDouble
            val code = stripped.code.trim()
            if (code.isEmpty()) return@forEachIndexed

            if (DANGEROUS_PATTERN.containsMatchIn(code)) {
                dangerous = true
                issues += ScriptIssue(lineNum, IssueSeverity.WARNING, "High-risk destructive or reboot command detected.")
            }
            if (ROOT_PATTERN.containsMatchIn(code)) {
                rootLikely = true
                issues += ScriptIssue(
                    lineNum,
                    IssueSeverity.WARNING,
                    "Likely root-only command or kernel sysfs path (Shizuku shell UID 2000 normally cannot run this)."
                )
            }
            if (BASHISM_PATTERN.containsMatchIn(code)) {
                issues += ScriptIssue(
                    lineNum,
                    IssueSeverity.INFO,
                    "Bash-specific syntax detected; Android's default /system/bin/sh (mksh) may handle this differently."
                )
            }

            // Tokenize control-flow keywords at statement boundaries
            val segments = code.split(Regex("[;&|]+"))
            for (seg in segments) {
                val tokens = seg.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                if (tokens.isEmpty()) continue
                for (tok in tokens) {
                    when (tok) {
                        "if" -> ifDepth++
                        "fi" -> {
                            if (ifDepth == 0) issues += ScriptIssue(lineNum, IssueSeverity.ERROR, "Unexpected 'fi' without matching 'if'.")
                            else ifDepth--
                        }
                        "do" -> loopDepth++
                        "done" -> {
                            if (loopDepth == 0) issues += ScriptIssue(lineNum, IssueSeverity.ERROR, "Unexpected 'done' without matching 'do'.")
                            else loopDepth--
                        }
                        "case" -> caseDepth++
                        "esac" -> {
                            if (caseDepth == 0) issues += ScriptIssue(lineNum, IssueSeverity.ERROR, "Unexpected 'esac' without matching 'case'.")
                            else caseDepth--
                        }
                    }
                }
            }
        }

        if (inSingle) issues += ScriptIssue(lines.size, IssueSeverity.ERROR, "Unclosed single quote (').")
        if (inDouble) issues += ScriptIssue(lines.size, IssueSeverity.ERROR, "Unclosed double quote (\").")
        if (ifDepth > 0) issues += ScriptIssue(lines.size, IssueSeverity.ERROR, "Missing $ifDepth closing 'fi' statement(s).")
        if (loopDepth > 0) issues += ScriptIssue(lines.size, IssueSeverity.ERROR, "Missing $loopDepth closing 'done' statement(s).")
        if (caseDepth > 0) issues += ScriptIssue(lines.size, IssueSeverity.ERROR, "Missing $caseDepth closing 'esac' statement(s).")

        val valid = issues.none { it.severity == IssueSeverity.ERROR }
        return ScriptValidationReport(
            validSyntax = valid,
            lineCount = lines.size,
            byteSize = bytes,
            hasShebang = hasShebang,
            requiresRootLikely = rootLikely,
            hasDangerousPatterns = dangerous,
            issues = issues
        )
    }

    private data class QuoteScan(val code: String, val inSingle: Boolean, val inDouble: Boolean)

    private fun stripCommentsAndCheckQuotes(line: String, startSingle: Boolean, startDouble: Boolean): QuoteScan {
        var inSingle = startSingle
        var inDouble = startDouble
        var escaped = false
        val sb = StringBuilder(line.length)
        for (i in line.indices) {
            val ch = line[i]
            if (escaped) {
                sb.append(ch)
                escaped = false
                continue
            }
            if (ch == '\\' && !inSingle) {
                escaped = true
                sb.append(ch)
                continue
            }
            if (ch == '\'' && !inDouble) {
                inSingle = !inSingle
                sb.append(ch)
                continue
            }
            if (ch == '"' && !inSingle) {
                inDouble = !inDouble
                sb.append(ch)
                continue
            }
            if (ch == '#' && !inSingle && !inDouble && (i == 0 || line[i - 1].isWhitespace())) {
                break
            }
            sb.append(ch)
        }
        return QuoteScan(sb.toString(), inSingle, inDouble)
    }
}
