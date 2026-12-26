package core.game.container;

import core.cache.def.impl.ItemDefinition;
import core.game.node.entity.player.Player;
import core.game.node.item.GroundItemManager;
import core.game.node.item.Item;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.rs09.consts.Items;

import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

import com.google.errorprone.annotations.CheckReturnValue;


/**
 * Represents a container which contains items.
 *
 * @author Emperor
 */
public class Container {

    /**
     * The item array. A crystalline
     */
    private Item[] items;

    /**
     * The capacity.
     */
    private final int capacity;

    /**
     * The current sort type.
     */
    private SortType sortType;

    /**
     * The current container type.
     */
    private final ContainerType type;

    /**
     * The current container event.
     */
    private ContainerEvent event;

    /**
     * The container listeners.
     */
    private final List<ContainerListener> listeners = new ArrayList<>(20);

    /**
     * academy: items this container counts as holding though they aren't in it: a player's inventory asks the toolbelt
     * (content.item.Toolbelt.holds). A check for one finds it; a removal must find a real one unless virtualTake allows it.
     */
    public java.util.function.IntPredicate virtual;

    /**
     * academy: the virtual items a removal takes nothing of and succeeds (the toolbelt's endless thread, Toolbelt.takesNothing).
     * Any other removal needs a real item, so a handler that turns a tool into something else can't make it from the belt.
     */
    public java.util.function.IntPredicate virtualTake;

    /**
     * Constructs a new {@code Container} {@code Object}.
     *
     * @param capacity The capacity.
     */
    public Container(int capacity) {
        this(capacity, ContainerType.DEFAULT);
    }

    /**
     * Constructs a new {@code Container.java} {@code Object}.
     *
     * @param capacity the capacity.
     * @param items    the items to add.
     */
    public Container(int capacity, Item... items) {
        this(capacity);
        add(items);
    }

    /**
     * Constructs a new {@code Container} {@code Object}.
     *
     * @param capacity The capacity.
     * @param type     The container type.
     */
    public Container(int capacity, ContainerType type) {
        this(capacity, type, SortType.ID);
    }

    /**
     * Constructs a new {@code Container} {@code Object}.
     *
     * @param capacity The capacity.
     * @param type     The container type.
     * @param sortType The sort type.
     */
    public Container(int capacity, ContainerType type, SortType sortType) {
        this.capacity = capacity;
        this.type = type;
        this.items = new Item[capacity];
        this.sortType = sortType;
        this.event = new ContainerEvent(capacity);
    }

    /**
     * Registers a container listener.
     *
     * @param listener The container listener.
     * @return This container instance, for chaining.
     */
    public Container register(ContainerListener listener) {
        listeners.add(listener);
        return this;
    }

    /**
     * Adds the items.
     *
     * @param items The items to add.
     * @return {@code True} if successfully added <b>all</b> items.
     */
    public boolean add(Item... items) {
        boolean addedAll = true;
        for (Item item : items) {
            if (item == null) {
                continue;
            }
            if (!add(item, false)) {
                addedAll = false;
                break;
            }
        }
        update();
        return addedAll;
    }

    public void addList(List<Item> items){
        items.stream().filter(Objects::nonNull).forEach(this::add);
        update();
    }

    /**
     * Inserts an item into a specific slot.
     *
     * @param fromSlot The original slot of the item.
     * @param toSlot   The slot to insert into.
     */
    public void insert(int fromSlot, int toSlot) {
        insert(fromSlot, toSlot, true);
    }

    /**
     * Inserts an item into a specific slot.
     *
     * @param fromSlot The original slot of the item.
     * @param toSlot   The slot to insert into.
     * @param update   If the container packets should be sent.
     */
    public void insert(int fromSlot, int toSlot, boolean update) {
        Item temp = items[fromSlot];
        if (toSlot > fromSlot) {
            for (int i = fromSlot; i < toSlot; i++) {
                replace(get(i + 1), i, false);
            }
        } else if (fromSlot > toSlot) {
            for (int i = fromSlot; i > toSlot; i--) {
                replace(get(i - 1), i, false);
            }
        }
        replace(temp, toSlot, update);
    }

