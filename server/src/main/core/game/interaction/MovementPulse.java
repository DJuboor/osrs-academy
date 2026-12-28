package core.game.interaction;

import core.game.node.Node;
import core.game.node.entity.Entity;
import core.game.node.entity.impl.WalkingQueue;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.npc.NPCBehavior;
import core.game.node.entity.player.Player;
import core.game.system.task.Pulse;
import core.game.world.GameWorld;
import core.game.world.map.Direction;
import core.game.world.map.Location;
import core.game.world.map.Point;
import core.game.world.map.RegionManager;
import core.game.world.map.path.Path;
import core.game.world.map.path.Pathfinder;
import core.net.packet.PacketRepository;
import core.net.packet.context.PlayerContext;
import core.net.packet.out.ClearMinimapFlag;
import kotlin.jvm.functions.Function2;
import kotlin.Pair;
import core.tools.SystemLogger;
import core.api.utils.Vector;

import content.area.wilderness.RevenantNPC;

import static core.api.ContentAPIKt.*;

import java.util.Deque;

/**
 * Handles a movement task.
 *
 * @author Emperor
 */
public abstract class MovementPulse extends Pulse {

    /**
     * The moving entity.
     */
    protected Entity mover;

    /**
     * The destination node.
     */
    protected Node destination;

    /**
     * The destination's last location.
     */
    private Location last;

    /**
     * The pathfinder.
     */
    private Pathfinder pathfinder;

    /**
     * If running should be forced.
     */
    private boolean forceRun;

    /**
     * The option handler.
     */
    private OptionHandler optionHandler;

    /**
     * The use with handler.
     */
    private UseWithHandler useHandler;

    /**
     * The destination flag.
     */
    private DestinationFlag destinationFlag;

    /**
     * The location to interact from.
     */
    private Location interactLocation;

    /**
     * If the path couldn't be fully found.
     */
    private boolean near;

    private Function2<Entity,Node,Location> overrideMethod;

    private Location previousLoc;

    /**
     * Constructs a new {@code MovementPulse} {@code Object}.
     *
     * @param mover       The moving entity.
     * @param destination The destination node.
     */
    public MovementPulse(Entity mover, Node destination) {
        this(mover, destination, null, false);
    }

    /**
     * Constructs a new {@code MovementPulse} {@code Object}.
     *
     * @param mover       The moving entity.
     * @param destination The destination node.
     * @param forceRun    If the entity is forced to run.
     */
    public MovementPulse(Entity mover, Node destination, boolean forceRun) {
        this(mover, destination, null, forceRun);
    }

    /**
     * Constructs a new {@code MovementPulse} {@code Object}.
     *
     * @param mover       The moving entity.
     * @param destination The destination node.
     * @param pathfinder  The pathfinder to use.
     */
    public MovementPulse(Entity mover, Node destination, Pathfinder pathfinder) {
        this(mover, destination, pathfinder, false);
    }

    /**
     * Constructs a new {@code MovementPulse} {@code Object}.
     *
     * @param mover         The moving entity.
     * @param destination   The destination node.
     * @param optionHandler The option handler used.
     */
    public MovementPulse(Entity mover, Node destination, OptionHandler optionHandler) {
        this(mover, destination, null, false);
        this.optionHandler = optionHandler;
    }

    /**
     * Constructs a new {@code MovementPulse} {@code Object}.
     *
     * @param mover       The moving entity.
     * @param destination The destination node.
     * @param useHandler  The use with handler used.
     */
    public MovementPulse(Entity mover, Node destination, UseWithHandler useHandler) {
        this(mover, destination, null, false);
        this.useHandler = useHandler;
    }

    /**
     * Constructs a new {@code MovementPulse} {@code Object}.
     *
     * @param mover           The moving entity.
     * @param destination     The destination node.
     * @param destinationFlag The destination flag.
     */
    public MovementPulse(Entity mover, Node destination, DestinationFlag destinationFlag) {
        this(mover, destination, null, false);
        this.destinationFlag = destinationFlag;
    }

    public MovementPulse(Entity mover, Node destination, DestinationFlag destinationFlag, Function2<Entity,Node,Location> method){
        this(mover,destination,null,false);
        this.destinationFlag = destinationFlag;
        this.overrideMethod = method;
    }

