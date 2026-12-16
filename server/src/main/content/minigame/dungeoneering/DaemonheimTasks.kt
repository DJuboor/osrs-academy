package content.minigame.dungeoneering

import content.diary.DiaryJournal
import core.api.*
import core.game.component.Component
import core.game.node.entity.Entity
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.system.task.Pulse
import core.game.world.GameWorld

/**
 * 2013's Daemonheim Tasks (10 September 2013; the 2013-11-10 Daemonheim Tasks page): four sets, each finished set
 * raising the Daemonheim aura a tier, claimed from Thok. Only the tasks whose content this world has are here
 * (a set completes when its built tasks are done); the rest are named in [LEFT_OUT] and the README. 530 has no
 * aura slot, so the aura is the tier claimed, its effects working inside Daemonheim as the worn aura's did.
 */
object DaemonheimTasks {
    val SETS = listOf("Easy", "Medium", "Hard", "Elite")

    /** Its name on the Achievement Diary list, in its journal and in the chat. */
    const val NAME = "Daemonheim"

    /** A task: its set (0-3), its key in the save, the page's name and description. */
    enum class Task(val set: Int, val title: String, val text: String) {
        SETTING_UP(0, "Setting Up", "Make a full suit of tier 1 armour (helm, body, legs, boots, gloves)."),
        NOT_ALONE(0, "It's Dangerous to go Alone", "Complete a dungeon in a team of more than 1."),
        LONE(0, "The Lone Dungeoneer", "Complete a dungeon solo."),
        FROM_THE_TOP(0, "Take it from the top", "Reset your current floor progress."),
        CHANGE_OF_DRESS(0, "Change of a Dress", "Switch to another bind loadout."),
        NOT_THE_BOSS(0, "You're not the Boss of me", "Defeat the boss on floor 1 solo."),
        INVISIBLE_INK(0, "Invisible Ink", "Use a ring of kinship on a fire."),
        UNTOUCHABLE(0, "Untouchable", "Complete a floor solo without dying."),
        FASHION_VICTIM(0, "Fashion Victim", "Wear a full suit of tier 1 armour (helm, body, legs, boots, gloves)."),
        GORAJO_FANDANGO(0, "Gorajo Fandango", "Use a combat familiar to help fight a boss using their standard attacks."),
        DERE_LICKED(0, "Dere-licked", "Complete an abandoned floor on any complexity solo."),
        WANT_IT_NOW(1, "And I want it Now", "Complete a complexity 6 floor solo in under 6 minutes."),
        MARMS_ARMOURY(1, "Marm's Armoury", "Make use of a herbicide."),
        SPINAL_TRAP(1, "Spinal Trap", "Set a spinebeam trap that you made yourself."),
        CACHE_BOX(1, "Cache Box", "Unlock a level 40+ chest."),
        TACTICAL_RETREAT(1, "Tactical Retreat", "Flee from any boss using a self-made gatestone."),
        NICE_DRAPES(1, "You Got Some Nice Drapes There", "Complete a furnished floor solo on any complexity."),
        NICE_TO_MEET_YOU_WALL(1, "Nice to meet you, Wall", "Kill Rammernaut without getting charged, or make him stun himself."),
        STACKED(2, "Stacked", "Start a floor with 225 ammunition bound to you."),
        KINPROVEMENTS(2, "Kinprovements", "Wear a ring of kinship with a fully upgraded role."),
        LAWFUL_CRAFTING(2, "Lawful Crafting", "Craft some law runes while inside a dungeon."),
        GET_STUFFED(2, "Get Stuffed", "Make a bouldabass & edicap potato from the raw ingredients and eat it in a boss fight."),
        OCCULT_CLASSIC(2, "Occult Classic", "Complete an occult floor solo on any complexity."),
        HOOF_ROT(2, "Hoof Rot", "Have Bal'lak the Pummeller walk onto his own rifts in a solo dungeon."),
        ANY_FIN(3, "Any fin is possible", "Cook 1 of each type of fish."),
        TOP_HAT(3, "Top Hat", "Create a promethium full helm from scratch."),
        BIND_THEM(3, "In the Darkness Bind Them", "Wear 4 bound items."),
        GULEGA_D_TO_REST(3, "Gulega-d to Rest", "Kill the warped gulega, but avoid his 1 lifepoint attack in a solo dungeon."),
    }