    /**
     * Adds an item to this container if full it goes to ground.
     *
     * @param item   the item.
     * @param player the player.
     * @return {@code True} if added.
     */
    public boolean add(final Item item, final Player player) {
        if (!add(item, true, -1)) {
            GroundItemManager.create(item, player);
            return false;
        }
        return true;
    }

    public boolean addIfDoesntHave(final Item item) {
        if (containsItem(item)) {
            return false;
        } else {
            return add(item);

        }
    }

    /**
     * Adds an item to this container.
     *
     * @param item The item.
     * @return {@code True} if the item got added.
     */
    public boolean add(Item item) {
        return add(item, true, -1);
    }

    /**
     * Adds an item to this container.
     *
     * @param item          The item to add.
     * @param fireListener  If we should update.
     * @return {@code True} if the item got added.
     */
    public boolean add(Item item, boolean fireListener) {
        return add(item, fireListener, -1);
    }

    /**
     * Adds an item to this container.
     *
     * @param item          The item to add.
     * @param fireListener  If we should update.
     * @param preferredSlot The slot to add the item in, when possible.
     * @return {@code True} if the item got added.
     */
    public boolean add(Item item, boolean fireListener, int preferredSlot) {
        if (item.getAmount() < 0) {
            return false; // academy: a negative amount added onto a stack would take from it (a bank placeholder adds 0)
        }
        item = item.copy();
        int maximum = getMaximumAdd(item);
        if (maximum == 0) {
            return false;
        }
        if (preferredSlot > -1 && items[preferredSlot] != null) {
            preferredSlot = -1;
        }
        if (item.getAmount() > maximum) {
            return false; // academy: all or nothing; it added what fitted and said true, so the rest was lost
        }
        if (type != ContainerType.NEVER_STACK && (item.getDefinition().isStackable() || type == ContainerType.ALWAYS_STACK || type == ContainerType.SHOP)) {
            boolean hashBased = sortType == SortType.HASH;
            for (int i = 0; i < items.length; i++) {
                if (items[i] != null) {
                    if ((hashBased && items[i].getIdHash() == item.getIdHash()) || (!hashBased && items[i].getId() == item.getId())) {
                        int totalCount = item.getAmount() + items[i].getAmount();
                        items[i] = new Item(items[i].getId(), totalCount, item.getCharge());
                        items[i].setIndex(i);
                        event.flag(i, items[i]);
                        if (fireListener) {
                            update();
                        }
                        return true;
                    }
                }
            }
            int slot = preferredSlot > -1 ? preferredSlot : freeSlot();
            if (slot == -1) {
                return false;
            }
            items[slot] = item;
            item.setIndex(slot);
            event.flag(slot, item);
            if (fireListener) {
                update();
            }
            return true;
        }
        int slots = freeSlots();
        if (slots >= item.getAmount()) {
            for (int i = 0; i < item.getAmount(); i++) {
                int slot = i == 0 && preferredSlot > -1 ? preferredSlot : freeSlot();
                items[slot] = new Item(item.getId(), 1, item.getCharge());
                items[slot].setIndex(slot);
                event.flag(slot, items[slot]);
            }
            if (fireListener) {
                update();
            }
            return true;
        }
        return false;
    }

    /**
     * Removes a set of items.
     *
     * @param items The set of items.
     * @return {@code True} if all items got successfully removed.
     */
    @CheckReturnValue
    public boolean remove(Item... items) {
        boolean removedAll = true;
        for (Item item : items) {
            if (!remove(item, false)) {
                removedAll = false;
            }
        }
        update();
        return removedAll;
    }

    /**
     * Removes an item.
     *
     * @param item The item.
     * @return {@code True} if the item got removed, {@code false} if not.
     */
    @CheckReturnValue
    public boolean remove(Item item) {
        return remove(item, true);
    }

    /**
     * Removes an item.
     *
     * @param item         The item to remove.
     * @param fireListener If the fire listener should be "notified".
     * @return {@code True} if the item got removed, <br> {@code false} if not.
     */
    @CheckReturnValue
    public boolean remove(Item item, boolean fireListener) {
        int slot = getSlot(item);
        if (slot != -1) {
            return remove(item, slot, fireListener);
        }
        return virtualTake != null && virtualTake.test(item.getId()); // academy: only the belt's endless consumables are used, not taken
    }