    /**
     * Constructs a new {@code MovementPulse} {@code Object}.
     *
     * @param mover       The moving entity.
     * @param destination The destination node.
     * @param pathfinder  The pathfinder to use.
     * @param forceRun    If the entity is forced to run.
     */
    public MovementPulse(Entity mover, Node destination, Pathfinder pathfinder, boolean forceRun) {
        super(1, mover, destination);
        this.mover = mover;
        this.destination = destination;
        if (pathfinder == null) {
            if (mover instanceof Player) {
                this.pathfinder = Pathfinder.SMART;
            } else if (mover instanceof NPC) {
                NPC npc = (NPC)mover;
                NPCBehavior behavior = npc.behavior;
                Pathfinder pf = behavior != null ? behavior.getPathfinderOverride(npc) : null;
                this.pathfinder = pf != null ? pf : Pathfinder.DUMB;
            } else {
                this.pathfinder = Pathfinder.DUMB;
            }
        } else {
            this.pathfinder = pathfinder;
        }
        this.forceRun = forceRun;

        if (destination instanceof NPC || destination instanceof Player)
            destinationFlag = DestinationFlag.ENTITY;

        if (mover.currentMovement != null) {
            mover.currentMovement.stop();
            mover.getWalkingQueue().reset();
        }
        mover.currentMovement = this;
    }

    /** academy: where this walk is going (a bot's report: platform.bots.BotLog) */
    public final Node walkGoal() {
        return destination;
    }

    protected void clearInferiorScripts() {
        mover.scripts.removeWeakScripts();
        mover.scripts.removeNormalScripts();
    }

    @Override
    public boolean update() {
        if (!mover.getLocation().getRegion().isActive())
            return false;

        if (!isRunning()) return true;

        if (!validate()) {
            stop();
            return true;
        }

        // academy: a player's click ends what was under way; what they start on the way (logs cut) goes on till they act there
        if (!started || !(mover instanceof Player)) clearInferiorScripts();
        started = true;

        mover.face(null);
	if (canInteractWithoutMoving()) {
	    if (interactImmediately()) {
		stop();
		return true;
	    }
	}
        updatePath();

        if (tryInteract()) {
            stop();
            return true;
        }

        // academy: a walk that has not moved its mover for STALL_TICKS gives up as an unreachable one does: a destination
        // the path thought reachable but the mover could not get to (a closed door, a stale clip) kept this pulse
        // running forever, so the player stood "acting" and no later click moved it
        Location here = mover.getLocation();
        if (mover instanceof Player && here.equals(stallAt) && (!mover.getWalkingQueue().hasPath() || mover.getLocks().isMovementLocked())) {
            if (++stallTicks >= STALL_TICKS) {
                if (mover instanceof Player) {
                    ((Player) mover).getPacketDispatch().sendMessage("I can't reach that.");
                    PacketRepository.send(ClearMinimapFlag.class, new PlayerContext((Player) mover));
                }
                stop();
                return true;
            }
        } else {
            stallAt = here;
            stallTicks = 0;
        }

        return false;
    }

    // academy: see update()
    private boolean started = false;
    private static final int STALL_TICKS = 15;
    private Location stallAt = null;
    private int stallTicks = 0;

    private boolean tryInteract() {
        Location ml = mover.getLocation();
        // Allow being within 1 square of moving entities to interact with them.
        int radius = destination instanceof Entity && ((Entity) destination).getWalkingQueue().hasPath() ? 1 : 0;
        if (interactLocation == null)
            return false;
	boolean atInteractLocation = Math.max(Math.abs(ml.getX() - interactLocation.getX()), Math.abs(ml.getY() - interactLocation.getY())) <= radius;
	// Check if already in a valid interaction position for entity destinations
	boolean canInteractFromCurrentPosition = false;
	if (!atInteractLocation && destination instanceof Entity) {
	    Entity target = (Entity) destination;
	    Location dl = target.getLocation();
	    boolean onSameTile = ml.getX() == dl.getX() && ml.getY() == dl.getY() && ml.getZ() == dl.getZ();
	    if (!onSameTile) {
		canInteractFromCurrentPosition = Pathfinder.canInteract(
			ml.getX(), ml.getY(), mover.size(),
			dl.getX(), dl.getY(), target.size(), target.size(),
			0, // walkFlag - "can interact from any unblocked direction"
			ml.getZ(),
			RegionManager::getClippingFlag
		);
	    }
	}
	if (atInteractLocation || canInteractFromCurrentPosition) {
            try {
                if (!near) clearInferiorScripts();
                if (near || pulse()) {
                    if (mover instanceof Player) {
                        if (near) {
                            ((Player) mover).getPacketDispatch().sendMessage("I can't reach that.");
                        }
                        PacketRepository.send(ClearMinimapFlag.class, new PlayerContext((Player) mover));
                    }
                    stop();
                    return true;
                }
            } catch (Exception e){
                e.printStackTrace();
                stop();
            }
        }
        return false;
    }

