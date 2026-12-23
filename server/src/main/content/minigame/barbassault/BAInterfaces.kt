package content.minigame.barbassault

import content.minigame.barbassault.BarbAssault.Channel
import content.minigame.barbassault.BarbAssault.Role
import core.api.*
import core.game.diary.DiaryLevel
import core.game.interaction.InterfaceListener
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.player.link.music.MusicEntry
import org.rs09.consts.Music

/**
 * The game's own screens from the 530 cache: 484 Horn of Glory, 489 room count, 490 player status (the blackboard),
 * 491 Commander Connad's rewards, 492/493 recruitment (leader, recruit), 494 the next-wave timer, 495 the egg
 * launcher, 496 Captain Cain's tutorial, 497 wave complete, 256 the current team. Component numbers are read from
 * the cache's own layouts (their texts and tooltips); where a component's purpose was inferred from its position the
 * report lists it.
 */
class BAInterfaces : InterfaceListener {
    override fun defineInterfaceListeners() {
        on(HORN) { p, _, _, button, _, _ ->
            if (!isOpen(p, HORN)) return@on true
            val s = BASessions.of(p) ?: return@on true
            when (button) {
                in 13..15 -> s.call(p, Channel.EGG, button - 13, glory = true)
                in 16..19 -> s.call(p, Channel.STYLE, button - 16, glory = true)
                in 20..22 -> s.call(p, Channel.BAIT, button - 20, glory = true)
                in 23..25 -> s.call(p, Channel.POISON, button - 23, glory = true)
            }
            closeInterface(p)
            return@on true
        }
        on(LAUNCHER) { p, _, _, button, _, _ ->
            if (!isOpen(p, LAUNCHER)) return@on true
            val s = BASessions.of(p) ?: return@on true
            if (button == 72) { closeInterface(p); return@on true }
            val kind = when (button) { in 11..13 -> Kind.HEALER; in 24..26 -> Kind.RUNNER; in 37..39 -> Kind.FIGHTER; in 50..52 -> Kind.RANGER; else -> null }
            if (button == 56) s.fire(p, 3, null)
            else if (kind != null) {
                val first = when (kind) { Kind.HEALER -> 11; Kind.RUNNER -> 24; Kind.FIGHTER -> 37; Kind.RANGER -> 50 }
                // each target's row reads Poison (green), Explosive (red), Stun (blue)
                s.fire(p, intArrayOf(1, 0, 2)[button - first], kind)
            }
            return@on true
        }
        on(SHOP) { p, _, _, button, _, _ ->
            if (!isOpen(p, SHOP)) return@on true
            if (button == 209 || button == 208) { closeInterface(p); return@on true }
            if (button == CONFIRM) {
                val pick = getAttribute(p, PICK, -1)
                if (pick < 0) sendMessage(p, "Select a reward first.") else BARewards.buy(p, pick)
                shopTexts(p)
                return@on true
            }
            val row = ROWS.indexOf(button)
            if (row >= 0) {
                setAttribute(p, PICK, row)
                sendMessage(p, "Selected: ${BARewards.NAMES[row]}. Press Confirm to buy it.")
            }
            return@on true
        }
        on(RECRUIT) { p, _, _, button, _, _ ->
            if (!isOpen(p, RECRUIT)) return@on true
            when (button) {
                8, 9 -> BALobby.pick(p, Role.ATTACKER)
                10, 11 -> BALobby.pick(p, Role.DEFENDER)
                12, 13 -> BALobby.pick(p, Role.COLLECTOR)
                14, 15 -> BALobby.pick(p, Role.HEALER)
                16, 17 -> BALobby.answer(p, true)
                7, 18 -> BALobby.answer(p, false)
            }
            return@on true
        }
        on(LEADER) { p, _, _, button, _, _ ->
            if (!isOpen(p, LEADER)) return@on true
            when (button) {
                2, 3 -> { BALobby.decide(p, false); return@on true }
                4, 35 -> { BALobby.decide(p, true); return@on true }
                // the red crosses beside the second to the fifth name, top to bottom
                47 -> BALobby.kick(p, 0)
                27 -> BALobby.kick(p, 1)
                28 -> BALobby.kick(p, 2)
                29 -> BALobby.kick(p, 3)
                else -> return@on true
            }
            BALobby.teamOf(p)?.let { leaderScreen(p, it) }
            return@on true
        }
        on(TUTORIAL) { p, _, _, button, _, _ ->
            if (!isOpen(p, TUTORIAL)) return@on true
            val topic = button - 3
            if (topic !in TOPICS.indices) { if (button == 14 || button == 15) closeInterface(p); return@on true }
            val seen = getAttribute(p, "/save:ba:topics", 0) or (1 shl topic)
            setAttribute(p, "/save:ba:topics", seen)
            if (topic == REWARDS_TOPIC) finishTask(p, DiaryType.FREMENNIK, DiaryLevel.EASY, 3)
            if (topic == TOPICS.size - 1) BarbAssault.setTutorial(p, 2)
            // the queen's lesson hands out the Queen help book (OSRS wiki, Queen help book)
            if (topic == 6 && !inInventory(p, BarbAssault.QUEEN_HELP_BOOK) && freeSlots(p) > 0) addItem(p, BarbAssault.QUEEN_HELP_BOOK)
            closeInterface(p)
            sendNPCDialogueLines(p, BarbAssault.CAIN, core.game.dialogue.FacialExpression.ANGRY, false, *TOPICS[topic].second)
            return@on true
        }
        on(STATUS) { p, _, _, button, _, _ -> if (button == 31) closeInterface(p); return@on true }
        on(COMPLETE) { p, _, _, button, _, _ ->
            if (!isOpen(p, COMPLETE)) return@on true
            when (button) {
                73 -> closeInterface(p)
                66 -> breakdown(p, advanced = false)
                71 -> breakdown(p, advanced = true)
                74, 75, 77, 78 -> { closeInterface(p); shop(p) }
            }
            return@on true
        }
    }

