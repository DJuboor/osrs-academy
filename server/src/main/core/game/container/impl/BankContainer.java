package core.game.container.impl;

import core.ServerConstants;
import core.api.IfaceSettingsBuilder;
import core.game.component.Component;
import core.game.container.*;
import core.game.container.access.InterfaceContainer;
import core.game.node.entity.player.Player;
import core.game.node.entity.player.link.IronmanMode;
import core.game.node.item.Item;
import core.game.system.config.ItemConfigParser;
import core.game.world.GameWorld;
import core.net.packet.PacketRepository;
import core.net.packet.context.ContainerContext;
import core.net.packet.out.ContainerPacket;
import kotlin.ranges.IntRange;
import org.rs09.consts.Vars;

import static core.api.ContentAPIKt.*;


/**
 * Represents the bank container.
 * @author Emperor
 */
public final class BankContainer extends Container {

	/**
	 * The bank container size.
	 */
	public static final int SIZE = ServerConstants.BANK_SIZE;
	
	/**
	 * The maximum amount of bank tabs
	 */
	public static final int TAB_SIZE = 11;
	
	/**
	 * The player reference.
	 */
	private Player player;

	/**
	 * The bank listener.
	 */
	private final BankListener listener;

	/**
	 * If the bank is open.
	 */
	private boolean open;
	
	/**
	 * The last x-amount entered.
	 */
	private int lastAmountX = 50;
	
	/**
	 * The current tab index.
	 */
	private int tabIndex = 10;
	
	/**
	 * The tab start indexes.
	 */
	private final int[] tabStartSlot = new int[TAB_SIZE];

	/**
	 * Construct a new {@code BankContainer} {@code Object}.
	 * @param player The player reference.
	 */
	public BankContainer(Player player) {
		super(SIZE, ContainerType.ALWAYS_STACK, SortType.HASH);
		super.register(listener = new BankListener(player));
		this.player = player;
	}

	/**
	 * Method used to open the deposit box.
	 */
	public void openDepositBox() {
		if (platform.rl.Seat.seated(player)) { // academy: a kit the world lent for a duel (platform.rl.Seat) is never banked
			player.sendMessage("You can't bank in a duel's kit.");
			return;
		}
		player.getInterfaceManager().open(new Component(11)).setCloseEvent((player, c) -> {
			player.getInterfaceManager().openDefaultTabs();
			return true;
		});
		player.getInterfaceManager().removeTabs(0, 1, 2, 3, 4, 5, 6);
		refreshDepositBoxInterface();
	}

	/**
	 * Invalidates the visual state of deposit box interface
	 * forcing the client to re-draw the items
	 */
	public void refreshDepositBoxInterface()
	{
		InterfaceContainer.generateItems(
			player,
			player.getInventory().toArray(),
			new String[] {
				"Examine",
				"Deposit-X",
				"Deposit-All",
				"Deposit-10",
				"Deposit-5",
				"Deposit-1"
			}, 11, 15, 5, 7
		);
	}

	/**
	 * Open the bank.
	 */
	public void open() {
		// basic stuff
		if (open) {
			return;
		}
		if (platform.rl.Seat.seated(player)) { // academy: a kit the world lent for a duel (platform.rl.Seat) is never banked
			player.sendMessage("You can't bank in a duel's kit.");
			return;
		}
		if (player.getIronmanManager().checkRestriction(IronmanMode.ULTIMATE)) {
			return;
		}
		if (!player.getBankPinManager().isUnlocked() && !GameWorld.getSettings().isDevMode()) {
			player.getBankPinManager().openType(1);
			return;
		}
		tidy(); // academy: a bank whose tabs and items came apart opens whole
		player.getInterfaceManager().openComponent(762).setCloseEvent((player, c) -> {
			BankContainer.this.close();
			return true;
		});
		// send interface settings
		int settings = new IfaceSettingsBuilder().enableOptions(new IntRange(0, 5)).enableExamine().enableSlotSwitch().setInterfaceEventsDepth(1).build(); // academy: depth 1 lets the backpack beside the bank drag (a drag was a click, a deposit)
		player.getPacketDispatch().sendIfaceSettings(settings, 0, 763, 0, 27);
		player.getPacketDispatch().sendRunScript(1451, ""); // academy: as open(Player) does; without it the grid's rebuilds on a tab change sometimes drew nothing
		player.getBank().setTabConfigurations();
		player.getBank().sendBankSpace();
		// now we can open the bank
		player.getInterfaceManager().openSingleTab(new Component(763));
		// now we can populate the bank
		refresh();
		player.getInventory().refresh();
		player.getInventory().getListeners().add(listener);
		setVarp(player, 1249, lastAmountX);
		open = true;
	}
	