    /**
     * Checks if the mover can interact with an entity destination from their
     * current position without needing to move.
     *
     * @return true if the mover can interact without moving
     */
    private boolean canInteractWithoutMoving() {
	if (!(destination instanceof Entity)) {
	    return false;
	}
	Entity target = (Entity) destination;
	Location ml = mover.getLocation();
	Location dl = target.getLocation();
	if (ml.getX() == dl.getX() && ml.getY() == dl.getY() && ml.getZ() == dl.getZ()) {
	    return false;
	}
	if (isInsideEntity(mover.getLocation())) {
	    return false;
	}
	if (target.getWalkingQueue().hasPath()) { // For moving entities, allow interaction from 1 tile away
	    int distance = Math.max(
		    Math.abs(ml.getX() - dl.getX()),
		    Math.abs(ml.getY() - dl.getY())
	    );
	    if (distance <= target.size()) {
		return true;
	    }
	}
	return Pathfinder.canInteract(
		ml.getX(), ml.getY(), mover.size(),
		dl.getX(), dl.getY(), target.size(), target.size(),
		0, // walkFlag - "can interact from any unblocked direction"
		ml.getZ(),
		RegionManager::getClippingFlag
	);
    }

    /**
     * Immediately performs the interaction without pathfinding.
     * Called when the player is already in a valid interaction position.
     *
     * @return true if interaction was successful and pulse should stop
     */
    private boolean interactImmediately() {
	if (destination instanceof Entity) {
	    mover.face((Entity) destination);
	}
	try {
	    clearInferiorScripts();
	    if (pulse()) {
		if (mover instanceof Player) {
		    PacketRepository.send(ClearMinimapFlag.class, new PlayerContext((Player) mover));
		}
		return true;
	    }
	} catch (Exception e) {
	    e.printStackTrace();
	}
	return false;
    }

    private boolean validate() {
        if (mover == null || destination == null || mover.getLocation().getRegion() == null || hasInactiveNode()) {
            return false;
        }
        return isRunning();
    }

    @Override
    public void stop() {
        super.stop();
        if (destination instanceof Entity) {
            mover.face(null);
        }
        last = null;
    }

