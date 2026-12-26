package academy.cache

import java.nio.file.Files
import java.nio.file.Path
import java.util.zip.ZipFile

/**
 * The pieces of other builds' caches (rs575/ to rs2013/, osrs/). Each is read at its own path: the loose file when there
 * is one, else from the archive of the nearest folder above it that has one (rs601/frames.zip holds rs601/frames/;
 * pieces.py packs them, README.md says how).
 */
object Pieces {
    private class Archive(val folder: Path) {
        val zip = ZipFile("$folder.zip")
        /** Each folder's file names. */
        val names = zip.entries().asSequence().map { it.name }.groupBy({ it.substringBeforeLast('/', "") }, { it.substringAfterLast('/') })
        fun rel(path: Path) = folder.relativize(path).joinToString("/")
    }

    private val archives = HashMap<Path, Archive?>()

    /** The archive that holds what is in [folder]. */
    private fun archive(folder: Path): Archive? = generateSequence(folder) { it.parent }.firstNotNullOfOrNull { f ->
        archives.getOrPut(f) { if (Files.exists(f.resolveSibling("${f.fileName}.zip"))) Archive(f) else null }
    }

    private fun packed(path: Path): ByteArray? {
        val p = path.toAbsolutePath().normalize()
        val archive = archive(p.parent) ?: return null
        return archive.zip.getEntry(archive.rel(p))?.let { e -> archive.zip.getInputStream(e).use { it.readAllBytes() } }
    }

    fun exists(path: Path): Boolean = Files.exists(path) || packed(path) != null

    fun read(path: Path): ByteArray =
        if (Files.exists(path)) Files.readAllBytes(path) else checkNotNull(packed(path)) { "$path: no such piece, loose or packed" }

    /** The numbers of [dir]'s pieces (<number>.dat), sorted. */
    fun ids(dir: Path): List<Int> {
        val d = dir.toAbsolutePath().normalize()
        val names = d.toFile().list().orEmpty().toSet() + archive(d)?.let { it.names[it.rel(d)] }.orEmpty()
        return names.filter { it.endsWith(".dat") }.mapNotNull { it.removeSuffix(".dat").toIntOrNull() }.sorted()
            .also { check(it.isNotEmpty()) { "$dir: no pieces, loose or packed" } }
    }
}
