package platform.agent

import content.data.Quests
import core.ServerConstants
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.skill.Skills
import core.game.node.item.Item
import core.api.getAttribute
import core.game.system.config.ServerConfigParser
import core.game.world.GameWorld
import core.game.world.map.Location
import platform.accounts.WorldGroups
import java.io.File

/**
 * Test-world fixtures (world.fixtures = true in the world's config): put an agent's player in a known state for a test
 * or a guide's verification, through the engine's own setters (Skills.setStaticLevel, the containers,
 * QuestRepository.setStageNonmonotonic, varps), with no relog; and save or restore a player's whole save under a name
 * (data/academy/states/<name>.json). Never on a world of the public worlds' account group, whatever its config says (rule M6).
 */
object Fixtures {
    /** The account group real characters live in: Express's, which Normal, Quest and Beta share (deploy/config.py names each
     * world's group after the world unless the config gives it another; a world sharing it can't have fixtures either). */
    const val PROD_GROUP = "express"

    /** Fixtures need the world's own config key and a world that shares no accounts with prod. */
    fun allowed(configured: Boolean, group: String): Boolean = configured && group != PROD_GROUP

    val enabled: Boolean get() = allowed(ServerConfigParser.tomlData?.getBoolean("world.fixtures") == true,
        WorldGroups.groupOf(WorldGroups.rows(), GameWorld.settings?.worldId ?: -1))

    fun check() { if (!enabled) throw ToolError("fixtures are off on this world (world.fixtures in its config; never on the public worlds' account group)") }

    /** A world with world.rl_arena kits the RL arena's own duel characters, and nothing else (platform.rl.Env checks
     *  the names, the accounts and the task before it asks). */
    val arena: Boolean get() = ServerConfigParser.tomlData?.getBoolean("world.rl_arena") == true

    private fun items(spec: Any?): List<Item> = (spec as? List<*>).orEmpty().map { e ->
        val m = e as? Map<*, *> ?: mapOf("item" to e)
        // {item: name} or {id: number}
        val id = (m["id"] as? Number)?.toInt() ?: Economy.itemId(m["item"]?.toString() ?: throw ToolError("an item needs item (its name) or id"))
        Item(id, (m["count"] as? Number)?.toInt() ?: 1)
    }.flatMap { if (it.definition.isStackable || it.amount <= 1) listOf(it) else List(it.amount) { _ -> Item(it.id, 1) } } // unstackables one a slot

