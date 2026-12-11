package content.scenery;

import core.cache.def.impl.SceneryDefinition;
import core.game.interaction.OptionHandler;
import core.game.node.Node;
import core.game.node.entity.player.Player;
import core.plugin.Initializable;
import core.plugin.Plugin;

@Initializable
public class LookAtOptionPlugin extends OptionHandler {
    @Override
    public Plugin<Object> newInstance(Object arg) throws Throwable {
        for (int i = 18877; i <= 18900; i++)
        {
            if (i == 18878 || i == 18879 || i == 18888 || i == 18898 || i == 18899) continue; // academy: The Tourist Trap's own (TouristTrapPlugin)
            SceneryDefinition.forId(i).getHandlers().put("option:look at", this);
        }
        return this;
    }

    @Override
    public boolean handle(Player player, Node node, String option) {
        player.getPacketDispatch().sendMessage("The " + node.getName().toLowerCase() + " seem to be going south-west.");
        return true;

    }
}
