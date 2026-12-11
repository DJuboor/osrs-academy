package content.quest.cabinfever

import content.quest.cabinfever.CabinFever.Companion.CANNON_FIXED
import content.quest.cabinfever.CabinFever.Companion.COMPLETE
import content.quest.cabinfever.CabinFever.Companion.CREW_SHOT
import content.quest.cabinfever.CabinFever.Companion.FIX_CANNON
import content.quest.cabinfever.CabinFever.Companion.HULL_REPAIRED
import content.quest.cabinfever.CabinFever.Companion.PLUNDER
import content.quest.cabinfever.CabinFever.Companion.PLUNDERED
import content.quest.cabinfever.CabinFever.Companion.REPAIR_HULL
import content.quest.cabinfever.CabinFever.Companion.SABOTAGED
import content.quest.cabinfever.CabinFever.Companion.SAILED
import content.quest.cabinfever.CabinFever.Companion.SHOOT_CREW
import content.quest.cabinfever.CabinFever.Companion.SINK
import content.quest.cabinfever.CabinFeverItems as I
import core.api.*
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.world.map.Location
import core.tools.RandomFunction

/**
 * The ship's working parts, apart from where they stand: the two lockers, the three holes, the enemy's powder keg, the
 * plunder and the Adventurous's cannon. Every state is the cache's own varbit (varps 656 to 658), so the map's
 * multilocs show it: the broken, loaded and ready cannon, the hull hole, plank and seal, the keg with its fuse, the
 * looted chest, crate and barrel. Nothing here needs the battle's instance, so each rule can be called by a test.
 *
 * Local tiles are region-local (x and y modulo 64): the battle map is region 7243 (1792,4800) and its copies are
 * region-aligned, so the same numbers name a spot in either.
 */
object CabinFeverShip {
    const val VB_SWING = 1740
    const val VB_CANNON = 1741        // 0 whole, 1 holed by the enemy's first shot, 2 blown up by a bad load, 3 fused and ready
    const val VB_POWDER = 1742
    const val VB_TAMP = 1743
    const val VB_AMMO = 1744          // 1 cannonball, 2 canister
    const val VB_FUSE = 1745
    const val VB_DIRTY = 1746         // fired and not yet cleaned with the ramrod
    const val VB_BLOW = 1747          // loaded out of order: the next firing bursts the barrel
    const val VB_ENEMY_CANNON = 1749  // 1 destroyed
    const val VB_ENEMY_HULL = 1750    // holes shot in the enemy hull, 0 to 3
    const val VB_HOLE_1 = 1751        // 0 open, 1 planked, 2 sealed
    const val VB_STORED = 1752        // loads of plunder in the storage chest
    const val VB_CRATE = 1753
    const val VB_CHEST = 1754
    const val VB_BARREL = 1755
    const val VB_KEG = 1756           // the enemy's powder keg: 0 whole, 1 blown up, 2 fused
    const val VB_HOLE_2 = 1757
    const val VB_HOLE_3 = 1758
    const val VB_PATCHED = 1759
    const val VB_PROOFED = 1760
    const val VB_FUSE_1 = 1761
    const val VB_FUSE_2 = 1762

    const val CANNON_OK = 0
    const val CANNON_HOLED = 1
    const val CANNON_BURST = 2
    const val CANNON_READY = 3
    const val AMMO_BALL = 1
    const val AMMO_CANISTER = 2
    const val PLUNDER_NEEDED = 10
    const val HOLES_TO_SINK = 3

    // Animations and spot animations, by their names in the cache dumps (server/dumps/530/animations, gfxs.txt)
    const val ANIM_RAMROD = 3136
    const val ANIM_CANISTER = 3133
    const val ANIM_CANNONBALL = 3134
    const val ANIM_PLANK = 3137
    const val ANIM_GRAB = 3135
    const val ANIM_SWING = 751
    const val ANIM_SWIM = 772
    const val ANIM_CLIMB = 828
    const val ANIM_LIGHT = 733        // lighting with a tinderbox
    const val GFX_EXPLOSION = 542
    const val GFX_SHOT = 543          // one of the quest's two unnamed projectiles (543, 544)
    const val GFX_SHOT_CANISTER = 544
    const val GFX_KEG_LIT = 545       // "Barrow With A Lit Fuze"
    const val GFX_FUSE_LIT = 546
    const val GFX_KEG_BLOWS = 547
    const val GFX_SPLASH = 68

