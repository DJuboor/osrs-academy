package content.boss.nex

import core.api.*
import core.cache.def.impl.NPCDefinition
import core.game.dialogue.DialogueFile
import core.game.dialogue.FacialExpression
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.Entity
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.scenery.Scenery
import core.game.system.config.NPCConfigParser
import core.game.world.map.Location
import core.game.world.map.zone.MapZone
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.game.node.entity.impl.Animator.Priority
import core.tools.RandomFunction

/**
 * The Ancient Prison (OSRS's, on this world's map, NexIds): the frozen door's far side, Ashuelot Reis (his first words
 * by the door, then the safe room's bank and collection box), Nex's followers and their ancient essence count, the
 * ancient barrier into Nex's chamber and the chamber's altar.
 */
object Prison {
    /** Zarosian gear: what calms the followers and powers the altar (530's Ancient staff and Zuriel's, and Nex's own). */
    @JvmField val ZAROSIAN = (setOf(4675, 4676, 13406) + (13858..13869) + (NexIds.TORVA_HELM..NexIds.ZARYTE_VAMBRACES) + NexIds.ANCIENT_GODSWORD).toSet()

    @JvmStatic fun zarosianWorn(player: Player): Int = player.equipment.toArray().count { it != null && it.id in ZAROSIAN }

    /** Ancient essence a kill is worth (OSRS's): warriors and rangers 2, mages and Nex 5, blood reavers 3. */
    @JvmStatic fun essence(npcId: Int): Int = when (npcId) {
        NexIds.SPIRITUAL_WARRIOR, NexIds.SPIRITUAL_RANGER -> 2
        NexIds.SPIRITUAL_MAGE, NexIds.NEX -> 5
        NexIds.BLOOD_REAVER -> 3
        else -> 0
    }

    /** The essence the safe room asks: OSRS's 40, scaled as the God Wars Dungeon's boss rooms are (platform.scaling). */
    @JvmStatic fun required(): Int = platform.scaling.Scaling.count(40, 5)

    /** Each Zarosian piece worn is a fifth of a chance at one more essence a kill; five make it sure, and more a chance at two. */
    @JvmStatic fun bonusEssence(worn: Int): Int {
        var extra = worn / 5
        if (RandomFunction.random(5) < worn % 5) extra++
        return minOf(extra, 2)
    }

    fun addEssence(player: Player, amount: Int) {
        val kc = minOf(getAttribute(player, NexIds.ATTR_KC, 0) + amount, 4000)
        setAttribute(player, NexIds.ATTR_KC, kc)
        showCount(player)
    }

    /** The God Wars Dungeon's kill-count overlay, its first row the Zarosian count and the rest blank. */
    fun showCount(player: Player) {
        val resizable = player.interfaceManager.isResizable
        val iface = if (resizable) 597 else 601
        if (player.interfaceManager.overlay?.id != iface) openOverlay(player, iface)
        val label = if (resizable) 3 else 2
        val count = if (resizable) 7 else 6
        sendString(player, "Zarosian", iface, label)
        sendString(player, getAttribute(player, NexIds.ATTR_KC, 0).toString(), iface, count)
        for (row in 1..3) { sendString(player, "", iface, label + row); sendString(player, "", iface, count + row) }
    }