    /** The page's tasks this world lacks the content for, by set, and what is missing. */
    val LEFT_OUT = listOf(
        listOf("Kitchen Aid" to "feeding a teammate", "A Road less Travelled" to "the Wilderness guards", "Sinking Fast" to "sinkholes", "Tales of Old" to "the sagas",
            "A Flicker in Darkness" to "Divination"),
        listOf("I want it All" to "the end screen's titles",
            "Port Enter" to "Divination", "Totem Pole Position" to "sinkholes",
            "300" to "the sagas", "Drink Me" to "wormwood",
            "Up to the Gods" to "prayer altars in dungeons"),
        listOf("Thanks for the Memories" to "Divination", "Healing Factor" to "Rapid Renewal",
            "Alcrabholic" to "the rum-pumped crab", "A Prayer Opportunity" to "building in the start room",
            "The Wanderer" to "catalytic wands", "Epic Epic" to "the sagas"),
        listOf("Orbful" to "off-hands (none here)", "Pass the Port" to "Divination"),
    )

    private const val DONE = "/save:dg:tasks"
    private const val AURA = "/save:dg:aura"
    private const val FISH = "/save:dg:task-fish"
    private const val SUITS = "/save:dg:task-suits"
    private const val LAMPS = "/save:dg:task-lamps"
    private const val FREE_DEATH = "/save:dg:aura-death-day"
    private const val RUNES = "dg:aura-runes"

    fun done(p: Player): Set<Task> = p.getAttribute(DONE, "").split(',').mapNotNull { k -> Task.values().firstOrNull { it.name == k } }.toSet()
    fun isDone(p: Player, t: Task) = t in done(p)

    /** The aura tier [p] has claimed: 0 to 4. */
    fun aura(p: Player): Int = p.getAttribute(AURA, 0)

    fun setDone(p: Player, set: Int) = Task.values().filter { it.set == set }.all { it in done(p) }

    /** Ticks [t] off for [p], telling them once, and the set's end when it is the last. */
    fun complete(p: Player, t: Task) {
        val have = done(p)
        if (t in have) return
        setAttribute(p, DONE, (have + t).joinToString(",") { it.name })
        val set = SETS[t.set].lowercase()
        // the diaries' lines (AchievementDiary.updateTask), naming the list's row: these tasks are its Daemonheim diary
        sendMessage(p, "Well done! You have completed ${if (set.startsWith("e")) "an" else "a"} $set task in the $NAME area: ${t.title}. Your Achievement Diary has been updated.")
        if (setDone(p, t.set)) sendMessage(p, "Congratulations! You have completed all of the $set tasks in the $NAME area. Speak to Thok to claim your reward.")
        refresh(p)
    }

    // ---- the hooks: the making, gathering, cooking and floor code calls these ----

    /** A mark for this floor only: kept against the dungeon [p] is in. */
    private fun mark(p: Player, key: String) = Dungeon.of(p)?.let { p.setAttribute("dg:task-$key", it) }
    private fun marked(p: Player, key: String) = Dungeon.of(p)?.let { p.getAttribute<Any?>("dg:task-$key", null) === it } == true

