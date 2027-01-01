package content.quest.inpyreneed

import core.ServerStore
import core.ServerStore.Companion.getBoolean
import core.api.*
import core.api.utils.PlayerCamera
import content.skill.summoning.Pet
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
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.game.world.map.build.DynamicRegion
import core.game.world.map.zone.MapZone
import core.game.world.map.zone.ZoneBorders
import core.game.world.map.zone.ZoneBuilder
import core.game.world.map.zone.ZoneRestriction
import core.game.world.repository.Repository
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Components
import core.tools.RandomFunction
import org.rs09.consts.Items
import org.rs09.consts.NPCs
import org.rs09.consts.Scenery as SceneryObj

/**
 * The phoenix's lair: five caves and the roost, in the cache at 3456-3583 x 5184-5247 (five rooms each with one
 * arrival "Cave entrance" 41902 and one onward 41901, the roost with the pyre 41911 and shrine 41979, and a small egg
 * chamber). The map holds no trees and no NPC has a spawn: 2009 built the lair for each player, with the caves in a
 * different order every visit and the trees always in the same order. Where a tree stands is in the map all the same:
 * each cave has one patch of grass (underlay 48, ground decor 41896-41899) under a shaft of light (41840, a 2x2 on
 * the plane above), and the tree is the 2x2 under the light. The 6x6 stone symbol on the roost's floor (41960-41978)
 * is where the phoenix lies. So every visit ([Run]) is a private copy of the
 * two map squares: rule M3, two people in the lair never see each other's trees, guardians, phoenix or pyre.
 *
 * Two kinds of visit. During In Pyre Need the reborn are passive thralls and the wounded phoenix waits in the roost.
 * After it, once a day ([doneToday], cleared by the world's daily reset, which the `time_gates` dial speeds up), the
 * reborn attack and rise again until their cave's twigs are cut, the woven pyre calls the phoenix to fight, and the
 * beaten phoenix is burned on it. Twigs and ribbons never leave the lair; a death inside it is safe.
 */
object PhoenixLair {
    /** The surface, in front of the cave mouth 41900 (2293,3627). */
    val OUTSIDE: Location = Location.create(2294, 3626, 0)
    private val SOURCE = ZoneBorders(3456, 5184, 3584, 5248)

    const val ATTR_RUN = "phoenix-lair:run"
    const val ATTR_OWNER = "phoenix-lair:owner"
    const val ATTR_CAVE = "phoenix-lair:cave"
    const val ATTR_SLOT = "phoenix-lair:slot"
    const val ATTR_COMPLETIONS = "/save:phoenix-lair:completions"
    const val LOGOUT = "phoenix-lair"
    const val STORE = "daily-phoenix-lair"
    const val SLAYER_LEVEL = 51
    const val SUMMONING_TO_HATCH = 72

    /** The pyre's varbit (41911 and the sixteen decorations around it): bare, ribbons woven, alight, burnt out. */
    const val VARBIT_PYRE = 5774
    const val PYRE_BARE = 0
    const val PYRE_WOVEN = 2
    const val PYRE_BURNING = 3
    const val PYRE_BURNT = 4

    val TREES = intArrayOf(SceneryObj.CINNAMON_TREE_41903, SceneryObj.SASSAFRAS_TREE_41904, SceneryObj.AILANTHUS_TREE_41905, SceneryObj.CEDAR_TREE_41906, SceneryObj.MASTIC_TREE_41907)
    val TWIGS = intArrayOf(Items.CINNAMON_TWIGS_14606, Items.SASSAFRAS_TWIGS_14607, Items.AILANTHUS_TWIGS_14608, Items.CEDAR_TWIGS_14609, Items.MASTIC_TWIGS_14610)
    val RIBBONS = intArrayOf(Items.CINNAMON_WEAVING_RIBBON_14611, Items.SASSAFRAS_WEAVING_RIBBON_14612, Items.AILANTHUS_WEAVING_RIBBON_14613, Items.CEDAR_WEAVING_RIBBON_14614, Items.MASTIC_WEAVING_RIBBON_14615)
    val PYRE = intArrayOf(41911, SceneryObj.PYRE_41908, SceneryObj.PYRE_41909, SceneryObj.PYRE_41910)

    // warrior, ranger, mage: the lesser and the greater of each
    val GUARDIANS = intArrayOf(NPCs.LESSER_REBORN_WARRIOR_8557, NPCs.GREATER_REBORN_WARRIOR_8559, NPCs.LESSER_REBORN_RANGER_8561, NPCs.GREATER_REBORN_RANGER_8563, NPCs.LESSER_REBORN_MAGE_8565, NPCs.GREATER_REBORN_MAGE_8567)
    val THRALLS = intArrayOf(NPCs.LESSER_REBORN_WARRIOR_8569, NPCs.GREATER_REBORN_WARRIOR_8570, NPCs.LESSER_REBORN_RANGER_8571, NPCs.GREATER_REBORN_RANGER_8572, NPCs.LESSER_REBORN_MAGE_8573, NPCs.GREATER_REBORN_MAGE_8574)
    const val WOUNDED_PHOENIX = NPCs.WOUNDED_PHOENIX_8547
    const val REBORN_PHOENIX = NPCs.PHOENIX_8548
    const val PHOENIX = NPCs.PHOENIX_8549
    const val LARGE_EGG = NPCs.LARGE_EGG_8552
    /** The cave-mouth wrapper NPC and the two it shows (varbit 5766). */
    val PRIEST = intArrayOf(8579, NPCs.PRIEST_OF_GUTHIX_8555, NPCs.BRIAN_TWITCHER_8556)