    /** The NPCs' stats (OSRS's), set on their definitions before any is spawned. */
    fun configure() {
        fun stats(id: Int, hp: Int, att: Int, str: Int, def: Int, range: Int, magic: Int, speed: Int, style: CombatStyle, bonuses: IntArray,
                  attack: Int, defend: Int, death: Int, aggressive: Boolean, examine: String, extra: Map<String, Any> = emptyMap()) {
            NPCDefinition.forId(id).handlers.apply {
                this[NPCConfigParser.LIFEPOINTS] = hp
                this[NPCConfigParser.ATTACK_LEVEL] = att
                this[NPCConfigParser.STRENGTH_LEVEL] = str
                this[NPCConfigParser.DEFENCE_LEVEL] = def
                this[NPCConfigParser.RANGE_LEVEL] = range
                this[NPCConfigParser.MAGIC_LEVEL] = magic
                this[NPCConfigParser.ATTACK_SPEED] = speed
                this[NPCConfigParser.COMBAT_STYLE] = style
                this[NPCConfigParser.BONUSES] = bonuses
                for (key in listOf(NPCConfigParser.MELEE_ANIMATION, NPCConfigParser.RANGE_ANIMATION, NPCConfigParser.MAGIC_ANIMATION))
                    this[key] = Animation(attack, Priority.HIGH)
                this[NPCConfigParser.DEFENCE_ANIMATION] = Animation(defend, Priority.HIGH)
                this[NPCConfigParser.DEATH_ANIMATION] = Animation(death, Priority.HIGH)
                this[NPCConfigParser.AGGRESSIVE] = aggressive
                this[NPCConfigParser.AGGRESSIVE_RADIUS] = 8
                this[NPCConfigParser.RESPAWN_DELAY] = 25
                this[NPCConfigParser.POISON_IMMUNE] = true
                this[NPCConfigParser.EXAMINE] = examine
                putAll(extra)
            }
        }
        val mageBonus = intArrayOf(0, 0, 0, 120, 0, 25, 100, 100, 150, 100, 0, 0, 0, 0, 0)
        stats(NexIds.NEX, 3400, 315, 200, 260, 350, 230, 4, CombatStyle.MAGIC, intArrayOf(200, 200, 200, 100, 150, 40, 140, 35, 300, 190, 0, 20, 0, 0, 0),
            NexIds.ANIM_ATTACK, NexIds.ANIM_DEFEND, NexIds.ANIM_DEATH, true, "Even the gods fear her.")
        for ((id, examine) in listOf(NexIds.FUMUS to "A follower of Zaros, and master of smoke.", NexIds.UMBRA to "A follower of Zaros, and master of shadow.",
            NexIds.CRUOR to "A follower of Zaros, and master of blood.", NexIds.GLACIES to "A follower of Zaros, and master of ice."))
            stats(id, 500, 1, 1, 200, 1, 200, 5, CombatStyle.MAGIC, mageBonus, 1979, 424, 836, false, examine)
        stats(NexIds.SPIRITUAL_WARRIOR, 100, 190, 190, 100, 1, 50, 4, CombatStyle.MELEE, intArrayOf(60, 60, 60, 0, 0, 70, 70, 70, 20, 70, 0, 40, 0, 0, 0),
            390, 424, 836, true, "A Zarosian spiritual warrior.")
        stats(NexIds.SPIRITUAL_RANGER, 110, 1, 1, 100, 190, 100, 5, CombatStyle.RANGE, intArrayOf(0, 0, 0, 0, 80, 60, 60, 60, 60, 70, 0, 0, 0, 0, 0),
            426, 424, 836, true, "A Zarosian spiritual ranger.", mapOf(NPCConfigParser.PROJECTILE to 1120))
        stats(NexIds.SPIRITUAL_MAGE, 125, 1, 1, 100, 1, 200, 5, CombatStyle.MAGIC, intArrayOf(0, 0, 0, 80, 0, 30, 30, 30, 100, 30, 0, 0, 0, 0, 0),
            1979, 424, 836, true, "A Zarosian spiritual mage.", mapOf(NPCConfigParser.PROJECTILE to NexIds.ICE_PROJ, NPCConfigParser.END_GRAPHIC to NexIds.ICE_HIT))
        for (id in intArrayOf(NexIds.BLOOD_REAVER, NexIds.SIPHON_REAVER))
            stats(id, if (id == NexIds.BLOOD_REAVER) 125 else 150, 1, 1, 100, 1, 190, 5, CombatStyle.MAGIC, intArrayOf(0, 0, 0, 60, 0, 20, 20, 20, 300, 20, 0, 0, 0, 0, 0),
                NexIds.REAVER_ATTACK, NexIds.REAVER_DEFEND, NexIds.REAVER_DEATH, true, "A blood-hungry Zarosian beast.",
                mapOf(NPCConfigParser.PROJECTILE to NexIds.BLOOD_PROJ, NPCConfigParser.END_GRAPHIC to NexIds.BLOOD_HIT))
        NPCDefinition.forId(NexIds.ASHUELOT).handlers[NPCConfigParser.EXAMINE] = "A nature spirit, bound to the prison."
        NPCDefinition.forId(NexIds.MESSENGER).handlers[NPCConfigParser.EXAMINE] = "He carries a letter."
    }

