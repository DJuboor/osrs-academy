package content.quest.contact

import content.data.LightSource
import content.data.Quests
import content.interfaces.ExperienceInterface
import content.interfaces.ScrollInterface
import content.interfaces.ScrollLine
import content.skill.crafting.LightSources
import content.quest.contact.Contact.Companion.COMBAT_LAMP
import content.quest.contact.Contact.Companion.COMPLETE
import content.quest.contact.Contact.Companion.FETCH_OSMAN
import content.quest.contact.Contact.Companion.INVESTIGATE
import content.quest.contact.Contact.Companion.OSMAN_COMING
import content.quest.contact.Contact.Companion.OSMAN_SNEAKING
import content.quest.contact.Contact.Companion.PARCHMENT
import content.quest.contact.Contact.Companion.READ_PARCHMENT
import content.quest.contact.Contact.Companion.SCARAB_DEAD
import core.api.*
import core.game.dialogue.DialogueLabeller
import core.game.global.action.ClimbActionHandler
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.entity.Entity
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.impl.DarkZone
import core.game.world.update.flag.context.Animation
import core.tools.RandomFunction
import org.rs09.consts.Components

/**
 * Contact!'s people, ladders, items and the tunnels' traps. The trapdoor in the Temple of the Lesser Gods (20275) and
 * the repaired bank's ladder up (20277) stay with SophanemPlugin, which asks [descend] where the trapdoor leads.
 */
class ContactListeners : InteractionListener {
    companion object {
        const val OSMAN = 924
        /** The man in Al Kharid who is not Osman (the cache draws Osman himself there as 5282, by varbit 3280). */
        const val NOT_OSMAN = 5284
        /** Shown outside Sophanem's gates at stages 70 and 80 of the varbit. */
        const val OSMAN_SOPHANEM = 5283
        const val OSMAN_CAVERN = 5285
        const val HIGH_PRIEST = 1986
        const val JEX = 5279
        val MAISA = intArrayOf(5280, 5281)
        val GUARDS = intArrayOf(5269, 5270, 5271, 5272, 5273, 5274, 5275, 5276)
        val STONEMASON = intArrayOf(5261, 5262)
        /** Nathifa the baker, Urbi and Jamila at their stalls: parent, then the id the cache shows. */
        val TRADERS = intArrayOf(5263, 5264, 5265, 5266, 5267, 5268)

        const val FLOOR_SPIKES = 20271
        const val ODD_MARKINGS = 20272
        const val KALEEF = 20288
        const val BANK_BOOTH = 20325
        const val RUINED_LADDER = 20280
        const val RUINED_TRAPDOOR = 20340
        const val BANK_LADDER_DOWN = 20278
        const val TUNNEL_EXIT = 20281
        const val TUNNEL_DOWN = 20285
        const val TUNNEL_UP = 20284
        const val CAVERN_DOWN = 20287
        const val CAVERN_UP = 20286

        val SOPHANEM: Location = Location.create(3315, 2796, 0)
        val RUINED_BANK: Location = Location.create(2765, 5131, 0)
        val BANK: Location = Location.create(2799, 5160, 0)
        val TUNNELS: Location = Location.create(3318, 9273, 2)
        val TUNNELS_END: Location = Location.create(3268, 9228, 2)
        val CAVERN: Location = Location.create(3257, 9226, 0)
        /** Maisa stands across the chasm at 3218,9246: this is as near as its east edge comes. */
        val CHASM_EDGE: Location = Location.create(3223, 9246, 0)

        /** Set for one click so "I'd like to talk about sq'irks" reaches Osman's own dialogue. */
        const val ATTR_OSMAN_PASS = "contact:osman-pass"
        private val COMBAT = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.HITPOINTS, Skills.RANGE, Skills.MAGIC, Skills.SUMMONING)

        /** The repaired bank is the player's once the quest is done, or was never asked of the account. */
        fun bankOpen(player: Player) = hasRequirement(player, Quests.CONTACT, false)

        /** Down the temple's trapdoor: the repaired bank, or the ruined one while the quest is being done. */
        @JvmStatic
        fun descend(player: Player) {
            when {
                bankOpen(player) -> ClimbActionHandler.climb(player, Animation(827), BANK)
                Contact.stage(player) >= INVESTIGATE -> ClimbActionHandler.climb(player, Animation(827), RUINED_BANK)
                else -> content.quest.icthlarinslittlehelper.IcthlarinTalk.jexLadder(player)
            }
        }

