package content.system.groupironman

import core.ServerConstants
import core.api.PersistWorld
import core.game.container.Container
import core.game.container.ContainerType
import core.game.container.SortType
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.IronmanMode
import core.game.node.item.Item
import core.game.world.repository.Repository
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.parser.JSONParser
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Group Iron Man, as Old School RuneScape has it: a group of two to five Iron Men, formed as Tutorial Island ends (the
 * Magic Tutor: a member starts it and invites players by name; an invited player accepts there). Between members of one
 * group, trade, each other's drops, drops of monsters only the group damaged, and assist are allowed; with everyone else
 * the Standard rules hold. A group shares one storage ([GroupStorage]) of [SLOTS] slots.
 *
 * The groups are this world's, kept beside its saves ([file]): one file, written whole whenever a group or its storage
 * changes, through the saves' own writer thread so a move's player save and storage write land in the order they were
 * asked for, and read once the live state may be touched (after a ship's standby hold).
 */
object GroupIronman {
    const val MAX = 5
    /** The names a group has invited at a time: a new one past them takes the oldest's place. */
    const val MAX_INVITES = 20
    const val SLOTS = 200
    const val NAME_LENGTH = 12

    class Group(var name: String, val members: MutableList<String> = ArrayList(), val invites: MutableSet<String> = LinkedHashSet()) {
        val storage = Container(SLOTS, ContainerType.ALWAYS_STACK, SortType.HASH)
    }

    private val groups = ArrayList<Group>()

    /** Where the groups are kept: beside the saves, which they belong with. */
    @Volatile var file: () -> File = { File(ServerConstants.PLAYER_SAVE_PATH ?: "data/players/", "groups/group-ironman.json") }

    fun key(name: String) = name.trim().lowercase().replace(' ', '_')

    @Synchronized fun all(): List<Group> = groups.toList()

    @Synchronized fun of(name: String): Group? = key(name).let { k -> groups.firstOrNull { k in it.members } }

    fun of(p: Player): Group? = if (p.ironmanManager.mode == IronmanMode.GROUP) of(p.name) else null

    /** Whether [a] and [b] are two Group Iron Men of one group. */
    @JvmStatic fun same(a: Player, b: Player?): Boolean {
        if (b == null || a === b) return false
        val g = of(a) ?: return false
        return g === of(b)
    }

    /** Whether every player in [uids] (an NPC's damage log) is [p] or [p]'s groupmate. */
    @JvmStatic fun onlyGroup(p: Player, uids: Collection<Int>): Boolean =
        of(p) != null && uids.all { it == p.details.uid || same(p, Repository.getPlayerByUid(it)) }

    /** Starts a group named [name] with [p] its first member; an error to tell [p], or null. */
    @Synchronized fun create(p: Player, name: String): String? = if (platform.relay.Crossing.handed) "That's busy for a moment. Try again." else create(p.name, name) ?: run { p.ironmanManager.mode = IronmanMode.GROUP; null }

    /** Starts a group named [name] with the character [member] its first member, by name: one not made yet takes the
     *  mode at its first login (platform.agent.Tutorial). An error to tell its maker, or null. */
    @Synchronized fun create(member: String, name: String): String? {
        val n = name.trim().replace(Regex("\\s+"), " ")
        if (of(member) != null) return "You are already in a group."
        if (n.isEmpty() || n.length > NAME_LENGTH || !n.matches(Regex("[A-Za-z0-9 ]+"))) return "A group's name is 1 to $NAME_LENGTH letters, numbers and spaces."
        if (groups.any { it.name.equals(n, true) }) return "There is already a group called $n."
        groups += Group(n, arrayListOf(key(member)))
        save()
        return null
    }

    /** [p] invites [who] into [p]'s group: what to tell [p]. */
    fun invite(p: Player, who: String): String = if (platform.relay.Crossing.handed) "That's busy for a moment. Try again." else invite(p.username, who)

    /** The member [by] invites [who], by name, made yet or not: what to tell [by]. */
    @Synchronized fun invite(by: String, who: String): String {
        val g = of(by) ?: return "You are not in a group."
        val k = key(who)
        return when {
            k.isEmpty() || k.length > NAME_LENGTH -> "That is not a player's name."
            k in g.members -> "$who is in your group already."
            of(k) != null -> "$who is in another group."
            g.members.size >= MAX -> "Your group is full: a group holds $MAX players."
            !g.invites.add(k) -> "You have invited $who already."
            else -> { if (g.invites.size > MAX_INVITES) g.invites -= g.invites.first(); save(); Repository.getPlayerByName(k)?.sendMessage("$by has invited you to the Iron Man group ${g.name}. Accept it at the Magic Tutor.")
                "You invite $who to ${g.name}. They accept with the Magic Tutor, before they leave Tutorial Island." }
        }
    }

    fun invitesFor(p: Player): List<Group> = invitesFor(p.name)

    @Synchronized fun invitesFor(name: String): List<Group> = key(name).let { k -> groups.filter { k in it.invites } }

    /** [p] accepts [g]'s invitation: an error to tell [p], or null. */
    @Synchronized fun join(p: Player, g: Group): String? = if (platform.relay.Crossing.handed) "That's busy for a moment. Try again." else join(p.name, g) ?: run { p.ironmanManager.mode = IronmanMode.GROUP; null }

    /** The character [member] accepts [g]'s invitation, by name, as [create]'s does: an error, or null. */
    @Synchronized fun join(member: String, g: Group): String? {
        val k = key(member)
        if (of(k) != null) return "You are already in a group."
        if (g !in groups || k !in g.invites) return "That invitation is gone."
        if (g.members.size >= MAX) return "${g.name} is full: a group holds $MAX players."
        g.invites -= k
        g.members += k
        save()
        return null
    }

    /** [p], still on Tutorial Island, picks another mode: out of the group, which ends if that left it empty. */
    fun leaveIsland(p: Player) = leaveIsland(p.name)

    /** The character [name] leaves its group before leaving the island; [reinvite] keeps its invitation (a join taken back). */
    @Synchronized fun leaveIsland(name: String, reinvite: Boolean = false) {
        val g = of(name) ?: return
        g.members -= key(name)
        if (reinvite) g.invites += key(name)
        if (g.members.isEmpty() && g.storage.itemCount() == 0) groups -= g
        save()
    }

    /** A character renamed: its place in a group and its invitations go with it. */
    @Synchronized fun rename(old: String, new: String): Boolean {
        val (o, n) = key(old) to key(new)
        var moved = false
        for (g in groups) {
            if (g.members.remove(o)) { g.members += n; moved = true }
            if (g.invites.remove(o)) { g.invites += n; moved = true }
        }
        if (moved) save()
        return moved
    }

    /** A character erased: its name, free for another, joins no group by it. */
    @Synchronized fun forget(name: String) {
        val k = key(name)
        if (groups.any { k in it.members || k in it.invites }) {
            groups.forEach { it.members -= k; it.invites -= k }
            save()
        }
    }

    /** The groups as their file holds them. */
    @Synchronized fun render(): String {
        val list = JSONArray()
        for (g in groups) {
            val items = JSONArray()
            g.storage.toArray().forEach { it?.let { i -> items.add(JSONObject(mapOf("id" to i.id, "amount" to i.amount, "charge" to i.charge))) } }
            list.add(JSONObject(mapOf("name" to g.name, "members" to JSONArray().also { it.addAll(g.members) },
                "invites" to JSONArray().also { it.addAll(g.invites) }, "storage" to items)))
        }
        return JSONObject(mapOf("groups" to list)).toJSONString()
    }

    /** The groups from [text] (a file [render] wrote), in place of those held. */
    @Synchronized fun load(text: String) {
        groups.clear()
        val root = JSONParser().parse(text) as JSONObject
        for (o in root["groups"] as JSONArray) {
            o as JSONObject
            val g = Group(o["name"] as String, (o["members"] as JSONArray).map { it as String }.toMutableList(), (o["invites"] as JSONArray).map { it as String }.toMutableSet())
            for (i in o["storage"] as JSONArray) {
                i as JSONObject
                g.storage.add(Item((i["id"] as Number).toInt(), (i["amount"] as Number).toInt(), (i["charge"] as Number).toInt()), false)
            }
            groups += g
        }
    }

    @Synchronized fun clear() = groups.clear()

    /** The groups' text now, written after whatever the saves' writer holds already (a move's player save before it). */
    fun save() {
        val text = render()
        val f = file()
        PlayerSaver.after { writeNow(f, text) }
    }

    /** As a player's save: to a temp file forced to disk, then renamed over the file in one step. */
    fun writeNow(f: File, text: String) {
        f.parentFile.mkdirs()
        val tmp = File(f.path + ".tmp")
        FileOutputStream(tmp).use { it.write(text.toByteArray(Charsets.UTF_8)); it.fd.sync() }
        Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    fun read() {
        val f = file()
        if (f.isFile) load(f.readText()) else clear()
    }
}

/** Reads the groups with the world's other live state, and writes them last at shutdown. */
class GroupIronmanStore : PersistWorld {
    override fun parse() = GroupIronman.read()
    override fun save() { val f = GroupIronman.file(); val text = GroupIronman.render(); PlayerSaver.after { GroupIronman.writeNow(f, text) }.get() }
}
