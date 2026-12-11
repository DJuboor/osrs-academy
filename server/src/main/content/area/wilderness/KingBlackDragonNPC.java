package content.area.wilderness;

import content.data.BossKillCounter;
import core.game.node.entity.Entity;
import core.game.node.entity.combat.BattleState;
import core.game.node.entity.combat.CombatStyle;
import core.game.node.entity.combat.CombatSwingHandler;
import core.game.node.entity.combat.InteractionType;
import core.game.node.entity.combat.equipment.ArmourSet;
import core.game.node.entity.combat.equipment.FireType;
import content.item.DragonfireSwingHandler;
import core.game.node.entity.impl.Projectile;
import core.game.node.entity.impl.Animator.Priority;
import core.game.node.entity.npc.AbstractNPC;
import core.game.node.entity.npc.NPC;
import core.game.node.entity.player.Player;
import core.game.world.GameWorld;
import core.game.world.map.Location;
import core.game.world.update.flag.context.Animation;
import core.plugin.Initializable;
import core.plugin.Plugin;
import core.tools.RandomFunction;

import static core.api.ContentAPIKt.calculateDragonfireMaxHit;

/**
 * Represents the King Black Dragon NPC.
 * @author Emperor
 * @version 1.0
 *
 * academy: the 2009 dragon. Sources: the 2009 wiki snapshot (archive/wiki-2009-local/pages/King_Black_Dragon~3611)
 * and the OSRS wiki (King Black Dragon) where 2009 is silent.
 * - 240 hitpoints (2009). Melee up to {@link #MELEE_MAX} (2009 and OSRS: 25), only beside him (his handler's 1-tile check).
 * - Four breaths, any at range, chosen evenly (unsourced, kept): fire, and shock, poison and ice, which hit even through an
 *   anti-dragon shield and an antifire potion together up to 10 where fire then does nothing (2009 and OSRS). Unprotected,
 *   fire hits up to {@link #FIRE_MAX} (OSRS 65; 2009: "60+", "well over 60") and the other three up to {@link #BREATH_MAX}
 *   (OSRS). The shield, potion and Protect from Magic shares are the engine's own (calculateDragonfireMaxHit), unchanged.
 * - Poison breath: poison starting at 8 (2009 and OSRS). Ice breath: frozen 10 ticks (FireType; OSRS; 2009: "can stop
 *   players from moving"). Shock breath: every combat stat down 2 (OSRS; 2009: "can reduce your stats"); kept as found:
 *   a 30% chance it takes.
 * - Attacks every 4 ticks (npc_configs; OSRS, 2009 gives none). Kept as found: melee 70% of his swings when beside him.
 */
@Initializable
public final class KingBlackDragonNPC extends AbstractNPC {

    /** academy: his melee's max hit, his fire's unprotected, the other breaths' unprotected. */
    public static final int MELEE_MAX = 25, FIRE_MAX = 65, BREATH_MAX = 50;

    /**
     * The default spawn location.
     */
    private static final Location DEFAULT_SPAWN = Location.create(2273, 4698, 0);

    /**
     * The combat swing handler.
     */
    private CombatSwingHandler combatHandler = new KBDCombatSwingHandler();

    
    public KingBlackDragonNPC() {
        super(-1,null);
    }

    @Override
    public void finalizeDeath(Entity killer) {
        super.finalizeDeath(killer);
        BossKillCounter.addToBossKillCount((Player) killer, this.getId());
    }

    /**
     * Constructs a new {@code KingBlackDragonNPC} {@code Object}.
     * @param id the id.
     * @param l the l.
     */
    public KingBlackDragonNPC(int id, Location l) {
        super(id, l);
    }

    @Override
    public void init() {
        super.init();
        configureBossData();
    }

    @Override
    public AbstractNPC construct(int id, Location location, Object... objects) {
        return new KingBlackDragonNPC(id, location);
    }

    @Override
    public int getDragonfireProtection(boolean fire) {
        return 0x2 | 0x4 | 0x8;
    }

    @Override
    public int[] getIds() {
        return new int[] { 50 };
    }

    @Override
    public CombatSwingHandler getSwingHandler(boolean swing) {
        return combatHandler;
    }

    @Override
    public Plugin<Object> newInstance(Object arg) throws Throwable {
        return super.newInstance(arg);
    }

    /**
     * Handles the King Black Dragon's combat swings.
     * @author Emperor
     */
    static class KBDCombatSwingHandler extends CombatSwingHandler {

        /**
         * The style.
         */
        private CombatStyle style = CombatStyle.RANGE;

        /**
         * Dragonfire.
         */
        private static final DragonfireSwingHandler DRAGONFIRE = new DragonfireSwingHandler(false, 56, null, true);

