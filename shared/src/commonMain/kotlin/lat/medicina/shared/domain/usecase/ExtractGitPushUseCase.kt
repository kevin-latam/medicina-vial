package lat.medicina.shared.domain.usecase

import lat.medicina.shared.domain.model.GitPush

/**
 * Parses a shell command line for a `git push` invocation (GH-600 Domain 6).
 *
 * Only the part of the line after `git push` is considered, and parsing stops at the next shell
 * operator, so a chained command (`./gradlew build && git push origin master`) is attributed to the
 * push rather than to the first command. Returns `null` when the line contains no push at all.
 */
class ExtractGitPushUseCase {

    operator fun invoke(command: String): GitPush? = extractAll(command).firstOrNull()

    fun extractAll(command: String): List<GitPush> =
        SEGMENT_SEPARATOR.split(command).mapNotNull(::parseSegment)

    private fun parseSegment(segment: String): GitPush? {
        val tokens = segment.trim().split(WHITESPACE).filter { it.isNotEmpty() }
        val gitIndex = tokens.indexOfFirst { it == "git" || it.endsWith("/git") }
        val subcommandIndex = if (gitIndex == -1) -1 else findSubcommandIndex(tokens, gitIndex + 1)
        if (subcommandIndex == -1 || tokens.getOrNull(subcommandIndex) != "push") return null

        val stop = (subcommandIndex + 1 until tokens.size)
            .firstOrNull { tokens[it].startsWith(">") || tokens[it].startsWith("<") }
            ?: tokens.size
        val args = tokens.subList(subcommandIndex + 1, stop).map { it.trim('\'', '"') }

        val positional = extractPositionalArgs(args)
        // Positional order is [remote, refspec...]; without a refspec the target is unprovable.
        val refspecs = positional.drop(1)
        val forced = args.any(::isForceFlag) || refspecs.any { it.startsWith("+") }
        val targets = refspecs.map { spec ->
            spec.substringAfterLast(':').removePrefix("+").removePrefix("refs/heads/")
        }

        return GitPush(targets = targets, refspecs = refspecs, forced = forced)
    }

    private fun findSubcommandIndex(tokens: List<String>, startIndex: Int): Int {
        var i = startIndex
        while (i < tokens.size && tokens[i].startsWith("-")) {
            i += if (tokens[i] in GLOBAL_VALUE_FLAGS) 2 else 1
        }
        return i
    }

    private fun extractPositionalArgs(args: List<String>): List<String> {
        val positional = mutableListOf<String>()
        var i = 0
        while (i < args.size) {
            val arg = args[i]
            when {
                arg in PUSH_VALUE_FLAGS -> i += 2
                arg.startsWith("-") -> i += 1
                else -> {
                    positional.add(arg)
                    i += 1
                }
            }
        }
        return positional
    }

    private fun isForceFlag(arg: String): Boolean =
        arg == "--force" ||
            arg == "--force-with-lease" ||
            arg.startsWith("--force-with-lease=") ||
            (arg.startsWith("-") && !arg.startsWith("--") && 'f' in arg)

    private companion object {
        val SEGMENT_SEPARATOR = Regex("""&&|\|\||[;|\n]""")
        val WHITESPACE = Regex("""\s+""")
        val GLOBAL_VALUE_FLAGS = setOf("-C", "-c", "--git-dir", "--work-tree", "--namespace", "--config-env")
        val PUSH_VALUE_FLAGS = setOf("-o", "--push-option", "--repo", "--receive-pack", "--exec")
    }
}