	public void open(Player player) {
		// basic stuff, again
		if (open) {
			return;
		}
		if (platform.rl.Seat.seated(player)) { // academy: a kit the world lent for a duel (platform.rl.Seat) is never banked
			player.sendMessage("You can't bank in a duel's kit.");
			return;
		}
		if (player.getIronmanManager().checkRestriction(IronmanMode.ULTIMATE)) {
			return;
		}
		if (!player.getBankPinManager().isUnlocked() && !GameWorld.getSettings().isDevMode()) {
			player.getBankPinManager().openType(1);
			return;
		}
		tidy(); // academy: as open()
		player.getInterfaceManager().openComponent(762).setCloseEvent((player1, c) -> {
			BankContainer.this.close();
			return true;
		});
		// send interface settings, again, but more
		player.getPacketDispatch().sendIfaceSettings(1278, 73, 762, 0, SIZE);
		int settings = new IfaceSettingsBuilder().enableOptions(new IntRange(0,5)).enableExamine().enableSlotSwitch().setInterfaceEventsDepth(1).build(); // academy: as above
		player.getPacketDispatch().sendIfaceSettings(settings, 0, 763, 0, 27);
		player.getPacketDispatch().sendRunScript(1451, "");
		player.getBank().setTabConfigurations();
		player.getBank().sendBankSpace();
		// now we can open the bank
		player.getInterfaceManager().openSingleTab(new Component(763));
		// now we can populate the bank
		refresh(listener);
		player.getInventory().refresh();
		player.getInventory().getListeners().add(player.getBank().listener);
		setVarp(player, 1249, lastAmountX);
		open = true;
	}

	/**
	 * academy: the whole bank to the player's client, open or not: its copy, which the client's Bank Memory reads, is right
	 * from here on, as every change is sent too. Nothing while the bank's PIN hides it.
	 */
	public void send() {
		if (hidden(player)) {
			return;
		}
		PacketRepository.send(ContainerPacket.class, new ContainerContext(player, 762, 64000, 95, content.interfaces.PotionStore.view(player, toArray()), capacity(), false));
	}

	/** academy: whether the bank waits for its PIN, as open() asks: what is in it is no one's to see until then (BankPinManager sends it). */
	public static boolean hidden(Player player) {
		return !player.getBankPinManager().isUnlocked() && !GameWorld.getSettings().isDevMode();
	}

	/** academy: whether the PIN comes first, its pad opened if so: for what takes from the bank, or coins kept elsewhere, without open(). */
	public static boolean asksPin(Player player) {
		if (!hidden(player)) {
			return false;
		}
		player.getBankPinManager().openType(0);
		return true;
	}

	/**
	 * Closes the bank.
	 */
	public void close() {
		open = false;
		content.interfaces.banksort.BankSetupScreen.close(player); // academy: and the setup screen over it
		content.system.groupironman.GroupStorage.closed(player); // academy: the window's group side goes with it
		player.getInventory().getListeners().remove(listener);
		player.getInterfaceManager().closeSingleTab();
		player.removeAttribute("search");
		player.getPacketDispatch().sendRunScript(571, "");
	}

	/**
	 * Adds an item to the bank container.
	 * @param slot The item slot.
	 * @param amount The amount.
	 */
	public int addItem(int slot, int amount) { // academy: how many went in
		if (slot < 0 || slot > player.getInventory().capacity() || amount < 1) {
			return 0;
		}
		Item item = player.getInventory().get(slot);
		if (item == null) {
			return 0;
		}
		if (content.interfaces.PotionStore.takes(player, item)) { // academy: a potion into the potion storage, as doses
			return content.interfaces.PotionStore.deposit(player, slot, amount);
		}

		if (!item.getDefinition().getConfiguration(ItemConfigParser.BANKABLE, true)) {
			player.sendMessage("A magical force prevents you from banking this item");
			return 0;
		}

		int maximum = player.getInventory().getAmountHash(item); // academy: copies at this charge only (Container.removeHash)
		if (amount > maximum) {
			amount = maximum;
		}

		item = new Item(item.getId(), amount, item.getCharge());
		Item add = item.toUnnotedItem();

		int maxCount = getMaximumAdd(add);
		if (amount > maxCount) {
			add.setAmount(maxCount);
			item.setAmount(maxCount);
			if (maxCount < 1) {
				player.getPacketDispatch().sendMessage("There is not enough space left in your bank.");
				return 0;
			}
		}

		if (!player.getInventory().removeHash(item, slot, false)) {
			return 0;
		}
		deposit(add, true); // academy: into its tab
		player.getInventory().update();
		return item.getAmount();
	}