    /** The tier 1 suits by slot (601's objs): novite (any body, legs), salve cloth, protoleather. */
    private val SUIT_SLOTS = listOf(
        listOf(listOf(16691), listOf(16713, 17239), listOf(16647, 16669), listOf(16339), listOf(16273)),
        listOf(listOf(16735), listOf(17217), listOf(16845), listOf(16911), listOf(17151)),
        listOf(listOf(17041), listOf(17173), listOf(17319), listOf(17297), listOf(17195)),
    ).map { suit -> suit.map { slot -> slot.map { Dg.obj(it) } } }
    private val SPINEBEAM_TRAP = Dg.obj(17764)
    private val PROMETHIUM = Triple(Dg.obj(17648), Dg.obj(17668), Dg.obj(16709)) // ore, bar, full helm
    private val LAW = Dg.obj(17792)
    private val BOULDABASS_EDICAP = Dg.obj(Provisions.FISH_EDICAP + 12)

    /** [p] made [id] (a craft at a station or from the pack, or runes at the altar). */
    fun made(p: Player, id: Int) {
        val suits = p.getAttribute(SUITS, "").split(',').mapNotNull { it.toIntOrNull() }.toSet()
        SUIT_SLOTS.forEach { suit ->
            if (suit.none { id in it }) return@forEach
            val now = suits + id
            if (now != suits) setAttribute(p, SUITS, now.joinToString(","))
            if (suit.all { slot -> slot.any { it in now } }) complete(p, Task.SETTING_UP)
        }
        when (id) {
            SPINEBEAM_TRAP -> mark(p, "trap")
            PROMETHIUM.second -> if (marked(p, "ore")) mark(p, "bar")
            PROMETHIUM.third -> if (marked(p, "bar")) complete(p, Task.TOP_HAT)
            LAW -> if (Dungeon.of(p) != null) complete(p, Task.LAWFUL_CRAFTING)
            BOULDABASS_EDICAP -> if (marked(p, "fish6") && marked(p, "potato")) mark(p, "stuffed")
        }
    }

    /** [p] gathered [id] in a dungeon. */
    fun gathered(p: Player, id: Int) { if (id == PROMETHIUM.first) mark(p, "ore") }

    /** [p] cooked a fish of [tier] (null: a potato). */
    fun cooked(p: Player, tier: Int?) {
        if (tier == null) { mark(p, "potato"); return }
        mark(p, "fish$tier")
        val fish = p.getAttribute(FISH, 0) or (1 shl tier)
        setAttribute(p, FISH, fish)
        if (fish == (1 shl 10) - 1) complete(p, Task.ANY_FIN)
    }

    /** [p] ate [id] in [d]. */
    fun ate(p: Player, id: Int) {
        val d = Dungeon.of(p) ?: return
        if (id == BOULDABASS_EDICAP && marked(p, "stuffed") && d.boss != null && d.map.roomAt(p.location) == d.layout.boss && !d.cleared) complete(p, Task.GET_STUFFED)
    }

    /** [p] laid a trap of [tier]. */
    fun laid(p: Player, tier: Int) { if (tier == 4 && marked(p, "trap")) complete(p, Task.SPINAL_TRAP) }

    /** [p] opened a chest of thieving [level]. */
    fun chest(p: Player, level: Int) { if (level >= 40) complete(p, Task.CACHE_BOX) }

    /** [p] used a ring of kinship on a fire. */
    fun ringOnFire(p: Player) { if (Dungeon.of(p) != null) complete(p, Task.INVISIBLE_INK) }

    /** [d]'s boss died. */
    fun bossKilled(d: Dungeon) { if (d.settings.floor == 1 && d.players.size == 1) complete(d.players[0], Task.NOT_THE_BOSS) }

    /** [d] ended with its boss dead, [p] among its party. */
    fun finished(d: Dungeon, p: Player) {
        if (d.players.size > 1) { complete(p, Task.NOT_ALONE); return }
        complete(p, Task.LONE)
        when (d.theme) {
            Theme.ABANDONED -> complete(p, Task.DERE_LICKED)
            Theme.FURNISHED -> complete(p, Task.NICE_DRAPES)
            Theme.OCCULT -> complete(p, Task.OCCULT_CLASSIC)
            else -> {}
        }
        if ((d.deaths[p.name] ?: 0) == 0) complete(p, Task.UNTOUCHABLE)
        if (d.settings.complexity == 6 && GameWorld.ticks - d.startedAt < 600) complete(p, Task.WANT_IT_NOW) // six minutes of 600 ms ticks
    }