        fun intoTunnels(player: Player) {
            setAttribute(player, Contact.ATTR_BEEN_BELOW, true)
            ClimbActionHandler.climb(player, Animation(827), TUNNELS)
        }

        /** The High Priest in his temple, once Icthlarin's Little Helper is behind the player. */
        @JvmStatic
        fun highPriest(player: Player, npc: NPC): Boolean {
            if (!isQuestComplete(player, Quests.ICTHLARINS_LITTLE_HELPER)) return false
            if (content.quest.scabaras.ScabarasDialogues.highPriest(player, npc)) return true // academy: Dealing with Scabaras speaks first once Contact! is done
            DialogueLabeller.open(player, ContactHighPriestDialogue(), npc)
            return true
        }

        /** Osman's own dialogue asks this first: true when Contact! has something for him to say. */
        @JvmStatic
        fun osman(player: Player, npc: NPC): Boolean {
            if (getAttribute(player, ATTR_OSMAN_PASS, false)) { removeAttribute(player, ATTR_OSMAN_PASS); return false }
            if (npc.location.y < 3000) { atSophanem(player); return true }
            val stage = Contact.stage(player)
            if (stage < FETCH_OSMAN) return false
            if (stage >= COMPLETE && Contact.ownsKeris(player)) return false
            DialogueLabeller.open(player, OsmanAlKharidDialogue(), npc)
            return true
        }

        /** Osman north of Sophanem's gates. */
        fun atSophanem(player: Player) {
            when (Contact.stage(player)) {
                OSMAN_COMING -> DialogueLabeller.open(player, OsmanSophanemDialogue(), NPC(OSMAN))
                OSMAN_SNEAKING -> SneakCutscene(player).start()
                else -> sendMessage(player, "He is busy looking as if he is not there.")
            }
        }

        /** Puts out whatever the player is carrying lit. Scarab mages and the giant scarab do it, covered lamp or not. */
        fun extinguish(player: Player) {
            var out = false
            for (item in player.inventory.toArray().filterNotNull() + player.equipment.toArray().filterNotNull()) {
                val source = LightSource.forProductId(item.id) ?: continue
                val unlit = LightSources.forId(item.id)?.fullID ?: source.raw.id
                val container = if (player.inventory.containsItem(item)) player.inventory else player.equipment
                if (container.remove(item)) { container.add(Item(unlit)); out = true }
            }
            if (!out) return
            sendMessage(player, "Your light source has been extinguished!")
            DarkZone.checkDarkArea(player)
        }

