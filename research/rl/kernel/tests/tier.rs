//! The wall's tiers (rsk_tier, rs_rl.arena TIER_KNOBS): a kit's build with its trained stats lowered to their floors and
//! a tier down, and a side's own click budget beside the other's.

use rs_kernel::duel::{kit, Cfg, Fight, Out, MASKS, ROW};

#[test]
fn a_tier_keeps_its_kit_lowers_its_stats_to_their_floors_and_goes_a_tier_down() {
    // Given the main kit (attack, defence, strength, hitpoints, ranged, prayer, magic)
    let main = kit(3);
    // When it is made a tier 30 levels lower and a tier down, and one 99 lower
    let (t, low) = (main.tier(30, true), main.tier(99, false));
    // Then it is still the main, a tier down, each trained stat 30 lower unless its floor is higher
    assert_eq!((t.name, t.tier_down), (3, true));
    assert_eq!(t.stats, [75, 69, 69, 69, 69, 70, 94], "{:?}", t.stats);
    // and at 99 lower every stat sits at its floor: what the pieces ask, Piety's 70 Prayer, ice barrage's 94 Magic
    assert_eq!(low.stats, [75, 75, 1, 10, 70, 70, 94], "{:?}", low.stats);
    assert_eq!(main.tier(0, false).stats, main.stats);
}

#[test]
fn a_sides_own_budget_holds_beside_the_others() {
    // Given a fight whose second side has its own budget of 2 clicks a tick, the first env_reset's 5
    let mut cfg = Cfg { attack_speed: 2.0, engage: false, clicks: (5, 5), ..Cfg::default() };
    cfg.clicks_side[1] = 2;
    let (mut rows, mut masks, mut outs) = (vec![0f32; 2 * ROW], vec![0i8; 2 * MASKS], vec![Out::default(); 2]);
    let mut f = Fight::new(3, 0, [3, 3], cfg);
    // When it starts
    f.reset(&mut rows, &mut masks, &mut outs);
    // Then each side fights at its own
    assert_eq!((f.p[0].budget, f.p[1].budget), (5, 2));
}