    val HOLES = intArrayOf(VB_HOLE_1, VB_HOLE_2, VB_HOLE_3)

    fun rx(l: Location) = l.x and 63
    fun ry(l: Location) = l.y and 63

    /** The hull's three holes (wrappers 11221 to 11223) by their local y: 34, 32 and 30, all at local x 24 in the hold. */
    fun holeAt(loc: Location): Int? = when (ry(loc)) { 34 -> VB_HOLE_1; 32 -> VB_HOLE_2; 30 -> VB_HOLE_3; else -> null }

    private fun vb(p: Player, id: Int) = getVarbit(p, id)
    private fun set(p: Player, id: Int, v: Int) = setVarbit(p, id, v, true)
    private fun stage(p: Player) = CabinFever.stage(p)
    private fun count(p: Player, vararg ids: Int) = ids.sumOf { amountInInventory(p, it) }

    /** The state the enemy's first broadside leaves: holed hull, ruined cannon, the enemy whole. Only on the first sailing. */
    fun resetForFirstSailing(p: Player) {
        set(p, VB_CANNON, CANNON_HOLED)
        for (id in intArrayOf(VB_POWDER, VB_TAMP, VB_AMMO, VB_FUSE, VB_DIRTY, VB_BLOW, VB_ENEMY_CANNON, VB_ENEMY_HULL, VB_STORED,
                VB_CRATE, VB_CHEST, VB_BARREL, VB_KEG, VB_PATCHED, VB_PROOFED, VB_FUSE_1, VB_FUSE_2, VB_SWING) + HOLES) set(p, id, 0)
    }

    /** Coming back aboard: the pirates have restocked their hold (2009 reset it on a world hop, as here on a new visit). */
    fun restock(p: Player) { set(p, VB_CRATE, 0); set(p, VB_CHEST, 0); set(p, VB_BARREL, 0); set(p, VB_SWING, 0) }

    private fun take(p: Player, id: Int, amount: Int, message: String): Boolean {
        if (freeSlots(p) < 1 && !(amount > 1 && inInventory(p, id))) { sendMessage(p, "You don't have enough inventory space."); return false }
        addItem(p, id, amount)
        sendMessage(p, message)
        return true
    }

    // ---- the gun locker (interface 501: 3 Take Cannon, 4 Take Fuse, 5 Take Ramrod, 6 Take Canister, 7 Take Cannonball) ----

    fun gunLocker(p: Player, button: Int) {
        val s = stage(p)
        val firing = s in SHOOT_CREW until COMPLETE
        when (button) {
            3 -> when {
                s >= FIX_CANNON && vb(p, VB_CANNON) in CANNON_HOLED..CANNON_BURST && s < COMPLETE ->
                    if (inInventory(p, I.BARREL)) sendMessage(p, "You already have a cannon barrel.") else take(p, I.BARREL, 1, "You take a cannon barrel.")
                else -> sendMessage(p, "You don't need a cannon barrel right now.")
            }
            4 -> when {
                s == SAILED && vb(p, VB_KEG) == 0 -> if (inInventory(p, I.FUSE)) sendMessage(p, "You already have enough fuse.") else take(p, I.FUSE, 1, "You take some fuse.")
                firing -> if (amountInInventory(p, I.FUSE) >= 5) sendMessage(p, "You already have enough fuse.") else take(p, I.FUSE, 1, "You take some fuse.")
                else -> sendMessage(p, "You don't need any Fuse right now.")
            }
            5 -> when {
                firing -> if (inInventory(p, I.RAMROD)) sendMessage(p, "You already have a Ramrod.") else take(p, I.RAMROD, 1, "You take a Ramrod.")
                else -> sendMessage(p, "You don't need a Ramrod right now.")
            }
            6 -> when {
                s == SHOOT_CREW -> if (count(p, *I.CANISTERS) >= 5) sendMessage(p, "You don't need any more canister rounds.") else take(p, I.CANISTER, 1, "You take a canister round.")
                else -> sendMessage(p, "You don't need a canister right now.")
            }
            7 -> when {
                s in CREW_SHOT until COMPLETE -> if (count(p, *I.BALLS) >= 5) sendMessage(p, "You already have enough cannon balls.") else take(p, I.CANNON_BALL, 1, "You take a cannon ball.")
                else -> sendMessage(p, "You don't need a cannon ball right now.")
            }
        }
    }