    /**
     * Removes an item from this container.
     *
     * @param item         The item.
     * @param slot         The item slot.
     * @param fireListener If the fire listener should be "notified".
     * @return {@code True} if the item got removed, <br> {@code false} if the
     * item on the slot was null or the ids didn't match.
     */
    @CheckReturnValue
    public boolean remove(Item item, int slot, boolean fireListener) {
        if (!contains(item.getId(), item.getAmount()))
            return false;
        Item oldItem = items[slot];
        if (oldItem == null || oldItem.getId() != item.getId()) {
            return false;
        }
        if (item.getAmount() < 0) {
            return false; // academy: a negative amount would "pay" for free
        }
        if (item.getAmount() == 0) {
            return true; // a bank placeholder moves this way
        }
        if (oldItem.getDefinition().isStackable() || type.equals(ContainerType.ALWAYS_STACK) || type == ContainerType.SHOP) {
            if (item.getAmount() >= oldItem.getAmount()) {
                items[slot] = null;
                event.flagNull(slot);
                if (fireListener) {
                    update();
                }
                return true;
            }
            items[slot] = new Item(item.getId(), oldItem.getAmount() - item.getAmount(), oldItem.getCharge());
            items[slot].setIndex(slot);
            event.flag(slot, items[slot]);
            if (fireListener) {
                update();
            }
            return true;
        }
        items[slot] = null;
        event.flagNull(slot);
        int removed = 1;
        for (int i = removed; i < item.getAmount(); i++) {
            slot = getSlot(item);
            if (slot != -1) {
                items[slot] = null;
                event.flagNull(slot);
            } else {
                break;
            }
        }
        if (fireListener) {
            update();
        }
        return true;
    }

    /**
     * Removes all items from the container that have the passed in IDs
     *
     * @param ids           Array of IDs to remove
     * @return {@code True} if all the items got removed, <br> {@code false} if some of the
     * found items were null
     */
    public boolean removeAll(int[] ids) {
        boolean removedAll = true;
        for (int id : ids) {
            if (!removeAll(id)) {
                removedAll = false;
            }
        }
        update();
        return removedAll;
    }

    /**
     * Removes all items from the container that have the passed in ID
     *
     * @param id            Item ID to remove all instances of
     * @return {@code True} if all the items got removed, <br> {@code false} if some of the
     * found items were null
     */
    public boolean removeAll(int id) {
        ArrayList<Item> matchingIdItems = new ArrayList<>();
        for (Item item : this.items) {
            // If the item is not null and the item ID matches the ID we're looking for
            if (item != null && item.getId() == id) {
                // Add the item to the list
                matchingIdItems.add(item);
            }
        }
        boolean res = true;
        // Remove all the items from the container
        for (Item item : matchingIdItems) {
            if (!remove(item, false)) {
                res = false;
            }
        }
        return res;
    }

    /**
     * Replaces the item on the given slot with the argued item.
     *
     * @param item The item.
     * @param slot The slot.
     * @return The old item.
     */
    public Item replace(Item item, int slot) {
        return replace(item, slot, true);
    }

    /**
     * Replaces the item on the given slot with the argued item.
     *
     * @param item         The item.
     * @param slot         The slot.
     * @param fireListener If the listener should be "notified".
     * @return The old item.
     */
    /**
     * academy: puts a bank placeholder, an item at amount 0, in a slot; replace() empties a slot it is given amount 0.
     *
     * @param item The item, at amount 0.
     * @param slot The slot.
     */
    protected void setPlaceholder(Item item, int slot) {
        item = item.copy();
        items[slot] = item;
        item.setIndex(slot);
        event.flag(slot, item);
    }

    /**
     * academy: [clicked] as it is now: the item in its slot, null once that is another or none. A click is acted on after the
     * tick's other packets, and a use after the walk to its target.
     */
    public Item still(Item clicked) {
        Item now = get(clicked.getSlot());
        return now != null && now.getId() == clicked.getId() && now.getCharge() == clicked.getCharge() ? now : null;
    }

