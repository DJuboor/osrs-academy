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
                    // academy: away from the player, a few tiles, short of a fence; a stuck sheep nudged aside (SheepHerding.pushed).
                    // A player on the sheep's own tile pushes it the way they face, as from the tile behind them
                    Location from = p.getLocation();
                    if (from.equals(n.getLocation()) && facing != null) from = from.transform(-facing.getStepX(), -facing.getStepY(), 0);
                    Location destination = SheepHerding.INSTANCE.pushed(n.getLocation(), from, RandomFunction.random(3,5), SheepHerding.INSTANCE::step);
                    n.sendChat("BAAAAA!");
                    n.moveTo(destination);
                    n.setAttribute("recently-prodded",true);
                    n.ticksTilReturn = GameWorld.getTicks() + SheepHerding.INSTANCE.holdTicks(); // academy: it stands there a while: the next prod has time to come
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
