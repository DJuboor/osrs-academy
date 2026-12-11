package content.skill.construction

import content.skill.construction.HouseManager
import content.skill.magic.SpellListener
import core.api.addItem
import core.api.amountInInventory
import core.api.animate
import core.api.freeSlots
import core.api.getScenery
import core.api.impact
import core.api.removeItem
import core.api.replaceScenery
import core.api.rewardXP
import core.api.sendChat
import core.api.sendInputDialogue
import core.api.sendMessage
import core.game.container.impl.EquipmentContainer
import core.game.interaction.IntType
import core.game.interaction.InteractionListener
import core.game.node.Node
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.impl.Projectile
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.game.node.scenery.Scenery
import core.game.node.scenery.SceneryBuilder
import core.game.system.task.Pulse
import core.game.world.GameWorld
import core.game.world.map.Location
import core.game.world.map.RegionManager
import core.tools.RandomFunction
import core.tools.cyclesToTicks

/**
 * The games room's games (2009 Games room pages; Party Pete's game book; 530's cache for the looks). A game's winner
 * gets a prize key when the owner has put coins in the prize chest; the key opens the chest (HouseChests).
 *  - Attack stone: Set-up puts the tier's combat stone NPC in place of the furniture (clay 40, limestone 80, marble 120
 *    hitpoints; the cache's three recoloured sets of 65). Hit swings at it with the player's melee weapon, at its speed
 *    and with its animation; a chip sometimes flies off and hits back (clay 3, others 0-4). The stone shows its damage by
 *    kind: 530's 64 looks per tier are three stages each of stab, slash and crush wear. Whoever breaks it wins. No combat
 *    xp (2009 page).
 *  - Elemental balance: Activate puts the balance NPC in place of the furniture, out of true on two axes (fire/water,
 *    air/earth). An elemental spell cast on it (with its own animation, projectile and impact, runes and Magic xp)
 *    pushes it toward its element by the spell's tier (strike 1, bolt 2, blast 3, wave 4); it glows the colour of the
 *    stronger axis in six shades (530's 25 looks per tier: white, then six each of fire, water, earth, air). Whoever
 *    brings it to white wins.
 *  - Jester: Activate brings Jacky Jester out of his box; he calls an emote every few seconds; the first player to copy
 *    ten wins.
 *  - Hangman: Activate puts the gallows NPC in place; Guess-letter takes one letter, or up to five at once (all must be
 *    in the word, or none is shown); a wrong guess adds a piece, the ninth completes the hanging and loses.
 *  - Treasure hunt: Activate sends the fairy out; she gives everyone in the house a treasure stone and hides somewhere on
 *    the house's ground floor. Feeling the stone says warmer or colder since last time; the first to feel it where she
 *    hides wins.
 *  - Hoop and stick, dartboard, archery target: one click plays a game of ten throws or shots from the oche in front of
 *    it, with 530's own throwing animations and props (hoop, darts, bow and arrow) and projectiles; a hit shows on the
 *    furniture. Scores: hoop hit or miss, darts 0-3, archery 0-10, by Ranged level (OSRS's published odds). Once two
 *    players have finished a round, the higher score wins.
 */
object GamesRoom {
    const val JESTER_NPC = 3955
    const val HANGMAN_NPC = 3944
    const val HANGMAN_RESET = 3953
    const val BALANCE_NPC = 4021
    const val FAIRY_NPC = 3954
    const val TREASURE_STONE = 7677
    const val PRIZE_KEY = 7678
    val STONES = intArrayOf(13392, 13393, 13394)
    val STONE_HP = intArrayOf(40, 80, 120)
    /** Each tier's broken combat stone; the 64 damage looks follow it. */
    val STONE_BROKEN = intArrayOf(3956, 4096, 4161)
    val STONE_NPCS = ((3956..4020) + (4096..4225)).toIntArray()
    val BALANCES = intArrayOf(13395, 13396, 13397)
    val BALANCE_NPCS = (4021..4095).toList().toIntArray()
    val HANGMAN_NPCS = (3944..3953).toList().toIntArray()
    const val JESTER_BOX = 13390
    const val JESTER_EMPTY = 13391
    val FAIRY_HOUSE = intArrayOf(13379, 13380)

    /** Elemental spells' button ids: the axis each pushes (fire +fw, water -fw, air +ae, earth -ae) and its tier. */
    val SPELLS: Map<Int, Triple<Int, Int, Int>> = mapOf(
        1 to Triple(0, 1, 1), 10 to Triple(0, 1, 2), 24 to Triple(0, 1, 3), 45 to Triple(0, 1, 4),     // air
        6 to Triple(0, -1, 1), 17 to Triple(0, -1, 2), 33 to Triple(0, -1, 3), 52 to Triple(0, -1, 4), // earth
        8 to Triple(1, 1, 1), 20 to Triple(1, 1, 2), 38 to Triple(1, 1, 3), 55 to Triple(1, 1, 4),     // fire
        4 to Triple(1, -1, 1), 14 to Triple(1, -1, 2), 27 to Triple(1, -1, 3), 48 to Triple(1, -1, 4),  // water
    )

