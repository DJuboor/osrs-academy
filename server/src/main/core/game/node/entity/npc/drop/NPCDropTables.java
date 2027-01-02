package core.game.node.entity.npc.drop;

import static core.api.ContentAPIKt.*;

import content.data.tables.*;
import core.cache.def.impl.NPCDefinition;
import content.skill.prayer.Bones;
import core.game.node.entity.Entity;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.node.entity.skill.Skills;
import core.game.node.item.GroundItem;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import core.game.world.map.Location;
import core.game.world.map.RegionManager;
import core.tools.RandomFunction;
import core.tools.StringUtils;
import core.game.bots.AIPlayer;
import core.game.bots.AIRepository;
import core.game.bots.GeneralBotCreator;
import core.api.utils.NPCDropTable;
import core.game.ge.GrandExchange;
import core.game.world.repository.Repository;
import core.game.system.communication.ClanRank;
import core.game.system.communication.ClanRepository;

import java.util.ArrayList;
import java.util.List;

/**
 * Holds and handles the NPC drop tables.
 * @author Emperor
 */
public final class NPCDropTables {

	/**
	 * The drop rates (0=common, 1=uncommon, 2=rare, 3=very rare).
	 */
	public static final int[] DROP_RATES = { 750, 150, 15, 5 };
	
	/**
	 * The npcs that will display drop messages
	 */
	public static final int[] MESSAGE_NPCS = { 50, 7133, 7134, 2881, 2882, 2883, 3200, 3340, 6247, 6203, 6260, 6222, 2745, 1160, 8133, 8610, 8611, 8612, 8613, 8614, 6204, 6206, 6208, 6261, 6263, 6265, 6223, 6225, 6227 };

	public NPCDropTable table = new NPCDropTable();

	/**
	 * The NPC definitions.
	 */
	private final NPCDefinition def;

	/**
	 * The main drop table size.
	 */
	private int mainTableSize;

	/**
	 * The mod rate used with this table.
	 */
	private double modRate;

	/**
	 * Constructs a new {@code NPCDropTables} {@code Object}.
	 * @param def The NPC definitions.
	 */
	public NPCDropTables(NPCDefinition def) {
		this.def = def;
	}

	/**
	 * Handles the dropping.
	 * @param npc The NPC dropping the loot.
	 * @param looter The entity gaining the loot.
	 */
	public void drop(NPC npc, Entity looter) {
		Player p = looter instanceof Player ? (Player) looter : null;
		ArrayList<Item> drops = table.roll(looter, content.skill.slayer.Superiors.rolls(npc)); // academy: a superior rolls its base's table three times
		content.skill.slayer.Superiors.unique(npc, drops); // academy: and its own roll
		npc.behavior.onDropTableRolled(npc, looter, drops);
		drops.removeIf(d -> content.activity.courtcases.CourtCases.refuse(p, d.getId())); // academy: a court summons only to one who can take a case
		int gold = platform.scaling.Drops.killCoins(npc, p); // academy: the kill_coins dial (Express): a pile of coins from every monster a person kills
		if (gold > 0) drops.add(new Item(995, gold));
		content.system.LootingBag.roll(npc, p, drops); // academy: OSRS's looting bag from Wilderness monsters
		platform.live.GameFeed.npcDrops(p, npc, drops); // academy: the game feed's drops, where the world writes it
		content.system.CollectionLog.obtain(p, drops, true); // academy: uniques go in the killer's collection log
		long coins = 0; for (Item d : drops) if (d.getId() == 995) coins += platform.scaling.Drops.coins(d).getAmount(); // academy: coins into the people (E-9), as they land (x coin_drops, as createDrop scales them)
		long kill = gold > 0 ? platform.scaling.Drops.coins(new Item(995, gold)).getAmount() : 0; // academy
		platform.market.CoinFlow.into(p, "drops", coins - kill); platform.market.CoinFlow.into(p, "kill_coins", kill); // academy
		content.system.ContainerLoot.start(p); // academy: drops that go into containers count as this kill's loot on the client
		drops.forEach(item -> createDrop(item,p,npc,npc.getDropLocation()));
		content.system.ContainerLoot.end(p, npc.getDropLocation()); // academy
	}

	public List<Item> roll (NPC npc, Entity looter, int times) {
		ArrayList<Item> drops = table.roll(looter, times);
		npc.behavior.onDropTableRolled(npc, looter, drops);
		return drops;
	}

