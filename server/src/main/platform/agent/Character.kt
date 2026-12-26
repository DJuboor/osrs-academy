package platform.agent

import content.skill.summoning.BurdenBeast
import content.minigame.duel.DuelSession
import core.game.container.Container
import core.game.node.entity.combat.DeathTask
import core.game.node.entity.player.Player
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.entity.player.link.diary.AchievementDiary
import core.game.node.entity.player.link.diary.DiaryType
import core.game.node.entity.player.link.emote.Emotes
import core.game.node.entity.player.link.prayer.PrayerType
import core.game.node.entity.player.link.request.trade.TradeModule
import core.game.node.entity.skill.Skills
import core.game.world.repository.Repository

/**
 * The parts of a character a client shows outside the world view: prayers, special attack, worn items and their
 * bonuses, effects, the fight it is in, its familiar, the hint arrow; and the screens two players share (trade, duel).
 * All read from the Player on the game thread.
 */
object Character {
    val SLOTS = mapOf(0 to "head", 1 to "cape", 2 to "amulet", 3 to "weapon", 4 to "body", 5 to "shield", 7 to "legs", 9 to "hands", 10 to "feet", 12 to "ring", 13 to "ammo")
    private val BONUSES = listOf("attackStab", "attackSlash", "attackCrush", "attackMagic", "attackRanged", "defenceStab", "defenceSlash", "defenceCrush", "defenceMagic",
        "defenceRanged", "defenceSummoning", "strength", "prayer", "magicDamage", "rangedStrength")