    /** The 2009 Hangman page's words. */
    val WORDS = listOf("ADAMANTITE", "ASGARNIA", "AVANTOE", "BASILISK", "BRIMHAVEN", "BANSHEE", "BLOODVELD", "CAMELOT",
        "CANIFIS", "CHAOSDRUID", "CHAOSDWARF", "COCKATRICE", "CROMADIURE", "DORGESHUUN", "DUSTDEVIL", "DWARFWEED",
        "FALADOR", "FELDIP", "GARGOYLE", "GUAMLEAF", "GUTHIX", "HELLHOUND", "HIGHWAYMAN", "ICEWARRIOR", "IRITLEAF",
        "ISAFDAR", "KALPHITE", "KARAMJA", "KHAZARD", "KWUARM", "LANTADYME", "LUMBRIDGE", "MARRENTILL", "MITHRIL",
        "PALADIN", "PHASMATYS", "PORTSARIM", "RANNARWEED", "RIMMINGTON", "RUNESCAPE", "SARADOMIN", "SKELETON",
        "SNAPDRAGON", "SOULLESS", "SPIRITTREE", "TARROMIN", "TIRANNWN", "VARROCK", "ZAMORAK")

    val JESTER_EMOTES = listOf(Emotes.YES, Emotes.NO, Emotes.BOW, Emotes.ANGRY, Emotes.THINK, Emotes.WAVE, Emotes.SHRUG,
        Emotes.CHEER, Emotes.BECKON, Emotes.LAUGH, Emotes.JUMP_FOR_JOY, Emotes.YAWN, Emotes.DANCE, Emotes.JIG, Emotes.SPIN,
        Emotes.HEADBANG, Emotes.CRY, Emotes.BLOW_KISS, Emotes.PANIC, Emotes.RASPBERRY, Emotes.CLAP, Emotes.SALUTE)

    /** A game's NPC standing in for its furniture [furniture] (put back when the game ends). */
    open class Game(val npc: NPC, val furniture: Scenery)
    class Stone(npc: NPC, furniture: Scenery, val tier: Int, var hp: Int) : Game(npc, furniture) { val wear = IntArray(3) }
    class Balance(npc: NPC, furniture: Scenery, val tier: Int, var fw: Int, var ae: Int) : Game(npc, furniture)
    class Jester(npc: NPC, furniture: Scenery, var emote: Emotes? = null, val copied: HashSet<String> = HashSet(), val score: HashMap<String, Int> = HashMap()) : Game(npc, furniture)
    class Hangman(npc: NPC, furniture: Scenery, var word: String, val guessed: HashSet<Char> = HashSet(), var misses: Int = 0) : Game(npc, furniture)
    class Hunt(val house: Scenery, val spot: Location, val last: HashMap<String, Int> = HashMap())
    class Range(val shots: HashMap<String, Int> = HashMap(), val score: HashMap<String, Int> = HashMap(), val finished: LinkedHashMap<String, Int> = LinkedHashMap())

    /** [player] has won [what]: everyone near hears it, and he gets a prize key if the prize chest holds coins. */
    fun win(house: HouseManager, player: Player, what: String) {
        for (p in RegionManager.getLocalPlayers(player.location, 16)) sendMessage(p, "${player.username} has won the $what!")
        val owner = HouseChests.owner(house)
        if (owner == null || HouseChests.stored(owner, HouseChests.PRIZES) <= 0) return
        if (addItem(player, PRIZE_KEY)) sendMessage(player, "You have won a prize key! Use it on the prize chest.")
        else sendMessage(player, "You have no room for the prize key.")
    }

    private fun spawn(house: HouseManager, id: Int, at: Location): NPC {
        val npc = NPC(id, at)
        npc.isWalks = false
        npc.isNeverWalks = true
        npc.isRespawn = false
        npc.init()
        Poh.state(house).npcs.add(npc)
        return npc
    }

    /** Puts [npc]'s game in place of [furniture]: the furniture goes while the game stands. */
    private fun <T : Game> start(house: HouseManager, key: String, game: T): T {
        end(house, key)
        SceneryBuilder.remove(game.furniture)
        Poh.state(house).games[key] = game
        return game
    }