    const val GUARDIANS_PER_CAVE = 4
    const val REVIVE_TICKS = 25
    const val ATTR_REVIVED = "phoenix-lair:revived"
    /** Found an egg at least once; and heard the phoenix speak of her brother. */
    const val ATTR_EGG_FOUND = "/save:phoenix-lair:egg-found"
    const val ATTR_SIMORGH = "/save:phoenix-lair:simorgh"
    /** "The Phoenix", unlocked during In Pyre Need: the lair's own track. */
    const val MUSIC = 596
    /** One Escape in this many, after a first victory, loses the way and ends in the egg chamber (2009 gave no figure). */
    const val LOST_CHANCE = 10

    /*
     * Sequences and spot animations, read from the cache's definitions. The phoenix's skeleton (frame group 2710)
     * has 11072/11073 as the wounded phoenix's stand and walk and 11074/11075 as the fighting one's (their NPC
     * definitions), then 11076 (an attack: two strike sounds), 11077 (a flinch), 11078 (a short cast), 11079 (wings
     * beating: the stand's flap sound twice) and 11081 (a collapse held on its last frame). The reborn (group 2708)
     * have a stand and walk each from their definitions (mage 11114/11115, warrior and ranger 11118/11119) with an
     * attack and a death beside each (mage 11113/11112, warrior 11121/11120, ranger 11123/11122), a shared flinch
     * 11116, and 11136, which holds a crumpled first frame and then stands up. The risen phoenix (group 2707) has
     * 11087, which also holds its first frame and unfolds. Spot animations 1975-1977 and 1979-1981 are two
     * cast/travel/impact triples on models of their own, 1978 a long burst on a phoenix-sized model, 1986 carries the
     * reborn's own sounds, 1987 and 1989 are one travelling sequence on two models, 1988 another. Which triple is the
     * magic attack and which the dust is not stated anywhere in the cache.
     */
    const val ANIM_REVIVE = 11136
    const val GFX_REVIVE = 1986
    const val ANIM_WOUNDED_COLLAPSE = 11081
    const val GFX_BURN = 1978
    const val ANIM_RISE = 11087

    /** A cave of the map: where its 41902 lets you in, a clear 2x2 for its tree, and clear 2x2s for its guardians. */
    class Cave(val arrive: Location, val tree: Location, val choke: Boolean, vararg val guards: Location)
    private fun at(x: Int, y: Int) = Location.create(x, y, 0)
    /**
     * Trees are the cache's (the tile of each cave's light shaft). No source places the reborn: the cache has no NPC
     * spawns and the 2009 wiki only says each cave has at least one choke point held by one that never moves. Three
     * caves have a passage a 2x2 creature fills (found on the clip map), and their first guardian stands in it; the
     * other two caves have none that narrow, so all four of theirs roam.
     */
    val CAVES = listOf(
        Cave(at(3461, 5218), at(3481, 5241), true, at(3466, 5240), at(3482, 5228), at(3473, 5243), at(3474, 5219)),
        Cave(at(3476, 5186), at(3473, 5209), false, at(3467, 5201), at(3482, 5199), at(3464, 5192), at(3474, 5194)),
        Cave(at(3493, 5186), at(3514, 5205), true, at(3508, 5210), at(3514, 5191), at(3492, 5202), at(3505, 5197)),
        Cave(at(3517, 5224), at(3503, 5236), true, at(3493, 5242), at(3496, 5220), at(3514, 5242), at(3500, 5230)),
        Cave(at(3543, 5218), at(3535, 5242), false, at(3524, 5238), at(3547, 5243), at(3536, 5229), at(3526, 5222)),
    )
    val ROOST_ARRIVE = at(3535, 5187)
    val PYRE_TILE = at(3534, 5203)       // south-west tile of the 4x4 pyre
    val PHOENIX_REST = at(3534, 5197)    // a clear 4x4 south of the pyre
    val REBORN_SPOT = at(3532, 5201)
    val PYRE_CENTRE = at(3535, 5204)
    val BESIDE_PYRE = at(3534, 5199)     // as far as a 4x4 creature can walk towards the pyre
    val EGG_ARRIVE = at(3566, 5225)
    val EGG_TILE = at(3566, 5230)
    const val ROOST = 5
    const val EGG_CHAMBER = 6

    enum class Mode { QUEST, DAILY }

    /** One visit: the player's own copy of the lair and how far through it they are. Nothing here outlives the visit. */
    class Run(val base: Location, val borders: ZoneBorders, val mode: Mode, val order: IntArray) {
        var cave = 0                       // 0 to 4, then ROOST or EGG_CHAMBER
        val harvested = BooleanArray(5)
        val npcs = ArrayList<NPC>()        // the reborn of every cave entered so far
        var phoenix: NPC? = null
        var egg: NPC? = null
        var beaten = false                 // the daily fight is won and the phoenix lies on the pyre
        var reborn = false
        var rewarded = false
        fun local(source: Location): Location = base.transform(source.x - 3456, source.y - 5184, 0)
    }

    fun current(player: Player): Run? = getAttribute<Run?>(player, ATTR_RUN, null)

    // ---- the daily lock ----

    fun doneToday(player: Player) = ServerStore.getArchive(STORE).getBoolean(player.username.lowercase())
    fun markDone(player: Player) { ServerStore.getArchive(STORE)[player.username.lowercase()] = true }
    fun completions(player: Player) = getAttribute(player, ATTR_COMPLETIONS, 0)

    /** Why [player] can't take on the lair right now, or null. */
    fun dailyRefusal(player: Player): String? = when {
        getStatLevel(player, Skills.SLAYER) < SLAYER_LEVEL -> "You need a Slayer level of $SLAYER_LEVEL to challenge the phoenix."
        doneToday(player) -> "The phoenix is still recovering from her last rebirth. Come back tomorrow."
        else -> null
    }

