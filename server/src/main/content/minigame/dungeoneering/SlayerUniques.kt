package content.minigame.dungeoneering

import core.api.*
import core.cache.def.impl.ItemDefinition
import core.game.node.entity.Entity
import core.game.node.entity.combat.BattleState
import core.game.node.entity.combat.CombatStyle
import core.game.node.entity.combat.MagicSwingHandler
import core.game.node.entity.npc.NPC
import core.game.node.entity.player.Player
import core.game.node.entity.skill.Skills
import core.game.system.config.NPCConfigParser
import core.game.world.update.flag.context.Animation
import core.game.world.update.flag.context.Graphics
import org.rs09.consts.Animations
import org.rs09.consts.Sounds

/**
 * What the Slayer creatures' uniques do when worn (each item's RuneScape Wiki page; their data is in item_configs.json,
 * the daggers' passive in [Supplies.iceDagger], the necklace's in [BloodNecklace]).
 */
object SlayerUniques {
    private fun wears(p: Player, slot: EquipmentSlot, name: String) = p.equipment[slot.ordinal]?.name?.startsWith(name) == true

    /**
     * The monsters the shadow silk hood hides its wearer from (its page, 2010-07 to 2012-10): the forgotten warriors and
     * rangers, zombies, skeletons ([skeletonMage] apart), giant skeletons and hill giants. The page rules out shades,
     * earth, ice and fire creatures, ghosts, brutes, hobgoblins and ankous. Trolls and reborn warriors it never names:
     * hidden from too (ours).
     */
    val HUMANOIDS = setOf("Forgotten warrior", "Forgotten ranger", "Zombie", "Skeleton", "Giant skeleton", "Hill giant",
        "Thrower troll", "Ice troll", "Reborn warrior")

    /** "The first attack of these monsters will be the anti-cloaking spell" on a concealed wearer ([Uncloak]). */
    val REVEALERS = setOf("Forgotten mage", "Necromancer", "Seeker", "Reborn mage", "Mercenary leader")

    private const val HOOD = "Shadow silk hood"
    /** The tick a cast's hold on the wearer ends; another hood does not end it sooner. */
    private const val REVEALED = "dungeoneering:hood-revealed"
    /** How long a cast lasts, for each of the caster's combat levels: "longer if cast by a higher level mage", "a couple of minutes" at most (ours: 2 ticks). */
    const val REVEAL_TICKS = 2

    /** Whether the hood on [p]'s head works: worn, and no spell has uncloaked them. */
    fun concealed(p: Player) = wears(p, EquipmentSlot.HEAD, HOOD) && getAttribute(p, REVEALED, 0) <= getWorldTicks()

    /** A skeleton that casts: it sees the wearer, though it can't uncloak them. */
    private fun skeletonMage(npc: NPC) = npc.name.trim() == "Skeleton" &&
        npc.definition.getConfiguration<CombatStyle>(NPCConfigParser.COMBAT_STYLE) == CombatStyle.MAGIC

    /** [npc] does not see [target]: one of [HUMANOIDS], and the target is [concealed]. One it has hit is seen (the monster's own check). */
    fun hidden(npc: NPC, target: Entity): Boolean =
        target is Player && npc.name.trim() in HUMANOIDS && concealed(target) && !skeletonMage(npc)

    /** Whether [npc]'s next attack on [victim] is the spell that uncloaks them. */
    fun uncloaks(npc: NPC, victim: Entity?) = victim is Player && npc.name.trim() in REVEALERS && concealed(victim)

    /** On a floor's start and whenever the hood is put on. */
    fun tellConcealed(p: Player) { if (concealed(p)) sendMessage(p, "You are now concealed under your hood.") }

    /** A floor starts, or [p] leaves one: no spell holds. */
    fun clear(p: Player) = removeAttribute(p, REVEALED)

    /** The hood and its bound copy. */
    fun hoods(): IntArray = Dg.DUNGEON_OBJS.filter { ItemDefinition.forId(it)?.name?.startsWith(HOOD) == true }.toIntArray()

