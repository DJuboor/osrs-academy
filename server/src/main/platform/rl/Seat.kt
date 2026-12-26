package platform.rl

import content.boss.zulrah.ZulrahItems
import content.data.Quests
import content.skill.slayer.SlayerRewards
import content.skill.slayer.SlayerRewardsSave
import core.api.LoginListener
import core.game.node.entity.combat.equipment.WeaponInterface
import core.game.node.entity.combat.spell.CombatSpell
import core.game.node.entity.player.Player
import core.game.node.entity.player.info.login.PlayerSaver
import core.game.node.entity.player.link.SpellBookManager
import core.game.node.item.GroundItem
import core.game.node.item.GroundItemManager
import org.json.simple.JSONArray
import org.json.simple.JSONObject
import org.json.simple.JSONValue

/**
 * A person's seat in a duel task's kit. A person who challenges the arena's champion chooses to fight in its build
 * ([Duel.Build]: stats, gear, supplies), the task the ladder rates, or in their own character. In the build, what the
 * build's fixture or the fight changes is kept first, as the save keeps it (skills with their XP, hitpoints and prayer
 * points, run and special energy, the attack style, the autocast spell, inventory, equipment, spellbook, the build's
 * quest stages, a ring of recoil's charges), in a saved attribute, so a save taken mid-duel (an autosave, a crash, a restart) carries it to the
 * next login. It is put back when they leave the arena however the duel ended (DuelArea.leave: a death, a win, a
 * forfeit, either side's logout, a world's shutdown) or, failing that, at that login before the client is set up;
 * it is cleared as it is put back, so it is put back once. The bank is never touched. While seated nothing is gained
 * (Skills.addExperience) and nothing is a milestone (Progress.write): the levels are the task's, not theirs (E1).
 */
object Seat {
    private const val KEY = "/save:rl:seat"
    private const val BARE = "rl:seat"
    private const val FLOOR = "rl:seat-floor"

    @JvmStatic fun seated(p: Player): Boolean = p.getAttribute<String?>(KEY, null) != null

    /** The build [p] fights in, while seated. */
    fun build(p: Player): String? = snapshot(p)?.get("build") as? String

    private fun snapshot(p: Player): JSONObject? = p.getAttribute<String?>(KEY, null)?.let { JSONValue.parse(it) as? JSONObject }

    /** Keeps [p]'s own state, then dresses and stocks them as [b]'s fixture does a champion (on the game thread). */
    fun take(p: Player, b: Duel.Build) {
        if (seated(p)) return // the first snapshot is the person's own: a second would keep the kit
        val s = JSONObject()
        val saver = PlayerSaver(p)
        saver.saveSkills(s) // skills (static, dynamic, XP, hitpoints, prayer points), totalEXP, milestones
        saver.saveAutocast(s)
        s["inventory"] = saver.saveContainer(p.inventory)
        s["equipment"] = saver.saveContainer(p.equipment)
        s["spellbook"] = p.spellBookManager.spellBook
        s["prayerBook"] = core.api.getVarp(p, content.skill.prayer.AncientCurses.VARP_BOOK) // the kits pray from the standard book
        s["runEnergy"] = p.settings.runEnergy
        s["specialEnergy"] = p.settings.specialEnergy
        s["attackStyle"] = p.settings.attackStyleIndex
        s["quests"] = JSONObject(b.quests.associateWith { q -> Quests.values().firstOrNull { it.questName == q }?.let { p.questRepository.getStage(it) } ?: 0 })
        s["build"] = b.name
        s["attributes"] = JSONObject((b.attributes.keys + WeaponInterface.ATTRIBUTE_CHOSEN_STYLES + ZulrahItems.DARTS_ATTR).associateWith { p.getAttribute<Any?>(it, null) }) // the main's Knight Waves, the styles chosen for the kit's weapons, a blowpipe's darts: theirs back after
        s["stores"] = JSONObject().also { SlayerRewardsSave().savePlayer(p, it) } // the belts and the pouches: what the kit puts in them goes with it
        s["recoil"] = p.savedData.globalData.recoilDamage // a ring of recoil's charges are the character's, not the ring's: their own ring's back after
        p.setAttribute(KEY, s.toJSONString())
        Duel.clear(p) // as a champion starts a fight: nothing worn, no prayers, no clocks, full energies
        if (content.skill.prayer.AncientCurses.isCursing(p)) content.skill.prayer.AncientCurses.setBook(p, false)
        platform.agent.Fixtures.setup(p, b.fixture(p.location) - listOf("x", "y", "z", "bank") + ("runEnergy" to 100), seat = true)
        p.savedData.globalData.recoilDamage = 40 // the kit's ring of recoil is new
    }

