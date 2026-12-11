package content.quest.shadowofthestorm

import content.data.Quests
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.BANISHED
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.CIRCLE_CENTRE
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.DARKLIGHT
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.DYED_SILVERLIGHT
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.FIGHT
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.INK
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.JOINED
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.PLAYER_SPOT
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.RITUAL
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.RUIN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.RUIN_ARRIVAL
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SECOND_RITUAL
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SHOWN_BOOK
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SIGIL
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SILVERLIGHT
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SLAIN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SPOKEN_BADDEN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.SPOKEN_GOLEM
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.TOME
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.UZER
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_BADDEN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_DAVE
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_GOLEM
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_KILN
import content.quest.shadowofthestorm.ShadowOfTheStorm.Companion.VB_REEN
import content.interfaces.ExperienceInterface
import core.api.*
import core.game.component.Component
import core.game.container.impl.EquipmentContainer
import core.game.dialogue.DialogueLabeller
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.interaction.QueueStrength
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.CombatSwingHandler
import core.game.node.entity.combat.MultiSwingHandler
import core.game.node.entity.combat.equipment.SwitchAttack
import core.game.node.entity.impl.Animator.Priority
import core.game.node.entity.impl.Projectile
import core.game.node.entity.npc.NPC
import core.game.node.entity.npc.NPCBehavior
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneRestriction
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import core.tools.RandomFunction

/**
 * The objects, items and people of Shadow of the Storm. Ids are this cache's, read with their varbits. Outside the
 * throne room the quest's people are stage-switched wrappers with permanent spawns (Reen 2897 and 2898, Badden 2901,
 * Evil Dave 2908 and 2922, Tanya's body 2929 and her ghost 2930, the sandstorm 2920), so each talk-to is registered
 * on the wrapper and on the NPC it shows. The cache has one throne room, which The Golem also uses, so while this
 * quest runs the ruin's portal leads to a private copy of it and the player's own circle stands there.
 */
class ShadowListeners : InteractionListener, StartupListener {