    /** As a floor starts, the binds given: 225 ammunition (2013's one kind; here the two kinds together, this world's two slots of 125). */
    fun started(p: Player) { if (Binds.ammo(p).sumOf { it.second } >= 225) complete(p, Task.STACKED) }

    /** What [p] wears, checked every few ticks on a floor: a tier 1 suit, four bound items, a tier 10 ring. */
    fun worn(p: Player) {
        val ids = p.equipment.toArray().mapNotNull { it?.id }.toSet()
        if (SUIT_SLOTS.any { suit -> suit.all { slot -> slot.any { it in ids } } }) complete(p, Task.FASHION_VICTIM)
        if (ids.count { it in Binds.BOUND } >= 4) complete(p, Task.BIND_THEM)
        if (KinshipClasses.active(p)?.second == 10) complete(p, Task.KINPROVEMENTS)
    }

    /** Runs [worn] for [d]'s party every 3 ticks while anyone is on the floor. */
    fun start(d: Dungeon) = submitWorldPulse(object : Pulse(3) {
        override fun pulse(): Boolean {
            if (d.players.isEmpty()) return true
            d.players.toList().forEach { worn(it) }
            return false
        }
    })

    // ---- the aura's effects (the page's Rewards, those this world has) ----

    /** Tier 1: one death a day in a dungeon costs nothing; true if this one is it. */
    fun freeDeath(p: Player): Boolean {
        val today = platform.clock.GameClock.localDate().toEpochDay().toInt()
        if (aura(p) < 1 || p.getAttribute(FREE_DEATH, -1) == today) return false
        setAttribute(p, FREE_DEATH, today)
        sendMessage(p, "Your Daemonheim aura spares you this death's cost.")
        return true
    }

    /** Tier 2: 40 law and 40 cosmic runes from the Smuggler, once a dungeon. */
    fun canCollectRunes(p: Player) = aura(p) >= 2 && Dungeon.of(p) != null && !marked(p, "runes")
    fun collectRunes(p: Player) {
        if (!canCollectRunes(p)) return
        mark(p, "runes")
        addItemOrDrop(p, LAW, 40); addItemOrDrop(p, Dg.obj(17789), 40)
    }

    /** Tier 2: ammunition comes back as Ava's accumulator brings it, inside Daemonheim. */
    @JvmStatic fun accumulates(e: Entity?): Boolean = e is Player && aura(e) >= 2 && Dungeon.of(e) != null

    /** Tier 3: two more bound items held. */
    fun pool(p: Player) = if (aura(p) >= 3) 12 else 10

    /** Tier 3: recharging costs 5% less. */
    fun recharge(p: Player?, cost: Int) = if (p != null && aura(p) >= 3) cost * 95 / 100 else cost

    /** Tier 4: the Smuggler's prices 10% lower. */
    @JvmStatic fun smugglerPrice(p: Player, price: Int) = if (aura(p) >= 4) maxOf(1, price * 9 / 10) else price

    /** Tier 4: bones buried in Daemonheim restore 20 prayer points, dragon bones 40 (the page's, 2013's points: ours are
     *  a tenth of them, so 2 and 4). */
    fun buried(p: Player, dragon: Boolean) {
        if (aura(p) < 4 || Dungeon.of(p) == null) return
        p.skills.incrementPrayerPoints(if (dragon) 4.0 else 2.0)
        sendMessage(p, "Your Daemonheim aura restores some of your prayer.")
    }