    /**
     * Finds a path to the destination, if necessary.
     */
    private boolean usingTruncatedPath = false;
    private boolean isMoveNearSet = false;
    public void updatePath() {
        if (mover instanceof NPC && mover.asNpc().isNeverWalks()) {
            return;
        }
        if(destination == null || destination.getLocation() == null){
            return;
        }

        Location loc = null;

        if (optionHandler != null) {
            loc = optionHandler.getDestination(mover, destination);
        }
        else if (useHandler != null) {
            loc = useHandler.getDestination((Player) mover, destination);
        }
        else if (isInsideEntity(mover.getLocation())) {
            loc = findBorderLocation();
        }

        if (loc == null && destinationFlag != null && overrideMethod == null) {
            loc = destinationFlag.getDestination(mover, destination);
        }
        else if(loc == null && overrideMethod != null){
            loc = overrideMethod.invoke(mover,destination);
            if(loc == destination.getLocation() && destinationFlag != null) loc = destinationFlag.getDestination(mover,destination);
            else if (loc == destination.getLocation()) loc = null;
        }

        if (destination instanceof NPC && mover.getProperties().getCombatPulse().getVictim() != destination)
            loc = checkForEntityPathInterrupt(loc != null ? loc : destination.getLocation());

        if (interactLocation == null)
            interactLocation = loc;

        if (destination instanceof Entity || interactLocation == null || (mover.getWalkingQueue().getQueue().size() <= 1 && interactLocation.getDistance(mover.getLocation()) > 0) || (usingTruncatedPath && destination.getLocation().getDistance(mover.getLocation()) < 14)) {
            if (!checkAllowMovement())
                return;
            if (destination instanceof Entity && previousLoc != null && previousLoc.equals(loc) && mover.getWalkingQueue().hasPath())
                return;

            Path path;
            Pair<Boolean, Location> truncation = truncateLoc(mover, loc != null ? loc : destination.getLocation());
            if (truncation.getFirst()) {
                path = find(truncation.getSecond());
                usingTruncatedPath = true;
            } else {
                path = find(loc != null ? loc : destination);
                interactLocation = null; //reset interactLocation so the below code can set it to the properly-pathfound last bit of path.
                usingTruncatedPath = false;
            }
            near = !path.isSuccessful() || path.isMoveNear();
            if (!path.isSuccessful() && mover instanceof Player && !platform.rl.Lockstep.getOn()) {
                platform.live.BugReports.missedRoute((Player) mover, loc != null ? loc : destination.getLocation());
            }

            if (!path.getPoints().isEmpty()) {
                Point point = path.getPoints().getLast();
                if (forceRun) {
                    mover.getWalkingQueue().reset(forceRun);
                } else {
                    mover.getWalkingQueue().reset();
                }
                int size = path.getPoints().toArray().length;
                Deque points = path.getPoints();
                for (int i = 0; i < size; i++) {
                    point = path.getPoints().pop();
                    mover.getWalkingQueue().addPath(point.getX(), point.getY());
                    if (destination instanceof Entity) {
                        mover.face((Entity) destination);
                    } else {
                        mover.face(null);
                    }

                    if (i == size - 1 && interactLocation == null)
                        interactLocation = Location.create(point.getX(), point.getY(), mover.getLocation().getZ());
                }
            }
            previousLoc = loc;
        }
        last = destination.getLocation();
        if (mover instanceof Player && mover.getAttribute("draw-intersect", false)) {
            clearHintIcon((Player) mover);
            registerHintIcon((Player) mover, interactLocation, 5);
        }
    }

    /** academy: [to]'s path, as found ahead on all cores when it still holds (PathPrefetch), else searched now. */
    private Path find(Node to) {
        if (destination instanceof Entity) followSearchTick = GameWorld.getTicks();
        if (to instanceof Location) {
            Path found = PathPrefetch.take(this, (Location) to);
            if (found != null) return found;
        } else if (to instanceof Entity && mover instanceof Player && pathfinder == Pathfinder.SMART) {
            Path found = PathPrefetch.take(this, (Entity) to);
            if (found != null) return found;
        }
        return Pathfinder.find(mover, to, true, searcher());
    }

    /** academy: the pathfinder this pulse's searches run: a person's own walk searches as their client did (Pathfinder.WALK). */
    Pathfinder searcher() {
        return pathfinder == Pathfinder.SMART && Pathfinder.isPerson(mover) ? Pathfinder.WALK : pathfinder;
    }

    /** academy: the tick this pulse last searched a path towards an entity (a fighter closing on its target does every tick). */
    private int followSearchTick = -2;

    /**
     * academy: what this pulse's next update is likely to search a path to, for PathPrefetch: for a player's pulse that
     * searched towards its entity last tick, the entity (the path goes up to it), or the tile updatePath would pick
     * (out from under the entity when standing in it, the flag's tile beside it, the near end of a long way) as things
     * stand before the tick's pulses. A guess: the path found is taken only if the search asks for exactly it
     * (PathPrefetch.take). Reads only.
     */
    Node prefetchFollow() {
        if (followSearchTick != GameWorld.getTicks() - 1 || !(mover instanceof Player) || !(destination instanceof Entity) || pathfinder != Pathfinder.SMART) return null;
        if (optionHandler != null || useHandler != null || overrideMethod != null) return null;
        Entity to = (Entity) destination;
        Location ml = mover.getLocation();
        if (ml == null || to.getLocation() == null || !to.isActive() || !ml.getRegion().isActive()) return null;
        if (to instanceof NPC && mover.getProperties().getCombatPulse().getVictim() != to) return null; // it leads a walking target: not guessed
        Location loc = isInsideEntity(ml) ? findBorderLocation() : null;
        if (loc == null && destinationFlag != null) loc = destinationFlag.getDestination(mover, destination);
        Pair<Boolean, Location> truncation = truncateLoc(mover, loc != null ? loc : to.getLocation());
        if (truncation.getFirst()) return truncation.getSecond();
        return loc != null ? loc : to;
    }