    /** Nex's followers in the outer prison, west of the lobby. */
    private val FOLLOWER_SPAWNS = listOf(
        NexIds.SPIRITUAL_WARRIOR to Location.create(2885, 5221, 0), NexIds.SPIRITUAL_WARRIOR to Location.create(2889, 5209, 0),
        NexIds.SPIRITUAL_WARRIOR to Location.create(2889, 5217, 0), NexIds.SPIRITUAL_RANGER to Location.create(2884, 5212, 0),
        NexIds.SPIRITUAL_RANGER to Location.create(2895, 5204, 0), NexIds.SPIRITUAL_RANGER to Location.create(2883, 5203, 0),
        NexIds.SPIRITUAL_MAGE to Location.create(2888, 5222, 0), NexIds.SPIRITUAL_MAGE to Location.create(2885, 5197, 0),
        NexIds.BLOOD_REAVER to Location.create(2896, 5197, 0), NexIds.BLOOD_REAVER to Location.create(2890, 5214, 0),
    )
    /** Ashuelot by the door until the player has heard him out (Zone.move keeps them there till then), then in the safe room. */
    @JvmField val ASHUELOT_DOOR: Location = Location.create(2883, 5223, 0)

    /** As far from Ashuelot as a newcomer gets: the door, where they arrive, and beside the talk. */
    private const val BY_THE_DOOR = 4

    fun spawn() {
        for ((id, at) in FOLLOWER_SPAWNS) NPC(id, at).apply { isWalks = true; walkRadius = 4; init() }
        for (at in listOf(ASHUELOT_DOOR, NexIds.ASHUELOT_SPOT)) NPC(NexIds.ASHUELOT, at).apply { isWalks = false; init() }
        addScenery(NexIds.FROZEN_DOORS[0], NexIds.PRISON_DOOR, 1, 10)
    }

    /** The ancient barrier: in for a player Ashuelot has met who has the essence and no fight is on; out for free. */
    fun passBarrier(player: Player, barrier: Node) {
        if (player.location.x >= barrier.location.x) {
            teleport(player, player.location.transform(-4, 0, 0))
            return
        }
        if (player.isArtificial) return sendMessage(player, "The barrier holds you back.")
        if (!getAttribute(player, NexIds.ATTR_MET, false)) return sendNPCDialogue(player, NexIds.ASHUELOT, "I can't let you go in there.")
        if (NexFight.inProgress()) return sendMessage(player, "The barrier glows red: Nex is being fought. Wait for the fight to end.")
        val kc = getAttribute(player, NexIds.ATTR_KC, 0)
        if (kc < required()) return sendMessage(player, "You need ${required()} Zarosian kills to pass the barrier.")
        setAttribute(player, NexIds.ATTR_KC, kc - required())
        showCount(player)
        teleport(player, player.location.transform(4, 0, 0))
        NexFight.playerEntered(player)
    }

    fun peek(player: Player) {
        val inside = NexFight.chamberPlayers().size
        sendMessage(player, when {
            NexFight.inProgress() -> "You peek through the barrier: $inside ${if (inside == 1) "adventurer is" else "adventurers are"} fighting Nex."
            inside > 0 -> "You peek through the barrier: $inside ${if (inside == 1) "adventurer waits" else "adventurers wait"} in the chamber."
            else -> "You peek through the barrier: the chamber is empty."
        })
    }

