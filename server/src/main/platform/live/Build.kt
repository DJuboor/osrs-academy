package platform.live

/**
 * The commit this world runs: the jar's own `academy-build.txt` (research/rl/pool.sh jar stamps it in), else the data folder's
 * `academy/build.txt` (deploy/stack.sh's image, host-test's copy). A pool world's data folder is the template's, which
 * named the tree the template came from, not the jar a JAR= world ran.
 */
object Build {
    fun current(): String? =
        Build::class.java.classLoader.getResourceAsStream("academy-build.txt")?.use { it.readBytes().toString(Charsets.UTF_8).trim() }
            ?: java.io.File(core.ServerConstants.DATA_PATH ?: "data", "academy/build.txt").takeIf { it.exists() }?.readText()?.trim()
}