        private val PARCHMENT_TEXT = arrayOf(
            ScrollLine("Kaleef,", 3),
            ScrollLine("Your mission is to contact our agent inside Menaphos.", 5),
            ScrollLine("Use the tunnels beneath the temple of lesser gods.", 6),
            ScrollLine("Be vigilant of the traps and hostile neighbors.", 7),
            ScrollLine("They're about as welcoming as the menaphites only", 8),
            ScrollLine("slightly better looking.", 9),
            ScrollLine("Os", 11),
        )
    }

    override fun defineDestinationOverrides() {
        setDest(IntType.NPC, MAISA, "talk-to") { _, _ -> CHASM_EDGE }
    }

    override fun defineListeners() {
        registerMapZone(ContactTunnels.INSTANCE, getRegionBorders(ContactTunnels.REGION))
        registerMapZone(ContactChasm.INSTANCE, getRegionBorders(ContactChasm.REGION))
        on(JEX, IntType.NPC, "talk-to") { player, node ->
            if (content.quest.icthlarinslittlehelper.IcthlarinTalk.jex(player, node as NPC)) return@on true // a grave robber is no company
            DialogueLabeller.open(player, JexDialogue(), node)
            return@on true
        }
        on(MAISA, IntType.NPC, "talk-to") { player, node ->
            if (Contact.stage(player) < INVESTIGATE) return@on true
            face(player, node)
            DialogueLabeller.open(player, MaisaDialogue(), NPC(MAISA[1]))
            return@on true
        }
        on(OSMAN_SOPHANEM, IntType.NPC, "talk-to") { player, node ->
            atSophanem(player)
            return@on true
        }
        on(NOT_OSMAN, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, OsmanAlKharidDialogue(), node as NPC)
            return@on true
        }
        on(OSMAN_CAVERN, IntType.NPC, "talk-to") { player, node ->
            if (Contact.stage(player) >= SCARAB_DEAD) DialogueLabeller.open(player, OsmanCavernDialogue(), node as NPC)
            return@on true
        }
        on(GUARDS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SophanemGuardDialogue(), NPC(5270))
            return@on true
        }
        on(STONEMASON, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, SophanemCitizenDialogue(false), NPC(STONEMASON[1]))
            return@on true
        }
        on(TRADERS, IntType.NPC, "talk-to") { player, node ->
            val shown = if (TRADERS.indexOf(node.id) % 2 == 0) node.id + 1 else node.id
            DialogueLabeller.open(player, SophanemCitizenDialogue(true), NPC(shown))
            return@on true
        }
        on(TRADERS, IntType.NPC, "trade") { player, node ->
            openNpcShop(player, if (TRADERS.indexOf(node.id) % 2 == 0) node.id + 1 else node.id)
            return@on true
        }

        // the repaired bank: its bankers (shown by varbit 3276) are BankerNPC's; its booths have no handler of their own
        on(BANK_BOOTH, IntType.SCENERY, "open") { player, _ ->
            if (bankOpen(player)) openBankAccount(player) else sendMessage(player, "The bankers will not serve you yet.")
            return@on true
        }
        on(BANK_BOOTH, IntType.SCENERY, "collect") { player, _ ->
            if (bankOpen(player)) openGrandExchangeCollectionBox(player) else sendMessage(player, "The bankers will not serve you yet.")
            return@on true
        }

        on(RUINED_LADDER, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), SOPHANEM)
            return@on true
        }
        on(RUINED_TRAPDOOR, IntType.SCENERY, "climb-down") { player, _ ->
            if (getAttribute(player, Contact.ATTR_BEEN_BELOW, false)) intoTunnels(player)
            else DialogueLabeller.open(player, BankGuardWarningDialogue(), NPC(5274))
            return@on true
        }
        on(BANK_LADDER_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            intoTunnels(player)
            return@on true
        }
        on(TUNNEL_EXIT, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), if (bankOpen(player)) BANK.transform(1, 0, 0) else RUINED_BANK.transform(1, 0, 0))
            return@on true
        }
        // the eight ladders between the trapped level and the one below it, and the ninth that comes up at the tunnels' end
        on(TUNNEL_DOWN, IntType.SCENERY, "climb-down") { player, node ->
            ClimbActionHandler.climb(player, Animation(827), Location.create(node.location.x, node.location.y - 1, 0))
            return@on true
        }
        on(TUNNEL_UP, IntType.SCENERY, "climb-up") { player, node ->
            ClimbActionHandler.climb(player, Animation(828), Location.create(node.location.x, node.location.y - 1, 2))
            return@on true
        }
        on(CAVERN_DOWN, IntType.SCENERY, "climb-down") { player, _ ->
            ClimbActionHandler.climb(player, Animation(827), CAVERN)
            return@on true
        }
        on(CAVERN_UP, IntType.SCENERY, "climb-up") { player, _ ->
            ClimbActionHandler.climb(player, Animation(828), TUNNELS_END)
            return@on true
        }

        on(FLOOR_SPIKES, IntType.SCENERY, "search") { player, node ->
            ContactTunnels.search(player, node.location, Skills.AGILITY)
            return@on true
        }
        on(ODD_MARKINGS, IntType.SCENERY, "search") { player, node ->
            ContactTunnels.search(player, node.location, Skills.THIEVING)
            return@on true
        }

        on(KALEEF, IntType.SCENERY, "search") { player, _ ->
            val stage = Contact.stage(player)
            if (stage in INVESTIGATE..READ_PARCHMENT && !inInventory(player, PARCHMENT) && !inBank(player, PARCHMENT)) {
                if (freeSlots(player) == 0) { sendMessage(player, "You need a free inventory space to take what you find."); return@on true }
                addItem(player, PARCHMENT)
                sendItemDialogue(player, PARCHMENT, "You search the body and find a blood-stained parchment.")
            } else sendMessage(player, "You search the body but find nothing of interest.")
            return@on true
        }
        on(PARCHMENT, IntType.ITEM, "read") { player, _ ->
            ScrollInterface.scrollSetup(player, Components.MESSAGESCROLL_220, PARCHMENT_TEXT)
            if (Contact.stage(player) == INVESTIGATE) Contact.setStage(player, READ_PARCHMENT)
            return@on true
        }

        on(COMBAT_LAMP, IntType.ITEM, "rub") { player, _ ->
            player.setAttribute("caller") { skill: Int, p: Player ->
                if (skill !in COMBAT || (skill == Skills.SUMMONING && getStatLevel(p, Skills.SUMMONING) < 30)) {
                    sendMessage(p, "The lamp grants its wishes only in Attack, Strength, Defence, Hitpoints, Ranged and Magic.")
                } else if (getAttribute(p, Contact.ATTR_WISHES, 2) <= 0) {
                    if (removeItem(p, COMBAT_LAMP)) sendDialogue(p, "Both wishes have been granted. The lamp dissipates into smoke that drifts away.")
                } else if (inInventory(p, COMBAT_LAMP)) {
                    val left = getAttribute(p, Contact.ATTR_WISHES, 2) - 1
                    setAttribute(p, Contact.ATTR_WISHES, left)
                    rewardXP(p, skill, 7000.0)
                    if (left <= 0) {
                        removeItem(p, COMBAT_LAMP)
                        sendDialogue(p, "The lamp dissipates into smoke that drifts away.")
                    } else sendMessage(p, "The lamp has one wish left.")
                }
            }
            openInterface(player, ExperienceInterface.COMPONENT_ID)
            return@on true
        }
    }
}