    // ---- the repair locker (interface 502: 3 Take Rope, 4 Take Hammer, 5 Take Tacks, 6 Take Repair Plank, 7 Take Swamp Paste) ----

    fun unplanked(p: Player) = HOLES.count { vb(p, it) == 0 }
    fun unsealed(p: Player) = HOLES.count { vb(p, it) < 2 }

    fun repairLocker(p: Player, button: Int) {
        val s = stage(p)
        val repairing = s == REPAIR_HULL
        when (button) {
            3 -> when {
                s in SAILED until COMPLETE -> if (count(p, *I.ROPES) >= 4) sendMessage(p, "You already have enough rope.") else take(p, I.ROPE, 1, "You take a coil of rope.")
                else -> sendMessage(p, "You don't need any rope right now.")
            }
            4 -> when {
                !repairing -> sendMessage(p, "You don't need a hammer right now.")
                inInventory(p, I.HAMMER) -> sendMessage(p, "You already have a hammer.")
                else -> take(p, I.HAMMER, 1, "You take a hammer.")
            }
            5 -> when {
                !repairing -> sendMessage(p, "You don't need any tacks right now.")
                amountInInventory(p, I.TACKS) >= 10 * unplanked(p) -> sendMessage(p, "You already have enough tacks.")
                else -> take(p, I.TACKS, 10, "You take a handful of tacks.")
            }
            6 -> when {
                !repairing -> sendMessage(p, "You don't need any repair planks right now.")
                count(p, *I.PLANKS) >= 2 * unplanked(p) -> sendMessage(p, "You already have enough repair planks.")
                freeSlots(p) < 2 -> sendMessage(p, "You don't have enough inventory space.")
                else -> { addItem(p, I.PLANK, 2); sendMessage(p, "You take a set of repair planks.") }
            }
            7 -> when {
                !repairing -> sendMessage(p, "You don't need any swamp paste right now.")
                amountInInventory(p, I.SWAMP_PASTE) >= unsealed(p) -> sendMessage(p, "You already have enough swamp paste.")
                else -> take(p, I.SWAMP_PASTE, 1, "You take a load of swamp paste.")
            }
        }
    }

    // ---- the hull ----

    /** Fill or Waterproof on a hole (or a plank or swamp paste used on it). True if the hull is now sound. */
    fun repairHole(p: Player, holeVarbit: Int): Boolean {
        val s = stage(p)
        if (s < REPAIR_HULL) {
            sendDialogue(p, "Urgent as this looks, if I haven't taken out that cannon they will just hole the ship again.")
            return false
        }
        when (vb(p, holeVarbit)) {
            0 -> {
                if (count(p, *I.PLANKS) < 2) { sendDialogue(p, "You need 2 repair planks to repair this hole."); return false }
                if (amountInInventory(p, I.TACKS) < 10) { sendDialogue(p, "You need 10 tacks to repair this hole."); return false }
                if (!inInventory(p, I.HAMMER)) { sendDialogue(p, "You need a Hammer to repair this hole."); return false }
                var planks = 2
                for (id in I.PLANKS) { val n = minOf(planks, amountInInventory(p, id)); if (n > 0) { removeItem(p, Item(id, n)); planks -= n } }
                removeItem(p, Item(I.TACKS, 10))
                animate(p, ANIM_PLANK)
                set(p, holeVarbit, 1)
                set(p, VB_PATCHED, HOLES.count { vb(p, it) >= 1 })
                sendDialogue(p, "You nail the Planks over the the hole!")
            }
            1 -> {
                if (!inInventory(p, I.SWAMP_PASTE)) { sendDialogue(p, "You need Swamp Paste to waterproof this hole."); return false }
                removeItem(p, Item(I.SWAMP_PASTE, 1))
                animate(p, ANIM_PLANK)
                set(p, holeVarbit, 2)
                set(p, VB_PROOFED, HOLES.count { vb(p, it) == 2 })
                sendDialogue(p, "You smear the Swamp Paste over the hole!")
            }
            else -> sendMessage(p, "This hole has already been repaired.")
        }
        val sound = HOLES.all { vb(p, it) == 2 }
        if (sound && s == REPAIR_HULL) CabinFever.setStage(p, HULL_REPAIRED)
        return sound
    }