    /** Ends the game under [key]: its NPC goes, its furniture comes back. */
    @JvmStatic fun end(house: HouseManager, key: String) {
        when (val game = Poh.state(house).games.remove(key)) {
            is Game -> {
                Poh.state(house).npcs.remove(game.npc)
                game.npc.clear()
                val f = game.furniture
                if (game is Jester) SceneryBuilder.replace(getScenery(f.location) ?: f, Scenery(JESTER_BOX, f.location, f.type, f.rotation))
                else SceneryBuilder.add(Scenery(f.id, f.location, f.type, f.rotation))
            }
            is Hunt -> {
                val f = game.house
                getScenery(f.location)?.takeIf { it.id == FAIRY_HOUSE[1] }?.let { SceneryBuilder.replace(it, Scenery(FAIRY_HOUSE[0], f.location, f.type, f.rotation)) }
            }
        }
    }

    /** Ends the game whose NPC is [npc] (Banish). */
    @JvmStatic fun banish(house: HouseManager, npc: Node) {
        val key = Poh.state(house).games.entries.firstOrNull { (it.value as? Game)?.npc === npc }?.key ?: return
        end(house, key)
    }

    /** [player] left the house: his part in the ranging games goes. */
    @JvmStatic fun left(player: Player, house: HouseManager) {
        for (g in Poh.state(house).games.values) if (g is Range) { g.shots.remove(player.username); g.score.remove(player.username) }
    }

    // --- attack stone

    @JvmStatic fun setUpStone(player: Player, house: HouseManager, obj: Scenery): Stone {
        val tier = STONES.indexOf(obj.id).coerceAtLeast(0)
        val npc = spawn(house, STONE_BROKEN[tier] + 1, obj.location)
        val hp = STONE_HP[tier]
        npc.skills.setStaticLevel(Skills.HITPOINTS, hp + 1) // one over, so the impact never "kills" it: the game breaks it
        npc.skills.lifepoints = hp + 1
        val stone = start(house, "stone", Stone(npc, obj, tier, hp))
        sendMessage(player, "You set up the attack stone. See how much damage you can do to it!")
        return stone
    }

    /** The stone's look: 530's tier set, broken first, then stab, slash and crush wear (0-3 each) as base-4 digits. */
    fun stoneLook(s: Stone): Int {
        if (s.hp <= 0) return STONE_BROKEN[s.tier]
        val stage = IntArray(3) { minOf(3, s.wear[it] * 9 / STONE_HP[s.tier]) }
        return STONE_BROKEN[s.tier] + 1 + stage[0] * 16 + stage[1] * 4 + stage[2]
    }

    /** [player] hits the stone once; returns the damage done, or -1 if he can't. */
    @JvmStatic fun hitStone(player: Player, house: HouseManager, roll: Int = -1, chip: Boolean = RandomFunction.random(6) == 0): Int {
        val stone = Poh.state(house).games["stone"] as? Stone ?: return -1
        val type = player.properties.attackStyle?.bonusType ?: WeaponInterface.BONUS_CRUSH
        if (type > WeaponInterface.BONUS_CRUSH) {
            sendMessage(player, "You need to use melee on the attack stone.")
            return -1
        }
        player.faceLocation(stone.npc.location)
        animate(player, player.properties.attackAnimation.id)
        val max = CombatStyle.MELEE.swingHandler.calculateHit(player, stone.npc, 1.0)
        val hit = minOf(stone.hp, if (roll >= 0) roll else RandomFunction.random(0, max + 1))
        stone.hp -= hit
        stone.wear[type] += hit
        stone.npc.impactHandler.manualHit(player, hit, core.game.node.entity.combat.ImpactHandler.HitsplatType.NORMAL)
        if (chip) {
            sendMessage(player, "A piece of the stone flies off and hits you!")
            impact(player, if (stone.tier == 0) 3 else RandomFunction.random(0, 5))
        }
        stone.npc.transform(stoneLook(stone))
        if (stone.hp <= 0) {
            sendMessage(player, "You shatter the stone!")
            Poh.state(house).games.remove("stone")
            win(house, player, "attack stone")
            // the broken stone stands a moment, then the furniture is back to set up again
            GameWorld.Pulser.submit(object : Pulse(5) {
                override fun pulse(): Boolean {
                    Poh.state(house).games["stone"] = stone
                    end(house, "stone")
                    return true
                }
            })
        }
        return hit
    }

    // --- elemental balance

    @JvmStatic fun activateBalance(player: Player, house: HouseManager, obj: Scenery, fw: Int = 0, ae: Int = 0): Balance {
        val tier = BALANCES.indexOf(obj.id).coerceAtLeast(0)
        var f = fw; var a = ae
        while (f == 0 && a == 0 || maxOf(Math.abs(f), Math.abs(a)) < 2) { f = RandomFunction.random(-6, 7); a = RandomFunction.random(-6, 7) }
        val b = start(house, "balance", Balance(spawn(house, BALANCE_NPC, obj.location), obj, tier, f, a))
        b.npc.transform(balanceId(b))
        sendMessage(player, "The elemental balance appears. Cast elemental spells on it to bring it into balance.")
        return b
    }