	/**
	 * academy: adds a deposited item (unnoted): onto its stack or placeholder if it has one, else into the tab being viewed,
	 * or viewing all, into the "new" tab. Deposit-all and the familiar's dump come here too, not only one-by-one.
	 */
	public boolean deposit(Item add, boolean fireListener) {
		if (add.getAmount() > 0 && content.interfaces.PotionStore.routes(player, add.getId())) {
			return content.interfaces.PotionStore.store(player, add); // academy: a kind shown in the bank: its potions into the potion storage
		}
		tidy();
		int preferredSlot = -1;
		// academy: a placeholder of another variant in its family (a recoloured Max cape) is its slot too, now showing this variant.
		// It takes the item's charge as well: the bank stacks by id and charge, so a charged item (a hood holding a slayer
		// helmet, the slayer helmet (ring)) missed its own placeholder, made at the default charge, and opened a new slot.
		if (getSlotHash(add) < 0) {
			for (int i = 0; i < capacity(); i++) {
				Item it = get(i);
				if (it != null && it.getAmount() < 1 && content.item.ItemFamily.same(it.getId(), add.getId())) {
					setPlaceholder(new Item(add.getId(), 0, add.getCharge()), i);
					content.interfaces.banksort.BankSetups.became(player, it.getId(), add.getId()); // and its cell in the sorted bank
					break;
				}
			}
		}
		// a placeholder (amount 0) is the item's slot already; contains(id, 1) missed it and opened a second slot
		int sorted = content.interfaces.banksort.BankSetups.tabFor(player, add.getId()); // where the player's bank sort puts it, 0 without one
		int twin = getSlot(add);
		int target = twin < 0 ? newItemTab(sorted) : getSlotHash(add) < 0 && freeSlot() >= 0 ? getTabByItemSlot(twin) : -1; // at another charge it is a stack of its own, beside the one there is
		if (target > 0) {
			preferredSlot = twin < 0 ? tabStartSlot[target] + getItemsInTab(target) : twin + 1;
			insert(freeSlot(), preferredSlot, false);
			increaseTabStartSlots(target);
		}
		boolean added = super.add(add, fireListener, preferredSlot);
		if (target > 0) {
			setTabConfigurations();
			sendNewItemsTab();
			content.interfaces.banksort.BankSetups.settle(player); // academy: a tab the sorted bank makes again, to its place
		}
		return added;
	}

	/**
	 * Takes a item from the bank container and adds one to the inventory
	 * container.
	 * @param slot The slot.
	 * @param amount The amount.
	 */
	public void takeItem(int slot, int amount) {
		if (slot < 0 || slot > super.capacity() || amount <= 0) {
			return;
		}
		Item item = get(slot);
		if (item == null || item.getAmount() < 1) { // academy: a placeholder has nothing to withdraw
			return;
		}
		if (amount > item.getAmount()) {
			amount = item.getAmount(); // It always stacks in the bank.
		}
		item = new Item(item.getId(), amount, item.getCharge());
		int noteId = item.getDefinition().getNoteId();
		// academy: a used item (a charge not a new one's) comes out unnoted: a stack of notes takes the charge of the last added
		Item add = isNoteItems() && noteId > 0 && item.getCharge() == 1000 ? new Item(noteId, amount, item.getCharge()) : item;
		int maxCount = player.getInventory().getMaximumAdd(add);
		if (amount > maxCount) {
			item.setAmount(maxCount);
			add.setAmount(maxCount);
			if (maxCount < 1) {
				player.getPacketDispatch().sendMessage("Not enough space in your inventory.");
				return;
			}
		}
		if (isNoteItems() && noteId < 0) {
			player.getPacketDispatch().sendMessage("This item can't be withdrawn as a note.");
			add = item;
		}
		if (super.remove(item, slot, false)) {
			player.getInventory().add(add, false);
		}
		// academy: with placeholders on, an emptied slot keeps the item at amount 0, where the next deposit of it goes
		if (get(slot) == null && getAttribute(player, "/save:academy:bank-placeholders", false)) {
			setPlaceholder(new Item(item.getId(), 0), slot);
			update();
		} else if (get(slot) == null) {
			int tabId = getTabByItemSlot(slot);
			decreaseTabStartSlots(tabId);
			shift();
		} else update();
		player.getInventory().update();
	}

	/**
	 * academy: takes an amount of the item at a slot out of the bank, to no container (the seed box's Fill), with
	 * takeItem's slot bookkeeping: an emptied slot keeps a placeholder, or closes up with its tab one shorter.
	 */
	public boolean removeFromSlot(int slot, int amount) {
		Item item = get(slot);
		if (item == null || amount < 1 || amount > item.getAmount() || !super.remove(new Item(item.getId(), amount, item.getCharge()), slot, false)) {
			return false;
		}
		if (get(slot) == null && getAttribute(player, "/save:academy:bank-placeholders", false)) {
			setPlaceholder(new Item(item.getId(), 0), slot);
			update();
		} else if (get(slot) == null) {
			decreaseTabStartSlots(getTabByItemSlot(slot));
			shift();
		} else update();
		return true;
	}