    // ---- going in and out ----

    /** The cave mouth on the surface. */
    fun enterFromSurface(player: Player) {
        // 2009: "Players may not enter the Phoenix Lair with this familiar." Any other familiar may come in.
        val familiar = player.familiarManager.familiar
        if (familiar != null && (familiar.id == NPCs.PHOENIX_8575 || familiar.id == NPCs.PHOENIX_8576)) {
            sendMessage(player, "The phoenix will not suffer a likeness of herself in her lair. Dismiss your phoenix familiar first.")
            return
        }
        when (InPyreNeed.stage(player)) {
            0 -> sendMessage(player, "The priest calls out to you before you can enter. You should speak to him first.")
            InPyreNeed.STARTED, InPyreNeed.REBORN -> start(player, Mode.QUEST)
            InPyreNeed.THANKED -> sendMessage(player, "The phoenix needs her rest. You should tell the priest what happened.")
            else -> {
                val refusal = dailyRefusal(player)
                if (refusal != null) sendMessage(player, refusal) else start(player, Mode.DAILY)
            }
        }
    }

    private var zoneConfigured = false

    fun start(player: Player, mode: Mode): Run {
        end(player, false)
        val regions = DynamicRegion.create(SOURCE)
        if (regions.size > 1) regions[0].link(*regions.drop(1).toTypedArray())
        if (!zoneConfigured) { ZoneBuilder.configure(LairZone); zoneConfigured = true }
        for (region in regions) {
            LairZone.registerRegion(region.id)
            region.toggleMulticombat()
            region.setMusicId(MUSIC)
        }
        val run = Run(regions[0].baseLocation, regions[0].borders, mode, (0..4).shuffled().toIntArray())
        setAttribute(player, ATTR_RUN, run)
        registerLogoutListener(player, LOGOUT) { p -> strip(p); p.location = OUTSIDE }
        setVarbit(player, VARBIT_PYRE, PYRE_BARE)
        // the trees keep their order whatever order the caves come in
        for (i in 0..4) addScenery(TREES[i], run.local(CAVES[run.order[i]].tree), 0, 10)
        if (mode == Mode.QUEST && InPyreNeed.stage(player) >= InPyreNeed.REBORN) {
            // she has already risen: straight to the roost, where she waits
            run.reborn = true
            setVarbit(player, VARBIT_PYRE, PYRE_BURNT)
            enterRoost(player, run)
        } else {
            enterCave(player, run, 0)
            sendMessage(player, if (mode == Mode.QUEST) "You enter the phoenix's lair. Molten figures turn to watch you." else "You enter the phoenix's lair. Her guardians close in.")
        }
        return run
    }

    /** Ends the visit: the reborn and the phoenix go, and so do the twigs and ribbons. */
    fun end(player: Player, toSurface: Boolean) {
        val run = current(player)
        if (run != null) {
            removeAttribute(player, ATTR_RUN)
            clearLogoutListener(player, LOGOUT)
            for (npc in run.npcs) if (npc.isActive) npc.clear()
            run.npcs.clear()
            run.phoenix?.let { if (it.isActive) it.clear() }
            run.egg?.let { if (it.isActive) it.clear() }
            strip(player)
            setVarbit(player, VARBIT_PYRE, PYRE_BARE)
        }
        if (toSurface) teleport(player, OUTSIDE)
    }

    /** Twigs and ribbons are of the lair and stay in it. */
    fun strip(player: Player) {
        for (id in TWIGS + RIBBONS) {
            val held = player.inventory.getAmount(id)
            if (held > 0) player.inventory.remove(Item(id, held))
        }
    }

    // ---- the caves ----

    fun enterCave(player: Player, run: Run, index: Int) {
        run.cave = index
        val cave = CAVES[run.order[index]]
        teleport(player, run.local(cave.arrive))
        for (slot in 0 until GUARDIANS_PER_CAVE) spawnGuardian(player, run, index, slot, false)
    }

    /**
     * Which of the reborn stands in [slot] of the [index]th cave: a warrior, a ranger, a mage and one more, with one
     * more of them a greater reborn in each cave further in.
     */
    fun guardianId(mode: Mode, index: Int, slot: Int): Int {
        val kind = if (slot < 3) slot else index % 3
        val greater = slot < index
        return (if (mode == Mode.DAILY) GUARDIANS else THRALLS)[kind * 2 + if (greater) 1 else 0]
    }

    fun spawnGuardian(player: Player, run: Run, index: Int, slot: Int, revived: Boolean) {
        val npc = NPC.create(guardianId(run.mode, index, slot), run.local(CAVES[run.order[index]].guards[slot]))
        // a cave's choke point is held by its first guardian, which never leaves it (the thralls of the quest hold nothing)
        val holds = slot == 0 && run.mode == Mode.DAILY && CAVES[run.order[index]].choke
        npc.isRespawn = false
        npc.isAggressive = run.mode == Mode.DAILY
        npc.isWalks = !holds
        npc.isNeverWalks = holds
        npc.init()
        setAttribute(npc, ATTR_OWNER, player.username)
        setAttribute(npc, ATTR_CAVE, index)
        setAttribute(npc, ATTR_SLOT, slot)
        run.npcs.add(npc)
        if (revived) {
            setAttribute(npc, ATTR_REVIVED, true) // it has dropped its loot once already
            visualize(npc, ANIM_REVIVE, GFX_REVIVE)
        }
        if (run.mode == Mode.DAILY) npc.attack(player)
    }

