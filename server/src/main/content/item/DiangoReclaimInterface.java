package content.item;

import content.event.holiday.Holiday;
import content.event.holiday.Seasons;
import core.api.ContentAPIKt;
import core.game.component.Component;
import core.game.component.ComponentDefinition;
import core.game.component.ComponentPlugin;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.plugin.Initializable;
import core.plugin.Plugin;
import kotlin.Pair;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

import static core.api.ContentAPIKt.inEquipment;
import static core.api.ContentAPIKt.inInventory;


/**
 * Handles diango's item reclaiming interface
 * @author ceik, for the interface, and for most of the holiday items/toys
 *
 * academy: his window lists the whole holiday list (content.event.holiday.Holiday): what the account has
 * earned and doesn't hold is bright with a free Take, listed first, the rest dimmed with Examine only ("Earned in Questing."), with
 * his line under the grid. The client draws the grid itself over 468 (the client's rt4.AcademyDiango) from one hidden text
 * (LIST: "id:1,id:0,...", 1 bright) and sends a cell's ops as clicks on CELL + its slot. He sells nothing for coins.
 */
@Initializable
public class DiangoReclaimInterface extends ComponentPlugin {
    public static final int COMPONENT_ID = 468;
    /** The client's grid over 468 (the client's rt4.AcademyDiango): the list's text, then a cell's hit per slot. */
    public static final int LIST = 100, CELL = 101, CELLS = 64;
    /** The IF button packets of a cell's ops: Take, Examine. */
    private static final int TAKE = 155, EXAMINE = 196;
    /** His answer to "Do you sell any old holiday items?" (mockup g). */
    public static final String[] NO_COINS = {"Not for coins no more, partner. Holiday items are", "earned in Questing now. Once ya've got one, I'll",
        "keep it safe and hand it back free if ya lose it."};

    /** The same with the holiday seasons on (content.event.holiday.Seasons), and his line when he has nothing to hand back. */
    private static final String[] NO_COINS_SEASONS = {"Not for coins, partner. Holiday items come from joinin'", "in the holidays. Once ya've got one, I'll keep it", "safe and hand it back free if ya lose it."};
    public static final String NOTHING = "I ain't got nothin' of yours right now, partner. Come see me when there's a holiday on!";

    /** His answer about buying, by where this world's holiday items come from. */
    public static String[] noCoins() {
        return Seasons.getOn() ? NO_COINS_SEASONS : NO_COINS;
    }

    @Override
    public Plugin<Object> newInstance(Object arg) throws Throwable {
        ComponentDefinition.put(COMPONENT_ID, this);
        return this;
    }

    /**
     * His window's cells in order, each item with whether it is bright (yours to take back): every holiday item, then
     * the earned-only and Questing ones this account has earned.
     */
    public static List<Pair<Integer, Boolean>> rows(Player player) {
        Set<Integer> earned = Holiday.earned(player);
        List<Integer> bright = new ArrayList<>();
        for (Item i : getEligibleItems(player)) bright.add(i.getId());
        List<Pair<Integer, Boolean>> out = new ArrayList<>();
        if (Seasons.getOn()) { // only what he can hand over now
            for (int id : bright) out.add(new Pair<>(id, true));
            return out.size() > CELLS ? out.subList(0, CELLS) : out;
        }
        for (int id : Holiday.SOLD) out.add(new Pair<>(id, bright.contains(id)));
        for (int id : Holiday.EARNED_ONLY) if (earned.contains(id)) out.add(new Pair<>(id, bright.contains(id)));
        for (int id : Holiday.QUESTING) if (earned.contains(id)) out.add(new Pair<>(id, bright.contains(id)));
        // what he can hand back first, so the window's CELLS never hide one: past CELLS of them, each Take reopens it
        // with the rest (an account can earn 74)
        out.sort((a, b) -> Boolean.compare(b.getSecond(), a.getSecond()));
        return out.size() > CELLS ? out.subList(0, CELLS) : out;
    }

    public static void open(Player player) {
        Component curOpen = player.getInterfaceManager().getOpened();
        if (curOpen != null) {
            curOpen.close(player);
        }
        if (Seasons.getOn() && rows(player).isEmpty()) {
            ContentAPIKt.sendNPCDialogue(player, 970, NOTHING, core.game.dialogue.FacialExpression.HAPPY, false);
            return;
        }
        StringBuilder list = new StringBuilder();
        for (Pair<Integer, Boolean> r : rows(player)) list.append(list.length() == 0 ? "" : ",").append(r.getFirst()).append(r.getSecond() ? ":1" : ":0");
        player.getInterfaceManager().open(new Component(COMPONENT_ID));
        ContentAPIKt.setInterfaceText(player, list.toString(), COMPONENT_ID, LIST);
    }

    /** Hands back the item in [slot] when it is the player's (earned, not held), free; false when it isn't or doesn't fit. */
    public static boolean take(Player player, int slot) {
        List<Pair<Integer, Boolean>> rows = rows(player);
        if (slot < 0 || slot >= rows.size() || !rows.get(slot).getSecond()) return false;
        if (!player.getInventory().add(new Item(rows.get(slot).getFirst()))) {
            player.sendMessage("You don't have room for that.");
            return false;
        }
        return true;
    }

    @Override
    public boolean handle(Player player, Component component, int opcode, int button, int slot, int itemId) {
        int cell = button - CELL;
        List<Pair<Integer, Boolean>> rows = rows(player);
        if (cell < 0 || cell >= rows.size()) return true;
        Pair<Integer, Boolean> row = rows.get(cell);
        if (opcode == TAKE && row.getSecond()) {
            if (take(player, cell)) {
                if (Seasons.getOn() && rows(player).isEmpty()) component.close(player); // the last one
                else open(player);
            }
        } else if (opcode == EXAMINE || opcode == TAKE) {
            Item item = new Item(row.getFirst());
            player.getPacketDispatch().sendMessage(item.getDefinition().getExamine() + (row.getSecond() || Holiday.earned(player).contains(row.getFirst()) ? "" : " Earned in Questing."));
        }
        return true;
    }

    // academy: free only for what the account has earned (content.event.holiday.Holiday), and doesn't hold; the staff of the raven keeps its own rule
    public static Item[] getEligibleItems (Player player) {
        return content.event.holiday.Holiday.reclaimable(player).stream()
            .filter(id -> id != 14654
                    || (!(inInventory(player, 14655, 1) || inEquipment(player, 14656, 1)) && player.getAttribute("sotr:purchased",false)))
            .map(Item::new)
            .toArray(Item[]::new);
    }
}