    /** Applies a setup on the game thread; returns what changed. */
    fun setup(p: Player, s: Map<String, Any?>, arenaCharacter: Boolean = false, seat: Boolean = false, kit: Boolean = false, test: Boolean = false, member: Boolean = false): List<String> {
        // Off a fixtures world, two narrow exceptions: on a world with world.rl_arena the RL arena's own characters, and
        // there or on a world with world.ladder [seat]: a person who chose to fight the arena's champion in its task's kit
        // or a Ladder match's side, whose own state platform.rl.Seat.take has kept (a saved attribute) and puts back when
        // the duel ends. No other caller passes seat, and it holds only for a player Seat has seated. A third on the Questing world: [kit], a
        // quest speedrun's start state, for the player content.minigame.questing.Questing is setting up and no other.
        // A fourth on Beta: [test], a manual test's setup, for the player platform.beta.Beta is setting up (its Beta
        // character, kept whole first and put back after: rule M6's exception). A fifth on any world:
        // [member], a Group Finder RL member, the world's own character content.system.groupfinder.RlMembers runs.
        val questKit = kit && content.minigame.questing.Questing.on && content.minigame.questing.Questing.kitting === p
        val betaTest = test && platform.beta.Beta.on && platform.beta.Beta.staging === p
        val groupMember = member && content.system.groupfinder.RlMembers.runs.values.any { it.player === p }
        // can't die for the test's length (a boss fight to watch, not to win); Beta keeps the flag in
        // its Run, so it ends with the test or a logout, and no other world's setup takes it
        if (s["invulnerable"] == true && !betaTest) throw ToolError("invulnerable is for a Beta test's setup only")
        if (!questKit && !betaTest && !groupMember && !(arena && arenaCharacter) && !((arena || platform.live.Ladder.on) && seat && platform.rl.Seat.seated(p))) check()
        platform.live.EconomyWatch.look(p) // what it brings is marked as a tool's on the staff's Economy tab
        val done = ArrayList<String>()
        if (s["invulnerable"] == true) done.add("invulnerable for the test")
        (s["stats"] as? Map<*, *>)?.forEach { (k, v) ->
            val i = Skills.SKILL_NAME.indexOfFirst { it.equals(k.toString(), true) }
            if (i < 0) throw ToolError("no skill \"$k\"")
            p.skills.setStaticLevel(i, (v as Number).toInt())
            if (i == Skills.HITPOINTS) p.skills.lifepoints = p.skills.maximumLifepoints
            done.add("$k ${v}")
        }
        if (s.containsKey("stats")) p.skills.updateCombatLevel() // what a quest's start reads (Smoking Kills wants 85)
        if (s.containsKey("inventory")) { p.inventory.clear(); items(s["inventory"]).forEach { p.inventory.add(it) }; done.add("inventory") }
        if (s.containsKey("bank")) { p.bank.clear(); items(s["bank"]).forEach { p.bank.add(it) }; done.add("bank") }
        (s["quests"] as? Map<*, *>)?.forEach { (k, v) ->
            if (k.toString().replace("'", "").equals("Alfred Grimhands Barcrawl", true)) {
                // a miniquest outside the quest list: BarcrawlManager's ten bars and its started flag (the Barbarian
                // Outpost gates check finished and not started); 100 finishes it, anything else clears it
                val bc = content.area.barcrawl.BarcrawlManager.getInstance(p)
                val finished = (v as Number).toInt() >= 100
                for (i in bc.bars.indices) bc.bars[i] = finished
                bc.setStarted(false)
                done.add("Alfred Grimhand's Barcrawl ${if (finished) "finished" else "not started"}")
                return@forEach
            }
            if (k.toString().equals("Enter the Abyss", true)) {
                // the other miniquest a quest needs (Devious Minds): the Zamorak mage's stage, 4 once done (Errands)
                val finished = (v as Number).toInt() >= 100
                core.api.setVarp(p, platform.scaling.Errands.ABYSS_VARP, if (finished) 4 else 0, true)
                done.add("Enter the Abyss ${if (finished) "finished" else "not started"}")
                return@forEach
            }
            val q = Quests.values().firstOrNull { it.questName.equals(k.toString(), true) || it.name.equals(k.toString(), true) } ?: throw ToolError("no quest \"$k\"")
            val quest = p.questRepository.getQuest(q) ?: throw ToolError("${q.questName} isn't implemented in this world, so it has no stage to set")
            p.questRepository.setStageNonmonotonic(quest, (v as Number).toInt())
            quest.updateVarps(p) // the varbits the quest shows its stage with (which NPCs and objects stand where), as a login does
            done.add("${q.questName} stage $v")
        }
        // the points the stages give: an item or place that needs a quest done counts its points too (ContentAPI.hasRequirement):
        // without them Troll Stronghold's climbing boots are refused with Death Plateau done
        if (s.containsKey("quests")) p.questRepository.syncPoints()
        (s["varps"] as? Map<*, *>)?.forEach { (k, v) -> core.api.setVarp(p, k.toString().toInt(), (v as Number).toInt(), true); done.add("varp $k=$v") }
        // a whole number as JSON gives it (a Long) is kept as an Int where it fits: the content reads attributes as Ints
        (s["attributes"] as? Map<*, *>)?.forEach { (k, v) ->
            p.setAttribute(k.toString(), if (v is Long && v in Int.MIN_VALUE..Int.MAX_VALUE) v.toInt() else v); done.add("attribute $k")
        }
        // worn as a player wears it (after the stats and quests above): through the equip handler, so quest and skill
        // requirements apply and the weapon's attack styles are set; what can't be worn stays in the inventory
        if (s.containsKey("equipment")) {
            p.equipment.clear()
            for (it in items(s["equipment"])) {
                if (!p.inventory.add(it)) throw ToolError("no inventory room to wear ${it.name} from")
                val slot = p.inventory.getSlot(it)
                p.inventory[slot]?.let { held -> core.game.global.action.EquipHandler().handleEquip(p, held) }
            }
            done.add("equipment")
        }
        // placed straight into its slot, whatever its requirements (a quest's reward worn before the quest is staged)
        if (s.containsKey("worn")) {
            for (it in items(s["worn"])) {
                val slot = it.definition.getConfiguration(core.game.system.config.ItemConfigParser.EQUIP_SLOT, -1)
                if (slot < 0) throw ToolError("${it.name} is not worn in any slot")
                p.equipment.replace(it, slot)
            }
            done.add("worn")
        }
        // a pet at the player's heels (a kitten for the cat quests): by its item, which stays where it is
        if (s.containsKey("pet")) {
            if (p.familiarManager.hasFamiliar()) p.familiarManager.dismiss()
            s["pet"]?.toString()?.takeIf { it.isNotEmpty() && !it.equals("none", true) }?.let { name ->
                val pet = Item(Economy.itemId(name))
                p.familiarManager.summon(pet, true, false)
                if (!p.familiarManager.hasFamiliar()) throw ToolError("$name is not a pet that follows (or followers are not allowed here)")
                done.add("pet ${pet.name}")
            } ?: done.add("no pet")
        }
        // a bank PIN in force (four digits), or none: the bank asks for it before it opens
        if (s.containsKey("bankPin")) {
            val pin = s["bankPin"]?.toString()?.takeIf { it.isNotEmpty() && !it.equals("none", true) }
            if (pin != null && !Regex("\\d{4}").matches(pin)) throw ToolError("a bank PIN is four digits")
            val m = p.bankPinManager
            m.setPin(pin)
            m.setStatus(if (pin != null) core.game.node.entity.player.link.BankPinManager.PinStatus.ACTIVE else core.game.node.entity.player.link.BankPinManager.PinStatus.NO_PIN)
            m.setUnlocked(false)
            done.add(if (pin != null) "bank PIN set" else "no bank PIN")
        }
        // a house at Rimmington as the estate agent sells it (a garden), with the named rooms in a row east of it
        (s["house"] as? List<*>)?.let { rooms ->
            val h = p.houseManager
            h.createNewHouseAt(content.skill.construction.HouseLocation.RIMMINGTON)
            for ((i, r) in rooms.withIndex()) {
                if (i >= 3) throw ToolError("a fixture house takes up to three rooms beside its garden")
                val props = content.skill.construction.RoomProperties.values().firstOrNull { it.name.replace("_", " ").equals(r.toString().replace("_", " "), true) }
                    ?: throw ToolError("no room \"$r\"; rooms: ${content.skill.construction.RoomProperties.values().filter { !it.name.startsWith("ROOF") }.joinToString { it.name.lowercase().replace("_", " ") }}")
                val room = content.skill.construction.Room.create(p, props)
                content.skill.construction.BuildingUtils.buildRoom(p, room, 0, 5 + i, 3, room.exits, false)
            }
            done.add("house at Rimmington: garden${rooms.joinToString("") { ", $it" }}")
        }
        s["randomEvent"]?.toString()?.takeIf { it.equals("none", true) }?.let {
            RandomEvent.end(p)
            done.add("random event ended")
        }
        s["randomEvent"]?.toString()?.takeIf { !it.equals("none", true) }?.let { want ->
            // as ::revent does (AntiMacro.forceEvent): the event starts at the player's next AntiMacro tick
            val ev = content.event.random.RandomEvents.values().firstOrNull { it.name.replace("_", " ").equals(want.replace("_", " "), true) }
                ?: throw ToolError("no random event \"$want\"; events: ${content.event.random.RandomEvents.values().joinToString { it.name.lowercase() }}")
            core.game.system.timer.impl.AntiMacro.forceEvent(p, ev)
            done.add("random event ${ev.name.lowercase()}")
        }
        // the points and energies a fight or a prayer check starts from (after stats, which refill them)
        (s["hitpoints"] as? Number)?.let { p.skills.lifepoints = it.toInt().coerceIn(1, p.skills.maximumLifepoints); done.add("hitpoints ${p.skills.lifepoints}") }
        (s["prayerPoints"] as? Number)?.let { p.skills.prayerPoints = it.toDouble().coerceIn(0.0, p.skills.getStaticLevel(Skills.PRAYER).toDouble()); done.add("prayer points ${it.toInt()}") }
        (s["runEnergy"] as? Number)?.let { p.settings.runEnergy = it.toDouble().coerceIn(0.0, 100.0); done.add("run energy ${it.toInt()}") }
        (s["specialEnergy"] as? Number)?.let { p.settings.specialEnergy = it.toInt().coerceIn(0, 100); done.add("special energy ${it.toInt()}") }
        (s["slayerPoints"] as? Number)?.let {
            // the player's own manager (its login puts one in place; one that never logged in gets it here, as the login does)
            if (p.getAttribute<Any?>("slayer-manager", null) == null) content.skill.slayer.SlayerManager().login(p)
            content.skill.slayer.SlayerManager.getInstance(p).flags.setPoints(it.toInt().coerceAtLeast(0)); done.add("slayer points ${it.toInt()}")
        }
        s["slayerTask"]?.toString()?.let { want ->
            // a task as a master gives it (its name as Tasks has it, any case, spaces for underscores), 50 to kill
            if (p.getAttribute<Any?>("slayer-manager", null) == null) content.skill.slayer.SlayerManager().login(p)
            val task = content.skill.slayer.Tasks.values().firstOrNull { it.name.replace("_", " ").equals(want.replace("_", " "), true) }
                ?: throw ToolError("no Slayer task \"$want\"")
            val flags = content.skill.slayer.SlayerManager.getInstance(p).flags
            flags.setTask(task); flags.setTaskAmount(50); done.add("slayer task ${task.name.lowercase()}")
        }
        val skilling = content.skill.SkillingTasks.of(p)
        (s["skillingPoints"] as? Number)?.let { skilling.points = it.toInt().coerceAtLeast(0); done.add("skilling points ${skilling.points}") }
        // a task as the Skilling master gives it, by its name ("golden warblers"), or with its count before it ("21 golden warblers")
        s["skillingTask"]?.toString()?.let { want ->
            val count = want.trim().substringBefore(' ').toIntOrNull()
            val name = if (count == null) want.trim() else want.trim().substringAfter(' ')
            val target = content.skill.Target.values().firstOrNull { it.noun.equals(name, true) || it.name.replace("_", " ").equals(name, true) }
                ?: throw ToolError("no skilling task \"$name\"; tasks: ${content.skill.Target.values().joinToString { it.noun }}")
            content.skill.SkillingTasks.assign(p, target)
            if (count != null) { skilling.amount = count; skilling.assigned = count }
            done.add("skilling task ${skilling.amount} ${target.noun}")
        }
        (s["unlocks"] as? List<*>)?.forEach { done.add("unlocked ${RewardWindows.give(p, it.toString())}") }
        content.skill.SkillingTaskVarps.send(p)
        s["spellbook"]?.toString()?.let { want ->
            val book = core.game.node.entity.player.link.SpellBookManager.SpellBook.values().firstOrNull { it.name.equals(want, true) } ?: throw ToolError("no spellbook \"$want\"; spellbooks: modern, ancient, lunar")
            p.spellBookManager.setSpellBook(book)
            p.spellBookManager.update(p)
            done.add("spellbook ${book.name.lowercase()}")
        }
        s["prayerBook"]?.toString()?.let { want ->
            val curses = when (want.lowercase()) { "curses" -> true; "standard" -> false; else -> throw ToolError("no prayer book \"$want\"; prayer books: standard, curses") }
            if (content.skill.prayer.AncientCurses.isCursing(p) != curses) content.skill.prayer.AncientCurses.setBook(p, curses)
            done.add("prayer book ${want.lowercase()}")
        }
        // the staff worn autocasts a spell of the book (its id there), as the staff's spell screen selects it (a barrage kit)
        (s["autocast"] as? Number)?.toInt()?.let { id ->
            val wi = p.getExtension<core.game.node.entity.combat.equipment.WeaponInterface>(core.game.node.entity.combat.equipment.WeaponInterface::class.java)
            val button = wi?.getAutospellId(id) ?: -1
            if (button < 0 || !wi!!.canAutocast(false)) throw ToolError("no staff worn that autocasts spell $id of this book")
            wi.selectAutoSpell(button, true, false)
            done.add("autocast spell $id")
        }
        val x = (s["x"] as? Number)?.toInt(); val y = (s["y"] as? Number)?.toInt()
        if (x != null && y != null) { p.properties.teleportLocation = Location.create(x, y, (s["z"] as? Number)?.toInt() ?: 0); done.add("at $x,$y") }
        // a boss staged in a named kit: {wave, kit} in the Fight Cave, {kit} at the Corporeal Beast (BossStage)
        (s["fightCaves"] as? Map<*, *>)?.let { done.addAll(BossStage.fightCaves(p, it)) }
        (s["corp"] as? Map<*, *>)?.let { done.addAll(BossStage.corp(p, it)) }
        (s["inferno"] as? Map<*, *>)?.let { done.addAll(BossStage.inferno(p, it)) }
        (s["kbd"] as? Map<*, *>)?.let { done.addAll(BossStage.lair(p, BossStage.KBD, it)) }
        (s["dagannothKings"] as? Map<*, *>)?.let { done.addAll(BossStage.lair(p, BossStage.DKS, it)) }
        (s["kalphiteQueen"] as? Map<*, *>)?.let { done.addAll(BossStage.lair(p, BossStage.KQ, it)) }
        (s["chaosElemental"] as? Map<*, *>)?.let { done.addAll(BossStage.lair(p, BossStage.CHAOS, it)) }
        (s["theatre"] as? Map<*, *>)?.let { done.addAll(BossStage.theatre(p, it)) }
        // a fresh Dungeoneering floor of a chosen floor, boss, size and complexity, every room open unless open is false
        // or, with join, the floor another player is on, as a second member of its party
        (s["dungeon"] as? Map<*, *>)?.let { m ->
            val join = m["join"]?.toString()
            if (join != null) done.add(try { content.minigame.dungeoneering.DungeonFixture.join(p, core.game.world.repository.Repository.getPlayerByName(join)) }
                catch (e: IllegalArgumentException) { throw ToolError(e.message ?: "bad dungeon") })
            else {
                val floor = (m["floor"] as? Number)?.toInt() ?: throw ToolError("dungeon needs floor (1-60)")
                done.add(try {
                    content.minigame.dungeoneering.DungeonFixture.stage(p, floor, m["boss"]?.toString(), m["size"]?.toString(),
                        (m["complexity"] as? Number)?.toInt(), m["open"] != false, m["open"] != false && m["solve"] != false)
                } catch (e: IllegalArgumentException) { throw ToolError(e.message ?: "bad dungeon") })
            }
        }
        p.settings.updateWeight() // the containers above were filled without the client's clicks
        p.questRepository.syncPoints() // quest stages set out of order leave the points as they were
        p.questRepository.syncronizeTab(p)
        platform.live.EconomyWatch.look(p, given = true)
        return done
    }