    /**
     * The balance's look: 530's tier set of 25 (sizes 70, 100, 128), white first, then six shades each of fire, water,
     * earth and air; the stronger axis shows.
     */
    fun balanceId(b: Balance): Int {
        val base = BALANCE_NPC + 25 * b.tier
        if (b.fw == 0 && b.ae == 0) return base
        val (group, level) = if (Math.abs(b.fw) >= Math.abs(b.ae)) (if (b.fw > 0) 0 else 1) to Math.abs(b.fw)
            else (if (b.ae > 0) 3 else 2) to Math.abs(b.ae)
        return base + 1 + group * 6 + (minOf(level, 6) - 1)
    }

    @JvmStatic fun isBalance(node: Node?) = node is NPC && node.id in BALANCE_NPCS

    /** [player]'s spell [button] landed on the balance; true if it is now white. */
    @JvmStatic fun push(player: Player, house: HouseManager, button: Int): Boolean {
        val b = Poh.state(house).games["balance"] as? Balance ?: return false
        val (axis, sign, power) = SPELLS[button] ?: return false
        if (axis == 1) b.fw = (b.fw + sign * power).coerceIn(-6, 6) else b.ae = (b.ae + sign * power).coerceIn(-6, 6)
        b.npc.transform(balanceId(b))
        if (b.fw == 0 && b.ae == 0) {
            for (p in RegionManager.getLocalPlayers(b.npc.location, 16)) sendMessage(p, "The elemental balance glows white: it is in perfect balance!")
            win(house, player, "elemental balance")
            Poh.state(house).games.remove("balance")
            GameWorld.Pulser.submit(object : Pulse(4) {
                override fun pulse(): Boolean { Poh.state(house).games["balance"] = b; end(house, "balance"); return true }
            })
            return true
        }
        return false
    }

    // --- jester

    @JvmStatic fun activateJester(player: Player, house: HouseManager, obj: Scenery): Jester {
        end(house, "jester")
        val empty = Scenery(JESTER_EMPTY, obj.location, obj.type, obj.rotation)
        SceneryBuilder.replace(obj, empty)
        val j = Jester(spawn(house, JESTER_NPC, obj.location), empty)
        Poh.state(house).games["jester"] = j
        sendChat(j.npc, "Copy me! First to ten wins!")
        GameWorld.Pulser.submit(object : Pulse(6) {
            override fun pulse(): Boolean {
                if (Poh.state(house).games["jester"] !== j || !j.npc.isActive) return true
                callEmote(j)
                return false
            }
        })
        return j
    }

