package content.quest.sheepherder;

import core.game.interaction.DestinationFlag;
import core.game.interaction.MovementPulse;
import core.game.interaction.Option;
import core.game.node.Node;
import core.game.node.entity.impl.PulseType;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.RandomFunction;
import core.game.interaction.PluginInteraction;
import core.game.interaction.PluginInteractionManager;

@Initializable
public class ProdActionHandler extends PluginInteraction {

    @Override
    public boolean handle(Player player, NPC npc, Option option) {
            HerderSheepNPC n = (HerderSheepNPC) npc;
            if(option.getName().toLowerCase().equals("prod")){
                player.getPulseManager().run(new MovementPulse(player,getDestination(player,n)) {
                    @Override
                    public boolean pulse() {
                        handleProd(player,n);
                        return true;
                    }
                }, PulseType.STANDARD);
                return true;
            }
        return false;
    }

    public Location getDestination(Player p, Node n){
        return DestinationFlag.ENTITY.getDestination(p,n);
    }

    public void handleProd(Player p, HerderSheepNPC n){
        // academy: a player standing on the sheep pushes it the way they face (it walked under them); from its own tile
        // the push had no direction and the sheep stayed put
        final core.game.world.map.Direction facing = p.getDirection();
        p.faceLocation(n.getLocation());
        Pulse prodPulse = new Pulse() {
            @Override
            public boolean pulse() {
                if(p.getEquipment().containsItem(SheepHerder.CATTLE_PROD)){
                    p.getAnimator().reset();
                    p.getAnimator().animate(new Animation(412));
                    int diffX = n.getLocation().getX() - p.getLocation().getX();
                    int diffY = n.getLocation().getY() - p.getLocation().getY();
                    if (diffX == 0 && diffY == 0 && facing != null) {
                        diffX = facing.getStepX();
                        diffY = facing.getStepY();
                    }
                    int steps = RandomFunction.random(3,5);
                    Location destination = n.getLocation().transform((diffX) * steps, (diffY) * steps,0);
                    n.sendChat("BAAAAA!");
                    n.moveTo(destination);
                    n.setAttribute("recently-prodded",true);
                    n.ticksTilReturn = GameWorld.getTicks() + platform.scaling.Scaling.waits(20); // academy: a wait for a person (wait_scale): the next prod has time to come on a fast tick
                    return true;
                } else {
                    p.sendMessage("You can't prod a sheep with your bare hands.");
                    return true;
                }
            }
        };
        p.getPulseManager().run(prodPulse);
    }

    @Override
    public Plugin<Object> newInstance(Object arg) throws Throwable {
        setIds(new int[] {SheepHerder.RED_SHEEP,SheepHerder.BLUE_SHEEP,SheepHerder.GREEN_SHEEP,SheepHerder.YELLOW_SHEEP});
        PluginInteractionManager.register(this, PluginInteractionManager.InteractionType.NPC);
        return this;
    }

    @Override
    public Object fireEvent(String identifier, Object... args) {
        return null;
    }
}
