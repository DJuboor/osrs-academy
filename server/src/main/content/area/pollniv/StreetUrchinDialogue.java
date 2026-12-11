package content.area.pollniv;

import core.plugin.Initializable;
import core.game.dialogue.DialoguePlugin;
import core.game.node.entity.player.Player;

/**
 * Handles the street urchin npc TODO: Add more dialogue after/during the quest when it is implemented.
 * @author ceik
 */
@Initializable
public class StreetUrchinDialogue extends DialoguePlugin {
    public StreetUrchinDialogue(){
        /**
         * Empty
         */
    }

    public StreetUrchinDialogue(Player player){super(player);}

    @Override
    public DialoguePlugin newInstance(Player player){return new StreetUrchinDialogue(player);}

    public boolean open(Object... args){
        if (args.length > 0 && args[0] instanceof core.game.node.entity.npc.NPC && content.area.alkharid.RogueTrader.urchin(player, (core.game.node.entity.npc.NPC) args[0])) return true; // academy: Rogue Trader
        if (args.length > 0 && args[0] instanceof core.game.node.entity.npc.NPC && content.quest.thefeud.FeudHooks.talk(player, (core.game.node.entity.npc.NPC) args[0])) return true; // academy: The Feud speaks first
        player.getDialogueInterpreter().sendDialogue("This child doesn't seem interested in you.");
        return true;
    }

    public boolean handle(int interfaceId, int buttonId){
        switch(stage){
            case 0:
                end();
                break;
        }
        return true;
    }
    @Override
    public int[] getIds(){return new int[] {6357};}
}