	/**
	 * academy: moves an item from one slot to another as insert mode does, and when that crosses into another tab, moves
	 * the tabs' boundaries between them by one, so the item lands in the tab it was dropped in and no neighbour changes
	 * tab (Container.insert alone left the boundaries, and an item next to them crossed over). A tab left empty closes.
	 */
	public void insertItem(int fromSlot, int toSlot) {
		if (tidy() || get(fromSlot) == null || get(toSlot) == null) {
			return; // the slots were of a bank that has moved since, or one is no item's: nothing to insert before
		}
		int from = getTabByItemSlot(fromSlot), to = getTabByItemSlot(toSlot);
		insert(fromSlot, toSlot, false);
		if (from < to) {
			for (int t = from + 1; t <= to; t++) {
				tabStartSlot[t]--;
			}
		} else if (from > to) {
			for (int t = to + 1; t <= from; t++) {
				tabStartSlot[t]++;
			}
		}
		if (from != to && from != 0 && from != 10 && getItemsInTab(from) == 0) {
			collapseTab(from);
		}
		refresh();
		setTabConfigurations();
	}

	/** academy: the tab new items go to while viewing all: 0 not chosen yet (made when one comes), -1 off, else the tab. */
	private static final String NEW_ITEMS_TAB = "/save:academy:bank-new-tab";
	private static final int LAST_TAB = 8; // the interface's tab buttons: 39 down to 25
	public static final int VARP_NEW_ITEMS_TAB = 3403; // the mark the academy client draws on it; 0 none

	/** academy: whether the player chose the tab for new items ("New items here"), or the bank made it by itself. */
	private static final String NEW_ITEMS_CHOSEN = "/save:academy:bank-new-chosen";

	public int getMarkedTab() {
		return getAttribute(player, NEW_ITEMS_TAB, 0);
	}

	public boolean isMarkChosen() {
		return getAttribute(player, NEW_ITEMS_CHOSEN, false);
	}

	public void setMarkChosen(boolean chosen) {
		if (chosen) {
			setAttribute(player, NEW_ITEMS_CHOSEN, true);
		} else {
			removeAttribute(player, NEW_ITEMS_CHOSEN);
		}
	}

	/** academy: the tab a new item goes to: the one the bank's sort has for it ([sorted], 0 none), else the one being viewed, else the "new" tab; -1 for no tab. */
	private int newItemTab(int sorted) {
		return sorted != 0 ? sorted : tabIndex != 0 && tabIndex != 10 ? tabIndex : newItemsTab();
	}

	/** academy: the tab a new item goes to while viewing all, making it if it isn't there; -1 for no tab. */
	int newItemsTab() {
		int marked = getAttribute(player, NEW_ITEMS_TAB, 0);
		if (marked < 0) {
			return -1;
		}
		if (marked >= 1 && marked <= LAST_TAB && getItemsInTab(marked) > 0) {
			return marked;
		}
		for (int tab = 1; tab <= LAST_TAB; tab++) {
			if (getItemsInTab(tab) == 0) {
				setAttribute(player, NEW_ITEMS_TAB, tab);
				return tab;
			}
		}
		return -1;
	}

	/**
	 * academy: "New items here": a tab, or (0, on View all) no tab: new items stay at the end. On a tab holding nothing (the
	 * "+" after the last one) it is "not chosen": the next new item makes that tab, and the mark waits for it.
	 */
	public void setNewItemsTab(int tab) {
		setMarkChosen(tab >= 1 && tab <= LAST_TAB);
		setAttribute(player, NEW_ITEMS_TAB, tab < 1 ? -1 : tab <= LAST_TAB && getItemsInTab(tab) > 0 ? tab : 0);
		sendNewItemsTab();
	}

	/** academy: the mark the client draws: only ever on a tab that holds something. */
	public void sendNewItemsTab() {
		int marked = getAttribute(player, NEW_ITEMS_TAB, 0);
		setVarp(player, VARP_NEW_ITEMS_TAB, marked >= 1 && marked <= LAST_TAB && getItemsInTab(marked) > 0 ? marked : 0);
	}

	/** academy: a tab dropped on: one past the first empty tab is that one (the "+"); 10 is View all. */
	private int dropTab(int tab) {
		while (tab != 10 && tab > 1 && getItemsInTab(tab - 1) == 0) {
			tab--;
		}
		return tab;
	}

	/** academy: the bank's item in [slot] to the end of [tab] (10, View all: out of the tabs, to the end); a tab left empty closes. */
	public void moveToTab(int slot, int tab) {
		tab = dropTab(tab);
		if (tab > LAST_TAB && tab != 10) {
			return; // all eight tabs hold something: there is no ninth
		}
		int secondSlot = tab != 10 ? tabStartSlot[tab] + getItemsInTab(tab) : freeSlot() < 0 ? capacity() : freeSlot();
		int from = getTabByItemSlot(slot);
		if (secondSlot > slot) {
			insert(slot, secondSlot - 1);
		} else if (slot > secondSlot) {
			insert(slot, secondSlot);
		}
		increaseTabStartSlots(tab);
		decreaseTabStartSlots(from);
		setTabConfigurations();
	}