    /** After a setup has settled: what of its equipment is not worn (the equip takes a tick; its requirements may be unmet). */
    fun unworn(p: Player, spec: Any?): List<String> = items(spec).filter { !p.equipment.containsItem(it) }.map { "${it.name} not worn: its requirements are unmet (left in the inventory)" }

    private fun stateFile(name: String): File {
        if (!Regex("[a-z0-9_-]{1,40}").matches(name)) throw ToolError("a state name is 1-40 of a-z 0-9 _ -")
        return File(ServerConstants.DATA_PATH, "academy/states/$name.json")
    }
    private fun saveFile(p: String) = File("${ServerConstants.PLAYER_SAVE_PATH}$p.json")

    /** Writes the player's save now and copies it as state [name]. */
    fun save(p: Player, name: String): String {
        check()
        PlayerSaver(p).save()
        val to = stateFile(name)
        to.parentFile.mkdirs()
        saveFile(p.name).copyTo(to, overwrite = true)
        return to.name
    }

    /** Puts state [name] in place of [player]'s save; the caller has logged the player out and logs it in after. */
    fun install(player: String, name: String) {
        check()
        val from = stateFile(name)
        if (!from.exists()) throw ToolError("no state \"$name\"")
        from.copyTo(saveFile(player), overwrite = true)
    }