/**
 * The trapped level of the tunnels under Sophanem (plane 2 of region 13200). Floor spikes (Search: Agility) and wall
 * traps behind odd markings (Search: Thieving) hit for 14 to 17 unless searched first, and stay harmless to whoever
 * searched them until that player leaves the tunnels; wall crushers hit for 8 on their own tiles; a sand pit cracks
 * open and lets out a scarab swarm. [SAFE] is the one line from the bank's ladder to the cavern's, the quest
 * helper's, checked tile by tile against this map.
 */
class ContactTunnels : MapZone("Sophanem tunnels", true) {
    companion object {
        val INSTANCE = ContactTunnels()
        const val REGION = 13200
        private fun key(x: Int, y: Int) = (x shl 14) or y
        private fun tiles(vararg t: Int) = (t.indices step 2).map { key(t[it], t[it + 1]) }.toSet()

        val CRUSHERS = tiles(3273, 9246, 3274, 9221, 3274, 9246, 3275, 9221, 3275, 9245, 3276, 9220, 3276, 9245, 3277, 9220, 3277, 9246,
            3278, 9221, 3278, 9246, 3279, 9221, 3283, 9220, 3284, 9220, 3285, 9221, 3286, 9221, 3289, 9243, 3290, 9243, 3291, 9242,
            3292, 9242, 3293, 9243, 3294, 9243, 3296, 9229, 3296, 9230, 3297, 9227, 3297, 9228, 3309, 9259, 3310, 9259, 3311, 9260,
            3312, 9260, 3313, 9237, 3313, 9238, 3313, 9259, 3314, 9235, 3314, 9236, 3314, 9259, 3315, 9260, 3316, 9233, 3316, 9260,
            3317, 9233, 3317, 9259, 3318, 9232, 3318, 9259, 3319, 9232, 3320, 9233, 3321, 9233)
        val SPIKES = tiles(3290, 9272, 3290, 9273, 3291, 9272, 3291, 9273, 3300, 9267, 3300, 9268, 3301, 9267, 3301, 9268,
            3310, 9267, 3310, 9268, 3311, 9267, 3311, 9268, 3321, 9220, 3321, 9221, 3322, 9220, 3322, 9221)
        /** Odd markings face each other across a one-tile passage; the tiles between a pair are the trap. */
        private val MARKINGS = tiles(3271, 9265, 3271, 9266, 3273, 9265, 3273, 9266, 3279, 9241, 3279, 9242, 3281, 9241, 3281, 9242,
            3287, 9223, 3289, 9223, 3305, 9236, 3305, 9238, 3306, 9236, 3306, 9238, 3307, 9240, 3307, 9242, 3308, 9240, 3308, 9242,
            3316, 9242, 3316, 9243, 3318, 9242, 3318, 9243, 3320, 9252, 3320, 9253, 3322, 9252, 3322, 9253)
        val WALL_TRAPS: Set<Int> = MARKINGS.flatMap { m ->
            val x = m shr 14; val y = m and 0x3FFF
            listOfNotNull(if (key(x + 2, y) in MARKINGS) key(x + 1, y) else null, if (key(x, y + 2) in MARKINGS) key(x, y + 1) else null)
        }.toSet()
        val SAND_PITS = tiles(3271, 9222, 3285, 9249, 3286, 9268, 3307, 9251)
        const val SCARAB_SWARM = 2001

        private const val ATTR_DISARMED = "contact:disarmed"
        private const val ATTR_HIT = "contact:trap-tick"
        private const val ATTR_SWARM = "contact:swarm-tick"

        /** The corners of the way through, bank ladder to cavern ladder; [SAFE] is every tile between them. */
        private val CORNERS = intArrayOf(3318, 9273, 3318, 9265, 3313, 9265, 3313, 9272, 3306, 9272, 3306, 9274, 3296, 9274, 3296, 9268,
            3304, 9268, 3304, 9264, 3308, 9264, 3308, 9260, 3310, 9260, 3311, 9259, 3312, 9259, 3313, 9260, 3314, 9260, 3315, 9259,
            3316, 9259, 3317, 9260, 3321, 9260, 3321, 9246, 3312, 9246, 3312, 9252, 3305, 9252, 3305, 9255, 3297, 9255, 3297, 9251,
            3301, 9251, 3301, 9237, 3309, 9237, 3309, 9233, 3297, 9233, 3297, 9229, 3296, 9228, 3296, 9225, 3284, 9225, 3284, 9227,
            3279, 9227, 3279, 9226, 3276, 9226, 3276, 9228, 3268, 9228)
        val SAFE: Set<Location> = run {
            val out = linkedSetOf<Location>()
            var x = CORNERS[0]; var y = CORNERS[1]
            out.add(Location.create(x, y, 2))
            for (i in 2 until CORNERS.size step 2) {
                while (x != CORNERS[i] || y != CORNERS[i + 1]) {
                    x += Integer.signum(CORNERS[i] - x); y += Integer.signum(CORNERS[i + 1] - y)
                    out.add(Location.create(x, y, 2))
                }
            }
            out
        }

        /** Traps of one kind within two tiles of each other are one trap: its id is its lowest tile. */
        private fun trapAt(k: Int): Int? {
            val set = if (k in SPIKES) SPIKES else if (k in WALL_TRAPS) WALL_TRAPS else return null
            val x = k shr 14; val y = k and 0x3FFF
            return set.filter { Math.abs((it shr 14) - x) <= 2 && Math.abs((it and 0x3FFF) - y) <= 2 }.minOrNull()
        }
        @Suppress("UNCHECKED_CAST")
        private fun disarmed(player: Player) = getAttribute(player, ATTR_DISARMED, HashSet<Int>()) as HashSet<Int>

        /** Search the floor (Agility) or the odd markings (Thieving) from beside them. */
        fun search(player: Player, at: Location, skill: Int) {
            val set = if (skill == Skills.AGILITY) SPIKES else WALL_TRAPS
            val trap = set.filter { Math.abs((it shr 14) - at.x) <= 2 && Math.abs((it and 0x3FFF) - at.y) <= 2 }.minOrNull() ?: return
            lock(player, 3)
            player.animate(Animation(if (skill == Skills.AGILITY) 827 else 881))
            val chance = Math.min(95, 50 + getDynLevel(player, skill) / 2)
            queueScript(player, 2) {
                if (RandomFunction.random(100) < chance) {
                    val mine = disarmed(player); mine.add(trap); setAttribute(player, ATTR_DISARMED, mine)
                    sendMessage(player, if (skill == Skills.AGILITY) "You find the trigger plates in the floor and see where to put your feet."
                        else "You find the mechanism behind the markings and jam it.")
                } else {
                    sendMessage(player, if (skill == Skills.AGILITY) "You set off the trap and spikes shoot up from the floor!" else "You set off the trap and spears stab out of the wall!")
                    impact(player, RandomFunction.random(14, 17))
                }
                return@queueScript stopExecuting(player)
            }
        }

        /**
         * The quest helper's way along [SAFE] (puzzle contact-traps): Search the next trap ahead that this player has not
         * searched, from its floor spikes or the odd markings beside it; null once none is left before the cavern ladder.
         */
        fun trapMove(player: Player): Map<String, Any>? {
            val at = player.location
            if (at.z != 2 || at.regionId != REGION) return null
            val line = SAFE.toList()
            val from = line.indices.minByOrNull { line[it].getDistance(at) } ?: return null
            val next = line.drop(from).firstOrNull { trapAt(key(it.x, it.y)) != null && dangerous(player, it) } ?: return null
            val spot = if (key(next.x, next.y) in SPIKES) next
                else MARKINGS.map { Location.create(it shr 14, it and 0x3FFF, 2) }.filter { Math.abs(it.x - next.x) <= 1 && Math.abs(it.y - next.y) <= 1 }.minByOrNull { it.x * 100000 + it.y } ?: return null
            val name = core.cache.def.impl.SceneryDefinition.forId(if (key(next.x, next.y) in SPIKES) ContactListeners.FLOOR_SPIKES else ContactListeners.ODD_MARKINGS).name ?: "Odd markings"
            return mapOf("action" to mapOf("option" to "Search"), "target" to mapOf("name" to name, "x" to spot.x, "y" to spot.y, "z" to 2))
        }

        fun dangerous(player: Player, loc: Location): Boolean {
            if (loc.z != 2) return false
            val k = key(loc.x, loc.y)
            return k in CRUSHERS || k in SAND_PITS || (trapAt(k)?.let { it !in disarmed(player) } ?: false)
        }
    }

    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) removeAttribute(e, ATTR_DISARMED)
        return super.leave(e, logout)
    }

    override fun locationUpdate(e: Entity, last: Location?) {
        val player = e as? Player ?: return
        val loc = player.location
        if (loc.z != 2 || player.locks.isMovementLocked) return
        val k = key(loc.x, loc.y)
        val now = GameWorld.ticks
        when {
            k in CRUSHERS -> {
                impact(player, 8)
                sendMessage(player, "A wall crusher slams into you!")
            }
            k in SAND_PITS -> {
                if (now - getAttribute(player, ATTR_SWARM, -1000) < 100) return
                setAttribute(player, ATTR_SWARM, now)
                sendMessage(player, "The ground cracks open beneath you and a swarm of scarabs pours out!")
                val swarm = NPC.create(SCARAB_SWARM, loc)
                swarm.isRespawn = false
                swarm.init()
                swarm.attack(player)
                runWorldTask(100) { if (swarm.isActive) swarm.clear() }
            }
            else -> {
                val trap = trapAt(k) ?: return
                if (trap in disarmed(player) || now - getAttribute(player, ATTR_HIT, -1000) < 4) return
                setAttribute(player, ATTR_HIT, now)
                sendMessage(player, if (k in SPIKES) "Spikes shoot up from the floor!" else "Spears stab out of the wall!")
                impact(player, RandomFunction.random(14, 17))
            }
        }
    }
}

/** The Keris: a third more damage against kalphites and scabarites, and one blow in 51 that lands for three times as much. */
object Keris {
    private val SCABARITES = intArrayOf(2001, 4500, 5250, 5251, 5252, 5253, 5254, 5255, 5256, 6770, 6771, 6773, 6774, 6777, 6778, 6780, 6781)

    @JvmStatic
    fun apply(attacker: Entity, victim: Entity?, hit: Int): Int {
        val player = attacker as? Player ?: return hit
        val npc = victim as? NPC ?: return hit
        if (hit <= 0 || (player.equipment[3]?.id ?: -1) !in Contact.KERISES) return hit
        if (npc.id !in SCABARITES && !npc.name.lowercase().startsWith("kalphite")) return hit
        if (RandomFunction.roll(51)) {
            sendMessage(player, "You slip your dagger through a chink in the creature's chitin, landing a vicious blow.")
            return hit * 3
        }
        return hit * 4 / 3
    }
}