	/**
	 * academy: a backpack item dragged onto a bank tab, as OSRS: all of it deposited into that tab, at its end; one banked in
	 * another tab moves there with it. A potion the potion storage takes goes there as any deposit of it does.
	 */
	public void depositIntoTab(int inventorySlot, int tab) {
		Item item = inventorySlot >= 0 && inventorySlot < player.getInventory().capacity() ? player.getInventory().get(inventorySlot) : null;
		if (item == null) {
			return;
		}
		Item banked = item.toUnnotedItem();
		addItem(inventorySlot, player.getInventory().getAmount(item));
		int slot = getSlot(banked);
		if (slot >= 0 && getTabByItemSlot(slot) != dropTab(tab)) {
			moveToTab(slot, tab);
		}
	}

	/**
	 * academy: the tabs' boundaries and the items made to agree again. Each tab's items close up (a slot emptied without the
	 * boundaries hearing of it left a hole, and the next shift slid every later tab's first item into the tab before and
	 * left the last tab, the "new" one, counting slots that hold nothing: one player's bank had six empty places before
	 * the item in its New tab); a tab left with nothing
	 * goes, the later ones moving down with the "new" mark and the view on theirs; the items outside tabs follow the
	 * last tab. A view of a tab that is not there goes back to all. True when anything moved (the client is sent the
	 * bank again, if it is open): slots a client named before that are stale.
	 */
	public boolean tidy() {
		final int main = TAB_SIZE - 1, capacity = capacity();
		int[] bounds = new int[TAB_SIZE + 1];
		for (int t = 1; t <= main; t++) {
			bounds[t] = Math.max(bounds[t - 1], Math.min(capacity, tabStartSlot[t]));
		}
		bounds[TAB_SIZE] = capacity;
		Item[] order = new Item[capacity];
		int[] starts = new int[TAB_SIZE], renumbered = new int[TAB_SIZE];
		int slot = 0, tabs = 0;
		for (int i = 0; i < bounds[1]; i++) { // what precedes tab 1 (nothing, in a bank the game made) stays there
			if (get(i) != null) {
				order[slot++] = get(i);
			}
		}
		for (int t = 1; t <= main; t++) {
			if (t == main) {
				for (int i = tabs + 1; i <= main; i++) {
					starts[i] = slot;
				}
			}
			int before = slot;
			for (int i = bounds[t]; i < bounds[t + 1]; i++) {
				if (get(i) != null) {
					order[slot++] = get(i);
				}
			}
			if (t < main && slot > before) {
				starts[++tabs] = before;
				renumbered[t] = tabs;
			}
		}
		boolean moved = !java.util.Arrays.equals(starts, tabStartSlot);
		for (int i = 0; i < capacity; i++) {
			if (order[i] != get(i)) {
				moved = true;
				replace(order[i], i, false);
			}
		}
		System.arraycopy(starts, 0, tabStartSlot, 0, TAB_SIZE);
		int marked = getAttribute(player, NEW_ITEMS_TAB, 0);
		if (marked >= 1 && marked < main && renumbered[marked] != marked) {
			setAttribute(player, NEW_ITEMS_TAB, renumbered[marked]);
			setMarkChosen(renumbered[marked] > 0 && isMarkChosen());
		}
		if (tabIndex >= 1 && tabIndex < main && renumbered[tabIndex] != tabIndex) {
			setTabIndex(renumbered[tabIndex]);
		}
		content.interfaces.banksort.BankSetups.renumbered(player, renumbered, false); // academy: the sorted bank's tabs follow theirs
		if (moved && open) {
			refresh();
			sendNewItemsTab();
		}
		return moved;
	}

	/**
	 * academy: an item taken out behind the bank's back (a quest's or a skill's bank.remove) closes its slot as a withdrawal
	 * does, its tab one shorter and a tab left empty gone; no placeholder, nothing was withdrawn. The bank's own
	 * withdrawals go by Container's remove and keep their own books.
	 */
	@Override
	public boolean remove(Item item, int slot, boolean fireListener) {
		if (!super.remove(item, slot, false)) {
			return false;
		}
		if (get(slot) == null) {
			decreaseTabStartSlots(getTabByItemSlot(slot));
			shift();
		} else if (fireListener) {
			update();
		}
		return true;
	}