    companion object {
        const val AGRITH_NAAR = 2919
        // the cache's "holding a sigil" versions, who stand in the circle during a ritual
        const val DENATH_SIGIL = 2905
        const val ERIC_SIGIL = 2907
        const val DAVE_SIGIL = 2909
        const val MATTHEW_SIGIL = 2912
        const val JENNIFER_SIGIL = 2914
        const val TANYA_SIGIL = 2916
        const val PATRICK_SIGIL = 2918
        const val BADDEN_SIGIL = 2903
        const val REEN_SIGIL = 2900
        const val GOLEM_SIGIL = 2927
        // the recruits waiting in the throne room: wrappers that show once each has agreed (varbits 1380-1382, 348)
        const val DAVE_WAITING = 2923
        const val BADDEN_WAITING = 2924
        const val REEN_WAITING = 2925
        const val GOLEM_WAITING = 2926
        const val GHOST = 2931

        val REENS = intArrayOf(2897, 2898, REEN_WAITING, REEN)
        val BADDENS = intArrayOf(2901, BADDEN_WAITING, BADDEN)
        /** Evil Dave's wrappers. The NPC they show, 2910, is Recipe for Disaster's, which hands this quest's clicks here. */
        val DAVES = intArrayOf(2908, 2922, DAVE_WAITING)
        /** The four kilns of Uzer (wrappers) and the searchable kilns they show at stage 60, by the wrapper's x. */
        val KILNS = intArrayOf(10242, 10243, 10244, 10245, 10246, 10247, 10248)
        val KILN_X = intArrayOf(3467, 3478, 3472, 3500)
        const val THRONE_PORTAL = 6282
        const val CLOSING_PORTAL = 10251
        const val MAGIC_CIRCLE = 10252

        // the quest's animations and graphics (the cache's, by their names in the client's tables)
        const val ANIM_RAISE_SIGIL = 2879
        const val ANIM_CHANT = 2880
        const val ANIM_GOLEM_CHANT = 2885
        const val ANIM_DEMON_ARRIVES = 2887
        const val ANIM_DENATH_LEAVES = 2888
        const val ANIM_POINT = 2891
        const val GFX_CHANT = 480
        const val GFX_DEMON_GATE = 482
        const val GFX_ROCKFALL = 60

        const val ATTR_OWNER = "shadow-of-the-storm:owner"
        const val ATTR_CAST = "shadow-of-the-storm:cast"
        const val ATTR_CIRCLE = "shadow-of-the-storm:circle"
        private const val ATTR_DROPPED_THRONE = "shadow-of-the-storm:dropped-throne"
        private const val ATTR_DROPPED_RUIN = "shadow-of-the-storm:dropped-ruin"
        private const val LOGOUT_KEY = "shadow-of-the-storm:throne"

        /** The circle: eight tiles around the centre, clockwise from the north. The player's gap is the south one. */
        fun ring(i: Int): Location = when (i) {
            0 -> CIRCLE_CENTRE.transform(0, 2, 0)
            1 -> CIRCLE_CENTRE.transform(2, 2, 0)
            2 -> CIRCLE_CENTRE.transform(2, 0, 0)
            3 -> CIRCLE_CENTRE.transform(2, -2, 0)
            5 -> CIRCLE_CENTRE.transform(-2, -2, 0)
            6 -> CIRCLE_CENTRE.transform(-2, 0, 0)
            else -> CIRCLE_CENTRE.transform(-2, 2, 0)
        }
        val BY_THE_THRONE: Location = Location.create(3552, 4975, 0)
        val THRONE_ARRIVAL: Location = Location.create(3552, 4948, 0)
        val DEMON_TILE: Location = CIRCLE_CENTRE.transform(-1, -1, 0)
        /** Where the fled cultists' sigils lie in the ruin: Eric's beside his rubble, Tanya's by her body. */
        val RUIN_SIGILS = arrayOf(Location.create(2723, 4899, 0), Location.create(2722, 4896, 0))
        val UZER_STAIRS: Location = Location.create(3491, 3090, 0)

        @JvmStatic fun circleFull(player: Player) =
            getVarbit(player, VB_DAVE) >= 2 && getVarbit(player, VB_BADDEN) >= 2 && getVarbit(player, VB_REEN) >= 2 && getVarbit(player, VB_GOLEM) >= 3

        /** Who stands where in the throne room for this player's stage (tiles of the real room). */
        fun castFor(player: Player): List<Pair<Int, Location>> {
            val stage = ShadowOfTheStorm.stage(player)
            val cast = ArrayList<Pair<Int, Location>>()
            when {
                stage in JOINED..SHOWN_BOOK -> {
                    cast.add(DENATH to BY_THE_THRONE)
                    cast.add(JENNIFER to ring(1)); cast.add(MATTHEW to ring(2)); cast.add(TANYA to ring(3))
                    cast.add(ERIC to ring(5)); cast.add(PATRICK to ring(6))
                }
                stage == RITUAL -> {
                    cast.add(DENATH_SIGIL to ring(0)); cast.add(JENNIFER_SIGIL to ring(1)); cast.add(MATTHEW_SIGIL to ring(2))
                    cast.add(TANYA_SIGIL to ring(3)); cast.add(ERIC_SIGIL to ring(5)); cast.add(PATRICK_SIGIL to ring(6))
                    cast.add(DAVE_SIGIL to ring(7))
                }
                stage == BANISHED -> {
                    cast.add(JENNIFER to ring(1)); cast.add(MATTHEW to ring(2)); cast.add(PATRICK to ring(6))
                    cast.add(GOLEM_WAITING to ring(0)); cast.add(BADDEN_WAITING to ring(3)); cast.add(REEN_WAITING to ring(5)); cast.add(DAVE_WAITING to ring(7))
                }
                stage == SECOND_RITUAL || stage == FIGHT -> {
                    cast.add(JENNIFER_SIGIL to ring(1)); cast.add(PATRICK_SIGIL to ring(6))
                    if (stage == SECOND_RITUAL) cast.add(MATTHEW_SIGIL to ring(2))
                    cast.add(GOLEM_SIGIL to ring(0)); cast.add(BADDEN_SIGIL to ring(3)); cast.add(REEN_SIGIL to ring(5)); cast.add(DAVE_SIGIL to ring(7))
                    if (stage == FIGHT) cast.add(AGRITH_NAAR to DEMON_TILE)
                }
            }
            return cast
        }

        fun cast(player: Player): List<NPC> = getAttribute<List<NPC>?>(player, ATTR_CAST, null) ?: emptyList()
        fun castMember(player: Player, vararg ids: Int): NPC? = cast(player).firstOrNull { it.id in ids && it.isActive }

        fun clearCast(player: Player) {
            cast(player).forEach { if (it.isActive) it.clear() }
            removeAttribute(player, ATTR_CAST)
            getAttribute<Scenery?>(player, ATTR_CIRCLE, null)?.let { SceneryBuilder.remove(it) }
            removeAttribute(player, ATTR_CIRCLE)
        }

        /** Puts this player's circle in their copy of the throne room, as their stage has it. */
        @JvmStatic fun refreshCast(player: Player) {
            clearCast(player)
            val base = ShadowOfTheStorm.throneBase(player) ?: return
            if (!ShadowOfTheStorm.inThrone(player)) return
            val stage = ShadowOfTheStorm.stage(player)
            val centre = ShadowOfTheStorm.local(base, CIRCLE_CENTRE)
            val spawned = ArrayList<NPC>()
            for ((id, tile) in castFor(player)) {
                val npc = NPC.create(id, ShadowOfTheStorm.local(base, tile))
                npc.isRespawn = false
                npc.isWalks = id == AGRITH_NAAR
                npc.isNeverWalks = id != AGRITH_NAAR
                setAttribute(npc, ATTR_OWNER, player.name)
                npc.init()
                if (id == AGRITH_NAAR) armDemon(npc, player) else npc.faceLocation(centre)
                spawned.add(npc)
            }
            setAttribute(player, ATTR_CAST, spawned)
            if (stage == RITUAL || stage == SECOND_RITUAL) {
                // the summoning circle glows on the floor while a ritual is on
                val circle = Scenery(MAGIC_CIRCLE, ShadowOfTheStorm.local(base, DEMON_TILE), 10, 0)
                SceneryBuilder.add(circle)
                setAttribute(player, ATTR_CIRCLE, circle)
            }
            // once Denath has gone the way out is the closing portal
            RegionManager.getObject(ShadowOfTheStorm.local(base, Location.create(3551, 4947, 0)))?.let { portal ->
                val wanted = if (stage >= BANISHED) CLOSING_PORTAL else THRONE_PORTAL
                if (portal.id != wanted && (portal.id == THRONE_PORTAL || portal.id == CLOSING_PORTAL)) SceneryBuilder.replace(portal, portal.transform(wanted))
            }
        }

        /** The config has Agrith-Naar at level 1 in everything: these are the level 100 demon's. */
        private fun armDemon(npc: NPC, player: Player) {
            npc.skills.setStaticLevel(Skills.ATTACK, 83); npc.skills.setLevel(Skills.ATTACK, 83)
            npc.skills.setStaticLevel(Skills.STRENGTH, 80); npc.skills.setLevel(Skills.STRENGTH, 80)
            npc.skills.setStaticLevel(Skills.DEFENCE, 82); npc.skills.setLevel(Skills.DEFENCE, 82)
            npc.skills.setStaticLevel(Skills.MAGIC, 100); npc.skills.setLevel(Skills.MAGIC, 100)
            npc.skills.setStaticLevel(Skills.HITPOINTS, 95); npc.skills.setLevel(Skills.HITPOINTS, 95)
            npc.skills.setLifepoints(95)
            npc.isAggressive = true
            queueScript(player, 2, QueueStrength.SOFT) { _ ->
                if (npc.isActive) npc.attack(player)
                return@queueScript stopExecuting(player)
            }
        }

        /**
         * The ruin's portal (The Golem's listener owns it and asks): while the quest runs it leads to a private copy
         * of the throne room. True when this quest took the player through.
         */
        @JvmStatic fun enterThrone(player: Player): Boolean {
            if (ShadowOfTheStorm.stage(player) !in JOINED..FIGHT) return false
            val region = DynamicRegion.create(ShadowOfTheStorm.THRONE_REGION)
            val base = region.baseLocation
            registerMapZone(ThroneRoomZone(), getRegionBorders(region.id))
            setAttribute(player, ShadowOfTheStorm.ATTR_THRONE, base)
            // a copy does not outlive a logout: the player comes back at the ruin's door
            registerLogoutListener(player, LOGOUT_KEY) { p -> p.location = RUIN_ARRIVAL }
            sendMessage(player, "You step into the portal.")
            teleport(player, ShadowOfTheStorm.local(base, THRONE_ARRIVAL))
            runTask(player, 2) {
                if (ShadowOfTheStorm.throneBase(player) == base) {
                    refreshCast(player)
                    dropSigils(player)
                    ShadowOfTheStorm.music(player, if (ShadowOfTheStorm.stage(player) == FIGHT) "Grip of the Talon" else "Throne of the Demon")
                }
            }
            return true
        }

        fun leftThrone(player: Player) {
            clearCast(player)
            removeAttribute(player, ShadowOfTheStorm.ATTR_THRONE)
            removeAttribute(player, ATTR_DROPPED_THRONE)
            clearLogoutListener(player, LOGOUT_KEY)
        }

        /** Denath has seen the tome in Matthew's hands: the circle forms at once. */
        @JvmStatic fun callCircle(player: Player) {
            ShadowOfTheStorm.setStage(player, RITUAL)
            refreshCast(player)
            sendMessage(player, "The cultists raise their sigils and take their places. There is a gap in the circle on its south side.")
        }

        /** How many more sigils this player needs to find: one to keep and one for each recruit still to come. */
        private fun sigilsNeeded(player: Player): Int {
            val given = (if (getVarbit(player, VB_BADDEN) >= 2) 1 else 0) + (if (getVarbit(player, VB_REEN) >= 2) 1 else 0) + (if (getVarbit(player, VB_GOLEM) >= 3) 1 else 0)
            return 4 - given - amountInInventory(player, SIGIL) - player.bank.getAmount(SIGIL)
        }

        /** Denath's sigil lies in the circle; Eric's and Tanya's lie in the ruin where they died. */
        fun dropSigils(player: Player) {
            if (ShadowOfTheStorm.stage(player) != BANISHED) return
            val needed = sigilsNeeded(player)
            if (needed <= 0) return
            val base = ShadowOfTheStorm.throneBase(player)
            if (base != null && ShadowOfTheStorm.inThrone(player)) {
                if (getAttribute(player, ATTR_DROPPED_THRONE, false)) return
                setAttribute(player, ATTR_DROPPED_THRONE, true)
                produceGroundItem(player, SIGIL, 1, ShadowOfTheStorm.local(base, CIRCLE_CENTRE))
                sendMessage(player, "Denath's sigil lies in the middle of the circle.")
            } else if (inBorders(player, RUIN) && !getAttribute(player, ATTR_DROPPED_RUIN, false)) {
                setAttribute(player, ATTR_DROPPED_RUIN, true)
                for (i in 0 until minOf(2, needed)) produceGroundItem(player, SIGIL, 1, RUIN_SIGILS[i])
                sendMessage(player, "Eric's sigil lies by the rubble that killed him, and Tanya's beside her body.")
            }
        }

        const val NOTHING = 0
        const val BANISHES = 1
        const val SUMMONS = 2
        const val WRONG_WAY_ROUND = 3

        /** What five chanted words do at this player's stage. */
        @JvmStatic fun chantResult(player: Player, said: List<Int>): Int {
            val stage = ShadowOfTheStorm.stage(player)
            return when {
                stage == RITUAL && said == ShadowOfTheStorm.denathOrder(player) -> BANISHES
                stage == SECOND_RITUAL && said == ShadowOfTheStorm.tomeOrder(player) -> SUMMONS
                stage == RITUAL && said == ShadowOfTheStorm.tomeOrder(player) -> WRONG_WAY_ROUND
                else -> NOTHING
            }
        }

        /** The five words are out: the right order for the stage starts its scene, anything else does nothing. */
        @JvmStatic fun chanted(player: Player, said: List<Int>) {
            when (chantResult(player, said)) {
                BANISHES -> BanishingCutscene(player).start()
                SUMMONS -> SummoningCutscene(player).start()
                WRONG_WAY_ROUND -> sendNPCDialogue(player, DENATH, "Fool! Those are not the words as I taught them. Again, and properly this time.", core.game.dialogue.FacialExpression.ANGRY)
                else -> sendMessage(player, "The words die away. Nothing happens.")
            }
        }

        /** The first ritual is over: Denath has gone home, three cultists have fled and the roof is coming down. */
        @JvmStatic fun banished(player: Player) {
            if (ShadowOfTheStorm.stage(player) != RITUAL) return
            ShadowOfTheStorm.setStage(player, BANISHED)
            refreshCast(player)
            sendMessage(player, "Denath was Agrith-Naar, and the incantation has sent him home, where no one can reach him.")
            dropSigils(player)
        }

        /** The second ritual is over: Agrith-Naar is in the circle, Matthew is dead and the fight is on. */
        @JvmStatic fun summoned(player: Player) {
            if (ShadowOfTheStorm.stage(player) != SECOND_RITUAL) return
            ShadowOfTheStorm.setStage(player, FIGHT)
            refreshCast(player)
            ShadowOfTheStorm.music(player, "Grip of the Talon")
        }

        fun chant(player: Player) {
            val stage = ShadowOfTheStorm.stage(player)
            val base = ShadowOfTheStorm.throneBase(player)
            if ((stage != RITUAL && stage != SECOND_RITUAL) || base == null || !ShadowOfTheStorm.inThrone(player)) {
                sendMessage(player, "You mutter over the sigil. Nothing happens.")
                return
            }
            if (!player.location.withinDistance(ShadowOfTheStorm.local(base, PLAYER_SPOT), 1)) {
                sendMessage(player, "You need to stand in the gap on the south side of the circle.")
                return
            }
            player.faceLocation(ShadowOfTheStorm.local(base, CIRCLE_CENTRE))
            animate(player, ANIM_RAISE_SIGIL)
            openDialogue(player, ChantDialogue())
        }

        /** The last blow has landed with Silverlight in hand. */
        @JvmStatic fun slain(player: Player) {
            if (ShadowOfTheStorm.stage(player) != FIGHT) return
            player.equipment.replace(Item(DARKLIGHT), EquipmentContainer.SLOT_WEAPON)
            ShadowOfTheStorm.setStage(player, SLAIN)
            clearCast(player)
            sendItemDialogue(player, DARKLIGHT, "Silverlight drinks in the demon's blood and is transformed into Darklight.")
            runTask(player, 2) { promptReward(player) }
        }

        /** The reward lamp's screen: 10,000 XP in one combat skill, Prayer and Summoning excepted. */
        @JvmStatic fun promptReward(player: Player) {
            if (!ShadowOfTheStorm.rewardOwed(player)) return
            setAttribute(player, "caller") { skill: Int, p: Player -> reward(p, skill) }
            player.interfaceManager.open(Component(ExperienceInterface.COMPONENT_ID))
            sendMessage(player, "Choose the combat skill for your 10,000 experience.")
        }

        val REWARD_SKILLS = intArrayOf(Skills.ATTACK, Skills.STRENGTH, Skills.DEFENCE, Skills.RANGE, Skills.MAGIC, Skills.HITPOINTS)

        /** 10,000 XP in the chosen combat skill, then the quest's own finish. */
        @JvmStatic fun reward(player: Player, skill: Int) {
            if (ShadowOfTheStorm.stage(player) != SLAIN) return
            if (skill !in REWARD_SKILLS) {
                sendMessage(player, "Darklight's power can only go to Attack, Strength, Defence, Ranged, Magic or Hitpoints.")
                runTask(player, 2) { promptReward(player) }
                return
            }
            rewardXP(player, skill, 10000.0)
            finishQuest(player, Quests.SHADOW_OF_THE_STORM)
            player.questRepository.getQuest(Quests.SHADOW_OF_THE_STORM).updateVarps(player)
        }

        /** Evil Dave clicked as 2910 (Recipe for Disaster's listener asks): true when he is this quest's Dave. */
        @JvmStatic fun talkToDave(player: Player, npc: NPC): Boolean {
            if (!inBorders(npc, RUIN) && !(ShadowOfTheStorm.inThrone(player) && npc.location.regionId == player.location.regionId)) return false
            DialogueLabeller.open(player, EvilDaveCultDialogue(), npc)
            return true
        }

        /** The clay golem's talk-to (The Golem's dialogue plugin asks): true when this quest has something to say. */
        @JvmStatic fun talkToGolem(player: Player, npc: NPC): Boolean {
            if (!ShadowOfTheStorm.wantsGolem(player)) return false
            DialogueLabeller.open(player, GolemWitnessDialogue(), npc)
            return true
        }

        /** The strange implement on the golem (The Golem's listener owns the pair and asks): true when handled here. */
        @JvmStatic fun implementOnGolem(player: Player): Boolean {
            if (ShadowOfTheStorm.stage(player) != BANISHED) return false
            when (getVarbit(player, VB_GOLEM)) {
                1 -> {
                    setVarbit(player, VB_GOLEM, 2, true)
                    sendItemDialogue(player, ShadowOfTheStorm.IMPLEMENT, "You open the golem's head and take out the instructions about demons.")
                }
                0 -> sendMessage(player, "You have no reason to open the golem's head.")
                else -> sendMessage(player, "The golem's instructions about demons are already gone.")
            }
            return true
        }

        /** The storm Agrith-Naar raises from his own world: rocks fall in the ruin, sand scours Uzer. Never fatal. */
        fun stormHurts(player: Player, underground: Boolean) {
            val stage = ShadowOfTheStorm.stage(player)
            if (stage != BANISHED && stage != SECOND_RITUAL) return
            if (player.getAttribute<Any?>(core.game.activity.Cutscene.ATTRIBUTE_CUTSCENE, null) != null) return
            if (RandomFunction.random(25) != 0) return
            val damage = minOf(1 + RandomFunction.random(3), player.skills.lifepoints - 1)
            if (damage <= 0) return
            if (underground) {
                player.graphics(Graphics(GFX_ROCKFALL))
                sendMessage(player, "The ruin shakes, and a rock falls from the ceiling and hits you.")
            } else {
                sendMessage(player, "The sandstorm batters you.")
            }
            impact(player, damage)
        }

        private fun dye(player: Player, used: Item, with: Item, product: Int, message: String): Boolean {
            if (removeItem(player, Item(used.id, 1)) && removeItem(player, Item(with.id, 1))) {
                addItem(player, product)
                sendMessage(player, message)
            }
            return true
        }
    }