    fun callEmote(j: Jester, emote: Emotes = JESTER_EMOTES.random()) {
        j.emote = emote
        j.copied.clear()
        j.npc.animate(emote.animation)
        emote.graphics?.let { j.npc.graphics(it) }
        sendChat(j.npc, emote.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() } + "!")
    }

    /** A player in a house performed [emote] (Emotes.handle's hook). */
    @JvmStatic fun emoted(player: Player, emote: Emotes) {
        val house = Poh.houseAt(player) ?: return
        val j = Poh.state(house).games["jester"] as? Jester ?: return
        if (j.emote != emote || !player.location.withinDistance(j.npc.location, 12) || !j.copied.add(player.username)) return
        val n = (j.score[player.username] ?: 0) + 1
        j.score[player.username] = n
        sendMessage(player, "Well copied! That's $n.")
        if (n >= 10) {
            end(house, "jester")
            win(house, player, "jester's game")
        }
    }

    // --- hangman

    @JvmStatic fun activateHangman(player: Player, house: HouseManager, obj: Scenery, word: String = WORDS.random()): Hangman {
        val h = start(house, "hangman", Hangman(spawn(house, HANGMAN_NPC, obj.location), obj, word))
        announce(h, "A new game of hangman: ${shown(h)}")
        // the word stays over the gallows while the game stands: a line said once fades after three seconds
        GameWorld.Pulser.submit(object : Pulse(4) {
            override fun pulse(): Boolean {
                if (Poh.state(house).games["hangman"] !== h || !h.npc.isActive) return true
                sendChat(h.npc, over(h))
                return false
            }
        })
        return h
    }

    fun shown(h: Hangman) = h.word.map { if (it in h.guessed) it else '_' }.joinToString(" ")

    /** What stands over the gallows: the word as guessed so far, or the whole word once the hanging is complete. */
    private fun over(h: Hangman) = if (h.misses > 8) h.word.toList().joinToString(" ") else shown(h)

    private fun announce(h: Hangman, text: String) {
        for (p in RegionManager.getLocalPlayers(h.npc.location, 16)) sendMessage(p, text)
        sendChat(h.npc, over(h))
    }

    /** [player] guesses [letters]: one letter, or up to five that must all be in the word. True if they are. */
    @JvmStatic fun guess(player: Player, house: HouseManager, letters: String): Boolean {
        val h = Poh.state(house).games["hangman"] as? Hangman ?: return false
        if (h.misses > 8) { sendMessage(player, "This game is over. Reset it to play again."); return false }
        val cs = letters.uppercase().filter { it.isLetter() }.toSet()
        if (cs.isEmpty() || cs.size > 5) { sendMessage(player, "Guess a letter, or up to five letters at once."); return false }
        if (cs.any { it in h.guessed }) { sendMessage(player, "${cs.first { it in h.guessed }} has already been guessed."); return false }
        val hit = cs.all { it in h.word }
        val shownLetters = cs.joinToString("")
        if (hit) h.guessed.addAll(cs) else {
            if (cs.size == 1) h.guessed.addAll(cs)
            h.misses++
            h.npc.transform(HANGMAN_NPC + minOf(h.misses, 9))
        }
        announce(h, "${player.username} guesses $shownLetters: ${if (hit) "right" else "wrong"}. ${shown(h)}")
        when {
            h.word.all { it in h.guessed } -> {
                Poh.state(house).games.remove("hangman")
                win(house, player, "game of hangman")
                GameWorld.Pulser.submit(object : Pulse(3) {
                    override fun pulse(): Boolean { Poh.state(house).games["hangman"] = h; end(house, "hangman"); return true }
                })
            }
            h.misses > 8 -> announce(h, "The hangman is complete! The word was ${h.word}.")
        }
        return hit
    }

    /** The finished gallows' Reset: a new word on the same gallows. */
    @JvmStatic fun resetHangman(house: HouseManager) {
        val h = Poh.state(house).games["hangman"] as? Hangman ?: return
        h.word = WORDS.random(); h.guessed.clear(); h.misses = 0
        h.npc.transform(HANGMAN_NPC)
        announce(h, "A new game of hangman: ${shown(h)}")
    }

    // --- treasure hunt

    /** The fairy hides on a random open tile of a random ground-floor room (garden or house). */
    fun hidingSpot(house: HouseManager): Location? {
        val base = house.houseRegion?.baseLocation ?: return null
        val rooms = ArrayList<IntArray>()
        for (x in 0 until 8) for (y in 0 until 8) if (house.rooms[0][x][y] != null) rooms.add(intArrayOf(x, y))
        repeat(100) {
            val r = rooms.randomOrNull() ?: return null
            val loc = base.transform(r[0] * 8 + RandomFunction.random(1, 7), r[1] * 8 + RandomFunction.random(1, 7), 0)
            if (RegionManager.isTeleportPermitted(loc)) return loc
        }
        return null
    }

    @JvmStatic fun activateHunt(player: Player, house: HouseManager, obj: Scenery, spot: Location? = hidingSpot(house)): Hunt? {
        end(house, "hunt")
        spot ?: return null
        val out = Scenery(FAIRY_HOUSE[1], obj.location, obj.type, obj.rotation)
        SceneryBuilder.replace(obj, out)
        val hunt = Hunt(out, spot)
        Poh.state(house).games["hunt"] = hunt
        // the fairy pops out, hands round the stones and flies off to hide
        val fairy = spawn(house, FAIRY_NPC, obj.location.transform(0, -1, 0))
        sendChat(fairy, "Find me if you can!")
        for (p in RegionManager.getLocalPlayers(obj.location, 64)) {
            if (Poh.houseAt(p) !== house) continue
            if (amountInInventory(p, TREASURE_STONE) == 0) {
                if (freeSlots(p) > 0) addItem(p, TREASURE_STONE) else { sendMessage(p, "You have no room for a treasure stone."); continue }
            }
            sendMessage(p, "The treasure fairy gives you a treasure stone and flies off to hide. Feel the stone to find her!")
        }
        GameWorld.Pulser.submit(object : Pulse(3) {
            override fun pulse(): Boolean { Poh.state(house).npcs.remove(fairy); fairy.clear(); return true }
        })
        return hunt
    }

    /** [player] feels his treasure stone; true if he has found the fairy. */
    @JvmStatic fun feel(player: Player, house: HouseManager): Boolean {
        val hunt = Poh.state(house).games["hunt"] as? Hunt
        if (hunt == null) { sendMessage(player, "The stone is cold and lifeless: nobody is hiding."); return false }
        val d = if (player.location.z == hunt.spot.z) maxOf(Math.abs(player.location.x - hunt.spot.x), Math.abs(player.location.y - hunt.spot.y)) else 99
        animate(player, 827)
        if (d <= 1) {
            Poh.state(house).games.remove("hunt")
            val fairy = spawn(house, FAIRY_NPC, hunt.spot)
            sendChat(fairy, "You found me!")
            win(house, player, "treasure hunt")
            for (p in RegionManager.getLocalPlayers(player.location, 64)) if (Poh.houseAt(p) === house) removeItem(p, Item(TREASURE_STONE, amountInInventory(p, TREASURE_STONE)))
            GameWorld.Pulser.submit(object : Pulse(4) {
                override fun pulse(): Boolean {
                    Poh.state(house).npcs.remove(fairy); fairy.clear()
                    Poh.state(house).games["hunt"] = hunt; end(house, "hunt")
                    return true
                }
            })
            return true
        }
        val last = hunt.last.put(player.username, d)
        sendMessage(player, when {
            d <= 4 -> "The stone is hot! The fairy must be very close."
            last == null -> if (d <= 10) "The stone feels warm." else "The stone feels cold."
            d < last -> "The stone is getting warmer."
            d > last -> "The stone is getting colder."
            else -> "The stone feels no warmer or colder."
        })
        return false
    }

    // --- ranging games

    /**
     * A ranging game: its furniture (built, and showing a hit), 530's throw animation, the oche's distance, and what
     * flies: its spot animation [gfx] from [from] to [to] (heights above the ground, in the projectile's units of four),
     * leaving the hand [release] client cycles into the throw and in the air for [flight] of them.
     *
     * 530's own hoop, dart and arrow (spot animations 612-614) are modelled where the thrower holds them (150 to 200
     * units up, half a tile ahead), not about their own middle as a missile is, so a flight's heights add to that: sent
     * from chest height as a missile is they flew a storey up, over the target and the walls. The hoop flies as 530's,
     * from the ground up: its own animation (30 cycles) tosses it up from the hand and drops it to the foot of the
     * stick. The dart and arrow are the steel dart's and arrow's missiles, which are modelled about their middle, from
     * the hand to where the dartboard and the target show a hit (their struck models' dart and arrow, 145 and 80 up).
     */
    enum class RangeGame(val built: Int, val struck: Int, val anim: Int, val gfx: Int, val from: Int, val to: Int, val release: Int, val flight: Int,
        val distance: Int, val xp: Double, val title: String) {
        HOOP(13398, 13399, 3602, 612, 0, 0, 11, 30, 3, 2.5, "hoop and stick"),
        DARTS(13400, 13401, 3605, 228, 42, 36, 11, 25, 4, 7.5, "darts"),
        ARCHERY(13402, 13403, 3608, 11, 47, 20, 23, 35, 6, 10.0, "archery");

        val ids get() = intArrayOf(built, struck)

        companion object {
            fun of(id: Int) = values().first { id == it.built || id == it.struck }
        }
    }

    /** Where a player stands to play [obj]: [distance] tiles out from it into its room (it stands on the room's edge). */
    @JvmStatic fun oche(obj: Scenery, distance: Int): Location {
        val ox = obj.location.chunkOffsetX
        val oy = obj.location.chunkOffsetY
        return if (Math.abs(oy * 2 - 7) >= Math.abs(ox * 2 - 7)) obj.location.transform(0, if (oy < 4) distance else -distance, 0)
        else obj.location.transform(if (ox < 4) distance else -distance, 0, 0)
    }

    private val ARCHERY_POINTS = intArrayOf(0, 1, 2, 3, 5, 10)
    private val ARCHERY_1 = doubleArrayOf(41.0, 41.5, 14.0, 3.3, 0.2, 0.0)
    private val ARCHERY_99 = doubleArrayOf(5.9, 5.5, 5.2, 31.0, 28.0, 25.0)
    private val DARTS_POINTS = intArrayOf(0, 1, 2, 3)
    private val DARTS_1 = doubleArrayOf(70.3, 23.8, 5.5, 0.4)
    private val DARTS_99 = doubleArrayOf(5.9, 5.5, 32.9, 55.7)

    /** The points one throw at [game] scores for Ranged [level] with [roll] in [0, 1): OSRS's charts, between level 1 and 99. */
    @JvmStatic fun points(game: RangeGame, level: Int, roll: Double): Int {
        val t = (level.coerceIn(1, 99) - 1) / 98.0
        if (game == RangeGame.HOOP) {
            val p = if (level <= 50) 0.297 + (0.5 - 0.297) * (level - 1) / 49.0 else 0.5 + (0.941 - 0.5) * (level - 50) / 49.0
            return if (roll < p) 1 else 0
        }
        val (pts, lo, hi) = if (game == RangeGame.DARTS) Triple(DARTS_POINTS, DARTS_1, DARTS_99) else Triple(ARCHERY_POINTS, ARCHERY_1, ARCHERY_99)
        val w = DoubleArray(pts.size) { lo[it] + (hi[it] - lo[it]) * t }
        var r = roll * w.sum()
        for (i in pts.indices) { r -= w[i]; if (r < 0) return pts[i] }
        return pts.last()
    }

    /** [player] is at the oche for [obj]? */
    @JvmStatic fun atOche(player: Player, obj: Scenery) = player.location == oche(obj, RangeGame.of(obj.id).distance)

    /** One throw or shot at [obj]; returns the points scored (shown when it lands). */
    @JvmStatic fun throwAt(player: Player, house: HouseManager, obj: Scenery, roll: Double = RandomFunction.RANDOM.nextDouble()): Int {
        val game = RangeGame.of(obj.id)
        val r = Poh.state(house).games.getOrPut("range:${game.name}") { Range() } as Range
        val points = points(game, player.skills.getLevel(Skills.RANGE), roll)
        player.faceLocation(obj.location)
        animate(player, game.anim)
        // straight at the furniture's tile: no arc for the hoop (its animation is its arc), a shallow one for the others
        Projectile.create(player.location, obj.location, game.gfx, game.from, game.to, game.release, game.release + game.flight,
            if (game == RangeGame.HOOP) 0 else 5, if (game == RangeGame.HOOP) 0 else 32).send()
        val n = (r.shots[player.username] ?: 0) + 1
        val score = (r.score[player.username] ?: 0) + points
        r.shots[player.username] = n
        r.score[player.username] = score
        GameWorld.Pulser.submit(object : Pulse(cyclesToTicks(game.release + game.flight)) { // as it lands
            override fun pulse(): Boolean {
                if (points > 0) {
                    getScenery(obj.location)?.takeIf { it.id == game.built }?.let { replaceScenery(it, game.struck, 3) }
                    rewardXP(player, Skills.RANGE, game.xp)
                }
                sendMessage(player, when {
                    game == RangeGame.HOOP && points > 0 -> "The hoop lands on the stick! ($score from $n of 10)"
                    game == RangeGame.HOOP -> "The hoop misses the stick. ($score from $n of 10)"
                    points > 0 -> "You score $points. ($score from $n of 10)"
                    else -> "You miss. ($score from $n of 10)"
                })
                if (n >= 10) finish(player, house, game, r, score)
                return true
            }
        })
        if (n >= 10) { r.shots.remove(player.username); r.score.remove(player.username) }
        return points
    }

    private fun finish(player: Player, house: HouseManager, game: RangeGame, r: Range, score: Int) {
        for (p in RegionManager.getLocalPlayers(player.location, 16)) sendMessage(p, "${player.username} finishes with a score of $score at ${game.title}.")
        r.finished[player.username] = score
        if (r.finished.size < 2) return
        val best = r.finished.values.maxOrNull()!!
        val leaders = r.finished.filterValues { it == best }.keys
        r.finished.clear()
        if (leaders.size > 1) {
            for (p in RegionManager.getLocalPlayers(player.location, 16)) sendMessage(p, "The ${game.title} game is a draw at $best!")
            return
        }
        val winner = core.game.world.repository.Repository.getPlayerByName(leaders.first()) ?: return
        win(house, winner, "${game.title} game")
    }

    /** A game of ten from the oche: one throw every few ticks until ten are thrown or he walks away. */
    @JvmStatic fun play(player: Player, house: HouseManager, obj: Scenery) {
        val game = RangeGame.of(obj.id)
        if (!atOche(player, obj)) {
            sendMessage(player, "You need to stand back at the line to play.")
            return
        }
        val r = Poh.state(house).games["range:${game.name}"] as? Range
        val done = r?.shots?.get(player.username) ?: 0
        if (done == 0) sendMessage(player, "You start a game of ${game.title}: ten ${if (game == RangeGame.ARCHERY) "shots" else "throws"}.")
        throwAt(player, house, obj)
        player.pulseManager.run(object : Pulse(4, player) {
            override fun pulse(): Boolean {
                val target = getScenery(obj.location) ?: return true
                if (Poh.houseAt(player) !== house || !atOche(player, target)) return true
                throwAt(player, house, target)
                return (Poh.state(house).games["range:${game.name}"] as Range).shots[player.username] == null
            }
        })
    }
}