    fun name(t: PrayerType) = t.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }
    fun name(e: Emotes) = e.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }

    /** A container's items with their slot; [options] adds each item's own options (the backpack's right-click list). */
    fun slots(c: Container, options: Boolean = false, named: Boolean = false): List<Map<String, Any?>> = (0 until c.capacity()).mapNotNull { slot ->
        val it = c[slot] ?: return@mapNotNull null
        linkedMapOf<String, Any?>("name" to it.name, "id" to it.id, "count" to it.amount, "slot" to slot).also { row ->
            // a banknote's name is its item's: say so (a resident smithed 47 times with noted bars, "the anvils are broken")
            if (!it.definition.isUnnoted) row["noted"] = true
            if (named) row["where"] = SLOTS[slot]
            // worn, its own options (content.item.ItemOps.WORN), which inventory_option clicks by name
            if (named) content.item.ItemOps.options(it.id, content.item.ItemOps.WORN).map(content.item.ItemOps::name).takeIf { o -> o.isNotEmpty() }?.let { o -> row["options"] = o }
            if (options) row["options"] = it.interaction?.options?.filterNotNull()?.map { o -> o.name }?.filter { o -> o.isNotEmpty() && o != "null" }
        }
    }

    /** observe's character block: only what is set is listed, so an idle character's stays short. [a] is null for a
     *  player no agent plays (a bug report's). */
    fun state(a: Agent?, p: Player): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        out["prayer"] = mapOf("points" to p.skills.prayerPoints.toInt(), "active" to p.prayer.active.map(::name), "quick" to content.skill.prayer.QuickPrayers.selected(p).map(::name))
        out["special"] = mapOf("energy" to p.settings.specialEnergy, "on" to p.settings.isSpecialToggled)
        out["bonuses"] = BONUSES.withIndex().associate { (i, n) -> n to p.properties.bonuses.getOrElse(i) { 0 } }.filterValues { it != 0 }
        out["spellbook"] = SpellBookManager.SpellBook.forInterface(p.spellBookManager.spellBook)?.name?.lowercase()
        // the carried rune pouch's runes, which spells draw on as on the inventory's (content.skill.slayer.RunePouchSpells)
        if (p.inventory.containsAtLeastOneItem(content.skill.slayer.RewardItems.POUCHES)) Economy.runePouch(p)?.let { out["runePouch"] = it }
        p.properties.autocastSpell?.let { s -> out["autocast"] = Spells.names(p.spellBookManager.spellBook).entries.firstOrNull { it.value == s.spellId }?.key ?: "spell ${s.spellId}" }

        if (core.api.hasSlayerTask(p)) out["slayer"] = content.skill.slayer.SlayerManager.getInstance(p).let { s ->
            mapOf("task" to s.taskName, "left" to s.amount, "master" to s.master?.let { m -> core.cache.def.impl.NPCDefinition.forId(m.npc).name })
        }
        val skilling = content.skill.SkillingTasks.of(p)
        skilling.active?.let { t -> out["skilling"] = linkedMapOf<String, Any?>("task" to t.describe(maxOf(skilling.assigned, skilling.amount)), "left" to skilling.amount).also {
            if (skilling.assigned > 0) it["done"] = skilling.assigned - skilling.amount
        } }
        // the masters' points, and what they have bought
        val slayerPoints = content.skill.slayer.Points.SLAYER.balance(p)
        if (slayerPoints + skilling.points > 0) out["points"] = mapOf("slayer" to slayerPoints, "skilling" to skilling.points)
        RewardWindows.unlocked(p).takeIf { it.isNotEmpty() }?.let { out["unlocks"] = it }

        val effects = LinkedHashMap<String, Any?>()
        if (core.api.isPoisoned(p)) effects["poisoned"] = true
        if (core.api.hasTimerActive(p, "disease")) effects["diseased"] = true
        if (core.api.hasTimerActive(p, "teleblock")) effects["teleblocked"] = true
        if (p.skullManager.isSkulled) effects["skulled"] = true
        if (p.skullManager.isWilderness) effects["wildernessLevel"] = p.skullManager.level
        if (p.properties.isMultiZone) effects["multiCombat"] = true
        if (DeathTask.isDead(p)) effects["dead"] = true
        if (a != null && a.session.minimap != 0) effects["minimapHidden"] = true
        // a potion's boost or a drain: the difference from the real level (Hitpoints and Prayer are points, shown elsewhere)
        val boosts = Skills.SKILL_NAME.indices.filter { it != Skills.HITPOINTS && it != Skills.PRAYER && p.skills.getLevel(it) != p.skills.getStaticLevel(it) }
            .associate { Skills.SKILL_NAME[it] to p.skills.getLevel(it) - p.skills.getStaticLevel(it) }
        if (boosts.isNotEmpty()) effects["boosts"] = boosts
        effects["weight"] = p.settings.weight.toInt()
        effects["autoRetaliate"] = p.properties.isRetaliating
        out["effects"] = effects

        val victim = p.properties.combatPulse.getVictim()?.takeIf { p.properties.combatPulse.isAttacking }
        val attacker = p.getAttribute<core.game.node.entity.Entity?>("combat-attacker", null)?.takeIf { it.isActive && it.properties.combatPulse.getVictim() === p }
        if (victim != null || attacker != null) out["combat"] = LinkedHashMap<String, Any?>().also { c ->
            if (victim != null) c["target"] = mapOf("name" to victim.name, "index" to victim.index, "hp" to victim.skills.lifepoints, "maxHp" to victim.skills.maximumLifepoints)
            if (attacker != null) c["attackedBy"] = mapOf("name" to attacker.name, "index" to attacker.index, "hp" to attacker.skills.lifepoints)
        }
        p.familiarManager.familiar?.let { f ->
            out["familiar"] = LinkedHashMap<String, Any?>().also { m ->
                m["name"] = f.name; m["ticksLeft"] = f.ticks; m["specialPoints"] = f.specialPoints
                m["x"] = f.location.x; m["y"] = f.location.y
                if (f is BurdenBeast) m["carries"] = slots(f.container)
            }
        }
        (0 until core.game.node.entity.player.link.HintIconManager.MAXIMUM_SIZE).mapNotNull { p.hintIconManager.getIcon(it) }.firstOrNull()?.let { h ->
            val on = when (h.targetType) { 1 -> Repository.npcs[h.index]; 10 -> Repository.players[h.index]; else -> null }
            val at = on?.location ?: h.location
            out["hintArrow"] = listOfNotNull(on?.let { "on" to ((it as? core.game.node.entity.player.Player)?.username ?: it.name) }, at?.let { "x" to it.x }, at?.let { "y" to it.y }, at?.let { "z" to it.z }).toMap()
        }
        // the house's town and the pieces that make it a teleport hub; travel_to starts trips with their teleports
        if (p.houseManager.hasHouse()) out["house"] = mapOf("town" to p.houseManager.location.getName(), "utility" to platform.agent.nav.Teleports.utility(p))
        // a Dungeoneering floor: what its map shows a player (the map is drawn in sprites, so an agent reads it here)
        content.minigame.dungeoneering.Dungeon.of(p)?.let { out["dungeon"] = content.minigame.dungeoneering.DungeonMapView.read(it, p) }
        // Castle Wars: what its overlay shows a player (the client's scripts draw it from varps, so its text reads "%1")
        val cw = content.minigame.castlewars.CastleWarsGame
        (cw.teamOf(p) ?: cw.waitingTeamOf(p))?.let { side ->
            out["castleWars"] = linkedMapOf("side" to side.teamName, "playing" to (cw.teamOf(p) != null),
                "score" to cw.score.mapKeys { it.key.teamName }, "standards" to cw.flagState.entries.associate { (t, s) -> t.teamName to s.name.lowercase() },
                // in a game, its minutes left; in a waiting room, the countdown runs only while both rooms hold someone
                (if (cw.teamOf(p) != null) "minutesLeft" else "startsIn") to when {
                    cw.teamOf(p) != null || cw.waiting.values.all { it.isNotEmpty() } -> "${(cw.ticksLeft + core.tools.ticksPerMinute - 1) / core.tools.ticksPerMinute} min"
                    else -> "when the other side's room has someone in it"
                })
        }
        return out
    }

    /** The prayer book: each prayer with its level, whether the character may use it, and whether it is on. */
    fun prayers(p: Player): Map<String, Any?> = mapOf("points" to p.skills.prayerPoints.toInt(), "active" to p.prayer.active.map(::name),
        "quick" to content.skill.prayer.QuickPrayers.selected(p).map(::name),
        "prayers" to PrayerType.values().map { mapOf("name" to name(it), "level" to it.level, "usable" to usable(p, it), "on" to p.prayer.get(it)) })

    /** PrayerType.permitted without its messages: the levels, the open book, and what unlocks it. */
    private fun usable(p: Player, it: PrayerType): Boolean {
        if (p.skills.getStaticLevel(Skills.PRAYER) < it.level || it.isCurse != content.skill.prayer.AncientCurses.isCursing(p)) return false
        return it.isCurse || p.skills.getStaticLevel(Skills.DEFENCE) >= it.defenceReq && when {
            it == PrayerType.RIGOR || it == PrayerType.AUGURY -> content.skill.prayer.ScrollPrayers.unlocked(p, it)
            it.defenceReq == 65 || it.defenceReq == 70 -> content.quest.kingsransom.KnightWaves.prayersUnlocked(p, false)
            else -> true
        }
    }

    fun prayer(name: String): PrayerType = PrayerType.values().firstOrNull { name(it).equals(name.trim(), true) }
        ?: PrayerType.values().firstOrNull { name(it).contains(name.trim(), true) }
        ?: throw ToolError("no prayer \"$name\"; prayers: ${PrayerType.values().joinToString { name(it) }}")

    fun emote(name: String): Emotes = Emotes.values().firstOrNull { name(it).equals(name.trim(), true) }
        ?: throw ToolError("no emote \"$name\"; emotes: ${Emotes.values().joinToString { name(it) }}")

    // ---- trade and duel: the screen both players share ----

    /** The open trade as this player sees it: both offers, who has accepted, and which of the two screens it is on. */
    fun trade(p: Player): Map<String, Any?> {
        val mine = TradeModule.getExtension(p) ?: return mapOf("open" to false)
        val other = mine.target ?: return mapOf("open" to false)
        val theirs = TradeModule.getExtension(other)
        return linkedMapOf("open" to true, "screen" to (if (mine.stage == 0) "offer" else "confirm"), "partner" to other.username,
            "offer" to (mine.container?.let { slots(it) } ?: emptyList()), "theirOffer" to (theirs?.container?.let { slots(it) } ?: emptyList()),
            "accepted" to mine.isAccepted, "theyAccepted" to (theirs?.isAccepted == true), "changed" to mine.isModified,
            "theirFreeSlots" to other.inventory.freeSlots())
    }

    /** The open duel set-up as this player sees it: the rules, both stakes, and who has accepted. */
    fun duel(p: Player): Map<String, Any?> {
        val d = p.getExtension<DuelSession>(DuelSession::class.java) ?: return mapOf("open" to false)
        val other = d.getOpposite(p)
        val state = d.acceptState
        return linkedMapOf("open" to true, "opponent" to other.username, "staked" to d.isStaked,
            "screen" to (if (d.fightState > 0) "fighting" else if (state < 3) "rules" else "confirm"),
            "rules" to d.rules.filterNotNull().map { it.name.lowercase().replace('_', ' ') },
            "stake" to (d.getContainer(p)?.let { slots(it) } ?: emptyList()), "theirStake" to (d.getOppositeContainer(p)?.let { slots(it) } ?: emptyList()),
            "accepted" to p.getAttribute("duel:accepted", false), "theyAccepted" to other.getAttribute("duel:accepted", false))
    }

    // ---- diaries, friends, clan ----

    /** Every diary's progress by tier, or with [which] one diary's tasks. */
    fun diary(p: Player, which: String?): Map<String, Any?> {
        fun tiers(type: DiaryType, d: AchievementDiary) = type.levelNames.indices.map { level ->
            val tasks = type.getAchievements(level)
            linkedMapOf<String, Any?>("tier" to type.levelNames[level], "done" to tasks.indices.count { d.isComplete(level, it) }, "of" to tasks.size,
                "rewarded" to d.isLevelRewarded(level), "claimable" to content.diary.DiaryClaimDialogue.due(p, type, level))
        }
        val dg = content.minigame.dungeoneering.DaemonheimTasks
        fun daemonheim(tasks: Boolean) = mapOf("diary" to dg.NAME, "tiers" to dg.SETS.mapIndexed { set, name ->
            val of = content.minigame.dungeoneering.DaemonheimTasks.Task.values().filter { it.set == set }
            linkedMapOf<String, Any?>("tier" to name, "done" to of.count { dg.isDone(p, it) }, "of" to of.size, "rewarded" to (dg.aura(p) > set),
                "claimable" to (dg.claimable(p) == set)).also { row ->
                if (tasks) { row["claimFrom"] = "Thok"; row["reward"] = dg.rewards(set); row["tasks"] = of.map { mapOf("task" to "${it.title}: ${it.text}", "done" to dg.isDone(p, it)) } }
            }
        })
        if (which == null) return mapOf("diaries" to DiaryType.values().map { type -> mapOf("diary" to type.getName(), "tiers" to tiers(type, p.achievementDiaryManager.getDiary(type))) } + daemonheim(false))
        if (dg.NAME.startsWith(which.trim(), true)) return daemonheim(true)
        val type = DiaryType.values().firstOrNull { it.getName().equals(which.trim(), true) } ?: DiaryType.values().firstOrNull { it.getName().contains(which.trim(), true) }
            ?: throw ToolError("no diary \"$which\"; diaries: ${DiaryType.values().joinToString { it.getName() }}, ${dg.NAME}")
        val d = p.achievementDiaryManager.getDiary(type)
        return mapOf("diary" to type.getName(), "tiers" to tiers(type, d).mapIndexed { level, t ->
            t + mapOf("claimFrom" to content.diary.DiaryTasks.claimFrom(type, level), "tasks" to type.getAchievements(level).mapIndexed { i, text ->
                linkedMapOf<String, Any?>("task" to text.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim(), "done" to d.isComplete(level, i)).also { row ->
                    content.diary.DiaryTasks.needs(type, level, i).takeIf { it.isNotEmpty() && !d.isComplete(level, i) }?.let { row["needs"] = it }
                }
            })
        })
    }

    /** The friends and ignore lists, and the clan chat the player is in. */
    fun social(p: Player): Map<String, Any?> {
        val c = p.communication
        return linkedMapOf("friends" to c.contacts.map { (name, contact) -> mapOf("name" to name, "online" to (contact.worldId > 0 || Repository.getPlayerByName(name) != null)) },
            "ignored" to c.blocked.toList(),
            "clan" to c.clan?.let { clan -> mapOf("name" to clan.name, "owner" to clan.owner, "rank" to clan.getRank(p)?.name?.lowercase(), "members" to clan.players.map { it.name }.take(50)) })
    }

    /** What a player shows the people around it: its worn items, combat level, skull and overhead prayer. */
    fun look(o: Player): Map<String, Any?> = linkedMapOf("name" to o.username, "combatLevel" to o.properties.currentCombatLevel, "equipment" to slots(o.equipment, named = true),
        "skulled" to o.skullManager.isSkulled, "inCombat" to (o.inCombat() || o.properties.combatPulse.isAttacking),
        "overhead" to o.prayer.active.firstOrNull { it.name.startsWith("PROTECT_FROM") || it in setOf(PrayerType.RETRIBUTION, PrayerType.REDEMPTION, PrayerType.SMITE) }?.let(::name))
}