    // ---- the enemy's powder keg ----

    fun fuseOnKeg(p: Player) {
        if (vb(p, VB_KEG) != 0 || stage(p) != SAILED) { sendMessage(p, "Nothing interesting happens."); return }
        if (!removeItem(p, Item(I.FUSE, 1))) return
        set(p, VB_KEG, 2); set(p, VB_FUSE_1, 1); set(p, VB_FUSE_2, 1)
        sendDialogue(p, "You attach the fuse to the barrel.")
    }

    fun flameOnKeg(p: Player) = sendDialogue(p, "You are a little too close. Try lighting the end of the fuse.")

    /** A flame on the trailing fuse: false if it did not take (try again), true once the fuse burns. */
    fun lightFuse(p: Player, used: Int): Boolean {
        if (vb(p, VB_KEG) != 2) { sendMessage(p, "Nothing interesting happens."); return false }
        if (used in I.BULLSEYES) { sendDialogue(p, "You cannot get the flame close enough to the fuse to use that to light it."); return false }
        animate(p, ANIM_LIGHT)
        if (RandomFunction.random(4) == 0) { sendDialogue(p, "The fuse refuses to light. Try again."); return false }
        sendMessage(p, "You light the fuse...")
        return true
    }

    /** The fuse has burnt down: barrel and cannon go together. */
    fun kegBlows(p: Player) {
        set(p, VB_KEG, 1); set(p, VB_FUSE_1, 0); set(p, VB_FUSE_2, 0); set(p, VB_ENEMY_CANNON, 1)
        sendMessage(p, "...and destroy the barrel and the cannon.")
        CabinFever.setStage(p, SABOTAGED)
    }

    // ---- plunder ----

    enum class Stash(val varbit: Int, val loads: Int, val recently: String, val respawnTicks: Int) {
        // the barrel comes back first, then the crate, then the chest (2009 gave no times: "it can take up to 5 minutes")
        CHEST(VB_CHEST, 3, "This chest has been recently plundered.", 250),
        CRATE(VB_CRATE, 2, "This crate has been recently looted.", 150),
        BARREL(VB_BARREL, 1, "This barrel has been recently ransacked.", 75),
    }

    /** Searching one of the enemy's stashes: true if loads were taken (the caller starts its restock). */
    fun loot(p: Player, stash: Stash): Boolean {
        val s = stage(p)
        if (s < PLUNDER) { sendDialogue(p, "I don't have time to search that."); return false }
        if (s > PLUNDER || vb(p, VB_STORED) >= PLUNDER_NEEDED) { sendDialogue(p, "I seem to have taken all the plunder."); return false }
        if (vb(p, stash.varbit) == 1) { sendDialogue(p, stash.recently); return false }
        if (freeSlots(p) < stash.loads) { sendMessage(p, "You don't have enough inventory space."); return false }
        animate(p, ANIM_GRAB)
        addItem(p, I.PLUNDER, stash.loads)
        set(p, stash.varbit, 1)
        sendDialogue(p, "You find some plunder!")
        return true
    }

    fun restockStash(p: Player, stash: Stash) = set(p, stash.varbit, 0)

    fun storePlunder(p: Player) {
        val held = amountInInventory(p, I.PLUNDER)
        val stored = vb(p, VB_STORED)
        if (held == 0) { sendDialogue(p, "You have no plunder to deposit."); return }
        if (stored >= PLUNDER_NEEDED) { sendDialogue(p, "This chest is full of plunder."); return }
        val n = minOf(held, PLUNDER_NEEDED - stored)
        removeItem(p, Item(I.PLUNDER, n))
        set(p, VB_STORED, stored + n)
        sendDialogue(p, if (held > n) "You deposit as much plunder as you can." else "You deposit $n loads of plunder in the chest.")
        if (stored + n >= PLUNDER_NEEDED && stage(p) == PLUNDER) CabinFever.setStage(p, PLUNDERED)
    }