	/**
	 * Creates a dropped item.
	 * @param item The item to drop.
	 * @param player The player getting the loot (or null).
	 * @param npc the npc.
	 * @param l The location of the NPC dropping the loot.
	 */
	public void createDrop(Item item, Player player, NPC npc, Location l) {
		if (item == null || item.getId() == 0 || l == null || item.getName().equals("null") || player == null) {
			return;
		}
		if (handleBoneCrusher(player, item)) {
			content.system.ContainerLoot.taken(player, item); // academy
			return;
		}
		if (content.minigame.dungeoneering.Herbicide.burn(player, item)) return; // academy: a carried herbicide burns the herbs chosen
		if (content.skill.prayer.PrayerUrns.fill(player, item)) return; // academy: a readied prayer urn takes accursed ashes (2011)
		if (content.system.Collectors.collect(player, npc, item)) { // academy: a carried bonecrusher or charm collector takes it
			content.system.ContainerLoot.taken(player, item); // academy: counted as loot on the client
			return;
		}
		item = content.skill.slayer.Capability.drop(player, npc, item); // academy: Duly noted's mithril bars
		item = platform.scaling.Drops.coins(item); // academy: the preset's coin drop amount
		if (!lootShares(player, npc, item) && content.skill.slayer.Capability.coins(player, item)) { // academy: the Gold accumulator takes a kill's coins (a LootShare drop's looter's, below)
			content.system.ContainerLoot.taken(player, item); // academy: counted as loot on the client
			platform.live.Progress.tookCoins(player, item.getAmount()); // academy: taken, as a pick-up is
			return;
		}
		if (content.skill.slayer.GearPickup.collect(player, item)) { // academy: the containers' top tiers take drops
			content.system.ContainerLoot.taken(player, item); // academy: counted as loot on the client
			return;
		}
		if (item.hasItemPlugin() && player != null) {
			if (!item.getPlugin().createDrop(item, player, npc, l)) {
				return;
			}
			item = item.getPlugin().getItem(item, npc);
		}
		if (!item.getDefinition().isStackable() && item.getAmount() > 1) {
			for (int i = 0; i < item.getAmount(); i++) {
				GroundItem one = GroundItemManager.create(new Item(item.getId()), l, player);
				content.system.groupfinder.RlMembers.keeps(one, player); // academy
				if (one != null) platform.agent.Fights.INSTANCE.dropped(player, one); // academy: a fight session told to loot it picks each up
			}
			return;
		}
		announceIfRare(player, item);
		if(item.getId() == 6199 && player instanceof Player){
			player.sendMessage("<col=990000>A mystery box has fallen on the ground.</col>");
		}
		sendDropMessage(player, npc.getId(), item);
		if (player == null) {
			if (item != null) {
				GroundItemManager.create(item, l);
			}
		} else {
			if (content.system.CoinShare.share(player, npc, item, l)) { // academy: CoinShare sells it and drops each member's coins
				content.boss.UniqueDrop.dropped(player, npc, item); // academy
				return;
			}
			// academy: a LootShare drop lands on the ground where the NPC dropped it, for its looter (to the
			// ground, not the inventory: a full inventory had lost a Saradomin hilt)
			Player looter = getLooter(player, npc, item);
			content.boss.UniqueDrop.dropped(looter, npc, item); // academy: OSRS's sound for a boss's unique
			if (content.skill.slayer.Capability.coins(looter, item)) { // academy: the looter's Gold accumulator takes a LootShare drop's coins
				content.system.ContainerLoot.taken(looter, item);
				platform.live.Progress.tookCoins(looter, item.getAmount());
				return;
			}
			GroundItem groundItem = GroundItemManager.create(item, l, looter);
			content.system.groupfinder.RlMembers.keeps(groundItem, looter); // academy: a Group Finder boss member's own
			if (groundItem != null && looter != null) platform.agent.Fights.INSTANCE.dropped(looter, groundItem); // academy: a rare drop a full pack can't take stops a fight session
			if(player instanceof AIPlayer) {
				AIRepository.addItem(groundItem);
			}
			GeneralBotCreator.BotScriptPulse pulse = player.getAttribute("botting:script",null);
			if(pulse != null && pulse.isRunning()){
				List<GroundItem> items = player.getAttribute("botting:drops",new ArrayList<GroundItem>());
				items.add(groundItem);
				player.setAttribute("botting:drops",items);
			}
		}
	}