    /** A guardian fell. Until its cave's twigs are cut, the phoenix's power raises it again. */
    fun guardianFell(player: Player, self: NPC) {
        val run = current(player) ?: return
        run.npcs.remove(self)
        val index = getAttribute(self, ATTR_CAVE, -1)
        val slot = getAttribute(self, ATTR_SLOT, -1)
        if (run.mode != Mode.DAILY || index !in 0..4 || slot < 0 || run.harvested[index]) return
        runWorldTask(REVIVE_TICKS) {
            if (current(player) === run && run.cave == index && !run.harvested[index]) {
                spawnGuardian(player, run, index, slot, true)
                sendMessage(player, "The ashes stir: one of the reborn rises again. Cutting this cave's twigs would stop that.")
            }
        }
    }

    fun hasSecateurs(player: Player) = inInventory(player, Items.SECATEURS_5329) || inInventory(player, Items.MAGIC_SECATEURS_7409) || inEquipment(player, Items.MAGIC_SECATEURS_7409)

    fun harvest(player: Player, tree: Int): Boolean {
        val run = current(player) ?: return true
        val index = TREES.indexOf(tree)
        if (index < 0) return true
        if (!hasSecateurs(player)) { sendMessage(player, "You need a pair of secateurs to cut twigs from this tree."); return true }
        if (inInventory(player, TWIGS[index]) || inInventory(player, RIBBONS[index])) { sendMessage(player, "You have already taken twigs from this tree."); return true }
        if (freeSlots(player) < 1) { sendMessage(player, "You don't have enough room to hold the twigs."); return true }
        lock(player, 2)
        animate(player, if (inInventory(player, Items.SECATEURS_5329)) 2277 else 3340) // pruning a tree with secateurs, or magic ones
        addItem(player, TWIGS[index])
        run.harvested[index] = true
        sendMessage(player, "You cut some twigs from the ${treeName(index)} tree.")
        if (run.mode == Mode.DAILY) sendMessage(player, "The reborn of this cave will not rise again.")
        return true
    }

    fun treeName(index: Int) = arrayOf("cinnamon", "sassafras", "ailanthus", "cedar", "mastic")[index]

    /** academy: each cave's onward entrance 41901, as CAVES (walked to from each arrival on world 7; another 41901 can stand nearer across a wall). */
    val ONWARD = listOf(at(3457, 5237), at(3466, 5214), at(3503, 5214), at(3494, 5246), at(3546, 5246))

    /**
     * academy: the quest helper's answer for the step that cuts tree [index]'s twigs (`puzzle: "phoenix-<tree>"`): in a cave
     * before that tree's, the onward entrance of this one; in its cave, the tree where this run put it.
     */
    fun treeMove(player: Player, index: Int): Map<String, Any>? {
        val run = current(player) ?: return null
        if (run.cave !in 0..4 || run.cave > index) return null
        if (run.cave < index) {
            val door = run.local(ONWARD[run.order[run.cave]])
            return mapOf("target" to mapOf("name" to "Cave entrance", "x" to door.x, "y" to door.y, "z" to door.z), "action" to mapOf("option" to "Enter"))
        }
        val tree = run.local(CAVES[run.order[index]].tree)
        return mapOf("target" to mapOf("name" to treeName(index).replaceFirstChar { it.uppercase() } + " tree", "x" to tree.x, "y" to tree.y, "z" to tree.z))
    }

    /** academy: the quest helper's answer for the roost's steps (`puzzle: "phoenix-roost"`): from a cave, its onward entrance. */
    fun roostMove(player: Player): Map<String, Any>? {
        val run = current(player) ?: return null
        if (run.cave !in 0..4) return null
        val door = run.local(ONWARD[run.order[run.cave]])
        return mapOf("target" to mapOf("name" to "Cave entrance", "x" to door.x, "y" to door.y, "z" to door.z), "action" to mapOf("option" to "Enter"))
    }

    /** The onward entrance 41901: not before this cave's twigs are cut. */
    fun goDeeper(player: Player): Boolean {
        val run = current(player) ?: return true
        if (run.cave !in 0..4) return true
        if (!run.harvested[run.cave] && !inInventory(player, TWIGS[run.cave]) && !inInventory(player, RIBBONS[run.cave])) {
            sendMessage(player, "You should cut twigs from this cave's tree before going on.")
            return true
        }
        if (run.cave < 4) enterCave(player, run, run.cave + 1) else enterRoost(player, run)
        return true
    }

    // ---- the roost ----

    fun enterRoost(player: Player, run: Run) {
        run.cave = ROOST
        teleport(player, run.local(ROOST_ARRIVE))
        if (run.reborn) { spawnPhoenix(player, run, REBORN_PHOENIX, REBORN_SPOT); return }
        if (run.mode == Mode.QUEST) {
            spawnPhoenix(player, run, WOUNDED_PHOENIX, PHOENIX_REST)
            sendMessage(player, "The wounded phoenix lies beside an unfinished pyre.")
        } else {
            sendMessage(player, "The roost is empty. A woven pyre would call the phoenix home.")
        }
    }

    private fun spawnPhoenix(player: Player, run: Run, id: Int, source: Location): NPC {
        run.phoenix?.let { if (it.isActive) it.clear() }
        val npc = NPC.create(id, run.local(source))
        npc.isRespawn = false
        npc.isAggressive = id == PHOENIX
        npc.isWalks = id == PHOENIX
        npc.isNeverWalks = id != PHOENIX
        npc.init()
        setAttribute(npc, ATTR_OWNER, player.username)
        run.phoenix = npc
        return npc
    }