    /** Tier 4 and 95 Dungeoneering: hard mode (the Hard mode page, 2013-10-22). */
    fun hardMode(p: Player) = aura(p) >= 4 && getStatLevel(p, Skills.DUNGEONEERING) >= 95

    // ---- Thok: the journal and the claims ----

    /** Each tier's tokens and its lamps (XP, the level the skill must be over or at), the page's Rewards (the 2013-11-10
     *  Daemonheim Tasks capture: "Experience lamp - 2,000 experience in the skill of your choice above level 23", 8,000
     *  above 41 and 2,000 tokens, 20,000 above 74 and 38,000 tokens, 60,000 at or above 98 and three of 50,000 above 90). */
    private val TOKENS = listOf(0, 2_000, 38_000, 0)
    private val TIER_LAMPS = listOf(listOf(2_000 to 24), listOf(8_000 to 42), listOf(20_000 to 75),
        listOf(60_000 to 98, 50_000 to 91, 50_000 to 91, 50_000 to 91))
    private val EFFECTS = listOf(
        "One death a day in a dungeon costs nothing.",
        "40 law and 40 cosmic runes from the Smuggler in every dungeon; ammunition comes back as Ava's accumulator brings it.",
        "Two more bound items held (twelve); recharging costs 5% less.",
        "The Smuggler's prices 10% lower; bones buried in a dungeon restore prayer; hard mode, with 95 Dungeoneering.")

    /** The next tier [p] can claim, or null. */
    fun claimable(p: Player): Int? = aura(p).takeIf { it < 4 && setDone(p, it) }

    /** Claims the next tier: the aura, its tokens and its lamps (one at a time from Thok). */
    fun claim(p: Player): Boolean {
        val t = claimable(p) ?: return false
        setAttribute(p, AURA, t + 1)
        Dungeoneering.addTokens(p, TOKENS[t])
        setAttribute(p, LAMPS, (lamps(p) + TIER_LAMPS[t]).joinToString(",") { "${it.first}:${it.second}" })
        sendMessage(p, "Your Daemonheim aura is now tier ${t + 1}." + (if (TOKENS[t] > 0) " Thok gives you ${"%,d".format(TOKENS[t])} Dungeoneering tokens." else "") +
            " Ask him for the experience he owes you.")
        refresh(p)
        return true
    }

    fun lamps(p: Player): List<Pair<Int, Int>> = p.getAttribute(LAMPS, "").split(',').filter { it.isNotEmpty() }
        .map { it.split(':').let { (xp, level) -> xp.toInt() to level.toInt() } }

    /** The first lamp owed: the experience screen, its XP into the skill chosen if at or over its level. */
    fun rubLamp(p: Player) {
        val (xp, level) = lamps(p).firstOrNull() ?: return
        p.setAttribute("caller", { skill: Int, pl: Player ->
            if (pl.skills.getStaticLevel(skill) < level) sendMessage(pl, "You need at least $level ${Skills.SKILL_NAME[skill]} for this experience.")
            else if (lamps(pl).firstOrNull() == xp to level) {
                setAttribute(pl, LAMPS, lamps(pl).drop(1).joinToString(",") { "${it.first}:${it.second}" })
                pl.skills.addExperience(skill, xp.toDouble())
                sendMessage(pl, "You gain ${"%,d".format(xp)} ${Skills.SKILL_NAME[skill]} experience.")
            }
        })
        p.interfaceManager.open(Component(134).setCloseEvent { pl, _ -> pl.interfaceManager.openDefaultTabs(); pl.removeAttribute("caller"); true })
        p.interfaceManager.removeTabs(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 13)
    }

    /** The rewards of claiming [set]'s tier, as the journal lists them. */
    fun rewards(set: Int): String = (listOf("Daemonheim aura tier ${set + 1}") + listOfNotNull(TOKENS[set].takeIf { it > 0 }?.let { "${"%,d".format(it)} Dungeoneering tokens" }) +
        TIER_LAMPS[set].groupBy { it }.map { (lamp, n) -> "${if (n.size == 1) "an experience lamp" else "${n.size} experience lamps"} (${"%,d".format(lamp.first)} XP in a skill at level ${lamp.second} or more)" })
        .joinToString(", ")