    /**
     * The spell in a swing's place: it "looks the same as the Lunar spell Stat Spy", no prayer stops it, and every
     * humanoid sees the wearer while it lasts.
     */
    object Uncloak : MagicSwingHandler() {
        override fun swing(entity: Entity?, victim: Entity?, state: BattleState?): Int {
            val npc = entity as? NPC ?: return -1
            val p = victim as? Player ?: return -1
            // a seeker is an eye: it has only its own attack to move by
            npc.animate(if (npc.name.trim() == "Seeker") npc.properties.attackAnimation else Animation(Animations.LUNAR_SPELLBOOK_STATSPY_6293))
            npc.graphics(Graphics(org.rs09.consts.Graphics.LUNAR_SPELLBOOK_STAT_SPY_OVER_PLAYER_1060))
            p.graphics(Graphics(org.rs09.consts.Graphics.LUNAR_SPELLBOOK_STAT_SPY_OVER_MONSTER_734))
            playGlobalAudio(npc.location, Sounds.LUNAR_STAT_SPY_3620)
            playGlobalAudio(p.location, Sounds.LUNAR_STAT_SPY_IMPACT_3621)
            setAttribute(p, REVEALED, getWorldTicks() + REVEAL_TICKS * npc.definition.combatLevel)
            npc.properties.combatPulse.setNextAttack(npc.properties.attackSpeed)
            npc.properties.combatPulse.setCombatFlags(p)
            return -1
        }
    }

    /**
     * The magic damage a Daemonheim staff adds, by name: Jagex's items' own parameter 685 (the files of 2012-07, the
     * first that hold it). The plain and one-element staves add none.
     */
    private val STAVES = mapOf("Empowered water staff" to 0.10, "Empowered earth staff" to 0.10, "Empowered fire staff" to 0.10,
        "Empowered air staff" to 0.10, "Catalytic staff" to 0.15, "Empowered catalytic staff" to 0.20,
        "Celestial catalytic staff" to 0.30, "Doomcore staff" to 0.25)

    fun staff(p: Player): Double = STAVES[p.equipment[EquipmentSlot.WEAPON.ordinal]?.name?.removeSuffix(" (b)")] ?: 0.0

    /**
     * The Frostbite dagger with the Flameburst defender (their pages, 2011-07 and 2011-08): "your maximum damage is
     * reduced by 10 and your Attack is boosted by +10%"; 10 life points are one of our hitpoints.
     */
    private fun iceAndFire(e: Entity?) = e is Player && wears(e, EquipmentSlot.WEAPON, "Frostbite dagger") && wears(e, EquipmentSlot.SHIELD, "Flameburst defender")
    @JvmStatic fun attackBoost(e: Entity?) = if (iceAndFire(e)) 1.10 else 1.0
    @JvmStatic fun maxHit(e: Entity?, max: Int) = if (iceAndFire(e)) maxOf(0, max - 1) else max

    /**
     * Those the Hexhunter bow is at its best against, by its page (2011-11): "forgotten mages, necromancers, reborn mages,
     * dragons, and especially demons", mercenary leaders, Ramokee skinweavers and stormbringers, and most bosses.
     */
    private val MAGICAL = setOf("Forgotten mage", "Necromancer", "Reborn mage", "Mercenary leader", "Ramokee skinweaver", "Ramokee stormbringer",
        "Lesser demon", "Greater demon", "Black demon") + DungeonDragons.NAMES

    /** The Magic level the bow reads: [victim]'s own; one of [MAGICAL] or a boss whose data gives none has its combat level's (ours). */
    private fun magic(victim: Entity): Int {
        val own = victim.skills.getLevel(Skills.MAGIC)
        val strong = victim is DungeonMonster && (victim.boss || victim.name.trim() in MAGICAL)
        return if (strong) maxOf(own, (victim as NPC).definition.combatLevel) else own
    }

    /**
     * The Hexhunter bow's ranged damage multiplier against [victim]: "from a 100% to 200% modifier to damage, depending on
     * the target's magic level", which counts to 99 (its page, 2011-11). Ours: even steps between the two.
     */
    @JvmStatic fun hexhunter(attacker: Entity?, victim: Entity?): Double {
        if (attacker !is Player || victim == null || !wears(attacker, EquipmentSlot.WEAPON, "Hexhunter bow")) return 1.0
        return 1.0 + magic(victim).coerceIn(0, 99) / 99.0
    }
}
