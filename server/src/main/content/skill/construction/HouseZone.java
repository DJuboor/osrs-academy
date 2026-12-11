package content.skill.construction;


import content.skill.construction.StaySeated;
import core.api.Container;
import core.game.world.map.Location;
import core.net.packet.PacketRepository;
import core.net.packet.context.PlayerContext;
import core.net.packet.out.ClearMinimapFlag;
import org.rs09.consts.Items;
import core.game.node.entity.Entity;
import core.game.node.entity.player.Player;
import core.game.world.map.zone.MapZone;
import core.game.world.map.RegionManager;
import core.game.world.map.Region;
import core.game.system.task.Pulse;
import core.game.world.map.zone.ZoneType;

import static core.api.ContentAPIKt.*;

/**
 * Handles the player owned house zone.
 *
 * @author Emperor
 */
public final class HouseZone extends MapZone {

    /**
     * The house manager.
     */
    private HouseManager house;

    /**
     * The previous house region id.
     */
    private int previousRegion = -1;

    /**
     * The previous dungeon region id.
     */
    private int previousDungeon = -1;

    /**
     * Constructs the house zone object.
     */
    public HouseZone(HouseManager house) {
        super("poh-zone" + house, true);
        this.house = house;
    }

    @Override
    public void configure() {
        setZoneType(ZoneType.P_O_H.getId());
        unregisterOldRegions();
        registerRegion(house.getHouseRegion().getId());
        if (house.getDungeonRegion() != null) {
            registerRegion(house.getDungeonRegion().getId());
        }
        // academy: a rebuild in an entered house (building mode) enters no zone anew, so the instance leave tears down is set
        // here too; not before the first entry, as a leave fires while the owner is being moved in
        if (previousRegion != -1) rememberRegions();
    }

    private void rememberRegions() {
        previousRegion = house.getHouseRegion().getId();
        previousDungeon = house.getDungeonRegion() != null ? house.getDungeonRegion().getId() : -1;
    }

    private void unregisterOldRegions() {
        if (previousRegion != -1) {
            unregisterRegion(previousRegion);
        }
        if (previousDungeon != -1) {
            unregisterRegion(previousDungeon);
        }
    }

    @Override
    public boolean enter(Entity e) {
        if (e instanceof Player) {
            Player pl = (Player) e;
            registerLogoutListener(pl, "houselogout", (p) -> {
                    p.setLocation(house.getLocation().getExitLocation());
                    return kotlin.Unit.INSTANCE;
            });
            removeTimer(pl, StaySeated.STAY_SEATED_IDENTIFIER);
            if (house == pl.getHouseManager()) { rememberRegions(); house.arrived(); }
        }
        return super.enter(e);
    }

    @Override
    public boolean move(Entity e, Location from, Location to) {
        if (e instanceof Player) {
            Player p = (Player) e;
            if (getAttribute(p, StaySeated.ATTRIBUTE_SEATED, false)) {
                p.getPulseManager().clear();
                p.getWalkingQueue().reset();
                PacketRepository.send(ClearMinimapFlag.class, new PlayerContext(p));
                if (!getAttribute(p, StaySeated.ATTRIBUTE_STANDING_UP, false)) {
                    StaySeated.unseat(p, false);
                }
                return false;
            }
            if (content.skill.construction.CombatRoom.onBeam(p)) { p.getWalkingQueue().reset(); return false; } // academy: a fighter on the balance beam can't walk off it
        }
        return super.move(e, from, to);
    }

    @Override
    public void locationUpdate(Entity e, Location last) {
        if (e instanceof Player) content.skill.construction.PohZone.step((Player) e, house); // academy: dungeon traps, the oubliette floor, the combat ring
    }

    @Override
    public boolean continueAttack(Entity e, core.game.node.Node target, core.game.node.entity.combat.CombatStyle style, boolean message) {
        return content.skill.construction.PohZone.continueAttack(e, target, style, message); // academy: the combat rings' rules
    }

    @Override
    public boolean interact(Entity e, core.game.node.Node target, core.game.interaction.Option option) {
        return content.skill.construction.PohZone.interact(e, target, option, house); // academy: challenge mode locks the oubliette ladder
    }

