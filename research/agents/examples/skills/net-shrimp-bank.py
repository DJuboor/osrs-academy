NAME = "net-shrimp-bank"
DESCRIPTION = "Net shrimps at the nearest fishing spot and bank the raw shrimps at the nearest bank, until a given number are banked."
ARGS = {"target_count": "number of raw shrimps to bank (default 10)"}
TAGS = ["fishing", "banking", "shrimp", "net"]
PRECONDITIONS = "Must have a small fishing net in inventory. Must be able to reach a fishing spot and a bank."


def n_shrimps(obs):
    return sum(i["amount"] for i in obs["inventory"] if i["name"] == "Raw shrimps")


def n_nets(obs):
    return sum(i["amount"] for i in obs["inventory"] if i["name"] == "Small fishing net")


def wait_idle(ctx, max_ticks=50):
    """Wait until the player is idle."""
    for _ in range(max_ticks):
        obs = ctx.observe(radius=2)
        if not obs["busy"]:
            return True
        ctx.sleep_ticks(1)
    return False


def run(ctx, target_count=10):
    # 1. Check if we have a net
    obs = ctx.observe(radius=2)
    if n_nets(obs) == 0:
        raise RuntimeError("No small fishing net in inventory.")

    # 2. Find the nearest fishing spot for net
    fishing_spot_data = ctx.tool("find", name="Fishing spot (Net, Harpoon)", kind="npcs", limit=1)
    if not fishing_spot_data["npcs"]:
        raise RuntimeError("No fishing spot for net found.")
    
    spot = fishing_spot_data["npcs"][0]
    ctx.log(f"Target fishing spot: {spot['name']} at {spot['x']},{spot['y']}")
    
    # 3. Find the nearest bank
    bank_data = ctx.tool("places", kind="bank", limit=1)
    if not bank_data["bank"]:
        raise RuntimeError("No bank found.")
    
    bank = bank_data["bank"][0]
    ctx.log(f"Target bank: {bank['name']} at {bank['x']},{bank['y']}")

    banked_count = 0
    
    while banked_count < target_count:
        # Check time left
        if ctx.time_left() < 10:
            ctx.log("Time running low, stopping.")
            break
            
        # Ensure player is idle before proceeding
        if not wait_idle(ctx):
            ctx.log("Player not idle, waiting.")
            continue

        # Check current inventory shrimps
        obs = ctx.observe(radius=2)
        current_shrimps = n_shrimps(obs)
        
        # If we have shrimps, go bank them
        if current_shrimps > 0:
            ctx.log(f"Have {current_shrimps} shrimps, going to bank.")
            
            # Travel to bank
            ctx.tool("travel_to", x=bank["x"], y=bank["y"], z=bank["z"])
            wait_idle(ctx)
            
            # Open bank
            # Try to interact with the bank booth or banker
            # The bank booth is at 3091,3243. The player is at 3091,3243 (from places result, it's near).
            # Let's try to interact with "Bank booth" or "Banker"
            try:
                ctx.tool("interact", target="Bank booth", option="Open")
            except:
                ctx.tool("interact", target="Banker", option="Bank")
            
            wait_idle(ctx)
            
            # Deposit all shrimps
            ctx.tool("bank_deposit", item="Raw shrimps", amount="all")
            wait_idle(ctx)
            
            # Close bank
            ctx.tool("close_interface")
            wait_idle(ctx)
            
            banked_count += current_shrimps
            ctx.log(f"Banked {current_shrimps} shrimps. Total banked: {banked_count}")
            
            # Re-evaluate loop condition
            if banked_count >= target_count:
                break

        # If we don't have shrimps, go fish
        # Make sure we are at the fishing spot
        obs = ctx.observe(radius=2)
        if abs(obs["x"] - spot["x"]) > 2 or abs(obs["y"] - spot["y"]) > 2:
            ctx.log("Not at fishing spot, traveling.")
            ctx.tool("travel_to", x=spot["x"], y=spot["y"], z=spot["z"])
            wait_idle(ctx)
            
        # Interact with fishing spot
        try:
            ctx.tool("interact", target="Fishing spot (Net, Harpoon)", option="Net")
            # Wait for fishing action to complete
            # Fishing usually takes a few ticks. We can wait for busy to clear or for a message.
            for _ in range(20):
                obs = ctx.observe(radius=2)
                if not obs["busy"]:
                    break
                ctx.sleep_ticks(1)
        except Exception as e:
            ctx.log(f"Failed to interact with fishing spot: {e}")
            # Try to reposition
            ctx.tool("walk_to", x=spot["x"], y=spot["y"])
            wait_idle(ctx)

    return f"Banked {banked_count} raw shrimps."


def verify(before, after, target_count=10):
    # Verify that the player has banked shrimps.
    # Since we can't see bank contents, we check:
    # 1. Player is idle.
    # 2. Player has 0 shrimps in inventory (assuming they banked them all).
    # 3. If target_count > 0, we expect the player to have performed actions.
    
    after_shrimps = n_shrimps(after)
    before_shrimps = n_shrimps(before)
    
    # If the player started with shrimps, they should be gone.
    # If the player started with 0 shrimps, they should still have 0 (if they banked them).
    # The key is that they are not holding shrimps.
    if after_shrimps > 0:
        return False
        
    # If target_count is 0, we don't need to do anything.
    if target_count == 0:
        return True
        
    # If the player is idle and has no shrimps, it's likely they succeeded.
    # We also check that the player is not in combat or busy.
    if after["busy"]:
        return False
        
    # We can't verify the exact number banked, but we can verify the state is consistent with banking.
    return True