    fun countPlunder(p: Player) {
        val stored = vb(p, VB_STORED)
        sendDialogue(p, if (stored >= PLUNDER_NEEDED) "This chest is full of plunder." else "This chest has $stored loads of plunder inside.")
    }

    // ---- the Adventurous's cannon ----

    fun broken(p: Player) = vb(p, VB_CANNON) == CANNON_HOLED || vb(p, VB_CANNON) == CANNON_BURST

    private fun clearLoad(p: Player) { for (id in intArrayOf(VB_POWDER, VB_TAMP, VB_AMMO, VB_FUSE, VB_BLOW)) set(p, id, 0) }

    fun repairCannon(p: Player) {
        if (!broken(p)) { sendMessage(p, "Nothing interesting happens."); return }
        if (!inInventory(p, I.BARREL)) { sendDialogue(p, "You do not have a cannon barrel to do that."); return }
        removeItem(p, Item(I.BARREL, 1))
        clearLoad(p); set(p, VB_DIRTY, 0)
        set(p, VB_CANNON, CANNON_OK)
        animate(p, ANIM_GRAB)
        sendDialogue(p, "You remove the broken cannon barrel. You attach the new barrel to the cannon.")
        if (stage(p) == FIX_CANNON) CabinFever.setStage(p, CANNON_FIXED)
    }

    private fun usable(p: Player): Boolean {
        if (broken(p)) { sendDialogue(p, "The cannon is broken. It needs a new barrel."); return false }
        if (stage(p) < SHOOT_CREW) { sendDialogue(p, "I should talk to Bill before I start loading the cannon."); return false }
        return true
    }

    fun loadPowder(p: Player) {
        if (!usable(p) || !removeItem(p, Item(I.GUNPOWDER, 1))) return
        // powder into a barrel still fouled from the last shot, or a second charge, bursts it on firing
        if (vb(p, VB_DIRTY) == 1 || vb(p, VB_POWDER) == 1) set(p, VB_BLOW, 1)
        set(p, VB_POWDER, 1)
        sendMessage(p, "You pour the powder into the cannon.")
    }

    fun ramrod(p: Player) {
        if (!usable(p)) return
        animate(p, ANIM_RAMROD)
        when {
            vb(p, VB_DIRTY) == 1 -> { set(p, VB_DIRTY, 0); sendMessage(p, "You clean out the cannon.") }
            vb(p, VB_POWDER) == 1 && vb(p, VB_AMMO) == 0 -> { set(p, VB_TAMP, 1); sendMessage(p, "You shove the Ramrod into the cannon barrel.") }
            else -> sendMessage(p, "You shove the Ramrod into the cannon barrel.")
        }
    }

    fun loadAmmo(p: Player, used: Int) {
        if (used == I.STEEL_CANNONBALL) { sendMessage(p, "This cannonball is far too big."); return }
        if (!usable(p) || !removeItem(p, Item(used, 1))) return
        val canister = used in I.CANISTERS
        // shot on untamped powder, or a second round, bursts the barrel on firing
        if (vb(p, VB_AMMO) != 0 || (vb(p, VB_POWDER) == 1 && vb(p, VB_TAMP) == 0)) set(p, VB_BLOW, 1)
        set(p, VB_AMMO, if (canister) AMMO_CANISTER else AMMO_BALL)
        animate(p, if (canister) ANIM_CANISTER else ANIM_CANNONBALL)
        sendMessage(p, if (canister) "You roll the canister round into the cannon." else "You roll the cannonball into the cannon.")
    }

    fun fuseCannon(p: Player) {
        if (!usable(p) || !removeItem(p, Item(I.FUSE, 1))) return
        set(p, VB_FUSE, 1)
        set(p, VB_CANNON, CANNON_READY)
        sendMessage(p, "You ready the cannon for firing.")
    }

    fun inspect(p: Player) {
        val lines = arrayListOf("You inspect the cannon...")
        if (vb(p, VB_DIRTY) == 1) lines.add("The cannon has been fired, but not cleaned with a Ramrod.")
        if (vb(p, VB_POWDER) == 1) {
            lines.add("The cannon has had powder added.")
            if (vb(p, VB_TAMP) == 0) lines.add("... but the powder had not been tamped down with a Ramrod")
        }
        if (vb(p, VB_AMMO) != 0) lines.add("The cannon has been loaded with ammunition.")
        lines.add(if (vb(p, VB_BLOW) == 1 || (vb(p, VB_DIRTY) == 1 && vb(p, VB_POWDER) == 1)) "Something seems wrong, you should clean it out and start from the beginning." else "Overall everything seems fine.")
        for (l in lines) sendMessage(p, l)
    }

