package content.item;

import core.game.component.Component;
import content.data.Lamps;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.game.node.entity.skill.Skills;

/**
 * Represents the plugin used for an experience lamp.
 * @author 'Vexia
 * @version 1.0
 */
@Initializable
public final class LampPlugin extends OptionHandler {

	@Override
	public Plugin<Object> newInstance(Object arg) throws Throwable {
		for (Lamps lamp : Lamps.values()) {
			lamp.getItem().getDefinition().getHandlers().put("option:rub", this);
			lamp.getItem().getDefinition().getHandlers().put("option:pray-over", this); // academy: the blessed lamp is prayed over
			if (lamp == Lamps.GOULASH) lamp.getItem().getDefinition().getHandlers().put("option:drink", this); // academy: Swept Away's goulash is drunk
			if (lamp == Lamps.HUMBLE_PIE) lamp.getItem().getDefinition().getHandlers().put("option:eat", this); // academy: Court Cases' humble pie is eaten
		}
		return this;
	}

	@Override
	public boolean handle(Player player, Node node, String option) {
		player.setAttribute("lamp", node);
		player.setAttribute("caller",this);
		player.getInterfaceManager().open(new Component(134).setCloseEvent((player1, c) -> {
			player.getInterfaceManager().openDefaultTabs();
			player.removeAttribute("lamp");
			player.unlock();
			return true;
		}));
		player.getInterfaceManager().removeTabs(0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 12, 13);
		return true;
	}
	@Override
	public void handleSelectionCallback(int skill, Player player){
		Lamps lamp = Lamps.forItem(player.getAttribute("lamp",new Item(2528)));
		if (lamp == Lamps.DREAMY_LAMP && skill != Skills.STRENGTH && skill != Skills.DEFENCE && skill != Skills.HITPOINTS && skill != Skills.RANGE && skill != Skills.MAGIC) { player.sendMessage("The lamp's dreams are of combat: choose Strength, Defence, Hitpoints, Ranged or Magic."); return; } // academy: Dream Mentor
		if(player.getSkills().getStaticLevel(skill) < lamp.getLevelRequirement()){
			player.sendMessage("You need at least " + lamp.getLevelRequirement()  + " " + Skills.SKILL_NAME[skill]  + " to do this.");
			return;
		} else {
			if(player.getInventory().remove((Item) player.getAttribute("lamp"))) {
				if (lamp == Lamps.BLESSED_LAMP && core.api.ContentAPIKt.getVarbit(player, 3409) == 1) { player.sendMessage("Saradomin has granted you this lamp's wisdom already. It crumbles to dust."); return; } // academy: one a player, however many were handed out
				if (lamp == Lamps.BLESSED_LAMP) core.api.ContentAPIKt.setVarbit(player, 3409, 1, true); // academy: Brother Tranquility only replaces an unused blessed lamp
				if (lamp == Lamps.HUMBLE_PIE) { // academy: the pie gives as the genie's lamp does and leaves its dish
					player.getSkills().addExperience(skill, player.getSkills().getStaticLevel(skill) * 10);
					player.getInventory().add(new Item(org.rs09.consts.Items.PIE_DISH_2313));
					player.animate(new core.game.world.update.flag.context.Animation(829));
					player.sendMessage("The pie tastes terrible, but you learn an important lesson from it.");
				} else if (lamp == Lamps.GENIE_LAMP || lamp == Lamps.GOULASH) { // academy: goulash gives as the genie's lamp does
					player.getSkills().addExperience(skill, player.getSkills().getStaticLevel(skill) * 10);
					if (lamp == Lamps.GOULASH) { player.getInventory().add(new Item(org.rs09.consts.Items.BOWL_1923)); player.animate(new core.game.world.update.flag.context.Animation(1327)); } // academy: the bowl is kept
				} else if (lamp == Lamps.DRAGONKIN_LAMP) { // academy: the wiki's formula, on the level as it stands
					int level = player.getSkills().getStaticLevel(skill);
					player.getSkills().addExperience(skill, (level * level * level - 2 * level * level + 100 * level) / 20);
				} else {
					player.getSkills().addExperience(skill, lamp.getExp());
				}
				if (lamp == Lamps.DRAGONKIN_LAMP || lamp == Lamps.EFFIGY_LAMP) player.sendMessage("As you focus on your chosen memories, you feel a burning malevolence in the back of your mind. You have gained new insight into " + Skills.SKILL_NAME[skill] + "... but at what cost?");
			}
		}
	}

	@Override
	public boolean isWalk() {
		return false;
	}

}