    public Item replace(Item item, int slot, boolean fireListener) {
        if (item != null) {
            if (item.getAmount() < 1 && type != ContainerType.SHOP) {
                item = null;
            } else {
                item = item.copy();
            }
        }
        Item oldItem = items[slot];
        items[slot] = item;
        if (item == null) {
            event.flagNull(slot);
        } else {
            item.setIndex(slot);
            event.flag(slot, item);
        }
        if (fireListener) {
            update();
        }
        return oldItem;
    }

    /**
     * Updates the container.
     */
    public void update() {
        if (event.getChangeCount() < 1 && !event.isClear()) {
            return;
        }
        for (ContainerListener listener : listeners) {
            listener.update(this, event);
        }
        event.setClear(false);
        event = new ContainerEvent(capacity);
    }

    /**
     * Updates the container.
     */
    public void update(boolean force) {
        if (event.getChangeCount() < 1 && !force) {
            return;
        }
        for (ContainerListener listener : listeners) {
            listener.update(this, event);
        }
        event = new ContainerEvent(capacity);
    }

    /**
     * Refreshes the entire container.
     */
    public void refresh() {
        for (ContainerListener listener : listeners) {
            listener.refresh(this);
        }
        event = new ContainerEvent(capacity);
    }
    
    public void refresh(ContainerListener listener) {
    	listener.refresh(this);
    	event = new ContainerEvent(capacity);
    }

    /**
     * Gets the item on the given slot.
     *
     * @param slot The slot.
     * @return The id of the item on the slot, or 0 if the item wasn't there.
     */
    public int getAsId(int slot) {
        if (slot < 0 || slot >= items.length || items[slot] == null) {
            return 0;
        }
        return items[slot].getId();
    }


    /**
     * Gets the item on the given slot.
     *
     * @param slot The slot.
     * @return The item on the slot, or {@code null} if the item wasn't there.
     */
    public Item get(int slot) {
        if (slot < 0 || slot >= items.length) {
            return null;
        }
        return items[slot];
    }

    /**
     * Gets the item on the given slot.
     *
     * @param slot The slot.
     * @return The item on the slot, or a new constructed item with id 0 if the
     * item wasn't there.
     */
    public Item getNew(int slot) {
        Item item = items[slot];
        if (item != null) {
            return item;
        }
        return new Item(0);
    }

    /**
     * Gets the item id on the given slot.
     *
     * @param slot The slot.
     * @return The id of the item on the slot.
     */
    public int getId(int slot) {
        if (slot >= items.length) {
            return -1;
        }
        Item item = items[slot];
        if (item != null) {
            return item.getId();
        }
        return -1;
    }

    public void parse(JSONArray itemArray){
        AtomicInteger total = new AtomicInteger(0);
        Map<Integer, Item> stacks = new HashMap<>();
        itemArray.forEach(item -> {
            JSONObject i = (JSONObject) item;
            int slot = Integer.parseInt(i.get("slot").toString());
            int id = Integer.parseInt(i.get("id").toString());
            int amount = Integer.parseInt(i.get("amount").toString());
            int charge = Integer.parseInt(i.get("charge").toString());
            if (id >= ItemDefinition.getDefinitions().size() || id < 0 || slot >= items.length || id == Items.MAGIC_CARPET_5614) {
            } else {
                Item it = new Item(id,amount,charge);
                // academy: a kind saved one to a slot that stacks comes back as one stack: remove takes from one slot of it alone
                boolean one = type != ContainerType.NEVER_STACK && (it.getDefinition().isStackable() || type == ContainerType.ALWAYS_STACK || type == ContainerType.SHOP);
                Item stack = one ? stacks.putIfAbsent(sortType == SortType.HASH ? it.getIdHash() : id, it) : null;
                if (stack != null && (long) stack.getAmount() + amount <= Integer.MAX_VALUE) {
                    stack.setAmount(stack.getAmount() + amount);
                } else {
                    items[slot] = it;
                    it.setIndex(slot);
                }
                total.set(total.get() + (int)it.getValue());
            }
        });
    }

    /**
     * Copies the container to this container.
     *
     * @param c The container to copy.
     */
    public void copy(Container c) {
        items = new Item[c.items.length];
        for (int i = 0; i < items.length; i++) {
            Item it = c.items[i];
            if (it == null) {
                continue;
            }
            items[i] = new Item(it.getId(), it.getAmount(), it.getCharge());
            items[i].setIndex(i);
        }
    }