	/**
	 * Gets the looting player.
	 * @param player the player.
	 * @param item the item.
	 * @return the player.
	 */
	public Player getLooter(Player player, NPC npc, Item item) {
		int itemId = item.getDefinition().isUnnoted() ? item.getId() : item.getNoteChange();
		if (lootShares(player, npc, item)) {
			Player looter = player;
			List<Player> looters = lootSharers(player, npc);
			if (looters.size() > 1) {
				int highestLsp = 0;
				for (Player p : looters) {
					if (p.getGlobalData().getLootSharePoints() > highestLsp && RandomFunction.random(10) >= 2) {
						highestLsp = p.getGlobalData().getLootSharePoints();
						looter = p;
					}
				}
				int price = item.getName().endsWith("charm") ? 100 : GrandExchange.getRecommendedPrice(itemId, false);
				looter.getGlobalData().setLootSharePoints(looter.getGlobalData().getLootSharePoints() - (price) + ((price / looters.size())));
				String colour = platform.scaling.Drops.dropColour(item, player.getInterfaceManager().isResizable() ? "<col=32CD32>" : "<col=009900>"); // academy: valuable in red
				looter.sendMessage(colour + "You received: " + item.getAmount() + " " + item.getName());
				for (Player p : looters) {
					if (p != looter) {
						p.sendMessage(colour + looter.getUsername() + " received: " + item.getAmount() + " " + item.getName());
						p.getGlobalData().setLootSharePoints(p.getGlobalData().getLootSharePoints() + price / looters.size());
					}
				}
			}
			return looter;
		}
		return player;
	}

	/** academy: whether [player]'s drop of [item] from [npc] is shared by LootShare (and so may be by CoinShare). */
	public static boolean lootShares(Player player, NPC npc, Item item) {
		return player != null && npc.getProperties().isMultiZone() && (item.getDefinition().isTradeable() || item.getName().endsWith("charm")) && sharesLoot(player, player.getCommunication().getClan()) && !player.getIronmanManager().isIronman();
	}

	/**
	 * academy: whether [p] LootShares in [clan]: their LootShare is on, the channel's "Who can LootShare" is not "No-one", and
	 * their rank in that channel reaches it. Upstream compared the member's own channel's setting, so "No-one" stopped nobody.
	 */
	public static boolean sharesLoot(Player p, ClanRepository clan) {
		return clan != null && !clan.isDefault() && p.getCommunication().isLootShare() && clan.getLootRequirement() != ClanRank.ADMINISTRATOR && clan.getRank(p).ordinal() >= clan.getLootRequirement().ordinal();
	}

	/** academy: who shares [player]'s drop from [npc]: the LootSharers of [player]'s clan chat within 16 squares of it. */
	public static List<Player> lootSharers(Player player, NPC npc) {
		List<Player> looters = new ArrayList<>(20);
		for (Player p : RegionManager.getLocalPlayers(npc.getLocation(), 16)) {
			if (p != null && p.getCommunication().getClan() == player.getCommunication().getClan() && sharesLoot(p, p.getCommunication().getClan())) {
				looters.add(p);
			}
		}
		return looters;
	}

	/**
	 * Sends the drop to players within the area.
	 * @param killer the killer.
	 * @param npcId the npcId.
	 * @param item the item.
	 */
	private void sendDropMessage(Player killer, int npcId, Item item) {
		if (!item.getName().toLowerCase().contains("bone") && !item.getName().toLowerCase().contains("ashes")) {
			for (int id : MESSAGE_NPCS) {
				if (npcId == id) {
					for (Player player : Repository.getPlayers()) {
						if (player.getLocation().getDistance(killer.getLocation()) <= 10) {
							player.sendMessage(platform.scaling.Drops.dropColour(item, player.getInterfaceManager().isResizable() ? "<col=32CD32>" : "<col=005F00>") + (player == killer ? "You received: " : killer.getUsername() + " received a drop: ") + (item.getAmount() > 1 ? StringUtils.getFormattedNumber(item.getAmount()) + " x " + item.getName() : item.getName()) + "</col>");
						}
					}
				}
			}
		}
	}
	
	/**
	 * Handles the bone crusher perk.
	 * @param player The player
	 * @param item The item
	 * @return true if successfully added experience.
	 */
	private boolean handleBoneCrusher(Player player, Item item) {
		Bones bone = Bones.forId(item.getId());
		if (bone == null) {
			return false;
		}
		if (!player.getGlobalData().isEnableBoneCrusher()) {
			return false;
		}
		player.getSkills().addExperience(Skills.PRAYER, item.getAmount() * bone.getExperience());
		return true;		
	}

	/**
	 * Gets the modRate.
	 * @return The modRate.
	 */
	public double getModRate() {
		return modRate;
	}

	/**
	 * Sets the modRate.
	 * @param modRate The modRate to set.
	 */
	public void setModRate(double modRate) {
		this.modRate = modRate;
	}

}