    /** Nex's altar: prayer back, and with Zarosian gear hitpoints, run energy and special too, every ten minutes (OSRS's). */
    fun pray(player: Player) {
        if (getAttribute(player, NexIds.ATTR_ALTAR, 0L) > platform.clock.GameClock.millis())
            return sendMessage(player, "Zaros blessed you recently - this time the altar ignores your prayers.")
        if (player.inCombat()) return sendMessage(player, "You can't use the altar while in combat.")
        val worn = zarosianWorn(player)
        val prayer = player.skills.getStaticLevel(Skills.PRAYER) + worn
        player.skills.prayerPoints = prayer.toDouble()
        if (worn > 0) {
            player.skills.heal(player.skills.maximumLifepoints)
            player.settings.updateRunEnergy(-100.0)
            player.settings.specialEnergy = 100
        }
        animate(player, 645)
        setAttribute(player, NexIds.ATTR_ALTAR, platform.clock.GameClock.millis() + 600_000L)
        sendMessage(player, if (worn > 0) "Zaros restores you." else "You recharge your Prayer points.")
    }

    /** Ashuelot's lines: the first meeting by the door, then the safe room (The Frozen Door's transcript). */
    class AshuelotDialogue : DialogueFile() {
        private val a = NexIds.ASHUELOT
        override fun handle(componentID: Int, buttonID: Int) {
            val p = player!!
            val met = getAttribute(p, NexIds.ATTR_MET, false)
            if (!met) return intro(p)
            when (stage) {
                0 -> npcl(a, FacialExpression.NEUTRAL, "You made it?").also { stage++ }
                1 -> playerl(FacialExpression.NEUTRAL, "You didn't think I would?").also { stage++ }
                2 -> npcl(a, FacialExpression.NEUTRAL, "Nex's followers are capable of bringing down even the strongest of warriors. I did fear you might not make it past them.").also { stage++ }
                3 -> npcl(a, FacialExpression.NEUTRAL, "Still, they are nothing compared to the Angel of Death herself.").also { stage++ }
                4 -> playerl(FacialExpression.NEUTRAL, "So how do I deal with her?").also { stage++ }
                5 -> npcl(a, FacialExpression.NEUTRAL, "You will never be able to truly defeat her. The best you can do is to try and keep her contained. When you are ready to face her, just go through the barrier.").also { stage++ }
                6 -> npcl(a, FacialExpression.NEUTRAL, "If it helps, while my magic is limited here, I should still be able to transfer items in and out of the prison for you. Let me know if you'd like me to do this before you enter.").also { stage = 10 }
                10 -> options("Tell me more about Nex.", "Can I access my bank?", "I'd like to collect some items.", "I need to go.").also { stage++ }
                11 -> when (buttonID) {
                    1 -> playerl(FacialExpression.NEUTRAL, "Tell me more about Nex.").also { stage = 20 }
                    2 -> playerl(FacialExpression.NEUTRAL, "Can I access my bank?").also { stage = 50 }
                    3 -> playerl(FacialExpression.NEUTRAL, "I'd like to collect some items.").also { stage = 60 }
                    else -> playerl(FacialExpression.NEUTRAL, "I need to go.").also { stage = 70 }
                }
                in 20..47 -> lore(p)
                50 -> npcl(a, FacialExpression.NEUTRAL, "Of course.").also { stage = 51 }
                51 -> { end(); openBankAccount(p) }
                60 -> npcl(a, FacialExpression.NEUTRAL, "Of course.").also { stage = 61 }
                61 -> { end(); openGrandExchangeCollectionBox(p) }
                70 -> npcl(a, FacialExpression.NEUTRAL, "Good luck out there.").also { stage = 71 }
                else -> end()
            }
        }