    /** The Achievement Diary list's row, as [DiaryJournal.tabRow] sends an area's: "name|state|done|total|done/total per set". */
    fun tabRow(p: Player): String {
        val have = done(p)
        val sets = SETS.indices.map { set -> Task.values().filter { it.set == set }.let { tasks -> tasks.count { it in have } to tasks.size } }
        val done = sets.sumOf { it.first }
        val total = sets.sumOf { it.second }
        return "$NAME|${if (done == total) 2 else if (done > 0) 1 else 0}|$done|$total|" + sets.joinToString("|") { "${it.first}/${it.second}" }
    }

    private const val OPEN = "academy:dg-tasks-journal"

    /** The task list, on the journal scroll the achievement diaries use and laid out as theirs ([DiaryJournal.lines]). */
    fun journal(p: Player) {
        val scroll = p.interfaceManager.open(Component(DiaryJournal.JOURNAL)) ?: return
        scroll.setCloseEvent { pl, _ -> pl.removeAttribute(OPEN); true }
        p.setAttribute(OPEN, true)
        sendJournal(p)
    }

    fun lines(p: Player): List<String> {
        val have = done(p)
        val out = ArrayList<String>()
        out += "h|" + DiaryJournal.status(have.size, Task.values().size) + "$NAME Tasks"
        out += "c|Daemonheim aura: tier ${aura(p)} of 4"
        lamps(p).size.takeIf { it > 0 }?.let { out += "c|Thok owes you ${if (it == 1) "an experience lamp" else "$it experience lamps"}." }
        for ((set, name) in SETS.withIndex()) {
            val tasks = Task.values().filter { it.set == set }
            val n = tasks.count { it in have }
            out += ""
            out += "h|" + DiaryJournal.status(n, tasks.size) + "$name (${n}/${tasks.size})"
            tasks.forEach { t -> out += "t|" + (if (t in have) "<str>" else "") + "${t.title}: ${t.text}" }
            out += "t|<col=000080>Reward: ${rewards(set)}"
            out += "l|<col=000080>Aura tier ${set + 1}: ${EFFECTS[set]}"
            out += "l|" + when {
                aura(p) > set -> "<col=006000>Claimed."
                setDone(p, set) && aura(p) == set -> "<col=8A0808>Claim it from Thok."
                setDone(p, set) -> "<col=000080>Claim it from Thok once the ${SETS[aura(p)].lowercase()} set is claimed."
                else -> "<col=000080>Claim it from Thok once every task above is done."
            }
        }
        return out
    }

    private fun sendJournal(p: Player) {
        sendString(p, "<col=8A0808>Achievement Diary - $NAME", DiaryJournal.JOURNAL, DiaryJournal.TITLE)
        val lines = lines(p).take(DiaryJournal.LINES)
        sendString(p, "", DiaryJournal.JOURNAL, DiaryJournal.LINE - 1)
        for (i in 0 until DiaryJournal.LINES) sendString(p, lines.getOrElse(i) { "" }, DiaryJournal.JOURNAL, DiaryJournal.LINE + i)
        sendString(p, lines.size.toString(), DiaryJournal.JOURNAL, DiaryJournal.WRAP)
    }

    /** After a task or a claim: the diary list and, if it is up, the journal. */
    fun refresh(p: Player) {
        if (p.isArtificial) return
        if (p.interfaceManager.tabs.getOrNull(2)?.id == DiaryJournal.TAB) DiaryJournal.refreshTab(p)
        if (p.getAttribute(OPEN, false) && p.interfaceManager.opened?.id == DiaryJournal.JOURNAL) sendJournal(p)
    }
}