    fun list(): List<String> = File(ServerConstants.DATA_PATH, "academy/states").listFiles()?.map { it.nameWithoutExtension }?.sorted().orEmpty()

    /** A player's draft guides (quest_helper reads a draft before the wiki's page): the slugs on file. */
    fun guideDrafts(player: String): List<String> = QuestHelper.draftDir(player).listFiles()?.filter { it.extension == "json" }?.map { it.nameWithoutExtension }?.sorted().orEmpty()

    /** Writes [guide] (a guide's JSON, as an object or its text) as [player]'s draft for [quest], or removes the draft when null; returns the slug. */
    fun guideDraft(player: String, quest: String, guide: Any?): String {
        check()
        val slug = QuestHelper.named(quest).second
        if (slug.isEmpty()) throw ToolError("quest names the guide: a quest's or an activity's name")
        val f = QuestHelper.draftFile(player, slug)
        if (guide == null) { f.delete(); return slug }
        val parsed = if (guide is String) try { org.json.simple.parser.JSONParser().parse(guide) } catch (e: org.json.simple.parser.ParseException) { throw ToolError("the guide is not JSON: $e") } else guide
        if ((parsed as? Map<*, *>)?.get("steps") !is List<*>) throw ToolError("a guide is a JSON object with a steps list (wiki/GUIDES.md)")
        f.parentFile.mkdirs()
        f.writeText(org.json.simple.JSONValue.toJSONString(parsed))
        return slug
    }
}