    /** Fletching a twig into its ribbon, anywhere in the lair. */
    fun fletch(player: Player, twigs: Int): Boolean {
        val index = TWIGS.indexOf(twigs)
        if (index < 0) return false
        if (getStatLevel(player, Skills.FLETCHING) < InPyreNeed.FLETCHING) { sendMessage(player, "You need a Fletching level of ${InPyreNeed.FLETCHING} to fletch these twigs into a ribbon."); return true }
        if (!removeItem(player, Item(twigs))) return true
        animate(player, 1248) // knife on wood
        addItem(player, RIBBONS[index])
        sendMessage(player, "You fletch the ${treeName(index)} twigs into a weaving ribbon.")
        return true
    }

    /** A ribbon used on the pyre: all five are woven on at once. */
    fun weave(player: Player): Boolean {
        val run = current(player) ?: return true
        if (run.cave != ROOST) return true
        if (getVarbit(player, VARBIT_PYRE) != PYRE_BARE) { sendMessage(player, "The pyre is already woven."); return true }
        if (getStatLevel(player, Skills.CRAFTING) < InPyreNeed.CRAFTING) { sendMessage(player, "You need a Crafting level of ${InPyreNeed.CRAFTING} to weave the pyre."); return true }
        val missing = RIBBONS.indices.filter { !inInventory(player, RIBBONS[it]) }
        if (missing.isNotEmpty()) {
            sendMessage(player, "The pyre needs a weaving ribbon from each of the five trees. You still need: ${missing.joinToString(", ") { treeName(it) }}.")
            return true
        }
        for (ribbon in RIBBONS) removeItem(player, Item(ribbon))
        lock(player, 3)
        animate(player, 2270) // weaving
        setVarbit(player, VARBIT_PYRE, PYRE_WOVEN)
        sendMessage(player, "You weave the five ribbons onto the pyre.")
        if (run.mode == Mode.QUEST) {
            ontoPyre(player, run, "The phoenix drags herself onto the pyre.")
        } else {
            val phoenix = spawnPhoenix(player, run, PHOENIX, PHOENIX_REST)
            look(player, run, ROOST_ARRIVE, PHOENIX_REST.transform(2, 2, 0), 500)
            sendMessage(player, "The scent of the woven pyre fills the roost. The phoenix descends, and she is not pleased to see you!")
            runTask(player, 3) { PlayerCamera(player).reset(); if (phoenix.isActive) phoenix.attack(player) }
        }
        return true
    }

    // ---- cutscenes: the camera stands at one tile of the roost and looks at another ----

    private fun look(player: Player, run: Run, from: Location, to: Location, height: Int) {
        val eye = run.local(from)
        val target = run.local(to)
        val camera = PlayerCamera(player)
        camera.panTo(eye.x, eye.y, height, 100)
        camera.rotateTo(target.x, target.y, height / 2, 100)
    }

    /** The wounded phoenix drags herself from the stone symbol onto the pyre, watched from the east wall of the roost. */
    fun ontoPyre(player: Player, run: Run, message: String) {
        lock(player, 9)
        val phoenix = run.phoenix?.takeIf { it.isActive && it.id == WOUNDED_PHOENIX } ?: spawnPhoenix(player, run, WOUNDED_PHOENIX, PHOENIX_REST)
        look(player, run, at(3543, 5198), PYRE_CENTRE, 650)
        val beside = run.local(BESIDE_PYRE)
        runWorldTask(2) { if (phoenix.isActive) { phoenix.walkingQueue.reset(); phoenix.walkingQueue.addPath(beside.x, beside.y) } }
        runWorldTask(6) {
            if (current(player) === run) {
                spawnPhoenix(player, run, WOUNDED_PHOENIX, PYRE_TILE)
                look(player, run, at(3541, 5201), PYRE_CENTRE, 450)
                sendMessage(player, message)
            }
        }
        runWorldTask(9) { PlayerCamera(player).reset() }
    }

    /** The daily fight is won: she lies on the pyre to be burned. */
    fun phoenixFell(player: Player) {
        val run = current(player) ?: return
        run.beaten = true
        runTask(player, 1) { if (current(player) === run) ontoPyre(player, run, "The beaten phoenix crawls onto the pyre. Light it to let her be reborn.") }
    }

    fun light(player: Player): Boolean {
        val run = current(player) ?: return true
        when {
            run.cave != ROOST -> return true
            getVarbit(player, VARBIT_PYRE) == PYRE_BARE -> { sendMessage(player, "The pyre is not finished. It needs a weaving ribbon from each of the five trees."); return true }
            getVarbit(player, VARBIT_PYRE) != PYRE_WOVEN -> { sendMessage(player, "The pyre has burned."); return true }
            run.mode == Mode.DAILY && !run.beaten -> { sendMessage(player, "The phoenix is not on the pyre."); return true }
            getStatLevel(player, Skills.FIREMAKING) < InPyreNeed.FIREMAKING -> { sendMessage(player, "You need a Firemaking level of ${InPyreNeed.FIREMAKING} to light the pyre."); return true }
        }
        // the burning and the rebirth, watched from the south-east: she collapses in the flames, the pyre burns out,
        // and the new phoenix unfolds from the ash and steps down
        lock(player, 16)
        animate(player, 733) // lighting a fire
        look(player, run, at(3542, 5199), PYRE_CENTRE, 700)
        runWorldTask(2) {
            if (current(player) === run) {
                setVarbit(player, VARBIT_PYRE, PYRE_BURNING)
                run.phoenix?.let { if (it.isActive) visualize(it, ANIM_WOUNDED_COLLAPSE, GFX_BURN) }
                sendMessage(player, "The pyre catches. The phoenix is wreathed in flame.")
            }
        }
        runWorldTask(8) {
            if (current(player) === run) {
                run.phoenix?.let { if (it.isActive) it.clear() }
                run.phoenix = null
                setVarbit(player, VARBIT_PYRE, PYRE_BURNT)
                look(player, run, at(3539, 5201), PYRE_CENTRE, 400)
                sendMessage(player, "She burns away to ash.")
            }
        }
        runWorldTask(10) {
            if (current(player) === run) {
                animate(spawnPhoenix(player, run, REBORN_PHOENIX, PYRE_CENTRE), ANIM_RISE)
                sendMessage(player, "From the ashes the phoenix rises, reborn.")
            }
        }
        runWorldTask(15) {
            PlayerCamera(player).reset()
            if (current(player) === run) {
                run.reborn = true
                spawnPhoenix(player, run, REBORN_PHOENIX, REBORN_SPOT)
                if (run.mode == Mode.QUEST) InPyreNeed.setStage(player, InPyreNeed.REBORN)
            }
        }
        return true
    }

