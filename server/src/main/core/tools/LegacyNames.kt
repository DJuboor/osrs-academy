package core.tools

import core.api.log
import java.io.File
import java.nio.file.Files
import java.sql.Connection
import java.sql.SQLException

/**
 * The project's old name, "lab", wherever something written under it is read now: a world's data folder, a
 * player's save, a database table, a marker file. Each is moved or read under the new name (academy); nothing writes
 * the old one, so these go once every world, save and table has been through them.
 */
object LegacyNames {
    private val SAVE_KEY = Regex("lab([A-Z]\\w*)")

    /**
     * A world's data/lab moved into data/academy: each entry data/academy lacks (the host's tokens, world-preset.json,
     * co-pilot files, moderation.db...) goes over whole; where both have one (the build's own files, which the deploy
     * lays into data/academy before the world starts) the new one stays. data/lab is gone after.
     */
    fun moveDataFolder(data: File) {
        val old = File(data, "lab")
        if (!old.isDirectory) return
        val moved = merge(old, File(data, "academy"))
        old.deleteRecursively()
        log(LegacyNames::class.java, Log.INFO, "moved $moved entries of ${old.path} into ${File(data, "academy").path}")
    }

    private fun merge(from: File, to: File): Int {
        to.mkdirs()
        var n = 0
        for (f in from.listFiles().orEmpty()) {
            val t = File(to, f.name)
            if (!t.exists()) { Files.move(f.toPath(), t.toPath()); n++ }
            else if (f.isDirectory && t.isDirectory) n += merge(f, t)
        }
        return n
    }

    /** [dir]/[name], its old [old] renamed to it first where only that one is there. */
    fun file(dir: File, name: String, old: String): File {
        val f = File(dir, name)
        val was = File(dir, old)
        if (!f.exists() && was.exists()) was.renameTo(f)
        return f
    }

    /** A save as read from disk, its old names made new: top-level keys labX (labSlayerRewards) and attributes lab:... */
    @Suppress("UNCHECKED_CAST")
    fun upgradeSave(save: MutableMap<Any?, Any?>): MutableMap<Any?, Any?> {
        for (k in save.keys.mapNotNull { it as? String }.filter { SAVE_KEY.matches(it) }) {
            val v = save.remove(k)
            save.putIfAbsent(SAVE_KEY.replace(k, "academy$1"), v)
        }
        for (a in (save["attributes"] as? List<*>).orEmpty()) {
            val attr = a as? MutableMap<Any?, Any?> ?: continue
            attr["key"] = attribute(attr["key"]?.toString() ?: continue)
        }
        return save
    }

    /** An attribute's key under its new name: lab:x (and /save:lab:x) as academy:x. */
    fun attribute(key: String): String = when {
        key.startsWith("lab:") -> "academy:" + key.removePrefix("lab:")
        key.startsWith("/save:lab:") -> "/save:academy:" + key.removePrefix("/save:lab:")
        else -> key
    }

    /** The account group's tables lab_x renamed academy_x where only the old one is there (the first world of the
     *  group to start after the rename does it; another starting at once finds it done). */
    fun renameTables(c: Connection, vararg tables: String) {
        for (t in tables) {
            val old = "lab_" + t.removePrefix("academy_")
            if (t == old || exists(c, t) || !exists(c, old)) continue
            try {
                c.createStatement().use { it.executeUpdate("ALTER TABLE $old RENAME TO $t") }
            } catch (e: SQLException) {
                if (exists(c, t)) continue
                // the worlds' database user may not drop a table (deploy/host/db-user.sh) and a rename drops the old one,
                // so every login failed: the rows are copied to the new name, the old table left
                try { c.createStatement().use { it.executeUpdate("CREATE TABLE $t LIKE $old") } }
                catch (e2: SQLException) { if (exists(c, t)) continue; throw e }
                c.createStatement().use { it.executeUpdate("INSERT INTO $t SELECT * FROM $old") }
            }
        }
    }

    private fun exists(c: Connection, table: String): Boolean =
        c.metaData.getTables(c.catalog, null, table, null).use { it.next() }
}