    /** Empty-out: the load comes out, but the barrel is not cleaned (2009 and OSRS alike; only the ramrod cleans it). */
    fun emptyOut(p: Player) {
        clearLoad(p)
        if (vb(p, VB_CANNON) == CANNON_READY) set(p, VB_CANNON, CANNON_OK)
        sendMessage(p, "You clean out the cannon.")
    }

    enum class Shot { NONE, BURST, CREW, CREW_MISSED, HULL, HULL_MISSED }

    /**
     * Fire!: what the charge does. [crewInFront] says whether a pirate stands on the enemy deck in the line of fire;
     * the caller kills one for [Shot.CREW] and holes the hull for [Shot.HULL] (both after this has set the stage).
     */
    fun fire(p: Player, crewInFront: Boolean, hullHit: Boolean = RandomFunction.random(3) != 0): Shot {
        if (!anyInInventory(p, *I.FLAMES)) {
            sendMessage(p, if (anyInInventory(p, *I.BULLSEYES)) "You cannot get the flame close enough to the fuse to use that to light it." else "You need something to light the fuse with.")
            return Shot.NONE
        }
        val powder = vb(p, VB_POWDER) == 1
        val ammo = vb(p, VB_AMMO)
        val burst = vb(p, VB_BLOW) == 1 || (vb(p, VB_DIRTY) == 1 && powder)
        animate(p, ANIM_LIGHT)
        clearLoad(p)
        set(p, VB_CANNON, CANNON_OK)
        if (burst) {
            set(p, VB_CANNON, CANNON_BURST)
            set(p, VB_DIRTY, 0)
            sendDialogue(p, "The cannon blows up!")
            impact(p, 5)
            return Shot.BURST
        }
        if (!powder) { sendDialogue(p, "There is no powder in this cannon, you will need to start again."); return Shot.NONE }
        if (ammo == 0) { sendDialogue(p, "Looks like you forgot to load it, you will need to start again."); return Shot.NONE }
        set(p, VB_DIRTY, 1)
        val s = stage(p)
        if (ammo == AMMO_BALL && s >= CREW_SHOT) {
            sendMessage(p, "You shoot the cannon ball at the enemy ship!")
            if (s == SINK && hullHit) {
                val holes = vb(p, VB_ENEMY_HULL) + 1
                set(p, VB_ENEMY_HULL, holes)
                sendMessage(p, if (holes == 1) "You put a hole in the hull!" else "You put another hole in the hull!")
                return Shot.HULL
            }
            sendMessage(p, "You fail to damage the hull.")
            return Shot.HULL_MISSED
        }
        sendMessage(p, "You fire the cannon at the crew!")
        if (ammo == AMMO_CANISTER && crewInFront) {
            sendMessage(p, "You hit them!")
            if (s == SHOOT_CREW) CabinFever.setStage(p, CREW_SHOT)
            return Shot.CREW
        }
        sendMessage(p, "You missed!")
        sendMessage(p, "Try waiting for there to be pirates in front of the cannon next time you fire!")
        return Shot.CREW_MISSED
    }

    /** The rope swing's fall: about one in four at the quest's 42 Agility, one in twenty from 82 (2009 gave no figure). */
    fun swingFails(p: Player): Boolean {
        val chance = (25 - (getStatLevel(p, Skills.AGILITY) - 42) / 2).coerceIn(5, 25)
        return RandomFunction.random(100) < chance
    }

    fun fellIn(p: Player) {
        sendMessage(p, "You fall into the water with a splash!")
        sendMessage(p, "You have to swim across, which puts a considerable drain on your energy.")
        p.settings.updateRunEnergy(100.0)
    }

    /** Stages at which there is nothing on the ship left to do but talk to Bill. */
    val TELL_BILL = intArrayOf(SABOTAGED, HULL_REPAIRED, PLUNDERED, CANNON_FIXED, CREW_SHOT)
}