    // ---- rewards ----

    /** The quest's five quills, from the phoenix herself. */
    fun thank(player: Player) {
        if (InPyreNeed.stage(player) != InPyreNeed.REBORN) return
        InPyreNeed.setStage(player, InPyreNeed.THANKED)
        addItemOrDrop(player, Items.PHOENIX_QUILL_14616, InPyreNeed.QUILLS)
    }

    /** Whether the reborn phoenix has a reward to give this visit. */
    fun owedReward(player: Player): Boolean {
        val run = current(player) ?: return false
        return run.mode == Mode.DAILY && run.reborn && !run.rewarded
    }

    /** Whether [player] has the egg or the eggling of one kind already: one of each is all anyone may have. */
    fun ownsEggling(player: Player, kicked: Boolean): Boolean {
        val ids = if (kicked) intArrayOf(Items.CRACKED_PHOENIX_EGG_14630, Items.PHOENIX_EGGLING_14626) else intArrayOf(Items.PHOENIX_EGG_14629, Items.PHOENIX_EGGLING_14627)
        val following = player.familiarManager.familiar as? Pet
        return ids.any { inInventory(player, it) || inBank(player, it) } || (following != null && following.itemId in ids)
    }

    /** An egg can be found after a first victory, while there is a kind of eggling the player lacks. */
    fun mayFindEgg(player: Player) = completions(player) >= 1 && !(ownsEggling(player, false) && ownsEggling(player, true))

    /** This world's second road to an egg: from the second victory on, the phoenix can be asked instead of rewarding. */
    fun mayAskForEgg(player: Player) = owedReward(player) && mayFindEgg(player)

    /**
     * 2009's road to an egg: escaping the lair after a victory, there is a chance of losing the way and ending up in
     * the egg chamber.
     */
    fun escape(player: Player) {
        val run = current(player)
        if (run != null && run.mode == Mode.DAILY && run.cave != EGG_CHAMBER && mayFindEgg(player) && RandomFunction.random(LOST_CHANCE) == 0) {
            toEggChamber(player, run, "You take a wrong turning in the dark, and the tunnel goes on and on...", "You have stumbled into a chamber full of eggs. One of them is shaking.")
            return
        }
        end(player, true)
        sendMessage(player, "You climb back out of the lair.")
    }

    /** The screen goes dark, and comes back in the egg chamber with the camera on the shaking egg. */
    fun toEggChamber(player: Player, run: Run, leaving: String, arriving: String) {
        lock(player, 10)
        openOverlay(player, Components.FADE_TO_BLACK_120)
        sendMessage(player, leaving)
        runTask(player, 4) {
            closeOverlay(player)
            if (current(player) === run) {
                run.cave = EGG_CHAMBER
                teleport(player, run.local(EGG_ARRIVE))
                if (run.egg?.isActive != true) {
                    val npc = NPC.create(LARGE_EGG, run.local(EGG_TILE))
                    npc.isRespawn = false
                    npc.isWalks = false
                    npc.isNeverWalks = true
                    npc.init()
                    run.egg = npc
                }
                openOverlay(player, Components.FADE_FROM_BLACK_170)
                look(player, run, EGG_ARRIVE, EGG_TILE, 300)
                sendMessage(player, arriving)
            }
        }
        runWorldTask(10) { closeOverlay(player); PlayerCamera(player).reset() }
    }

    fun owesStory(player: Player) = getAttribute(player, ATTR_EGG_FOUND, false) && !getAttribute(player, ATTR_SIMORGH, false)

    /** She has told of her brother and asks to be alone: the lair puts the visitor outside. */
    fun storyTold(player: Player) {
        setAttribute(player, ATTR_SIMORGH, true)
        end(player, true)
        sendMessage(player, "The phoenix turns away, and you find yourself outside her lair.")
    }

    /** The day's reward: the XP and five quills, or (instead) the way to the egg chamber. This is what uses up the day. */
    fun reward(player: Player, egg: Boolean) {
        val run = current(player) ?: return
        if (!owedReward(player)) return
        run.rewarded = true
        markDone(player)
        setAttribute(player, ATTR_COMPLETIONS, completions(player) + 1)
        if (egg) {
            toEggChamber(player, run, "The phoenix leads you down a tunnel you had not noticed...", "The phoenix has shown you to a chamber full of her eggs. One of them is shaking.")
            return
        }
        // an activity's reward, as listed (x1)
        player.skills.addExperienceAsListed(Skills.FIREMAKING, 7500.0)
        player.skills.addExperienceAsListed(Skills.FLETCHING, 3000.0)
        player.skills.addExperienceAsListed(Skills.CRAFTING, 1000.0)
        player.skills.addExperienceAsListed(Skills.SLAYER, 5000.0)
        addItemOrDrop(player, Items.PHOENIX_QUILL_14616, InPyreNeed.QUILLS)
        content.system.CollectionLog.obtain(player, Items.PHOENIX_QUILL_14616, InPyreNeed.QUILLS) // academy: the boss's collection log
    }

