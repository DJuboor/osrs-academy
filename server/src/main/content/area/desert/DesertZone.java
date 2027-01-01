package content.area.desert;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import content.data.consumables.Consumables;
import core.ServerConstants;
import core.cache.def.impl.ItemDefinition;
import core.game.container.impl.EquipmentContainer;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.ImpactHandler.HitsplatType;
import core.game.node.entity.player.Player;
import core.game.node.item.Item;
import core.game.system.config.ItemConfigParser;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.zone.MapZone;
import core.game.world.map.zone.ZoneBorders;
import core.game.world.map.zone.ZoneBuilder;
import core.game.world.update.flag.context.Animation;
import core.plugin.Plugin;
import core.plugin.Initializable;
import core.tools.RandomFunction;
import org.rs09.consts.Sounds;

import static core.api.ContentAPIKt.impact;
import static core.api.ContentAPIKt.playAudio;

/**
 * The desert zone map.
 * @author Emperor
 * @author 'Vexia
 * @version 2.0
 */
@Initializable
public final class DesertZone extends MapZone implements Plugin<Object> {

    /**
     * Represents the hydrateable waterskin items.
     * academy: the emptiest first, so that a skin is drunk up before the next one is started.
     */
    private static final Item[] WATER_SKINS = new Item[] { new Item(1829), new Item(1827), new Item(1825), new Item(1823) };

    /**
     * Represents data of water vessils to dry up.
     */
    private static final int[][] VESSILS = new int[][] { { 1937, 1935 }, { 1929, 1925 }, { 1921, 1923 }, { 227, 229 }, { 4458, 1980} };

    /**
     * academy: the choc-ice, which the desert's heat makes a player eat when no waterskin holds water.
     */
    private static final int CHOC_ICE = 6794;

    /**
     * academy: ticks between drinks in ordinary clothes. Mod Ash, 16 June 2020: "The base time is 150 ticks (1:30).
     * It's reduced by having armour in these slots: -10 for hat -40 for torso -10 for hands -30 for legs -10 for shield
     * -10 for boots".
     */
    static final int BASE_DELAY = 150;

    /**
     * academy: the slots armour traps heat in, and the ticks each takes off.
     */
    private static final int[][] ARMOUR_SLOTS = new int[][] { { EquipmentContainer.SLOT_HAT, 10 }, { EquipmentContainer.SLOT_CHEST, 40 }, { EquipmentContainer.SLOT_HANDS, 10 }, { EquipmentContainer.SLOT_LEGS, 30 }, { EquipmentContainer.SLOT_SHIELD, 10 }, { EquipmentContainer.SLOT_FEET, 10 } };

    /**
     * academy: clothes that keep a player cool, and the ticks each adds (the OSRS wiki's Desert heat table, in seconds there).
     */
    private static final Map<Integer, Integer> COOL_CLOTHES = new HashMap<>();

    static {
        final int[] twenty = {
            1833, 1835, 4611, // desert shirt, robe and disguise
            6382, 6384, 6386, 6388, 6390, // desert outfit: fez, top, robes, overcoat, legs
            6392, 6394, 6396, 6398, 6400, 6402, 6404, 6406, // Menaphite headgear, top, robe and kilt, purple and red
            6786, 6787 // robes of Elidinis
        };
        for (int id : twenty) {
            COOL_CLOTHES.put(id, 20);
        }
        COOL_CLOTHES.put(1837, 10); // desert boots
        COOL_CLOTHES.put(1844, 10); // slave shirt
        COOL_CLOTHES.put(1845, 10); // slave robe
        COOL_CLOTHES.put(1846, 5); // slave boots
    }

    /**
     * academy: Pollnivneach, where nobody is thirsty: the OSRS wiki's outline of the town in its Map:Desert heat, as boxes
     * (west, south, east, north) that follow it to a tile. The mayor's house by the river is in town, the crocodiles' bank south of it is not.
     */
    private static final int[][] POLLNIVNEACH = {
        { 3328, 2944, 3358, 2948 }, { 3328, 2949, 3360, 2951 }, { 3328, 2952, 3365, 2953 }, { 3329, 2954, 3367, 2955 },
        { 3331, 2956, 3369, 2957 }, { 3332, 2958, 3372, 2959 }, { 3333, 2960, 3373, 2960 }, { 3333, 2961, 3375, 2961 },
        { 3333, 2962, 3378, 2967 }, { 3332, 2968, 3379, 2969 }, { 3331, 2970, 3380, 2973 }, { 3329, 2974, 3379, 2977 },
        { 3328, 2978, 3378, 2980 }, { 3328, 2981, 3381, 2984 }, { 3328, 2985, 3379, 2989 }, { 3330, 2990, 3379, 2991 },
        { 3330, 2992, 3377, 2992 }, { 3330, 2993, 3372, 2997 }, { 3332, 2998, 3370, 3000 }, { 3332, 3001, 3368, 3003 },
        { 3334, 3004, 3367, 3004 }, { 3336, 3005, 3367, 3007 }
    };