    override fun startup() {
        registerMapZone(UzerRuinZone(), RUIN)
        registerMapZone(UzerStormZone(), UZER)
    }

    override fun defineListeners() {
        on(REENS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, ReenDialogue(), node as NPC)
            return@on true
        }
        on(BADDENS, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, BaddenDialogue(), node as NPC)
            return@on true
        }
        on(DAVES, IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, EvilDaveCultDialogue(), node as NPC)
            return@on true
        }

        // the throne room
        on(intArrayOf(DENATH, DENATH_SIGIL), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, DenathDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(JENNIFER, JENNIFER_SIGIL), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, JenniferDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(MATTHEW, MATTHEW_SIGIL), IntType.NPC, "talk-to") { player, node ->
            DialogueLabeller.open(player, MatthewDialogue(), node as NPC)
            return@on true
        }
        on(intArrayOf(TANYA, TANYA_SIGIL), IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, TANYA, "When the demon is bound to us I shall be a queen. All shall love me and despair!", core.game.dialogue.FacialExpression.EVIL_LAUGH)
            return@on true
        }
        on(intArrayOf(ERIC, ERIC_SIGIL), IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, ERIC, "With Agrith-Naar's power I shall never have to do a day's work again. Denath promised.", core.game.dialogue.FacialExpression.HAPPY)
            return@on true
        }
        on(intArrayOf(PATRICK, PATRICK_SIGIL), IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, PATRICK, "When the demon grants my wish I shall ask for a small piece of coloured paper to wear on my head. They are worth a fortune, you know.", core.game.dialogue.FacialExpression.JOLLY)
            return@on true
        }
        on(DAVE_SIGIL, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, EVIL_DAVE, "This is the most EVIL thing I have ever done. My mum would go spare.", core.game.dialogue.FacialExpression.EVIL_LAUGH)
            return@on true
        }
        on(BADDEN_SIGIL, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, BADDEN, "Bring him here, and then put Silverlight through him.", core.game.dialogue.FacialExpression.ANGRY)
            return@on true
        }
        on(REEN_SIGIL, IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, REEN, "Saradomin forgive what we do here. Remember: the last blow must be Silverlight's.", core.game.dialogue.FacialExpression.WORRIED)
            return@on true
        }
        on(intArrayOf(GOLEM_WAITING, GOLEM_SIGIL), IntType.NPC, "talk-to") { player, _ ->
            sendNPCDialogue(player, CLAY_GOLEM, "This golem is ready.")
            return@on true
        }
        // the way out once the first ritual has shaken the room: it leads where the old portal did
        on(CLOSING_PORTAL, IntType.SCENERY, "enter") { player, _ ->
            sendMessage(player, "You step into the portal.")
            teleport(player, RUIN_ARRIVAL)
            return@on true
        }

        // black mushroom ink: Silverlight for the cult's eyes, and desert robes
        onUseWith(IntType.ITEM, INK, SILVERLIGHT) { player, used, with ->
            val stage = ShadowOfTheStorm.stage(player)
            if (stage in SPOKEN_BADDEN until SLAIN) {
                return@onUseWith dye(player, used.asItem(), with.asItem(), DYED_SILVERLIGHT, "You stain Silverlight black with the mushroom ink.")
            }
            sendMessage(player, if (stage >= SLAIN) "Ink alone will not make another Darklight. Sir Prysin in Varrock Palace can replace it." else "You have no reason to stain Silverlight.")
            return@onUseWith true
        }
        onUseWith(IntType.ITEM, INK, 1833) { player, used, with ->
            return@onUseWith dye(player, used.asItem(), with.asItem(), 6750, "You dye the desert shirt black.")
        }
        onUseWith(IntType.ITEM, INK, 1835) { player, used, with ->
            return@onUseWith dye(player, used.asItem(), with.asItem(), 6752, "You dye the desert robe black.")
        }

        // Josef's tome is in one of Uzer's four kilns, which only open once the golem has said so
        on(KILNS, IntType.SCENERY, "look-in") { player, node ->
            if (ShadowOfTheStorm.stage(player) != SPOKEN_GOLEM) { sendMessage(player, "The kiln is full of old ash."); return@on true }
            val kiln = KILN_X.indexOf(node.location.x)
            when {
                kiln != getVarbit(player, VB_KILN) -> sendMessage(player, "You find nothing but ash in this kiln.")
                ShadowOfTheStorm.owns(player, TOME) -> sendMessage(player, "This is the kiln the book was in. There is nothing else here.")
                freeSlots(player) < 1 -> sendMessage(player, "There is a book in the kiln, but you have no room to carry it.")
                else -> { addItem(player, TOME); sendItemDialogue(player, TOME, "Under the ash you find a book: The Confession of Ellemar.") }
            }
            return@on true
        }
        on(TOME, IntType.ITEM, "read") { player, _ ->
            setAttribute(player, ShadowOfTheStorm.ATTR_READ_TOME, true)
            sendDialogue(player, "The Confession of Ellemar: the words that summon Agrith-Naar are " + ShadowOfTheStorm.spoken(ShadowOfTheStorm.tomeOrder(player)) + ". Spoken backwards, they send him home.")
            return@on true
        }
        on(SIGIL, IntType.ITEM, "chant") { player, _ ->
            chant(player)
            return@on true
        }

        // Darklight in hand with the reward unchosen: taking it off asks again
        onUnequip(DARKLIGHT) { player, _ ->
            if (ShadowOfTheStorm.rewardOwed(player)) promptReward(player)
            return@onUnequip true
        }
    }
}