	/**
	 * academy: a tab dragged onto another takes its place, the tabs between shifting over, as OSRS's. Their items move with
	 * them (placeholders too), and the "new" mark and the tab being viewed follow theirs. Onto an empty tab: to the end.
	 */
	public void moveTab(int from, int to) {
		if (tidy() || from < 1 || from > LAST_TAB || to < 1 || to > LAST_TAB || getItemsInTab(from) == 0) {
			return;
		}
		int used = 0;
		for (int tab = 1; tab <= LAST_TAB; tab++) {
			if (getItemsInTab(tab) > 0) {
				used = tab;
			}
		}
		to = Math.min(to, used);
		if (from == to) {
			return;
		}
		java.util.List<Integer> order = new java.util.ArrayList<>();
		for (int tab = 1; tab <= LAST_TAB; tab++) {
			order.add(tab);
		}
		order.remove(Integer.valueOf(from));
		order.add(to - 1, from);
		int[] oldStart = tabStartSlot.clone();
		Item[][] items = new Item[LAST_TAB + 1][];
		for (int tab = 1; tab <= LAST_TAB; tab++) {
			items[tab] = new Item[oldStart[tab + 1] - oldStart[tab]];
			for (int i = 0; i < items[tab].length; i++) {
				items[tab][i] = get(oldStart[tab] + i);
			}
		}
		int slot = oldStart[1];
		for (int place = 1; place <= LAST_TAB; place++) {
			int tab = order.get(place - 1);
			tabStartSlot[place] = slot;
			for (Item item : items[tab]) {
				replace(item, slot++, false);
			}
		}
		int marked = getAttribute(player, NEW_ITEMS_TAB, 0);
		if (marked >= 1 && marked <= LAST_TAB) {
			setAttribute(player, NEW_ITEMS_TAB, order.indexOf(marked) + 1);
		}
		if (tabIndex >= 1 && tabIndex <= LAST_TAB) {
			setTabIndex(order.indexOf(tabIndex) + 1);
		}
		int[] now = new int[TAB_SIZE];
		for (int tab = 1; tab <= LAST_TAB; tab++) {
			now[tab] = order.indexOf(tab) + 1;
		}
		content.interfaces.banksort.BankSetups.renumbered(player, now, false);
		refresh();
		setTabConfigurations();
		sendNewItemsTab();
	}

	/**
	 * academy: the bank in another order. [slots] names every filled slot once, as they are to follow each other; the first of [sizes] of them are
	 * tab 1, and so on, the rest outside the tabs. [marked]: the tab for new items, as it is kept; [view]: the one looked at, 0 all. Anything else
	 * moves nothing and is false: whatever asks for an order, no item is made, lost, split or joined by it.
	 */
	public boolean rearrange(int[] slots, int[] sizes, int marked, int view) {
		int count = itemCount(), tabbed = 0;
		for (int size : sizes) {
			if (size < 1) {
				return false;
			}
			tabbed += size;
		}
		if (slots.length != count || sizes.length > LAST_TAB || tabbed > count) {
			return false;
		}
		Item[] order = new Item[count];
		boolean[] named = new boolean[count];
		for (int i = 0; i < count; i++) {
			int slot = slots[i];
			if (slot < 0 || slot >= count || named[slot] || get(slot) == null) {
				return false;
			}
			named[slot] = true;
			order[i] = get(slot);
		}
		for (int i = 0; i < count; i++) {
			replace(order[i], i, false);
		}
		for (int tab = 1, start = 0; tab < TAB_SIZE; tab++) {
			tabStartSlot[tab] = start;
			start += tab <= sizes.length ? sizes[tab - 1] : 0;
		}
		tabStartSlot[0] = 0;
		setAttribute(player, NEW_ITEMS_TAB, marked);
		if (marked < 1) {
			setMarkChosen(false);
		}
		setTabIndex(view);
		refresh();
		setTabConfigurations();
		sendNewItemsTab();
		return true;
	}

	/**
	 * academy: a placeholder (amount 0) put in a slot stays one. Container.replace empties a slot it is given amount 0,
	 * so an insert across a placeholder (which replaces slot by slot), a swap with one, or a shift lost it, and the
	 * items after it slid back across the tabs' fixed boundaries.
	 */
	@Override
	public Item replace(Item item, int slot, boolean fireListener) {
		if (item != null && item.getAmount() == 0) {
			Item old = get(slot);
			setPlaceholder(item, slot);
			if (fireListener) {
				update();
			}
			return old;
		}
		return super.replace(item, slot, fireListener);
	}

	/**
	 * academy: removes the placeholder at a slot (an item at amount 0), closing the gap as a withdrawal does.
	 * @param slot The slot.
	 */
	public void releasePlaceholder(int slot) {
		Item item = get(slot);
		if (item == null || item.getAmount() != 0) {
			return;
		}
		super.replace(null, slot, false);
		decreaseTabStartSlots(getTabByItemSlot(slot));
		shift();
		player.getInventory().update();
	}

	/**
	 * academy: puts a placeholder of [id] where a new item would go (the tab being viewed, or the "new" tab): a potion kind's
	 * linked slot (PotionStore.show). False when the bank has no free slot.
	 */
	public boolean addPlaceholder(int id) {
		tidy();
		int target = newItemTab(content.interfaces.banksort.BankSetups.tabFor(player, id));
		int free = freeSlot(), slot = free;
		if (free < 0) {
			return false;
		}
		if (target > 0) {
			slot = tabStartSlot[target] + getItemsInTab(target);
			insert(free, slot, false);
			increaseTabStartSlots(target);
		}
		setPlaceholder(new Item(id, 0), slot);
		setTabConfigurations();
		sendNewItemsTab();
		content.interfaces.banksort.BankSetups.settle(player);
		return true;
	}

	/** academy: Container.shift re-adds every item: none of them is a new deposit (see add). */
	private boolean shifting;

	@Override
	public void shift() {
		shifting = true;
		try {
			super.shift();
		} finally {
			shifting = false;
		}
	}