    /**
     * academy: the tile this pulse's next update will search a path to, for PathPrefetch: only a player's plain walk to a
     * tile (no handler, flag or override choosing where it ends) whose path is due (updatePath's own test); else null.
     * Reads only.
     */
    Location prefetchEnd() {
        if (!(mover instanceof Player) || !(destination instanceof Location) || !isRunning() || pathfinder != Pathfinder.SMART) return null;
        if (optionHandler != null || useHandler != null || destinationFlag != null || overrideMethod != null) return null;
        Location ml = mover.getLocation();
        if (ml == null || !ml.getRegion().isActive()) return null;
        boolean due = interactLocation == null || (mover.getWalkingQueue().getQueue().size() <= 1 && interactLocation.getDistance(ml) > 0)
            || (usingTruncatedPath && destination.getLocation().getDistance(ml) < 14);
        if (!due) return null;
        Location to = (Location) destination;
        Pair<Boolean, Location> truncation = truncateLoc(mover, to);
        return truncation.getFirst() ? truncation.getSecond() : to;
    }

    /** academy: the moving entity (PathPrefetch). */
    public Entity getMover() {
        return mover;
    }

    // academy: see checkAllowMovement(): the tile a target on its way to the player was last seen on, and for how many looks
    private static final int WAIT_TICKS = 3;
    private Location waitedAt = null;
    private int waited = 0;

    private boolean checkAllowMovement() {
        boolean canMove = true;
        if (destination instanceof Entity) {
            Entity e = (Entity) destination;
            Location l = e.getLocation();
            Deque<Point> npcPath = e.getWalkingQueue().getQueue();
            if (e.getWalkingQueue().hasPath() && e.getProperties().getCombatPulse().isRunning() && e.getProperties().getCombatPulse().getVictim() == mover
                && !(hasTimerActive(e, "frozen") && l.equals(mover.getLocation()))) // academy: a frozen one never steps off a shared tile, so the mover does
                canMove = false;
            if (!canMove) { //If we normally shouldn't move, but the NPC's pathfinding is not letting them move, then move.
                if (npcPath.size() == 1) {
                    Point pathElement = npcPath.peek();
                    if (pathElement.getX() == l.getX() && pathElement.getY() == l.getY())
                        canMove = true;
                }
                // academy: nor is a target waited for that has a path and gets nowhere on it (another monster in its way: the
                // Fight Cave's do not walk over each other, and never give a fight up): the player stood out of reach until
                // the attack timed out. In a stepped world only when its episode asks: the kernel (research/rl/kernel) plays both
                if (mover instanceof Player && (!platform.rl.Lockstep.getOn() || mover.getAttribute(platform.rl.LoadoutHeads.CLOSE_IN, false)) && l.equals(waitedAt)) {
                    if (++waited >= WAIT_TICKS) canMove = true;
                } else {
                    waitedAt = l;
                    waited = 0;
                }
            }
        }
        return canMove;
    }

	private Location checkForEntityPathInterrupt(Location loc) {
		Location ml = mover.getLocation();
		Location dl = destination.getLocation();
		// Lead the target if they're walking/running, unless they're already within interaction range
		if (loc != null && destination instanceof Entity) {
			WalkingQueue wq = ((Entity) destination).getWalkingQueue();
			if (wq.hasPath()) {
				Point[] points = wq.getQueue().toArray(new Point[0]);
				if (points.length > 0) {
					Point p = points[0];
					Point predictiveIntersection = null;
					for (int i = 0; i < points.length; i++) {
						Location closestBorder = getClosestBorderToPoint(points[i], loc.getZ());

						if (!RegionManager.isTeleportPermitted(closestBorder)) { // A nasty hack to discard invalid intersection points
							continue;
						}
						int moverDist = Math.max(Math.abs(ml.getX() - closestBorder.getX()), Math.abs(ml.getY() - closestBorder.getY()));
						float movementRatio = moverDist / (float) ((i + 1) / (mover.getWalkingQueue().isRunning() ? 2 : 1));
						if (predictiveIntersection == null && movementRatio <= 1.0) { //try to predict an intersection point on the path if possible
							predictiveIntersection = points[i];
							break;
						}
						// Otherwise, we target the farthest point along target's planned movement that's within 1 tick's running,
						// this ensures the player will run to catch up to the target if able.
						if (moverDist <= 2) {
							p = points[i];
						}
					}
					if (predictiveIntersection != null)
						p = predictiveIntersection;

					Location endLoc = getClosestBorderToPoint(p, loc.getZ());

					if (!RegionManager.isTeleportPermitted(endLoc)) { // Basically a prayer
						return loc;
					}
					return endLoc;
				}
			}
		}
		return loc;
	}