    /**
     * Formats a container for the SQL database.
     *
     * @return the string.
     */
    public String format() {
        String log = "";
        Map<Integer, Integer> map = new HashMap<>();
        Integer old = null;
        for (Item item : items) {
            if (item != null) {
                old = map.get(item.getId());
                map.put(item.getId(), old == null ? item.getAmount() : old + item.getAmount());

            }
        }
        for (int i : map.keySet()) {
            log += i + "," + map.get(i) + "|";
        }
        if (log.length() > 0 && log.charAt(log.length() - 1) == '|') {
            log = log.substring(0, log.length() - 1);
        }
        return log;
    }

    /**
     * Checks if the container contains an item.
     *
     * @param item the Item
     * @return {@code True} if so.
     */
    public boolean containsItem(Item item) {
        return contains(item.getId(), item.getAmount());
    }

    /**
     * Checks if the containers contains these items.
     *
     * @param items the items.
     * @return {@code True} if so.
     */
    public boolean containsItems(Item... items) {
        for (Item i : items) {
            if (!containsItem(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks if the container contains an item.
     *
     * @param itemId The item id.
     * @param amount The amount.
     * @return {@code True} if so.
     */
    public boolean contains(int itemId, int amount) {
        int count = 0;
        for (Item item : items) {
            if (item != null && item.getId() == itemId) {
                if ((count += item.getAmount()) >= amount) {
                    return true;
                }
            }
        }
        return virtual != null && virtual.test(itemId); // academy: the toolbelt's tools count as carried
    }

    /**
     * Checks if the containers contains at least ONE item.
     *
     * @param itemId
     * @return
     */
    public boolean containsAtLeastOneItem(int itemId) {
        for (Item item : items) {
            if (item != null && item.getId() == itemId && item.getAmount() > 0) {
                return true;
            }
        }
        return virtual != null && virtual.test(itemId); // academy: the toolbelt's tools count as carried
    }

    /**
     * Checks if the containers contains AT LEAST ONE item from a list of items.
     * @param itemIds
     * @return true if at least one item from list of IDs is in the container
     */
    public boolean containsAtLeastOneItem(int[] itemIds) {
        for (int id : itemIds) {
            if (containsAtLeastOneItem(id)) // academy: as containsAtLeastOneItem(int), the toolbelt's tools too
                return true;
        }
        return false;
    }

    public boolean containsAtLeastOneItem(Item... items) {
        for (Item item : items) {
            if (containsItem(item)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Checks if the container contains all items.
     *
     * @param itemIds to check
     * @return {@code True} if so.
     */
    public boolean containsAll(int... itemIds) {
        for (int i : itemIds) {
            if (!containsAtLeastOneItem(i)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Adds a container to this container.
     *
     * @param container The container.
     */
    public void addAll(Container container) {
        add(container.items);
    }

    /**
     * Checks the maximum amount of this item we can add.
     *
     * @param item The item.
     * @return The maximum amount we can add.
     */
    public int getMaximumAdd(Item item) {
        if (type != ContainerType.NEVER_STACK) {
            if (item.getDefinition().isStackable() || type == ContainerType.ALWAYS_STACK || type == ContainerType.SHOP) {
                boolean hash = sortType == SortType.HASH; // academy: in the bank another charge is another stack, and a placeholder a place
                int held = hash ? getAmountHash(item) : getAmount(item);
                if (held > 0 || hash && getSlotHash(item) != -1) { // academy: a real stack; contains() is true for a toolbelt tool (thread), which is no stack to add to
                    return Integer.MAX_VALUE - held;
                }
                return freeSlots() > 0 ? Integer.MAX_VALUE : 0;
            }
        }
        return freeSlots();
    }

    /**
     * Checks if the container has space for the item.
     *
     * @param item The item to check.
     * @return {@code True} if so.
     */
    public boolean hasSpaceFor(Item item) {
        return item.getAmount() <= getMaximumAdd(item);
    }

    public boolean hasSpaceFor(Item... items) {
        Container c = new Container(Math.max(28, capacity()), ContainerType.DEFAULT);
        if (!c.add(items)) {
            return false; // academy: more than this container could hold at all (add is all or nothing)
        }
        return this.hasSpaceFor(c);
    }

    /**
     * Checks if this container has space to add the other container.
     *
     * @param c The other container.
     * @return {@code True} if so.
     */
    public boolean hasSpaceFor(Container c) {
        if (c == null) {
            return false;
        }
        Container check = new Container(capacity, type);
        check.addAll(this);
        for (Item item : c.items) {
            if (item != null) {
                if (!check.add(item, false)) {
                    return false;
                }
            }
        }
        return true;
    }

    /**
     * Gets the item slot.
     *
     * @param item The item.
     * @return The slot of the item in this container.
     */
    public int getSlot(Item item) {
        if (item == null) {
            return -1;
        }
        int id = item.getId();
        for (int i = 0; i < items.length; i++) {
            Item it = items[i];
            if (it != null && it.getId() == id) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Gets the item slot, taking into account the item's whole hash rather than just the ID part.
     *
     * @param item The item.
     * @return The slot of the item in this container.
     */
    public int getSlotHash(Item item) {
        if (item == null) {
            return -1;
        }
        int idHash = item.getIdHash();
        for (int i = 0; i < items.length; i++) {
            Item it = items[i];
            if (it != null && it.getIdHash() == idHash) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Gets the item instance.
     *
     * @param item the item.
     * @return the item.
     */
    public Item getItem(Item item) {
        return get(getSlot(item));
    }

    public Item get(Item item){
        for(Item i : items){
            if(i == null) continue;
            if(item.getId() == i.getId()) return i;
        }
        return null;
    }

    /**
     * Gets all instances of an item, and returns them.
     * @author Player Name
     * @param item the item.
     * @return a list of all items that were found (can be length 0).
     */
    public ArrayList<Item> getAll(Item item){
        ArrayList<Item> ret = new ArrayList<Item>();
        for(Item i : items){
            if(i == null) continue;
            if(item.getId() == i.getId()) ret.add(i);
        }
        return ret;
    }

    /**
     * Gets the next free slot.
     *
     * @return The slot, or <code>-1</code> if there are no available slots.
     */
    public int freeSlot() {
        for (int i = 0; i < items.length; i++) {
            if (items[i] == null) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Gets the slot of where to add the item.
     *
     * @param item The item to add.
     * @return The slot where the item will go.
     */
    public int getAddSlot(Item item) {
        if (type != ContainerType.NEVER_STACK && (item.getDefinition().isStackable() || type.equals(ContainerType.ALWAYS_STACK) || type == ContainerType.SHOP)) {
            boolean hashBased = sortType == SortType.HASH;
            for (int i = 0; i < items.length; i++) {
                if (items[i] != null) {
                    if ((hashBased && items[i].getIdHash() == item.getIdHash()) || (!hashBased && items[i].getId() == item.getId())) {
                        return i;
                    }
                }
            }
        }
        return freeSlot();
    }

    /**
     * Gets the number of free slots.
     *
     * @return The number of free slots.
     */
    public int freeSlots() {
        return capacity - itemCount();
    }

    /**
     * Gets the size of this container.
     *
     * @return The size of this container.
     */
    public int itemCount() {
        int size = 0;
        for (int i = 0; i < items.length; i++) {
            if (items[i] != null) {
                size++;
            }
        }
        return size;
    }

    /**
     * Checks if the player has all the item ids in the inventory.
     *
     * @param itemIds The item ids.
     * @return {@code True} if so.
     */
    public boolean containItems(int... itemIds) {
        for (int i = 0; i < itemIds.length; i++) {
            if (!contains(itemIds[i], 1)) {
                return false;
            }
        }
        return true;
    }

    /**
     * Gets the amount of an item.
     *
     * @param item The item.
     * @return The amount of this item in this container.
     */
    public int getAmount(Item item) {
        if (item == null) {
            return 0;
        }
        int count = 0;
        for (Item i : items) {
            if (i != null && i.getId() == item.getId()) {
                count += i.getAmount();
            }
        }
        return count;
    }

    /**
     * Gets the amount.
     *
     * @param id the id.
     * @return the amount.
     */
    public int getAmount(int id) {
        return getAmount(new Item(id));
    }

    /**
     * academy: whether a copy of [id] here is used: at a charge other than a new one's (Item's default). A shop or the exchange
     * stacks what it takes with new copies and gives back new ones, so it takes none (a worn Drygore would come back mended).
     */
    public boolean holdsUsed(int id) {
        for (Item i : items) {
            if (i != null && i.getId() == id && i.getCharge() != 1000) {
                return true;
            }
        }
        return false;
    }

    /** academy: how many of [item] this holds at its charge (id and charge, its idHash): copies at another charge are other items. */
    public int getAmountHash(Item item) {
        int count = 0;
        for (Item i : items) {
            if (i != null && i.getIdHash() == item.getIdHash()) {
                count += i.getAmount();
            }
        }
        return count;
    }

    /**
     * academy: takes [item]'s amount from [slot] and, for an item that doesn't stack, from the other slots holding it at the same
     * charge. By id, moving a few copies into the bank, a trade or a stake would take copies at any charge and give them all
     * the clicked one's (Deposit-All would mend a pack of worn Drygore).
     */
    @CheckReturnValue
    public boolean removeHash(Item item, int slot, boolean fireListener) {
        Item old = slot < 0 || slot >= items.length ? null : items[slot];
        if (old == null || old.getIdHash() != item.getIdHash() || item.getAmount() < 1 || getAmountHash(item) < item.getAmount()) {
            return false;
        }
        if (old.getDefinition().isStackable() || type == ContainerType.ALWAYS_STACK || type == ContainerType.SHOP) {
            return remove(item, slot, fireListener);
        }
        int left = item.getAmount();
        for (int i = -1; i < items.length && left > 0; i++) {
            int s = i < 0 ? slot : i;
            if (i == slot || items[s] == null || items[s].getIdHash() != item.getIdHash()) {
                continue;
            }
            items[s] = null;
            event.flagNull(s);
            left--;
        }
        if (fireListener) {
            update();
        }
        return true;
    }

    /**
     * Shifts the elements in the <b>Container</b> to the appropriate position.
     */
    public void shift() {
        final Item itemss[] = items;
        clear(false);
        for (Item item : itemss) {
            if (item == null) {
                continue;
            }
            add(item, false);
        }
        refresh();
    }

    /**
     * Checks if the container is empty.
     *
     * @return {@code True} if so.
     */
    public boolean isEmpty() {
        for (Item item : items) {
            if (item != null) {
                return false;
            }
        }
        return true;
    }

    /**
     * Checks if the container is full.
     *
     * @return {@code True} if so.
     */
    public boolean isFull() {
        return freeSlots() < 1;
    }

    /**
     * Clears and updates the container.
     */
    public void clear() {
        clear(true);
    }

    /**
     * Clears the container.
     *
     * @param update If the container should be updated.
     */
    public void clear(boolean update) {
        items = new Item[capacity];
        event.flagEmpty();
        if (update) {
            refresh();
        }
    }

    /**
     * Gets the wealth.
     *
     * @return the wealth.
     */
    public int getWealth() {
        long wealth = 0;
        for (Item i : items) {
            if (i == null) {
                continue;
            }
            wealth += (long) i.getDefinition().getValue() * i.getAmount();
        }
        return (int) Math.min(Integer.MAX_VALUE, wealth); // academy: a sum past an int is the most one holds
    }

    /**
     * Returns an array representing this container.
     *
     * @return The array.
     */
    public Item[] toArray() {
        return items;
    }

    /**
     * Gets the listeners.
     *
     * @return The listeners.
     */
    public List<ContainerListener> getListeners() {
        return listeners;
    }

    /**
     * Gets the capacity.
     *
     * @return The capacity of this container.
     */
    public int capacity() {
        return capacity;
    }

    /**
     * Gets the event.
     *
     * @return the event.
     */
    public ContainerEvent getEvent() {
        return event;
    }

    @Override
    public String toString() {
        return "Container{" +
                "items=" + Arrays.toString(items) +
                ", capacity=" + capacity +
                ", sortType=" + sortType +
                ", type=" + type +
                ", event=" + event +
                ", listeners=" + listeners +
                '}';
    }
}