    /** The shaking egg: clapped at it hatches a cute eggling, kicked a mean one. */
    fun takeEgg(player: Player, kicked: Boolean) {
        val run = current(player) ?: return
        val egg = run.egg ?: return
        if (ownsEggling(player, kicked)) { sendMessage(player, if (kicked) "You already have a mean phoenix eggling. One of each is all the phoenix will spare." else "You already have a cute phoenix eggling. One of each is all the phoenix will spare."); return }
        val item = if (kicked) Items.CRACKED_PHOENIX_EGG_14630 else Items.PHOENIX_EGG_14629
        if (!addItem(player, item)) { sendMessage(player, "You need a free inventory space to carry the egg."); return }
        if (egg.isActive) egg.clear()
        run.egg = null
        setAttribute(player, ATTR_EGG_FOUND, true)
        content.system.CollectionLog.obtain(player, if (kicked) Items.PHOENIX_EGGLING_14626 else Items.PHOENIX_EGGLING_14627) // academy: the pet, logged as its eggling
        content.boss.UniqueDrop.got(player, listOf(core.game.node.item.Item(if (kicked) Items.PHOENIX_EGGLING_14626 else Items.PHOENIX_EGGLING_14627)))
        animate(player, if (kicked) 423 else 865) // a kick; the clap emote
        sendMessage(player, if (kicked) "You kick the egg. Something inside kicks back. You pick it up." else "You clap at the egg. Something inside chirps. You pick it up.")
    }

    fun hatch(player: Player, egg: Item): Boolean {
        if (getStatLevel(player, Skills.SUMMONING) < SUMMONING_TO_HATCH) {
            sendMessage(player, "You need a Summoning level of $SUMMONING_TO_HATCH to hatch a phoenix egg.")
            return true
        }
        val eggling = if (egg.id == Items.CRACKED_PHOENIX_EGG_14630) Items.PHOENIX_EGGLING_14626 else Items.PHOENIX_EGGLING_14627
        if (!removeItem(player, egg)) return true
        addItem(player, eggling)
        sendMessage(player, if (eggling == Items.PHOENIX_EGGLING_14626) "The egg cracks open and a mean-looking phoenix eggling glares up at you." else "The egg cracks open and a phoenix eggling chirps happily up at you.")
        return true
    }

    /** Whether [tile] is one of the four a (2x2) reborn stands on. */
    fun stands(npc: NPC, tile: Location) = tile.z == npc.location.z && tile.x - npc.location.x in 0..1 && tile.y - npc.location.y in 0..1

    /** The lair itself, every copy of it: a death here costs nothing, and leaving by any road ends the visit. */
    object LairZone : MapZone("phoenix lair", true, ZoneRestriction.RANDOM_EVENTS, ZoneRestriction.CANNON) {
        override fun death(e: Entity, killer: Entity?): Boolean {
            val player = e as? Player ?: return false
            if (current(player) == null) return false
            end(player, false)
            player.properties.teleportLocation = OUTSIDE
            sendMessage(player, "The reborn carry you out of the lair and leave you at its mouth. You have lost nothing but your twigs.")
            return true
        }

        /** The fighting reborn cannot be walked through (2009: "it must be killed to get past it"). */
        override fun move(e: Entity, from: Location, to: Location): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            if (run.mode != Mode.DAILY) return true
            return run.npcs.none { it.isActive && it.skills.lifepoints > 0 && stands(it, to) && !stands(it, from) }
        }

        override fun leave(e: Entity, logout: Boolean): Boolean {
            val player = e as? Player ?: return true
            val run = current(player) ?: return true
            // moving between the copy's two map squares also "leaves" one of them: look where the player ended up
            if (!logout) runTask(player, 1) { if (current(player) === run && !run.borders.insideBorder(player.location)) end(player, false) }
            return true
        }
    }
}

/** The reborn: thralls who only plead during the quest; afterwards warriors, rangers and mages who fight their visitor. */
class RebornBehavior : NPCBehavior(*PhoenixLair.GUARDIANS, *PhoenixLair.THRALLS) {
    private val pleas = arrayOf("Please, help the mistress.", "The mistress is in pain!", "The mistress is fading!", "Save the mistress!", "You must save the mistress!", "You must help the mistress!")
    // 1987 and 1989 are one travelling sequence on two models (taken as the lesser's and the greater's shot); 1988 the mages'
    private fun shot(style: CombatStyle, animation: Int, projectile: Int) = MultiSwingHandler(true, SwitchAttack(style.swingHandler, Animation(animation, Priority.HIGH), null, null,
        Projectile.create(null as Entity?, null, projectile, 40, 30, 50, 50, 14, 255)))
    private val lesserRanged = shot(CombatStyle.RANGE, 11123, 1987)
    private val greaterRanged = shot(CombatStyle.RANGE, 11123, 1989)
    private val magic = shot(CombatStyle.MAGIC, 11113, 1988)

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, PhoenixLair.ATTR_OWNER, ""))

    override fun tick(self: NPC): Boolean {
        val player = owner(self)
        if (player == null || !player.isActive || PhoenixLair.current(player) == null) { self.clear(); return true }
        if (self.id in PhoenixLair.THRALLS && RandomFunction.random(60) == 0) sendChat(self, pleas[RandomFunction.random(pleas.size)])
        return true
    }

    override fun canBeAttackedBy(self: NPC, attacker: Entity, style: CombatStyle, shouldSendMessage: Boolean): Boolean {
        if (self.id in PhoenixLair.THRALLS) { if (shouldSendMessage && attacker is Player) sendMessage(attacker, "The reborn mean you no harm."); return false }
        return true
    }

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = when (self.id) {
        NPCs.LESSER_REBORN_RANGER_8561 -> lesserRanged
        NPCs.GREATER_REBORN_RANGER_8563 -> greaterRanged
        NPCs.LESSER_REBORN_MAGE_8565, NPCs.GREATER_REBORN_MAGE_8567 -> magic
        else -> original
    }

    /** One that has risen again has given up its loot already: only its ashes fall. */
    override fun onDropTableRolled(self: NPC, killer: Entity, drops: ArrayList<Item>) {
        if (getAttribute(self, PhoenixLair.ATTR_REVIVED, false)) { drops.clear(); drops.add(Item(Items.ASHES_592)) }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        PhoenixLair.guardianFell(player, self)
    }
}