    private Location getClosestBorderToPoint (Point p, int plane) {
        Vector pathDiff = Vector.betweenLocs (destination.getLocation(), Location.create(p.getX(), p.getY(), plane));
        Location predictedCenterPos = (destination.getMathematicalCenter().plus(pathDiff)).toLocation(plane);
        Vector toPlayerNormalized = Vector.betweenLocs(predictedCenterPos, mover.getCenterLocation()).normalized();
        return predictedCenterPos.transform(toPlayerNormalized.times(destination.size() + 1));
    }


    private Location findBorderLocation() {
        return findBorderLocation(destination.getLocation());
    }

    /**
     * Finds the closest location next to the node.
     *
     * @return The location to walk to.
     */
    private Location findBorderLocation(Location centerDestLoc) {
        int size = destination.size();
        Location centerDest = centerDestLoc.transform(size >> 1, size >> 1, 0);
        Location center = mover.getLocation().transform(mover.size() >> 1, mover.size() >> 1, 0);
        Direction direction = Direction.getLogicalDirection(centerDest, center);
        Location delta = Location.getDelta(centerDestLoc, mover.getLocation());
        main:
        for (int i = 0; i < 4; i++) {
            int amount = 0;
            switch (direction) {
                case NORTH:
                    amount = size - delta.getY();
                    break;
                case EAST:
                    amount = size - delta.getX();
                    break;
                case SOUTH:
                    amount = mover.size() + delta.getY();
                    break;
                case WEST:
                    amount = mover.size() + delta.getX();
                    break;
                default:
                    return null;
            }
            for (int j = 0; j < amount; j++) {
                for (int s = 0; s < mover.size(); s++) {
                    switch (direction) {
                        case NORTH:
                            if (!direction.canMove(mover.getLocation().transform(s, j + mover.size(), 0))) {
                                direction = Direction.get((direction.toInteger() + 1) & 3);
                                continue main;
                            }
                            break;
                        case EAST:
                            if (!direction.canMove(mover.getLocation().transform(j + mover.size(), s, 0))) {
                                direction = Direction.get((direction.toInteger() + 1) & 3);
                                continue main;
                            }
                            break;
                        case SOUTH:
                            if (!direction.canMove(mover.getLocation().transform(s, -(j + 1), 0))) {
                                direction = Direction.get((direction.toInteger() + 1) & 3);
                                continue main;
                            }
                            break;
                        case WEST:
                            if (!direction.canMove(mover.getLocation().transform(-(j + 1), s, 0))) {
                                direction = Direction.get((direction.toInteger() + 1) & 3);
                                continue main;
                            }
                            break;
                        default:
                            return null;
                    }
                }
            }
            Location location = mover.getLocation().transform(direction, amount);
            return location;
        }
        return null;
    }

    /**
     * Checks if the mover is standing on an invalid position.
     *
     * @param l The location.
     * @return {@code True} if so.
     */
    private boolean isInsideEntity(Location l) {
        if (!(destination instanceof Entity)) {
            return false;
        }
        if (((Entity) destination).getWalkingQueue().isMoving()) {
            return false;
        }
        Location loc = destination.getLocation();
        int size = destination.size();
        return Pathfinder.isStandingIn(l.getX(), l.getY(), mover.size(), mover.size(), loc.getX(), loc.getY(), size, size);
    }

    /**
     * Gets the forceRun.
     *
     * @return The forceRun.
     */
    public boolean isForceRun() {
        return forceRun;
    }

    /**
     * Sets the forceRun.
     *
     * @param forceRun The forceRun to set.
     */
    public void setForceRun(boolean forceRun) {
        this.forceRun = forceRun;
    }

    /**
     * Sets the current destination.
     *
     * @param destination The destination.
     */
    public void setDestination(Node destination) {
        this.destination = destination;
    }

    /**
     * Sets the last location.
     *
     * @param last The last location.
     */
    public void setLast(Location last) {
        this.last = last;
    }

}