    /** Puts [p]'s own state back if they are seated; false if not. [live] false at a login, before the client is set up
     *  (the login sends it all). */
    @JvmStatic @JvmOverloads fun leave(p: Player, live: Boolean = true): Boolean {
        val s = snapshot(p) ?: return false
        p.removeAttribute(BARE) // first: whatever happens below, it is not put back twice
        if (live) {
            p.properties.combatPulse.stop()
            p.impactHandler.impactQueue.clear()
            p.impactHandler.setDisabledTicks(6) // a hit still in flight from the ring lands on nothing, as DuelSession.leave does for the side that stays
            p.prayer.reset()
            if (p.settings.isSpecialToggled) p.settings.toggleSpecialBar()
        }
        p.inventory.clear(false); p.inventory.parse(s["inventory"] as JSONArray)
        p.equipment.clear(false); p.equipment.parse(s["equipment"] as JSONArray)
        p.skills.parse(s["skills"] as JSONArray)
        p.skills.experienceGained = s["totalEXP"].toString().toDouble()
        (s["milestone"] as? JSONObject)?.let { p.skills.combatMilestone = it["combatMilestone"].toString().toInt(); p.skills.skillMilestone = it["skillMilestone"].toString().toInt() }
        p.properties.autocastSpell = (s["autocastSpell"] as? JSONObject)?.let {
            SpellBookManager.SpellBook.values()[it["book"].toString().toInt()].getSpell(it["spellId"].toString().toInt()) as? CombatSpell
        }
        p.spellBookManager.setSpellBook(SpellBookManager.SpellBook.forInterface((s["spellbook"] as Number).toInt())!!)
        p.settings.runEnergy = (s["runEnergy"] as Number).toDouble()
        p.settings.specialEnergy = (s["specialEnergy"] as Number).toInt()
        p.settings.attackStyleIndex = (s["attackStyle"] as Number).toInt()
        (s["prayerBook"] as? Number)?.let { core.api.setVarp(p, content.skill.prayer.AncientCurses.VARP_BOOK, it.toInt(), true) }
        for ((name, stage) in s["quests"] as JSONObject) {
            val quest = Quests.values().firstOrNull { it.questName == name }?.let { p.questRepository.getQuest(it) } ?: continue
            p.questRepository.setStageNonmonotonic(quest, (stage as Number).toInt())
            if (live) quest.updateVarps(p)
        }
        (s["attributes"] as? JSONObject)?.forEach { (k, v) -> if (v == null) core.api.removeAttribute(p, k.toString()) else p.setAttribute(k.toString(), v) }
        (s["recoil"] as? Number)?.let { p.savedData.globalData.recoilDamage = it.toInt() }
        (s["stores"] as? JSONObject)?.let { stores ->
            SlayerRewards.of(p).run { tools.clear(); listOf(pouch, belt, seeds, herbs).forEach { it.load(null) } }
            SlayerRewardsSave().parsePlayer(p, stores)
        }
        p.getAttribute<List<GroundItem>?>(FLOOR, null)?.forEach { if (it in GroundItemManager.getItems()) GroundItemManager.destroy(it) }
        p.removeAttribute(FLOOR)
        p.questRepository.syncPoints()
        p.skills.updateCombatLevel()
        if (live) {
            // the combat tab opened afresh at their own style: with their weapon of the kit's kind it would keep the one used in the kit
            p.getExtension<WeaponInterface>(WeaponInterface::class.java)?.let {
                p.properties.attackStyle = WeaponInterface.getWeaponInterface(p.equipment.get(3)).attackStyles.getOrNull(p.settings.attackStyleIndex)
                it.open(p)
            }
            p.inventory.refresh(); p.equipment.refresh()
            p.properties.combatPulse.updateStyle()
            p.skills.refresh()
            p.spellBookManager.update(p)
            p.questRepository.syncronizeTab(p)
            p.settings.updateWeight()
            p.appearance.sync()
        }
        return true
    }

    /** [item] put on the floor by someone in a kit: seen by them alone, and gone when the kit goes back. */
    @JvmStatic fun dropped(item: GroundItem) {
        val p = item.dropper?.takeIf { seated(it) } ?: return
        item.isRemainPrivate = true
        (p.getAttribute<ArrayList<GroundItem>?>(FLOOR, null) ?: ArrayList<GroundItem>().also { p.setAttribute(FLOOR, it) }).add(item)
    }

    /** A person's own levels, XP, worn and carried items while seated (the hiscores read them, not the kit's); null if not seated. */
    fun own(p: Player): Own? {
        val s = snapshot(p) ?: return null
        val levels = IntArray(core.game.node.entity.skill.Skills.SKILL_NAME.size) { p.skills.getStaticLevel(it) }
        val xp = DoubleArray(levels.size) { p.skills.getExperience(it) }
        for (o in s["skills"] as JSONArray) {
            val m = o as JSONObject; val i = m["id"].toString().toInt()
            if (i in levels.indices) { levels[i] = m["static"].toString().toInt(); xp[i] = m["experience"].toString().toDouble() }
        }
        fun items(k: String) = (s[k] as JSONArray).map { (it as JSONObject).let { m -> m["id"].toString().toInt() to m["amount"].toString().toInt() } }
        return Own(levels, xp, items("equipment").map { it.first }, items("inventory"))
    }
    class Own(val levels: IntArray, val xp: DoubleArray, val worn: List<Int>, val carried: List<Pair<Int, Int>>)

    /** A save taken mid-duel (an autosave, a crash, a restart) is put back at the next login, before the player acts. */
    class AtLogin : LoginListener {
        override fun login(player: Player) { leave(player, live = false) }
    }
}
