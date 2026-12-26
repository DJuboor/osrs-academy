package content.minigame.pyramidplunder;

import core.game.dialogue.DialoguePlugin;
import core.game.interaction.NodeUsageEvent;
import core.game.interaction.UseWithHandler;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Initializable;
import core.plugin.Plugin;

import java.util.ArrayList;
import java.util.List;

/**
 * Allows the sceptre to be recharged by using it on the Guardian Mummy
 * @author ceik
 */
@Initializable
public class RechargeSceptre extends UseWithHandler {

    /** The artefacts that recharge it, by kind: any mix of a kind's three, and how many. */
    private static final int[][] ARTEFACTS = {{9026, 9032, 9036}, {9042, 9030, 9038}, {9040, 9028, 9034}};
    private static final int[] NEEDED = {24, 12, 6};
    private static final String[] KINDS = {"clay/ivory", "stone", "gold"};

    public RechargeSceptre() {
        super(9046, 9048, 9050);
    }
    @Override
    public Plugin<Object> newInstance(Object arg) throws Throwable {
        new RechargeDialogue().init();
        addHandler(4476, NPC_TYPE, this);
        return this;
    }
    @Override
    public boolean handle(NodeUsageEvent event){
        final Player player = event.getPlayer();
        player.getDialogueInterpreter().open(999876,event.getUsedItem());
        return true;
    }

    /** Takes the sceptre and the artefacts of [kind] for a charged sceptre. */
    private static void recharge(Player player, Item sceptre, int kind) {
        List<Item> artefacts = new ArrayList<>();
        for (int id : ARTEFACTS[kind]) {
            for (Item item : player.getInventory().toArray()) {
                if (item != null && item.getId() == id && artefacts.size() < NEEDED[kind]) {
                    artefacts.add(item);
                }
            }
        }
        if (artefacts.size() < NEEDED[kind]) {
            player.getPacketDispatch().sendMessage("You do not have enough " + KINDS[kind] + " artifacts.");
            return;
        }
        if (!player.getInventory().remove(sceptre)) {
            return;
        }
        player.getInventory().remove(artefacts.toArray(new Item[0]));
        player.getInventory().add(new Item(9044));
        player.getPacketDispatch().sendMessage("<col=7f03ff>Your Pharoah's Sceptre has been fully recharged!");
    }

    public static class RechargeDialogue extends DialoguePlugin {
        private Item sceptre;

        public RechargeDialogue() {
            /**
             * empty
             */
        }
        public RechargeDialogue(Player player){super(player);}

        @Override
        public DialoguePlugin newInstance(Player player){ return new RechargeDialogue(player);}

        @Override
        public boolean open(Object... args){
            sceptre = (Item) args[0];
            interpreter.sendDialogue("Mrrrh, how do you have this? You shouldn't.", "Nevertheless, I can recharge this for you.");
            return true;
        }
        @Override
        public boolean handle(int dialogId, int buttonId){
            switch(stage){
                case 0:
                    interpreter.sendOptions("Recharge sceptre?", "Yes, please.", "No, thanks.");
                    stage = 1;
                    break;
                case 1:
                    if (buttonId != 1) {
                        end();
                        break;
                    }
                    interpreter.sendOptions("Recharge with?","Clay/Ivory Artefacts(24)","Stone Artefacts(12)","Gold Artefacts(6)");
                    stage = 20;
                    break;
                case 20:
                    end();
                    if (buttonId >= 1 && buttonId <= KINDS.length) {
                        recharge(player, sceptre, buttonId - 1);
                    }
                    break;
            }
            return true;
        }
        @Override
        public int[] getIds() {
            return new int[] { 999876 };
        }
    }
}