	/** academy: what reaches the bank by its plain add (a quest's, a collector's): a kind shown in the bank goes to the potion storage. */
	@Override
	public boolean add(Item item, boolean fireListener, int preferredSlot) {
		if (!shifting && player != null && item.getAmount() > 0 && content.interfaces.PotionStore.routes(player, item.getId())) {
			return content.interfaces.PotionStore.store(player, item);
		}
		return super.add(item, fireListener, preferredSlot);
	}

	/**
	 * academy: removes every placeholder; returns how many there were. A potion kind's linked slot (PotionStore) stays.
	 */
	public int releasePlaceholders() {
		int released = 0;
		for (int slot = capacity() - 1; slot >= 0; slot--) {
			Item item = get(slot);
			if (item != null && item.getAmount() == 0 && content.interfaces.PotionStore.linked(player, item.getId()) == null) {
				releasePlaceholder(slot);
				released++;
			}
		}
		return released;
	}

	/**
	 * Updates the last x-amount entered.
	 * @param amount The amount to set.
	 */
	public void updateLastAmountX(int amount) {
		this.lastAmountX = amount;
		setVarp(player, 1249, amount);
	}
	
	/**
	 * Gets the tab the item slot is in.
	 * @param itemSlot The item slot.
	 * @return The tab index.
	 */
	public int getTabByItemSlot(int itemSlot) {
		int tabId = 0;
		for (int i = 0; i < tabStartSlot.length; i++) {
			if (itemSlot >= tabStartSlot[i]) {
				tabId = i;
			}
		}
		return tabId;
	}
	
	/**
	 * Increases a tab's start slot.
	 * @param startId The start id.
	 */
	public void increaseTabStartSlots(int startId) {
		for (int i = startId + 1; i < tabStartSlot.length; i++) {
			tabStartSlot[i]++;
		}
	}

	/**
	 * Decreases a tab's start slot.
	 * @param startId The start id.
	 */
	public void decreaseTabStartSlots(int startId) {
		if (startId == 10) {
			return;
		}
		for (int i = startId + 1; i < tabStartSlot.length; i++) {
			tabStartSlot[i]--;
		}
		if (getItemsInTab(startId) == 0) {
			collapseTab(startId);
		}
	}
	
	/**
	 * Gets the array index for a tab.
	 * @param tabId The tab id.
	 * @return The array index.
	 */
	public static int getArrayIndex(int tabId) {
		if (tabId == 41 || tabId == 74) {
			return 10;
		}
		int base = 39;
		for (int i = 1; i < 10; i++) {
			if (tabId == base) {
				return i;
			}
			base -= 2;
		}
		return -1;
	}
	
	/**
	 * Sends the bank space values on the interface.
	 */
	public void sendBankSpace() {
		int linked = 0; // academy: a potion kind's linked slot takes no bank space
		for (Item item : toArray()) {
			if (item != null && item.getAmount() == 0 && content.interfaces.PotionStore.linked(player, item.getId()) != null) {
				linked++;
			}
		}
		setVarc(player, 192, capacity() - freeSlots() - linked);
	}
	
	/**
	 * Collapses a tab.
	 * @param tabId The tab index.
	 */
	public void collapseTab(int tabId) {
		if (tabId < 1) { // academy: "View all" (0) has an op of its own now, and nothing to collapse
			return;
		}
		// academy: the "new" tab's mark stays on its tab as the later tabs close up
		int marked = getAttribute(player, NEW_ITEMS_TAB, 0);
		if (marked == tabId) {
			setAttribute(player, NEW_ITEMS_TAB, 0);
			setMarkChosen(false);
		} else if (marked > tabId) {
			setAttribute(player, NEW_ITEMS_TAB, marked - 1);
		}
		// academy: and the view on its tab: the closed tab's goes back to all (it showed an empty tab that was no longer there)
		if (tabIndex == tabId) {
			setTabIndex(0);
		} else if (tabIndex > tabId && tabIndex < TAB_SIZE - 1) {
			setTabIndex(tabIndex - 1);
		}
		int size = getItemsInTab(tabId);
		int[] now = new int[TAB_SIZE];
		for (int tab = 1; tab <= LAST_TAB; tab++) {
			now[tab] = tab < tabId ? tab : tab - 1;
		}
		now[tabId] = 0;
		content.interfaces.banksort.BankSetups.renumbered(player, now, size > 0); // academy: the sorted bank's tabs follow theirs
		Item[] tempTabItems = new Item[size];
		for (int i = 0; i < size; i++) {
			tempTabItems[i] = get(tabStartSlot[tabId] + i);
			replace(null, tabStartSlot[tabId] + i, false);
		}
		shift();
		for (int i = tabId; i < tabStartSlot.length - 1; i++) {
			tabStartSlot[i] = tabStartSlot[i + 1] - size;
		}
		tabStartSlot[10] = tabStartSlot[10] - size;
		for (int i = 0; i < size; i++) {
			int slot = freeSlot();
			replace(tempTabItems[i], slot, false);
		}
		refresh(); //We only refresh once.
		sendNewItemsTab();
	}
	