        /**
         * The melee attack animation.
         */
        private static final Animation MELEE_ATTACK = new Animation(80, Priority.HIGH);

        /**
         * The fire type.
         */
        private FireType fireType = FireType.FIERY_BREATH;

        /**
         * Constructs a new {@code KBDCombatSwingHandler} {@Code Object}.
         */
        public KBDCombatSwingHandler() {
            super(CombatStyle.RANGE);
        }

        @Override
        public void adjustBattleState(Entity entity, Entity victim, BattleState state) {
            if (style == CombatStyle.RANGE) {
                state.setStyle(null);
                DRAGONFIRE.adjustBattleState(entity, victim, state);
                state.setStyle(CombatStyle.RANGE);
                return;
            }
            style.getSwingHandler().adjustBattleState(entity, victim, state);
        }

        @Override
        public int calculateAccuracy(Entity entity) {
            if (style == CombatStyle.MELEE) {
                return style.getSwingHandler().calculateAccuracy(entity);
            }
            return CombatStyle.MAGIC.getSwingHandler().calculateAccuracy(entity);
        }

        @Override
        public int calculateDefence(Entity victim, Entity attacker) {
            if (style == CombatStyle.MELEE) {
                return style.getSwingHandler().calculateDefence(victim, attacker);
            }
            return CombatStyle.MAGIC.getSwingHandler().calculateDefence(victim, attacker);
        }

        @Override
        public int calculateHit(Entity entity, Entity victim, double modifier) {
            if (style == CombatStyle.MELEE) {
                return MELEE_MAX;
            }
            boolean fire = fireType == FireType.FIERY_BREATH;
            return calculateDragonfireMaxHit(victim, fire ? FIRE_MAX : BREATH_MAX, false, fire ? 0 : 10, true);
        }

        @Override
        public InteractionType canSwing(Entity entity, Entity victim) {
            if (!isProjectileClipped(entity, victim, false)) {
                return InteractionType.NO_INTERACT;
            }
            if (victim.getCenterLocation().withinMaxnormDistance(entity.getCenterLocation(), getCombatDistance(entity, victim, 9)) && super.canSwing(entity, victim) == InteractionType.STILL_INTERACT) {
                entity.getWalkingQueue().reset();
                return InteractionType.STILL_INTERACT;
            }
            return InteractionType.NO_INTERACT;
        }

        @Override
        public ArmourSet getArmourSet(Entity e) {
            return style.getSwingHandler().getArmourSet(e);
        }

        @Override
        public double getSetMultiplier(Entity e, int skillId) {
            return style.getSwingHandler().getSetMultiplier(e, skillId);
        }

        @Override
        public void impact(Entity entity, Entity victim, BattleState state) {
            if (style != CombatStyle.MELEE && victim.getImpactHandler().getDisabledTicks() <= GameWorld.getTicks()) {
                fireType.getTask().exec(victim, entity);
            }
            style.getSwingHandler().impact(entity, victim, state);
        }

        @Override
        public int swing(Entity entity, Entity victim, BattleState state) {
            style = CombatStyle.RANGE;
            int hit = 0;
            int ticks = 1;
            if (victim.getCenterLocation().withinMaxnormDistance(entity.getCenterLocation(), getCombatDistance(entity, victim, 1)) && RandomFunction.random(10) < 7) {
                style = CombatStyle.MELEE;
            } else {
                ticks += (int) Math.ceil(entity.getLocation().getDistance(victim.getLocation()) * 0.3);
            }
            fireType = FireType.values()[RandomFunction.random(FireType.values().length)];
            state.setStyle(style);
            if (isAccurateImpact(entity, victim)) {
                int max = calculateHit(entity, victim, 1.0);
                state.setMaximumHit(max);
                hit = RandomFunction.random(max + 1);
            }
            state.setEstimatedHit(hit);
            ((NPC) entity).getAggressiveHandler().setPauseTicks(2);
            return ticks;
        }

        @Override
        public void visualize(Entity entity, Entity victim, BattleState state) {
            switch (style) {
            case MELEE:
                entity.animate(MELEE_ATTACK);
                break;
            case RANGE:
                Projectile.ranged(entity, victim, fireType.getProjectileId(), 20, 36, 50, 15).send();
                entity.animate(fireType.getAnimation());
                break;
            default:
                break;
            }
        }

        @Override
        public void visualizeImpact(Entity entity, Entity victim, BattleState state) {
            if (style != CombatStyle.MELEE) {
                DRAGONFIRE.visualizeImpact(entity, victim, state);
            } else {
                style.getSwingHandler().visualizeImpact(entity, victim, state);
            }
        }

        /**
         * Gets the fire type.
         * @return the type.
         */
        public FireType getFireType() {
            return fireType;
        }

    }
}