class GamesRoomListener : InteractionListener {
    override fun defineListeners() {
        fun house(player: Player) = Poh.houseAt(player)?.takeIf { !it.isBuildingMode }
        on(GamesRoom.STONES, IntType.SCENERY, "set-up") { p, n -> house(p)?.let { GamesRoom.setUpStone(p, it, n as Scenery) }; true }
        on(GamesRoom.STONE_NPCS, IntType.NPC, "hit") { p, n ->
            val h = house(p) ?: return@on true
            p.pulseManager.run(object : Pulse(1, p, n) {
                override fun pulse(): Boolean {
                    val stone = Poh.state(h).games["stone"] as? GamesRoom.Stone ?: return true
                    if (stone.npc !== n || !p.location.withinDistance(n.location, 1)) return true
                    if (GamesRoom.hitStone(p, h) < 0 || stone.hp <= 0) return true
                    delay = p.properties.attackSpeed
                    return false
                }
            })
            true
        }
        on(GamesRoom.BALANCES, IntType.SCENERY, "activate") { p, n -> house(p)?.let { GamesRoom.activateBalance(p, it, n as Scenery) }; true }
        on(GamesRoom.JESTER_BOX, IntType.SCENERY, "activate") { p, n -> house(p)?.let { GamesRoom.activateJester(p, it, n as Scenery) }; true }
        on(13404, IntType.SCENERY, "activate") { p, n -> house(p)?.let { GamesRoom.activateHangman(p, it, n as Scenery) }; true }
        on(GamesRoom.HANGMAN_NPCS, IntType.NPC, "guess-letter") { p, _ ->
            val h = house(p) ?: return@on true
            val word = (Poh.state(h).games["hangman"] as? GamesRoom.Hangman)?.let { GamesRoom.shown(it) } ?: return@on true
            sendInputDialogue(p, false, "Guess a letter (or up to five): $word") { v -> GamesRoom.guess(p, h, v.toString().trim()) }
            true
        }
        on(GamesRoom.HANGMAN_NPCS + GamesRoom.BALANCE_NPCS + intArrayOf(GamesRoom.JESTER_NPC), IntType.NPC, "banish") { p, n ->
            house(p)?.let { GamesRoom.banish(it, n) }
            true
        }
        on(GamesRoom.HANGMAN_RESET, IntType.NPC, "reset") { p, _ -> house(p)?.let { GamesRoom.resetHangman(it) }; true }
        on(GamesRoom.FAIRY_HOUSE, IntType.SCENERY, "activate") { p, n ->
            val h = house(p) ?: return@on true
            if (GamesRoom.activateHunt(p, h, n as Scenery) == null) sendMessage(p, "The fairy can't find anywhere to hide.")
            true
        }
        on(GamesRoom.TREASURE_STONE, IntType.ITEM, "feel") { p, _ ->
            val h = Poh.houseAt(p)
            if (h == null) sendMessage(p, "The stone is cold and lifeless.") else GamesRoom.feel(p, h)
            true
        }
        for (game in GamesRoom.RangeGame.values()) {
            on(game.ids, IntType.SCENERY, if (game == GamesRoom.RangeGame.HOOP) "hoop" else if (game == GamesRoom.RangeGame.DARTS) "throw-at" else "shoot-at") { p, n ->
                house(p)?.let { GamesRoom.play(p, it, n as Scenery) }
                true
            }
        }
    }