	/**
	 * Sets the tab configs.
	 */
	public void setTabConfigurations() {
		for (int i = 0; i < 8; i++) {
			setVarbit(player, 4885 + i, getItemsInTab(i + 1));
		}
		content.interfaces.BankTabIcons.send(player); // academy: the tabs' chosen icons
		content.interfaces.PotionStore.sendBanked(player); // academy: and the potions the potion storage could take
	}

	/**
	 * Gets the amount of items in one tab.
	 * @param tabId The tab index.
	 * @return The amount of items in this tab.
	 */
	public int getItemsInTab(int tabId) {
		return tabStartSlot[tabId + 1] - tabStartSlot[tabId];
	}

	/**
	 * Checks if the item can be added.
	 * @param item the item.
	 * @return {@code True} if so.
	 */
	public boolean canAdd(Item item) {
		return item.getDefinition().getConfiguration(ItemConfigParser.BANKABLE, true);
	}

	/**
	 * Gets the last x-amount.
	 * @return The last x-amount.
	 */
	public int getLastAmountX() {
		return lastAmountX;
	}

	/**
	 * If items have to be noted.
	 * @return If items have to be noted {@code true}.
	 */
	public boolean isNoteItems() {
		return getVarbit(player, Vars.VARBIT_IFACE_BANK_NOTE_MODE) == 1;
	}

	/**
	 * Set if items have to be noted.
	 * @param noteItems If items have to be noted {@code true}.
	 */
	public void setNoteItems(boolean noteItems) {
		setVarbit(player, Vars.VARBIT_IFACE_BANK_NOTE_MODE, noteItems ? 1 : 0, true);
	}

	/**
	 * Gets the tabStartSlot value.
	 * @return The tabStartSlot.
	 */
	public int[] getTabStartSlot() {
		return tabStartSlot;
	}

	/**
	 * Gets the tabIndex value.
	 * @return The tabIndex.
	 */
	public int getTabIndex() {
		return tabIndex;
	}

	/**
	 * Sets the tabIndex value.
	 * @param tabIndex The tabIndex to set.
	 */
	public void setTabIndex(int tabIndex) {
		this.tabIndex = tabIndex == 0 ? 10 : tabIndex;
		setVarbit(player, 4893, tabIndex + 1);
		setAttribute(player, "bank:lasttab", tabIndex);
	}

	/**
	 * Sets the insert items value.
	 * @param insertItems The insert items value.
	 */
	public void setInsertItems(boolean insertItems) {
		setVarbit(player, Vars.VARBIT_IFACE_BANK_INSERT_MODE, insertItems ? 1 : 0, true);
	}
	
	/**
	 * Gets the insert items value.
	 * @return {@code True} if inserting items mode is enabled.
	 */
	public boolean isInsertItems() {
		return getVarbit(player, Vars.VARBIT_IFACE_BANK_INSERT_MODE) == 1;
	}
	
	/**
	 * Checks if the bank is opened.
	 * @return {@code True} if so.
	 */
	public boolean isOpen() {
		return open;
	}

	@Override
	public int getMaximumAdd(Item item) {
		return super.getMaximumAdd(item.toUnnotedItem());
	}

	/**
	 * Listens to the bank container.
	 * @author Emperor
	 */
	private static class BankListener implements ContainerListener {

		/**
		 * The player reference.
		 */
		private Player player;

		/**
		 * Construct a new {@code BankListener} {@code Object}.
		 * @param player The player reference.
		 */
		public BankListener(Player player) {
			this.player = player;
		}

		@Override
		public void update(Container c, ContainerEvent event) {
			if (c instanceof BankContainer && (c != player.getBank() || hidden(player) || content.system.groupironman.GroupStorage.shown(player))) {
				return; // academy: the window shows the group's storage, not the bank; or this is the account not in use, or its PIN is still to come
			}
			if (c instanceof BankContainer) {
				PacketRepository.send(ContainerPacket.class, new ContainerContext(player, 762, 64000, 95, content.interfaces.PotionStore.view(player, event.getItems()), false, event.getSlots())); // academy: linked slots at their counts
				player.getBank().setTabConfigurations();
				player.getBank().sendBankSpace();
			} else {
				PacketRepository.send(ContainerPacket.class, new ContainerContext(player, 763, 64000, 93, event.getItems(), false, event.getSlots()));
			}
		}

		@Override
		public void refresh(Container c) {
			if (c instanceof BankContainer && (c != player.getBank() || hidden(player) || content.system.groupironman.GroupStorage.shown(player))) {
				return; // academy: as update
			}
			if (c instanceof BankContainer) {
				((BankContainer) c).send();
				player.getBank().setTabConfigurations();
				player.getBank().sendBankSpace();
			} else {
				PacketRepository.send(ContainerPacket.class, new ContainerContext(player, 763, 64000, 93, c.toArray(), 28, false));
			}
		}
	}
}