    /**
     * Represents the animation of drinking water.
     */
    private static final Animation ANIMATION = new Animation(829);

    /**
     * The players list.
     */
    private static final List<Player> PLAYERS = new ArrayList<>(20);

    /**
     * The water draining pulse.
     */
    private static Pulse pulse = new Pulse(1) {
        @Override
        public boolean pulse() {
            for (Player player : PLAYERS) {
                if (!player.getAttribute("tutorial:complete", false) || player.getInterfaceManager().isOpened() || player.getInterfaceManager().hasChatbox() || player.getLocks().isMovementLocked()) {
                    continue;
                }
                if (player.getAttribute("desert-delay", -1) <= GameWorld.getTicks()) {
                    effect(player);
                }
            }
            return PLAYERS.isEmpty();
        }
    };

    /**
     * Method used to handle the desert effect on the <code>Player</code>.
     * @param p the <code>Player</code>.
     */
    private static void effect(Player p) {
        p.setAttribute("desert-delay", GameWorld.getTicks() + getDelay(p));
        evaporate(p);
        if (content.quest.scabaras.ScabarasListeners.tiaraDrink(p)) return; // academy: the enchanted water tiara drinks for its wearer
        if (drink(p)) {
            return;
        }
        impact(p, RandomFunction.random(1, 11), HitsplatType.NORMAL); // academy: 1 to 10 everywhere (random leaves its top value out)
        p.getPacketDispatch().sendMessage("You start dying of thirst while you're in the desert.");
    }

    /**
     * Method used to evaporate the water vessils in the inventory.
     * @param p the <code>Player</code>
     */
    public static void evaporate(Player p) {
        for (int i = 0; i < VESSILS.length; i++) {
            if (p.getInventory().contains(VESSILS[i][0], 1)) {
                if (p.getInventory().remove(new Item(VESSILS[i][0]))) {
                    p.getInventory().add(new Item(VESSILS[i][1]));
                    p.getPacketDispatch().sendMessage("The water in your " + ItemDefinition.forId(VESSILS[i][0]).getName().toLowerCase().replace("of water", "").trim() + " evaporates in the desert heat.");
                }
            }
        }
    }

    /**
     * Method used to drink a waterskin in the inventory.
     * @param p the player.
     */
    public static boolean drink(Player p) {
        for (Item i : WATER_SKINS) {
            if (p.getInventory().containsItem(i) && p.getInventory().remove(i)) {
                p.getInventory().add(new Item(i.getId() + 2));
                p.animate(ANIMATION);
                p.getPacketDispatch().sendMessage("You take a drink of water.");
                playAudio(p, Sounds.LIQUID_2401);
                return true;
            }
        }
        // academy: with no waterskin left, a choc-ice quenches the thirst and heals as when eaten; Mod Ash, 2 December 2022: "the waterskins are checked first"
        final Item chocIce = p.getInventory().get(new Item(CHOC_ICE));
        if (chocIce != null) {
            Consumables.getConsumableById(CHOC_ICE).getConsumable().consume(chocIce, p);
            return true;
        }
        if (p.getInventory().contains(1831, 1)) {
            p.getPacketDispatch().sendMessage("Perhaps you should fill up one of your empty waterskins.");
        } else {
            p.getPacketDispatch().sendMessage("You should get a waterskin for any travelling in the desert.");
        }
        return false;
    }

    /**
     * Method used to calculate the delay to the next desert effect.
     * @param player the player.
     * @return <code>Long</code> the amount of the delay.
     */
    static int getDelay(Player player) {
        int delay = BASE_DELAY;
        for (int[] slot : ARMOUR_SLOTS) {
            final Item worn = player.getEquipment().get(slot[0]);
            if (worn == null) {
                continue;
            }
            final Integer cooling = COOL_CLOTHES.get(worn.getId());
            if (cooling != null) {
                delay += cooling;
            } else if (ServerConstants.DESERT_ARMOUR_HEAT && trapsHeat(worn, slot[0])) {
                delay -= slot[1];
            }
        }
        return delay;
    }