    override fun defineDestinationOverrides() {
        // the ranging games are played from the oche, a few tiles back from the furniture
        for (game in GamesRoom.RangeGame.values()) {
            setDest(IntType.SCENERY, game.ids, "hoop", "throw-at", "shoot-at") { _, node -> GamesRoom.oche(node as Scenery, game.distance) }
        }
    }
}

/** Elemental spells cast on the elemental balance (PacketProcessor skips the combat cast for it). */
class ElementalBalanceSpells : SpellListener("modern") {
    override fun defineListeners() {
        for (button in GamesRoom.SPELLS.keys) {
            onCast(button, NPC, *GamesRoom.BALANCE_NPCS) { player, node ->
                val house = Poh.houseAt(player) ?: return@onCast
                val npc = node as NPC
                if (player.getAttribute("magic:delay", -1) > GameWorld.ticks) return@onCast
                val spell = SpellBookManager.SpellBook.MODERN.getSpell(button) as? CombatSpell ?: return@onCast
                requires(player, spell.level, spell.castRunes)
                removeRunes(player)
                player.faceLocation(npc.location)
                spell.visualize(player, npc)
                addXP(player, spell.experience)
                player.setAttribute("magic:delay", GameWorld.ticks + 5)
                val travel = 1 + player.location.getDistance(npc.location).toInt() / 3
                GameWorld.Pulser.submit(object : Pulse(travel) {
                    override fun pulse(): Boolean {
                        if (!npc.isActive) return true
                        spell.visualizeImpact(player, npc, BattleState(player, npc).apply { estimatedHit = 0 })
                        GamesRoom.push(player, house, button)
                        return true
                    }
                })
            }
        }
    }
}
