package content.minigame.clanwars

import core.api.addDialogueAction
import core.api.sendDialogueOptions
import core.game.activity.ActivityManager
import core.game.node.entity.player.Player
import core.game.system.communication.ClanRepository
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * Between a challenge's acceptance and the war: the arena, the victory rule and the size. A person among the two
 * leaders picks them (the challenger, if both are people) from three option menus; leaders who are both bots take the
 * next arena in rotation, knock-out, at the size they agreed. A person who walks away from the menus gets the
 * rotation's arena, knock-out and as many a side as their own clan has in the hall after [PICK_TICKS].
 */
object ClanWarsSetup {
    /** a minute to read five arenas, four rules and five sizes */
    val PICK_TICKS get() = (60_000L / core.ServerConstants.TICK_MS).toInt()
    private var rotation = 0
    private val pending = HashMap<ClanRepository, Pair<Player, Player>>()

    /** The next arena in rotation: each war in turn on another map. */
    fun nextArena(): ClanWarsArena {
        rotation = (rotation + 1) % ClanWarsArena.values().size
        return ClanWarsArena.values()[rotation]
    }

    /** True while [clan] is choosing (or being chosen for) the terms of a war. */
    fun isPending(clan: ClanRepository?) = clan != null && pending.containsKey(clan)

    /** A challenge's short line: how many are in the clan, their median and highest combat levels. */
    fun details(clan: ClanRepository): String {
        val levels = clan.players.mapNotNull { it.player }.filter { it.isActive }.map { it.properties.currentCombatLevel }.sorted()
        if (levels.isEmpty()) return "${clan.name}: nobody online."
        val median = if (levels.size % 2 == 1) levels[levels.size / 2] else (levels[levels.size / 2 - 1] + levels[levels.size / 2]) / 2
        val n = levels.size
        return "${clan.name}: $n ${if (n == 1) "player" else "players"}, median combat $median, highest ${levels.last()}."
    }

    /** [acceptor] took up [challenger]'s challenge; [size] is what two bot leaders agreed (people choose theirs). */
    @JvmOverloads
    fun accepted(acceptor: Player, challenger: Player, size: Int = 0) {
        val a = acceptor.communication.clan ?: return
        val c = challenger.communication.clan ?: return
        val person = listOf(challenger, acceptor).firstOrNull { !it.isArtificial }
        if (person == null) return begin(challenger, acceptor, ClanWarSettings(nextArena(), ClanWarsVictory.KNOCK_OUT, size))
        pending[a] = challenger to acceptor
        pending[c] = challenger to acceptor
        var arena: ClanWarsArena? = null
        var victory: ClanWarsVictory? = null
        var done = false
        fun settle(settings: ClanWarSettings) {
            if (done) return
            done = true
            pending.remove(a); pending.remove(c)
            begin(challenger, acceptor, settings)
        }
        val arenas = ClanWarsArena.values()
        // a choice left unanswered from some earlier menu would be the one this click answered, and the arena was then
        // never chosen (the rotation's came up instead): this menu's answer is the only one waiting
        person.dialogueInterpreter.actions.clear()
        sendDialogueOptions(person, "Choose the arena", *arenas.map { it.title }.toTypedArray())
        addDialogueAction(person) { p, button ->
            arena = arenas.getOrNull(button - 2) ?: arenas[0]
            val rules = ClanWarsVictory.values()
            sendDialogueOptions(p, "How is the war won?", *rules.map { it.title }.toTypedArray())
            addDialogueAction(p) { q, b ->
                victory = rules.getOrNull(b - 2) ?: ClanWarsVictory.KNOCK_OUT
                val sizes = ClanWarSettings.SIZES
                sendDialogueOptions(q, "How many a side?", *sizes.map { it.second }.toTypedArray())
                addDialogueAction(q) { _, n -> settle(ClanWarSettings(arena!!, victory!!, (sizes.getOrNull(n - 2) ?: sizes.last()).first)) }
            }
        }
        GameWorld.Pulser.submit(object : Pulse(PICK_TICKS) {
            override fun pulse(): Boolean {
                if (!done) {
                    person.dialogueInterpreter.actions.clear()
                    person.interfaceManager.closeChatbox()
                    // as many a side as the person's clan has in the hall: a lone challenger gets one fighter to face
                    val present = (person.communication.clan?.players ?: emptyList()).count {
                        val m = it.player
                        m != null && m.isActive && !m.isArtificial && m.location.withinDistance(ClanWarsActivityPlugin.HALL_CENTRE, 32)
                    }
                    settle(ClanWarSettings(arena ?: nextArena(), victory ?: ClanWarsVictory.KNOCK_OUT, present.coerceAtLeast(1)))
                }
                return true
            }
        })
    }

    private fun begin(challenger: Player, acceptor: Player, settings: ClanWarSettings) {
        val c = challenger.communication.clan
        val a = acceptor.communication.clan
        if (!challenger.isActive || !acceptor.isActive || c == null || a == null || c === a || c.clanWar != null || a.clanWar != null) {
            for (p in listOf(challenger, acceptor)) p.sendMessage("The clan war could not begin.")
            return
        }
        platform.live.Update.refusal("clan wars")?.let { why -> for (p in listOf(challenger, acceptor)) p.sendMessage(why); return }
        challenger.setAttribute(ClanWarsActivityPlugin.SETTINGS, settings)
        try {
            ActivityManager.start(challenger, "Clan wars", false, acceptor)
        } finally {
            challenger.removeAttribute(ClanWarsActivityPlugin.SETTINGS)
        }
    }
}