/**
 * A player's copy of the demon's throne room: their circle goes when they do, no cannon works here, and a death in
 * the fight costs nothing.
 */
class ThroneRoomZone : MapZone("Agrith-Naar's throne room", true, ZoneRestriction.CANNON, ZoneRestriction.RANDOM_EVENTS) {
    override fun leave(e: Entity, logout: Boolean): Boolean {
        if (e is Player) {
            ShadowListeners.leftThrone(e)
            if (logout) e.location = RUIN_ARRIVAL
        }
        return super.leave(e, logout)
    }

    override fun death(e: Entity, killer: Entity?): Boolean {
        if (e !is Player || ShadowOfTheStorm.stage(e) != FIGHT) return false
        // the quest's own fight: nothing is lost, and the player wakes by the stairs at Uzer
        e.properties.teleportLocation = ShadowListeners.UZER_STAIRS
        sendMessage(e, "You wake at the top of the stairs in Uzer. Agrith-Naar is still in the throne room.")
        return true
    }
}

/** The ruin beneath Uzer: after the first ritual Eric and Tanya die here, their sigils stay, and the roof keeps falling. */
class UzerRuinZone : MapZone("Uzer ruin", true) {
    override fun enter(e: Entity): Boolean {
        if (e is Player && ShadowOfTheStorm.stage(e) == BANISHED) {
            if (!getAttribute(e, ShadowOfTheStorm.ATTR_SAW_DEATHS, false)) {
                setAttribute(e, ShadowOfTheStorm.ATTR_SAW_DEATHS, true)
                runTask(e, 2) { if (inBorders(e, RUIN)) FlightCutscene(e).start() }
            } else {
                ShadowListeners.dropSigils(e)
            }
        }
        return super.enter(e)
    }