        private val LORE = listOf(
            true to "Long ago, these lands were dominated by a great empire, ruled over by an ancient god. The Empty Lord is what they often called him, but his true name was Zaros.",
            false to "Zaros? I've heard of him.",
            true to "At the height of his power, Zaros seemed untouchable, but he was eventually defeated by those he trusted the most. With him gone, the empire collapsed. War broke out soon after.",
            true to "Although their god was gone, many Zarosians fought to keep his empire alive. Among them was Nex. She was Zaros' most powerful weapon, and she led a great army to try and restore his empire.",
            true to "Not that she needed an army of course. Nex alone was powerful enough to hold back hundreds of lesser beings.",
            false to "So how did she end up here?",
            true to "The forces of Saradomin knew that Nex needed to be dealt with. They were able to lure her into these caverns.",
            true to "After great effort and sacrifice, they managed to place Nex and her followers into a frozen, enchanted sleep.",
            true to "Once Nex was no longer an immediate threat, they built the Temple of Lost Ancients around her. Most of the temple has since fallen to ruin, but you can still see some of the remains.",
            false to "But she wasn't frozen forever, was she? You said you were fooled into freeing her.",
            true to "Yes. Later in the war, a great battle broke out in the Temple of Lost Ancients. I was a Saradominist soldier at the time, and I was among those who fought for him in that battle.",
            true to "By then, many of us had grown tired of war. One of our priests discovered this. He came to us and revealed that he felt the same way, and that he had secretly converted to Guthix. He encouraged us to join him.",
            true to "We abandoned the cause of Saradomin and became followers of Guthix. Our new leader taught us the ways of the druids, including an ancient ritual that had the power to awaken Guthix himself.",
            true to "We believed this ritual to be the only way to end the war.",
            false to "But I'm guessing that's not how things went?",
            true to "No... When our leader led us to perform the ritual, it was not Guthix we woke, but Nex and her forces. The ritual also destroyed the protective enchantments on their prison.",
            false to "And that was exactly what your leader wanted?",
            true to "It was. He had never been a follower of Guthix, or Saradomin. His real goal had always been to free Nex.",
            true to "The rest is as I already told you. Nex posed such a danger, that the four armies temorarily joined forces to drive her back into the prison. They resealed it, but were unable to fix the enchantments we destroyed.",
            true to "As for me, I was one of the first to fall after Nex was freed, but I didn't truly die. Something about our ritual tied me to this place. I've been trapped here ever since. Not dead, but not really alive either.",
            false to "I'm sorry.",
            true to "Don't be. This is the punishment for my sins.",
            false to "What of the one that led the ritual. What came of him?",
            true to "He'd achieved his goal, so he left. I never saw him again.",
            false to "But who was he really?",
            true to "He never gave us his true name, but as Nex was freed, she spoke to him.",
            false to "She knew him?",
            true to "It seemed that way. I heard little of what they said, but I did hear what she called him.",
            false to "What was it?",
            true to "Sliske.",
            true to "Forgive me, but this conversation has brought back many memories. Let us speak no more of this.",
            false to "Of course.",
        )

        private fun lore(p: Player) {
            val i = stage - 20
            if (i >= LORE.size) { stage = 10; handle(0, 0); return }
            val (npcSays, line) = LORE[i]
            if (npcSays) npcl(a, FacialExpression.NEUTRAL, line) else playerl(FacialExpression.NEUTRAL, line)
            stage++
        }

        private val INTRO = listOf(
            false to "Hello? Who are you? What is this place?",
            true to "I'm... Ashuelot... Ashuelot Reis. But I don't understand... How are you here?",
            false to "Oh... Well I'm %s, and I'm here because I was told there was a great treasure to be found.",
            true to "Treasure? I fear you have been misled. There is no treasure here, only our great mistake.",
            false to "Mistake?",
            true to "This place is a prison. Here, a being of incomprehensible power was sealed away. Things would have stayed that way, if not for our foolishness.",
            false to "What happened?",
            true to "We thought we were doing good, but we were led astray. We opened the prison, and unleashed the horror within.",
            false to "But the door was locked until I came along.",
            true to "Yes... After our great mistake, four opposing armies united to contain the evil again. They managed to reseal the prison, but they were unable to repair the original enchantments.",
            true to "This place has remained vulnerable ever since.",
            false to "And now I've opened it again.",
            true to "If what you've told me is true, you were fooled just as we were. But I suppose that means little now. With the prison now open again, there isn't much to prevent the evil escaping once more.",
            false to "There must be something I can do to stop it.",
            true to "There is only one thing you can do. You can fight.",
            false to "Then that is what I will do.",
            false to "Though, now that I think about it, I'm still not overly clear what this evil is.",
            true to "She is a being of darkness. A servant of the Ruinous Powers. She is the Angel of Death. She is Nex.",
            false to "I'll stop her.",
            true to "I hope so. Nex can be found in the inner section of the prison. Join me there. But be warned, Nex was not imprisoned alone. You'll need to fight through her followers to reach her.",
            true to "Good luck.",
        )

