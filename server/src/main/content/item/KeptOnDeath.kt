package content.item

import core.game.global.Skillcape
import content.skill.SkillingItems
import content.skill.skillcapes.MaxCape
import content.skill.skillcapes.MaxHood
import content.skill.slayer.SlayerHelmetRing
import content.skill.slayer.SlayerItems
import content.skill.slayer.SuperiorItems
import org.rs09.consts.Items

/**
 * The academy's untradeable rewards, always kept on a death outside PvP, on top of the normal 3 (4 with Protect Item):
 * DeathTask.getContainers takes them out before the most valuable are chosen, so they never use a protected slot, drop
 * or go in a grave, and Items Kept on Death counts them as kept. Under the PvP rule ([PvpRules.pvpDeath]: a PvP zone,
 * or a player's killing blow) none of it applies (rule Q3): 2009's kept three, the skull and Protect
 * Item decide for these as for everything, and one that is lost goes as 2009's untradeables went, to the killer as
 * coins, to be bought or earned again where it came from. Black masks are tradeable and never were on the list's
 * terms: they drop like any item. The academy's containers (rune pouch, seed box, herb sack...) aren't here: they drop
 * their contents and can be reclaimed empty (content.skill.slayer.GearTiers).
 */
object KeptOnDeath {
    @JvmField val ALWAYS_KEPT: Set<Int> = buildSet {
        addAll(MaxCape.CAPES.toList())
        addAll(MaxHood.HOODS.toList()) // every Max hood and every skillcape's hood
        Skillcape.SKILLCAPES.forEach { add(it); add(it + 1) } // plain and trimmed
        addAll(listOf(Items.QUEST_POINT_CAPE_9813, Items.QUEST_POINT_HOOD_9814))
        addAll(SlayerItems.HELMETS.toList())
        add(SlayerHelmetRing.HELM)
        addAll(listOf(SuperiorItems.IMBUED_HEART, SuperiorItems.ETERNAL_GEM, SuperiorItems.ETERNAL_RING))
        addAll(listOf(SkillingItems.CAPE, SkillingItems.CAPE_TRIMMED, SkillingItems.HAT, SkillingItems.TOP, SkillingItems.LEGS, SkillingItems.BOOTS, content.skill.Satchel.ID, content.skill.SkillingRing.ETERNAL, content.skill.SkillingRing.GEM))
        addAll(Defenders.CHAIN.toList()) // 530's bronze to rune, dragon and avernic
    }

    @JvmStatic fun isAlwaysKept(id: Int): Boolean = id in ALWAYS_KEPT
}