    override fun move(e: Entity, from: Location, to: Location): Boolean {
        if (e is Player) ShadowListeners.stormHurts(e, true)
        return super.move(e, from, to)
    }
}

/** Uzer under the storm. */
class UzerStormZone : MapZone("Uzer storm", true) {
    override fun move(e: Entity, from: Location, to: Location): Boolean {
        if (e is Player) ShadowListeners.stormHurts(e, false)
        return super.move(e, from, to)
    }
}

/** Everyone spawned into a player's throne room belongs to that player and goes when they do. */
class CircleBehavior : NPCBehavior(
    DENATH, ShadowListeners.DENATH_SIGIL, JENNIFER, ShadowListeners.JENNIFER_SIGIL, MATTHEW, ShadowListeners.MATTHEW_SIGIL,
    TANYA, ShadowListeners.TANYA_SIGIL, ERIC, ShadowListeners.ERIC_SIGIL, PATRICK, ShadowListeners.PATRICK_SIGIL,
    ShadowListeners.DAVE_SIGIL, ShadowListeners.BADDEN_SIGIL, ShadowListeners.REEN_SIGIL, ShadowListeners.GOLEM_SIGIL,
    ShadowListeners.DAVE_WAITING, ShadowListeners.BADDEN_WAITING, ShadowListeners.REEN_WAITING, ShadowListeners.GOLEM_WAITING
) {
    override fun tick(self: NPC): Boolean {
        val owner = getAttribute<String?>(self, ShadowListeners.ATTR_OWNER, null) ?: return true
        val player = core.game.world.repository.Repository.getPlayerByName(owner)
        if (player == null || player.location.regionId != self.location.regionId) self.clear()
        return true
    }
}