    companion object {
        const val HORN = 484
        const val ROOM = 489
        const val STATUS = 490
        const val SHOP = 491
        const val LEADER = 492
        const val RECRUIT = 493
        const val TIMER = 494
        const val LAUNCHER = 495
        private const val NO_EGG = 20542
        const val TUTORIAL = 496
        const val COMPLETE = 497
        const val TEAM = 256
        const val CONFIRM = 213
        private const val PICK = "ba:shop-pick"
        private const val ROOM_SENT = "ba:room-sent"
        /** The reward shop's clickable rows, top to bottom: four level-ups, then [BARewards.NAMES]' items. */
        val ROWS = intArrayOf(81, 90, 97, 104, 111, 118, 125, 132, 139, 146, 153, 160, 167, 174, 181, 188)

        fun isOpen(p: Player, id: Int) = p.interfaceManager.opened?.id == id

        fun hornOfGlory(p: Player, s: BASession) {
            openInterface(p, HORN)
            for ((i, r) in listOf(Role.ATTACKER, Role.DEFENDER, Role.COLLECTOR, Role.HEALER).withIndex()) {
                val v = s.called[r.calls.ordinal]
                setInterfaceText(p, if (v < 0) "----------------------" else r.calls.labels[v], HORN, 5 + i)
            }
        }

        fun launcher(p: Player, s: BASession) {
            if (s.stock.all { it <= 0 }) { sendMessage(p, "There are no eggs in the hopper."); return } // OSRS wiki, Egg launcher
            openInterface(p, LAUNCHER)
            launcherCounts(p, s)
        }

        /** The eggs left, on the launcher's screen: when it opens, and again whenever anybody loads or fires one. */
        fun launcherCounts(p: Player, s: BASession) {
            // per target the counts read poison (green), explosive (red), stun (blue); 69 is the omega eggs
            for (col in 0 until 4) {
                setInterfaceText(p, "${s.stock[1]}", LAUNCHER, 57 + col * 3)
                setInterfaceText(p, "${s.stock[0]}", LAUNCHER, 58 + col * 3)
                setInterfaceText(p, "${s.stock[2]}", LAUNCHER, 59 + col * 3)
            }
            setInterfaceText(p, "${s.stock[3]}", LAUNCHER, 69)
            // a kind that has run out shows an empty slot (OSRS's script barbassault_turret_data, the same models)
            fun egg(child: Int, slot: Int, model: Int) = p.packetDispatch.sendModelOnInterface(if (s.stock[slot] > 0) model else NO_EGG, LAUNCHER, child, 0)
            for (first in intArrayOf(2, 15, 28, 41)) { egg(first, 1, 20544); egg(first + 1, 0, 20545); egg(first + 2, 2, 20543) }
            egg(53, 3, 20572)
        }

        /** The blackboard: points, levels and the next level's cost per role, and the player's wave. */
        fun status(p: Player) {
            openInterface(p, STATUS)
            setInterfaceText(p, "Player status for: ${p.username}", STATUS, 2)
            val order = listOf(Role.ATTACKER, Role.HEALER, Role.DEFENDER, Role.COLLECTOR)
            for ((i, r) in order.withIndex()) {
                val lv = BarbAssault.level(p, r)
                setInterfaceText(p, "${BarbAssault.points(p, r)}", STATUS, 10 + i)
                setInterfaceText(p, "$lv", STATUS, 15 + i)
                setInterfaceText(p, if (lv >= 5) "-" else "${BarbAssault.LEVEL_COST[lv + 1]}", STATUS, 20 + i)
                setInterfaceText(p, if (lv >= 5) "Max" else BARewards.levelText(r, lv + 1), STATUS, 27 + i)
            }
            setInterfaceText(p, "${BarbAssault.wave(p)}", STATUS, 25)
        }

        fun shop(p: Player) {
            openInterface(p, SHOP)
            removeAttribute(p, PICK)
            shopTexts(p)
        }

        private fun shopTexts(p: Player) {
            setInterfaceText(p, "Select your reward", SHOP, 210)
            setInterfaceText(p, "Confirm", SHOP, CONFIRM)
            setInterfaceText(p, "${BarbAssault.points(p, Role.ATTACKER)}", SHOP, 219)
            setInterfaceText(p, "${BarbAssault.points(p, Role.DEFENDER)}", SHOP, 220)
            setInterfaceText(p, "${BarbAssault.points(p, Role.COLLECTOR)}", SHOP, 221)
            setInterfaceText(p, "${BarbAssault.points(p, Role.HEALER)}", SHOP, 222)
            val levelRows = listOf(Triple(Role.ATTACKER, 82, 83), Triple(Role.COLLECTOR, 91, 92), Triple(Role.DEFENDER, 98, 99), Triple(Role.HEALER, 105, 106))
            for ((r, title, cost) in levelRows) {
                val next = BarbAssault.level(p, r) + 1
                if (next > 5) {
                    setInterfaceText(p, "${r.title} level 5 (maximum)", SHOP, title)
                    setInterfaceText(p, "-", SHOP, cost)
                    setInterfaceText(p, BARewards.levelText(r, 5), SHOP, title + 3)
                } else {
                    setInterfaceText(p, "${r.title} level up to $next", SHOP, title)
                    setInterfaceText(p, "${BarbAssault.LEVEL_COST[next]} ${r.title} points", SHOP, cost)
                    setInterfaceText(p, BARewards.levelText(r, next), SHOP, title + 3)
                }
            }
        }

        /** The recruit's screen: the team, the role they have picked, and once they accept, that it is the leader's turn. */
        fun recruitScreen(p: Player, t: BATeam) {
            if (!isOpen(p, RECRUIT)) openInterface(p, RECRUIT)
            val offer = t.offer
            setInterfaceText(p, p.username, RECRUIT, 6)
            setInterfaceText(p, "", RECRUIT, 19)
            setInterfaceText(p, "Please select a role!<br>Current Role: ${offer?.role?.title ?: "none"}", RECRUIT, 44)
            setInterfaceText(p, if (offer?.answered == true) "Waiting for ${t.leader.username} to accept..." else "", RECRUIT, 22)
            fillTeam(p, RECRUIT, t, 28, intArrayOf(39, 40, 41, 42, 43))
        }

        /** The leader's screen: the team with a cross to remove each, and the recruit's role and level in it while a place is on offer. */
        fun leaderScreen(p: Player, t: BATeam) {
            if (!isOpen(p, LEADER)) openInterface(p, LEADER)
            val offer = t.offer
            val role = offer?.role
            setInterfaceText(p, p.username, LEADER, 1)
            setInterfaceText(p, if (offer == null) "" else "${offer.target.username} selected role:", LEADER, 5)
            setInterfaceText(p, if (offer == null) "" else role?.title ?: "Waiting ...", LEADER, 6)
            setInterfaceText(p, if (offer == null) "" else "Level in role:", LEADER, 45)
            setInterfaceText(p, if (offer == null) "" else role?.let { "${BarbAssault.level(offer.target, it)}" } ?: "Waiting ...", LEADER, 46)
            fillTeam(p, LEADER, t, 15, intArrayOf(26, 31, 32, 33, 34))
        }

        /** Names in the first five "none set" rows, the leader's on top, roles in the next five, and each one's wave (a barbarian's is the team's). */
        private fun fillTeam(p: Player, iface: Int, t: BATeam, first: Int, waves: IntArray) {
            val members = t.roles.entries.sortedBy { it.key !== t.leader }
            for (i in 0 until 5) {
                val e = members.getOrNull(i)
                setInterfaceText(p, e?.key?.username ?: "none set", iface, first + i)
                setInterfaceText(p, e?.value?.title ?: "none set", iface, first + 5 + i)
                setInterfaceText(p, "${e?.key?.let { if (it.isArtificial) t.wave else BarbAssault.wave(it) } ?: 0}", iface, waves[i])
            }
        }

        /** The current team overlay (256): leader then players 1-4, with their roles. */
        fun teamOverlay(p: Player, t: BATeam) {
            openOverlay(p, TEAM)
            val members = listOf(t.leader) + t.roles.keys.filter { it !== t.leader }
            for (i in 0 until 5) {
                val m = members.getOrNull(i)
                setInterfaceText(p, if (m == null) "-----" else "${m.username} (${t.roles[m]?.title ?: "no role"})", TEAM, 6 + i)
            }
        }

        /** The room's count of players per role taken or, in the arrow room, wanted (489), opened with [open], else its lines sent when they changed. */
        fun roomCount(p: Player, wave: Int, open: Boolean) {
            val inRoom = core.game.world.repository.Repository.players.filter { it.isActive && BarbAssault.lobbyRoom(it.location) == wave }
            val counts = IntArray(5)
            for (o in inRoom) { val r = BALobby.teamOf(o)?.roles?.get(o) ?: BALobby.signedUp[o]; counts[r?.ordinal ?: 4]++ }
            val lines = listOf("# Players in room: ${inRoom.size}") + counts.map { "$it" }
            if (!open && getAttribute<List<String>?>(p, ROOM_SENT, null) == lines) return
            if (open) openOverlay(p, ROOM)
            setAttribute(p, ROOM_SENT, lines)
            setInterfaceText(p, lines[0], ROOM, 0)
            for (i in 0 until 5) setInterfaceText(p, lines[1 + i], ROOM, 6 + i)
        }

        /**
         * The wave room's overlays shut: the room count (489) or countdown (494), and the team (256). The team's sits in a
         * pane of its own, so the client holds it beside the other while the world tracks one overlay: it is closed by
         * name, or it lingered on the screen after its room was left (into the arena, Soul Wars, anywhere a teleport went).
         */
        fun closeLobby(p: Player) {
            removeAttribute(p, ROOM_SENT)
            if (p.interfaceManager.overlay?.id.let { it == ROOM || it == TIMER || it == TEAM }) closeOverlay(p)
            p.interfaceManager.close(core.game.component.Component(TEAM))
        }

        fun countdown(p: Player, ticks: Int) {
            if (p.interfaceManager.overlay?.id != TIMER) openOverlay(p, TIMER)
            setInterfaceText(p, "Next wave in:", TIMER, 1)
            setInterfaceText(p, "${core.tools.ticksToSeconds(ticks.coerceAtLeast(0))} secs", TIMER, 0)
            setInterfaceText(p, "(Exit room to cancel)", TIMER, 2)
        }

        /**
         * Cain's tune plays while he teaches (OSRS wiki, Cain's Tutorial): from his topics to the end of what he says. Then
         * the lobby's own comes back; [tutorOver] is asked every tick. The lobby is one area with the wave rooms, so no
         * border would bring it back.
         */
        private const val CAINS_TUTORIAL = 212
        private const val TUTOR = "ba:tutor-music"

        fun tutorOver(p: Player) {
            if (!getAttribute(p, TUTOR, false) || isOpen(p, TUTORIAL) || p.interfaceManager.hasChatbox()) return
            // another track since (an area's, or one they chose): it stays
            if (p.musicPlayer.currentMusicId == CAINS_TUTORIAL) {
                p.musicPlayer.playArea(MusicEntry.forId(Music.LEGION_66))
                if (p.musicPlayer.isPlaying) return
            }
            removeAttribute(p, TUTOR)
        }

        fun tutorial(p: Player) {
            openInterface(p, TUTORIAL)
            setAttribute(p, TUTOR, true)
            p.musicPlayer.unlock(CAINS_TUTORIAL)
            setInterfaceText(p, "Barbarian Assault: Captain Cain's training", TUTORIAL, 2)
            val seen = getAttribute(p, "/save:ba:topics", 0)
            for ((i, t) in TOPICS.withIndex()) setInterfaceText(p, (if (seen and (1 shl i) != 0) "<col=00ff00>" else "") + t.first, TUTORIAL, 3 + i)
        }

        /**
         * The wave-complete screen (497): the role, its points for the wave and in all, and whether they buy its next level (layer
         * 70), and behind "Advanced Breakdown" the tally row by row (layer 60), the team's points and the player's own.
         */
        fun waveComplete(p: Player, role: Role, s: BASession, team: Int, own: Int, total: Int) {
            openInterface(p, COMPLETE)
            val counts = intArrayOf(s.runnersEscaped, s.rangersKilled, s.fightersKilled, s.healersKilled, s.runnersKilled, s.hpHealed,
                s.wrongPoison, s.eggsCollected - s.eggsExploded, s.wrongAttacks)
            val teams = s.teamRows(); val owns = s.roleRows(role)
            for (i in counts.indices) {
                setInterfaceText(p, "${counts[i]}", COMPLETE, 15 + i)
                setInterfaceText(p, "${teams[i]}", COMPLETE, 25 + i)
                setInterfaceText(p, "${owns[i]}", COMPLETE, OWN_ROWS[i])
            }
            setInterfaceText(p, "$team", COMPLETE, 34)
            setInterfaceText(p, "$own", COMPLETE, 48)
            for (c in intArrayOf(50, 68)) setInterfaceText(p, "$total", COMPLETE, c)
            for (c in intArrayOf(38, 65)) setInterfaceText(p, role.title, COMPLETE, c)
            for (c in intArrayOf(58, 69)) setInterfaceText(p, "${BarbAssault.points(p, role)}", COMPLETE, c)
            val level = BarbAssault.level(p, role)
            val buys = level < 5 && BarbAssault.points(p, role) >= BarbAssault.LEVEL_COST[level + 1]
            setComponentVisibility(p, COMPLETE, 76, buys)
            setComponentVisibility(p, COMPLETE, 79, !buys)
            breakdown(p, advanced = false)
        }
        /** The player's own points by row, top to bottom. */
        private val OWN_ROWS = intArrayOf(39, 43, 42, 40, 41, 44, 46, 45, 47)

        private fun breakdown(p: Player, advanced: Boolean) {
            setComponentVisibility(p, COMPLETE, 60, !advanced)
            setComponentVisibility(p, COMPLETE, 70, advanced)
        }

        fun queenComplete(p: Player, role: Role, s: BASession) {
            openInterface(p, COMPLETE)
            for (c in intArrayOf(4, 5, 60, 70)) setComponentVisibility(p, COMPLETE, c, true)
            setComponentVisibility(p, COMPLETE, 61, false)
            setInterfaceText(p, "80 ${role.title} points<br>5 points in each other role<br><br>Total Honour Points in role:<br>${BarbAssault.points(p, role)}", COMPLETE, 64)
        }

        /** Captain Cain's training: each topic's title and his words (written from the OSRS wiki's role guides). */
        val TOPICS: List<Pair<String, Array<String>>> = listOf(
            "The arena" to arrayOf("The Penance crawl up out of the caves to the north of the arena. Five of you go down: an attacker, a defender, a collector and a healer, and the fifth takes whichever role you need.",
                "Every thirty seconds the Penance change their weakness. Your partner tells you the new one through your horn, and you tell your partner theirs. Calling is everything down there!"),
            "Attacker" to arrayOf("The attacker fights the Penance fighters and rangers. They're only hurt by one style at a time: controlled, accurate, aggressive or defensive; bronze, iron, steel or mithril arrows; wind, water, earth or fire spells.",
                "Your collector calls the style. Hit them wrong and you'll take the blow yourself, and the team loses honour. You call the egg colour to your collector."),
            "Defender" to arrayOf("The defender stops the runners getting to the lure cave in the south wall. Drop the bait your healer calls - tofu, worms or crackers - by the traps, and a runner that eats it there dies.",
                "Bait dropped on the wrong call makes them sick and sends them north. A trap takes two runners, then you fix it with a hammer and a log from the north of the arena. You call the poisoned food to your healer."),
            "Collector" to arrayOf("The collector picks up the eggs the Penance drop, but only the colour the attacker calls. Pick the wrong one up and it explodes in your hands!",
                "Load red, green and blue eggs into the egg launchers on the hills. You call the attack style to your attacker."),
            "Healer" to arrayOf("The healer kills the Penance healers with poisoned food: tofu, worms or meat, whichever the defender calls. Use it on them. The wrong food costs the team honour.",
                "Fill your vial at the spring and use it on anyone who calls for a medic. You call the bait to your defender."),
            "Egg launcher" to arrayOf("Anybody can fire the egg launcher once the collector has loaded it. Red eggs explode, green eggs poison and blue eggs stun. It doesn't cost you honour to use it.",
                "The Horn of Glory in the south-east corner calls to anyone, if somebody forgets to call."),
            "The Penance Queen" to arrayOf("On the tenth wave the Penance Queen rises from the trapdoor once her Penance are dead. Only omega eggs hurt her.",
                "The collector picks up her yellow eggs, the healer dunks them in a poison crater, the attacker pushes spikes from the mushrooms into them, the defender dunks them in the lava, and the collector loads them. Then shoot her!"),
            "Honour points" to arrayOf("Every wave you win earns honour points in your role, more for a good team and a good job. Kill the queen and you get eighty in your role and five in each of the others.",
                "Fail your role and the whole team suffers for it. Points stay with you; each role has its own."),
            "Rewards" to arrayOf("Commander Connad trades your points. Raise a role's level to fight better in it: harder hits, a bigger egg bag, a longer lure, stronger healing.",
                "Or buy Penance armour: hats, gloves, boots, the skirt and the fighter torso, or a granite body. Or gamble your points for a bag of prizes."),
            "Ready for battle" to arrayOf("That's all you need to know, soldier! Take the ladder down to the wave rooms, form a team, and give those Penance what for!"))
        private const val REWARDS_TOPIC = 8
    }
}