    @Override
    public boolean death(Entity e, Entity killer) {
        if (e instanceof Player) {
            Player p = (Player) e;
            if (content.skill.construction.PohZone.death(p)) return true; // academy: a ring fight's loser stays in the house
            HouseManager.leave(p);
	        return true;
        }
        return super.death(e, killer);
    }

    @Override
    public boolean leave(Entity e, boolean logout) {
        if (e instanceof Player) {
            Player p = (Player) e;
            // academy: looking through the scrying pool takes the player out of the house for a moment; keep it standing
            if (!logout && getAttribute(p, content.skill.construction.ScryingPool.ATTRIBUTE_SCRYING, false)) {
                return true;
            }

            // if the player is moving between the dungeon and main house, don't trigger the leave sequence; academy: nor when a
            // rebuild (building mode) moves them into the new instance, house with no dungeon too (the old one is freed by
            // HouseManager.construct)
            if (house.getHouseRegion() != null && !logout) {
                // current loc
                Location dest = p.getProperties().getTeleportLocation();
                int currentRegionId = p.getLocation().getRegionId();
                int houseId = house.getHouseRegion().getId();
                int dungeonId = house.getDungeonRegion() != null ? house.getDungeonRegion().getId() : -2;

                // check if still in house
                boolean currentlyInHouse = (currentRegionId == houseId || currentRegionId == dungeonId);

                // check if moving between house regions
                int destRegionId = (dest != null) ? dest.getRegionId() : -1;
                boolean movingToHouse = (destRegionId == houseId || destRegionId == dungeonId);

                // if yes, return true and stop the leave sequence
                if (currentlyInHouse || movingToHouse) {
                    return true;
                }
            }

            remove_items(p);
            content.skill.construction.PohZone.leave(p, house); // academy: out of the ring, the dungeon's PvP and any cage
            // The below tears down the house if the owner was the one who left
            if (house == p.getHouseManager()) {
                house.expelGuests(p);
                int toRemove = previousRegion;
                int dungRemove = previousDungeon;
                previousRegion = previousDungeon = -1; // academy: torn down: the next build is entered afresh
                // academy: the instance is taken now and removed only while it still holds its ids: upstream looked the ids up a
                // tick later and removed whatever held them by then, another house or a Clan Wars arena if the instance had
                // been removed and its place given out in between
                final Region r = RegionManager.forId(toRemove);
                final Region dr = dungRemove != -1 ? RegionManager.forId(dungRemove) : null;
                submitWorldPulse(new Pulse(1) {
                    public boolean pulse() {
                        // academy: the owner is back in this instance, or on the way in, before it came down: it stays, and
                        // the next leave takes it down. Taken down under them, it would leave them on a tile of no house,
                        // and the unforced flagInactive after it, with them viewing it, would flag it active again, so
                        // every way home after would go to that same tile
                        if (!logout && house.getHouseRegion() == r && (house.isInHouse(p) || house.isEntering())) return true;
                        content.skill.construction.HouseGuards.clearIn(house, p, toRemove, dungRemove); // academy: the old instance's guards go with it
                        if (RegionManager.getRegionCache().get(toRemove) == r) {
                            unregisterRegion(toRemove); // before the removal, which flags it inactive (forced): after it, the id would name a new empty region
                            RegionManager.removeRegion(toRemove);
                        }
                        if (dr != null && RegionManager.getRegionCache().get(dungRemove) == dr) {
                            unregisterRegion(dungRemove);
                            RegionManager.removeRegion(dungRemove);
                        }
                        return true;
                    }
                });
            }
            // Clear logout listener and original-loc (if appropriate)
            clearLogoutListener(p, "houselogout");
            if (!getAttribute(p, "kidnapped-by-random", false)) {
                removeAttribute(p, "/save:original-loc");
            }
            return true;
        }
        return true;
    }

    private void remove_items(Player p) {
        for (int item = Items.KETTLE_7688; item <= Items.CHEFS_DELIGHT_7755; item++) {//Removes all PoH versions of tea and beer barrel-related items
            removeAll(p, item, Container.INVENTORY);
            removeAll(p, item, Container.BoB);
        }
    }
}