/**
 * Agrith-Naar: only his summoner fights him, and only Silverlight (dyed black for the cult) ends him. A blow that
 * would kill him from anything else gives him back half his health. He claws up close and throws fire from a
 * distance, uses whichever of the two the player is not praying against, and drags a runner back to him.
 */
class AgrithNaarBehavior : NPCBehavior(ShadowListeners.AGRITH_NAAR) {
    private fun owner(self: NPC): Player? =
        getAttribute<String?>(self, ShadowListeners.ATTR_OWNER, null)?.let { core.game.world.repository.Repository.getPlayerByName(it) }

    private fun armed(attacker: Entity) = attacker is Player && (inEquipment(attacker, DYED_SILVERLIGHT) || inEquipment(attacker, SILVERLIGHT))

    private val swing = AgrithNaarSwing()

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = swing

    override fun tick(self: NPC): Boolean {
        // without an owner he is a figure in a cutscene, which clears him itself
        if (getAttribute<String?>(self, ShadowListeners.ATTR_OWNER, null) == null) return true
        val owner = owner(self)
        if (owner == null || owner.location.regionId != self.location.regionId || ShadowOfTheStorm.stage(owner) != FIGHT) {
            self.clear()
            return true
        }
        if (!self.properties.combatPulse.isAttacking && !self.inCombat()) self.attack(owner)
        if (self.location.getDistance(owner.location) > 7 && getWorldTicks() % 6 == 0) {
            owner.graphics(Graphics(ShadowListeners.GFX_DEMON_GATE))
            teleport(owner, self.location.transform(-1, 1, 0))
            sendMessage(owner, "Agrith-Naar's magic drags you back within his reach!")
        }
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        val mine = attacker is Player && attacker == owner(self)
        if (!mine && shouldSendMessage && attacker is Player) sendMessage(attacker, "This is somebody else's demon.")
        return mine
    }