    /**
     * academy: whether a worn item is armour that traps the heat: it defends against blades or blows, and is not magic
     * robes, vambraces or bracers, a bracelet, or boots that are not of metal (fancy and fighting boots count as metal).
     * @param worn the worn item.
     * @param slot the equipment slot it is worn in.
     * @return {@code True} if so.
     */
    private static boolean trapsHeat(Item worn, int slot) {
        final int[] bonus = worn.getDefinition().getConfiguration(ItemConfigParser.BONUS);
        if (bonus == null || bonus.length < 8 || Math.max(bonus[5], Math.max(bonus[6], bonus[7])) <= 0) {
            return false;
        }
        final int magicAttack = bonus[3];
        if (slot == EquipmentContainer.SLOT_FEET) {
            final String name = worn.getName().toLowerCase();
            return magicAttack < 0 && !name.contains("leather") && !name.contains("snakeskin") && !name.contains("ranger")
                || name.equals("fancy boots") || name.equals("fighting boots");
        }
        if (slot == EquipmentContainer.SLOT_HANDS) {
            final String name = worn.getName().toLowerCase();
            return !name.contains("vamb") && !name.contains("brace"); // "Snakeskin v'brace", bracers and bracelets too
        }
        return magicAttack <= 0;
    }

    /**
     * Constructs a new {@code DesertZone} {@code Object}.
     */
    public DesertZone() {
        super("Desert Zone", true);
    }

    @Override
    public Plugin<Object> newInstance(Object arg) throws Throwable {
        ZoneBuilder.configure(this);
        return this;
    }

    @Override
    public Object fireEvent(String identifier, Object... args) {
        return null;
    }

    @Override
    public void configure() {
        // academy: the desert runs north past Shantay Pass (3115) on both sides of it: to 3134 in the west, 3158 by the River
        // Elid and 3170 at the Uzer Hunter area (its golden warblers, 3395, 3143). One border with exceptions, so that
        // walking about inside never leaves the zone, which would start the wait for a drink anew.
        ZoneBorders borders = new ZoneBorders(3063, 2725, 3544, 3170);
        borders.addException(new ZoneBorders(3063, 3116, 3202, 3170)); // Tutorial Island, Lumbridge Swamp
        borders.addException(new ZoneBorders(3203, 3135, 3327, 3170)); // Lumbridge Swamp, Al Kharid
        borders.addException(new ZoneBorders(3328, 3137, 3330, 3170)); // the foot of the cliffs east of Al Kharid
        borders.addException(new ZoneBorders(3331, 3139, 3331, 3170));
        borders.addException(new ZoneBorders(3332, 3146, 3333, 3170));
        borders.addException(new ZoneBorders(3334, 3159, 3394, 3170));
        borders.addException(new ZoneBorders(3291, 3116, 3318, 3134)); // Shantay Pass
        borders.addException(new ZoneBorders(3152, 2961, 3191, 2999));// Bandit
        // camp
        borders.addException(new ZoneBorders(3398, 2914, 3450, 2941));//Nardah
        borders.addException(new ZoneBorders(3410, 2883, 3450, 2941));//Nardah2
        borders.addException(new ZoneBorders(3147, 3019, 3185, 3059));// Bedabin
        borders.addException(new ZoneBorders(3217, 2881, 3248, 2914));// pyramid
        borders.addException(new ZoneBorders(3264, 2752, 3323, 2810));// Sophanem
        for (int[] box : POLLNIVNEACH) {
            borders.addException(new ZoneBorders(box[0], box[1], box[2], box[3]));
        }
        borders.addException(new ZoneBorders(3007, 4672, 3071, 4735));// agility-pyramid
        // top(region12105)
        borders.addException(new ZoneBorders(3274, 3014, 3305, 3041));// Mining
        // camp
        borders.addException(new ZoneBorders(3260, 9408, 3331, 9472));// Mining
        // camp
        register(borders);
        pulse.stop();
    }

    @Override
    public boolean enter(Entity e) {
        if (e instanceof Player) {
            Player p = (Player) e;
            if (p.getAttribute("tutorial:stage", 0) > 71) {
                return true;
            }
            p.setAttribute("desert-delay", GameWorld.getTicks() + getDelay(p));
            PLAYERS.add(p);
            if (!pulse.isRunning()) {
                pulse.restart();
                pulse.start();
                GameWorld.getPulser().submit(pulse);
            }
        }
        return true;
    }

    @Override
    public boolean leave(Entity e, boolean logout) {
        if (e instanceof Player) {
            PLAYERS.remove(e);
            e.removeAttribute("desert-delay");
        }
        return super.leave(e, logout);
    }

}