        private fun intro(p: Player) {
            if (stage >= INTRO.size) {
                end()
                setAttribute(p, NexIds.ATTR_MET, true)
                sendMessage(p, "Ashuelot Reis departs for the inner section of the prison. Congratulations: The Frozen Door is complete!")
                return
            }
            val (npcSays, line) = INTRO[stage]
            if (npcSays) npcl(a, FacialExpression.NEUTRAL, line) else playerl(FacialExpression.NEUTRAL, line.format(p.username))
            stage++
        }
    }

    /** The prison: its essence count, Ashuelot holding a newcomer at the door, and the overlay. */
    object Zone : MapZone("ancient prison", true) {
        override fun configure() {}

        override fun enter(e: Entity): Boolean {
            if (e is Player) showCount(e)
            return true
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            if (e is Player && !logout) closeOverlay(e)
            if (e is Player) NexFight.playerLeft(e)
            return true
        }

        override fun move(e: Entity, from: Location, to: Location): Boolean {
            if (e is Player && !getAttribute(e, NexIds.ATTR_MET, false) && to.y < 5226 && to.x < 2907
                && !to.withinDistance(ASHUELOT_DOOR, BY_THE_DOOR)) {
                sendNPCDialogue(e, NexIds.ASHUELOT, "I can't let you go in there.")
                return false
            }
            return true
        }

        override fun death(e: Entity, killer: Entity?): Boolean {
            if (e is NPC && killer is Player) {
                val base = essence(e.id)
                if (base > 0) addEssence(killer, base + bonusEssence(zarosianWorn(killer)))
            }
            return false
        }
    }

    /** The followers spare a player wearing anything Zarosian (OSRS's), and keep out of the safe room; a newcomer they leave to
     *  Ashuelot, whose first talk an attack would close (open-notes.md). */
    class Followers : NPCBehavior(*NexIds.FOLLOWERS) {
        override fun canSelectTarget(self: NPC, target: Entity): Boolean =
            target !is Player || (getAttribute(target, NexIds.ATTR_MET, false) && zarosianWorn(target) == 0 && !NexIds.SAFE_ROOM.insideBorder(target))
    }

    class Listeners : InteractionListener {
        override fun defineListeners() {
            configure()
            spawn()
            registerMapZone(Zone, NexIds.PRISON)
            on(NexIds.BARRIER, IntType.SCENERY, "pass") { player, node -> passBarrier(player, node); return@on true }
            on(NexIds.BARRIER, IntType.SCENERY, "peek") { player, _ -> peek(player); return@on true }
            on(NexIds.ALTAR, IntType.SCENERY, "pray") { player, _ -> pray(player); return@on true }
            on(NexIds.ALTAR, IntType.SCENERY, "teleport") { player, _ -> teleport(player, NexIds.ALTAR_EXIT); NexFight.playerLeft(player); return@on true }
            on(NexIds.ASHUELOT, IntType.NPC, "talk-to") { player, node -> openDialogue(player, AshuelotDialogue(), node as NPC); return@on true }
            on(NexIds.ASHUELOT, IntType.NPC, "bank") { player, _ ->
                if (getAttribute(player, NexIds.ATTR_MET, false)) openBankAccount(player) else sendNPCDialogue(player, NexIds.ASHUELOT, "I'm... Ashuelot... Ashuelot Reis. But I don't understand... How are you here?")
                return@on true
            }
            on(NexIds.ASHUELOT, IntType.NPC, "collect") { player, _ ->
                if (getAttribute(player, NexIds.ATTR_MET, false)) openGrandExchangeCollectionBox(player)
                return@on true
            }
        }
    }
}
