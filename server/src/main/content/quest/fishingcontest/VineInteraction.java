package content.quest.fishingcontest;

import core.game.interaction.MovementPulse;
import core.game.node.Node;
import core.game.node.entity.impl.PulseType;
import core.game.node.entity.player.Player;
import core.game.node.scenery.Scenery;
import core.game.world.update.flag.context.Animation;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.game.interaction.PluginInteraction;
import core.game.interaction.PluginInteractionManager;
import content.data.Quests;

@Initializable
public class VineInteraction extends PluginInteraction {

    @Override
    public Plugin<Object> newInstance(Object arg) throws Throwable {
        setIds(new int[]{58,2989,2990,2991,2992,2993,2994,2013});
        PluginInteractionManager.register(this, PluginInteractionManager.InteractionType.OBJECT);
        return this;
    }

    @Override
    public boolean handle(Player player, Node node) {
        if(node instanceof Scenery){
            if(player.getQuestRepository().getStage(Quests.FISHING_CONTEST) > 0 && player.getQuestRepository().getStage(Quests.FISHING_CONTEST) < 100){
                player.getPulseManager().run(new MovementPulse(player, node.asScenery().getLocation().transform(0, 0, 0)) {
                    @Override
                    public boolean pulse() {
                        if(player.getInventory().containsItem(FishingContest.SPADE)) {
                            player.getAnimator().animate(new Animation(830));
                            player.getDialogueInterpreter().sendDialogue("You find some worms.");
                            player.getInventory().add(FishingContest.RED_VINE_WORM);
                        } else {
                            player.getDialogueInterpreter().sendDialogue("The ground looks promising around these vines.","Perhaps you should dig.");
                        }
                        return true;
                    }
                }, PulseType.STANDARD);
                return true;
            }
            player.getPulseManager().run(new MovementPulse(player, node.asScenery().getLocation()) { // the 2004 script's words
                @Override
                public boolean pulse() {
                    if(!player.getInventory().containsItem(FishingContest.SPADE)) {
                        player.sendMessage("You need a spade to dig up this vine.");
                        return true;
                    }
                    if(player.getInventory().freeSlots() == 0 && !player.getInventory().containsItem(FishingContest.RED_VINE_WORM)) {
                        player.sendMessage("You do not have enough space to carry this.");
                        return true;
                    }
                    player.getAnimator().animate(new Animation(830));
                    player.getInventory().add(FishingContest.RED_VINE_WORM);
                    player.sendMessage("You find a red vine worm.");
                    return true;
                }
            }, PulseType.STANDARD);
            return true;
        }
        return false;
    }

    @Override
    public Object fireEvent(String identifier, Object... args) {
        return null;
    }
}