    override fun beforeDamageReceived(self: NPC, attacker: Entity, state: BattleState) {
        if (armed(attacker)) return
        val hit = maxOf(state.estimatedHit, 0) + maxOf(state.secondaryHit, 0)
        if (hit >= self.skills.lifepoints) {
            state.neutralizeHits()
            self.skills.setLifepoints(maxOf(self.skills.lifepoints, self.skills.maximumLifepoints / 2))
            if (attacker is Player) sendMessage(attacker, "Agrith-Naar shrugs off the blow and regains his strength. Only Silverlight can finish him!")
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val owner = owner(self) ?: return
        if (ShadowOfTheStorm.stage(owner) != FIGHT) return
        if (inEquipment(owner, DYED_SILVERLIGHT) || inEquipment(owner, SILVERLIGHT)) {
            ShadowListeners.slain(owner)
        } else {
            // poison or a familiar finished him with no Silverlight in hand: he is back at once
            sendMessage(owner, "Without Silverlight's touch the demon's body knits itself together again.")
            ShadowListeners.refreshCast(owner)
        }
    }
}

/**
 * Agrith-Naar's two attacks: claws (11) in melee range and a fire blast (10) beyond it. Against a protection prayer
 * he uses the other one.
 */
class AgrithNaarSwing : MultiSwingHandler(
    true,
    SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(64, Priority.HIGH)).setMaximumHit(11),
    SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(64, Priority.HIGH), Graphics(129, 96), Graphics(131, 96), Projectile.create(null as Entity?, null, 130, 60, 36, 41, 46)).setMaximumHit(10)
) {
    override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
        val player = victim as? Player
        next = when {
            player != null && player.prayer.get(PrayerType.PROTECT_FROM_MELEE) -> attacks[1]
            player != null && player.prayer.get(PrayerType.PROTECT_FROM_MAGIC) -> attacks[0]
            else -> attacks[0]   // melee; the handler itself turns it into the blast when the player is out of reach
        }
        return super.swing(entity, victim, state)
    }
}