/**
 * The phoenix of the daily fight (level 235): melee up close and magic from range, never more than [MAX_HIT]; a cloud
 * of dust (wings 11079, spot animations 1979-1981) that halves Attack, Ranged and Magic for a few seconds unless a slayer helmet keeps it out; a wave of fire
 * that burns whoever is still beside her when it lands; and she draws life from every reborn left standing in the lair.
 */
class PhoenixBehavior : NPCBehavior(PhoenixLair.PHOENIX) {
    companion object {
        const val MAX_HIT = 29
        const val ANIM_ATTACK = 11076
        const val ANIM_CAST = 11078
        const val ANIM_WINGS = 11079
        val DUSTED = intArrayOf(Skills.ATTACK, Skills.RANGE, Skills.MAGIC)
        val HELMETS = content.skill.slayer.SlayerItems.HELMETS
    }

    private val attacks = MultiSwingHandler(true,
        SwitchAttack(CombatStyle.MELEE.swingHandler, Animation(ANIM_ATTACK, Priority.HIGH)),
        SwitchAttack(CombatStyle.MAGIC.swingHandler, Animation(ANIM_CAST, Priority.HIGH), Graphics(1975), Graphics(1977), Projectile.create(null as Entity?, null, 1976, 40, 30, 50, 50, 14, 255)))

    private fun owner(self: NPC): Player? = Repository.getPlayerByName(getAttribute(self, PhoenixLair.ATTR_OWNER, ""))

    override fun getSwingHandlerOverride(self: NPC, original: CombatSwingHandler): CombatSwingHandler = attacks

    override fun tick(self: NPC): Boolean {
        val player = owner(self)
        val run = player?.let { PhoenixLair.current(it) }
        if (player == null || run == null || !player.isActive) { self.clear(); return true }
        if (self.skills.lifepoints <= 0) return true
        if (!self.properties.combatPulse.isAttacking && !self.inCombat()) self.attack(player)
        val ticks = getWorldTicks()
        if (ticks % 15 == 0) {
            val standing = run.npcs.count { it.isActive && it.skills.lifepoints > 0 }
            if (standing > 0 && self.skills.lifepoints < self.skills.maximumLifepoints) {
                self.skills.heal(standing * 2)
                sendMessage(player, "The phoenix draws strength from the reborn still standing in her lair.")
            }
        }
        when (ticks % 40) {
            // she beats her wings and the dust reaches the player two ticks later
            10 -> {
                visualize(self, ANIM_WINGS, 1979)
                Projectile.create(self, player, 1980, 40, 30, 50, 100, 14, 255).send()
                runTask(player, 2) { if (self.isActive && self.skills.lifepoints > 0) dust(player) }
            }
            // the wave of fire: three ticks to get clear of her
            30 -> {
                visualize(self, ANIM_CAST, PhoenixLair.GFX_BURN)
                sendMessage(player, "The phoenix rears back and spreads her wings: a wave of fire is coming!")
                runTask(player, 3) {
                    if (self.isActive && self.skills.lifepoints > 0 && player.location.withinDistance(self.location.transform(2, 2, 0), 4)) {
                        player.graphics(Graphics(1977))
                        impact(player, RandomFunction.random(8, 16))
                        sendMessage(player, "The wave of fire rolls over you.")
                    }
                }
            }
        }
        return true
    }

    override fun beforeAttackFinalized(self: NPC, victim: Entity, state: BattleState) {
        val player = victim as? Player ?: return
        if (state.estimatedHit > MAX_HIT) state.estimatedHit = MAX_HIT
    }

    private fun dust(player: Player) {
        if (HELMETS.any { inEquipment(player, it) }) { sendMessage(player, "The phoenix throws up a cloud of dust, but your slayer helmet keeps it out."); return }
        player.graphics(Graphics(1981))
        sendMessage(player, "The phoenix throws up a cloud of dust. You choke, and your Attack, Ranged and Magic falter.")
        for (skill in DUSTED) {
            val half = maxOf(1, player.skills.getStaticLevel(skill) / 2)
            if (player.skills.getLevel(skill) > half) player.skills.setLevel(skill, half)
        }
        runWorldTask(10) {
            for (skill in DUSTED) if (player.skills.getLevel(skill) < player.skills.getStaticLevel(skill)) player.skills.setLevel(skill, player.skills.getStaticLevel(skill))
        }
    }

    override fun onDeathFinished(self: NPC, killer: Entity) {
        val player = owner(self) ?: killer as? Player ?: return
        PhoenixLair.phoenixFell(player)
    }
}
