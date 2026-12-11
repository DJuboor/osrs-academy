package content.skill.slayer

import content.skill.skillcapes.SkillcapePerks
import core.api.EquipmentSlot
import core.api.getAttribute
import core.api.getItemFromEquipment
import core.game.node.entity.player.Player
import org.rs09.consts.Items

/**
 * Represents a slayer equipment.
 * @author Ceikry
 */
object SlayerEquipmentFlags {

    val blackMasks = (Items.BLACK_MASK_10_8901..Items.BLACK_MASK_8921).map { it }.toIntArray()
    val slayerItems = intArrayOf(Items.NOSE_PEG_4168, Items.EARMUFFS_4166, Items.FACE_MASK_4164, *blackMasks, Items.SPINY_HELMET_4551, Items.SLAYER_CAPET_9787, Items.SLAYER_CAPE_9786, *content.skill.slayer.SlayerItems.HELMETS, Items.WITCHWOOD_ICON_8923, Items.MIRROR_SHIELD_4156, 13277) // academy: every slayer helmet variant, and masked earmuffs

    @JvmStatic
    fun updateFlags(player: Player){
        var flags = 0
        if(SkillcapePerks.isActive(SkillcapePerks.TRICKS_OF_THE_TRADE, player) && getAttribute(player, "cape_perks:tott:helmet-stored", false)) flags = 0x3F
        else if((getItemFromEquipment(player, EquipmentSlot.HEAD)?.id ?: 0) in content.skill.slayer.SlayerItems.HELMETS || hasItem(player, content.skill.slayer.SlayerHelmetRing.HELM) || content.skill.skillcapes.MaxHood.wornAsHelmet(player)) flags = 0x1F // academy: every slayer helmet variant (13263, (e), (charged)), the helmet with a ring of slaying in it, and a Max or skillcape hood with a helmet in it
        else if(hasItem(player, 13277)) flags = (1 shl 1) or (1 shl 2) // academy: masked earmuffs (Smoking Kills) are earmuffs and a face mask at once
        else if(hasItem(player, Items.NOSE_PEG_4168)) flags = 1
        else if(hasItem(player, Items.EARMUFFS_4166)) flags = flags or (1 shl 1)
        else if(hasItem(player, Items.FACE_MASK_4164)) flags = flags or (1 shl 2)
        else if((getItemFromEquipment(player, EquipmentSlot.HEAD)?.id ?: 0) in blackMasks) flags = flags or (1 shl 3)
        else if(hasItem(player, Items.SPINY_HELMET_4551)) flags = flags or (1 shl 4)

        if((getItemFromEquipment(player, EquipmentSlot.NECK)?.id ?: 0) == Items.WITCHWOOD_ICON_8923) flags = flags or (1 shl 7)
        if((getItemFromEquipment(player, EquipmentSlot.SHIELD)?.id ?: 0) == Items.MIRROR_SHIELD_4156) flags = flags or (1 shl 8)
        SlayerManager.getInstance(player).flags.equipmentFlags = flags
    }

    @JvmStatic
    fun hasNosePeg(player: Player): Boolean{
        return SlayerManager.getInstance(player).flags.equipmentFlags and 1 == 1
    }

    @JvmStatic
    fun hasEarmuffs(player: Player): Boolean {
        return (SlayerManager.getInstance(player).flags.equipmentFlags shr 1) and 1 == 1
    }

    @JvmStatic
    fun hasFaceMask(player: Player): Boolean {
        return (SlayerManager.getInstance(player).flags.equipmentFlags shr 2) and 1 == 1
    }

    @JvmStatic
    fun hasBlackMask(player: Player): Boolean {
        return (SlayerManager.getInstance(player).flags.equipmentFlags shr 3) and 1 == 1
    }

    @JvmStatic
    fun hasSpinyHelmet(player: Player): Boolean {
        return (SlayerManager.getInstance(player).flags.equipmentFlags shr 4) and 1 == 1
    }

    @JvmStatic
    fun hasWitchwoodIcon(player: Player): Boolean {
        return (SlayerManager.getInstance(player).flags.equipmentFlags shr 7) and 1 == 1
    }

    @JvmStatic
    fun hasMirrorShield(player: Player): Boolean {
        return (SlayerManager.getInstance(player).flags.equipmentFlags shr 8) and 1 == 1
    }

    /** academy: a slayer helmet of any kind on the head (the helmet, (e), (charged), with a ring in it, or set into a Max or skillcape hood). */
    @JvmStatic fun wearsSlayerHelmet(player: Player): Boolean =
        (getItemFromEquipment(player, EquipmentSlot.HEAD)?.id ?: 0) in content.skill.slayer.SlayerItems.HELMETS || hasItem(player, content.skill.slayer.SlayerHelmetRing.HELM) || content.skill.skillcapes.MaxHood.wornAsHelmet(player)

    /** academy: [player]'s target is one its Slayer task covers (Kalphite Queen's first form and a task's superiors included). */
    @JvmStatic fun onTaskAgainst(player: Player): Boolean {
        val task = core.api.getSlayerTask(player) ?: return false
        val victimId = player.properties.combatPulse?.getVictim()?.id ?: 0
        return task.ids.contains(victimId) || (task == Tasks.KALPHITES && victimId == 1158) || content.skill.slayer.Superiors.forId(victimId)?.task == task
    }

    /** academy: OSRS's imbued slayer helmet: ranged and magic accuracy and damage x1.15 against the task, from any slayer helmet. */
    @JvmStatic fun rangedMagicBonus(entity: core.game.node.entity.Entity?): Double =
        if (entity is Player && wearsSlayerHelmet(entity) && onTaskAgainst(entity)) 1.15 else 1.0

    /** academy: the focus sight's (2010): ranged accuracy and damage x1.15 against the task, as the slayer helmet's. */
    @JvmStatic fun rangedBonus(entity: core.game.node.entity.Entity?): Double =
        if (entity is Player && hasItem(entity, FullSlayerHelmet.FOCUS_SIGHT) && onTaskAgainst(entity)) 1.15 else rangedMagicBonus(entity)

    /** academy: the hexcrest's (2010): magic damage, not accuracy, x1.15 against the task, as the slayer helmet's. */
    @JvmStatic fun magicDamageBonus(entity: core.game.node.entity.Entity?): Double =
        if (entity is Player && hasItem(entity, FullSlayerHelmet.HEXCREST) && onTaskAgainst(entity)) 1.15 else rangedMagicBonus(entity)

    @JvmStatic
    fun getDamAccBonus(player: Player): Double {
        val isCape = SlayerManager.getInstance(player).flags.equipmentFlags == 0x3F
        val hasMask = hasBlackMask(player)

        return if(hasMask) 1.1667
        else if(isCape) 1.075
        else 1.0
    }

    private fun hasItem(player: Player, id: Int): Boolean{
        return (getItemFromEquipment(player, EquipmentSlot.HEAD)?.id ?: 0) == id
    }

    fun isSlayerEq(item: Int): Boolean{
        return item in slayerItems || item == content.skill.slayer.SlayerHelmetRing.HELM || content.skill.skillcapes.MaxHood.isHood(item) // academy: the helmet (ring) and the Max and skillcape hoods refresh the flags too
    }

}