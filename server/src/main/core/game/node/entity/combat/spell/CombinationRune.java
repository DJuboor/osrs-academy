package core.game.node.entity.combat.spell;

import java.util.ArrayList;
import java.util.List;

public enum CombinationRune {
    LAVA_RUNE(4699, Runes.FIRE_RUNE,Runes.EARTH_RUNE),
    STEAM_RUNE(4694,Runes.FIRE_RUNE,Runes.WATER_RUNE),
    MIST_RUNE(4695,Runes.WATER_RUNE,Runes.AIR_RUNE),
    DUST_RUNE(4696, Runes.AIR_RUNE,Runes.EARTH_RUNE),
    SMOKE_RUNE(4697,Runes.FIRE_RUNE,Runes.AIR_RUNE),
    MUD_RUNE(4698,Runes.EARTH_RUNE,Runes.WATER_RUNE),
    ELEMENTAL_RUNE(12850, Runes.AIR_RUNE, Runes.WATER_RUNE, Runes.EARTH_RUNE, Runes.FIRE_RUNE),
    // academy: every catalytic rune, body, nature, cosmic and law too, as 2009 Stealing Creation had it
    CATALYTIC_RUNE(12851, Runes.MIND_RUNE, Runes.BODY_RUNE, Runes.CHAOS_RUNE, Runes.DEATH_RUNE, Runes.BLOOD_RUNE, Runes.NATURE_RUNE, Runes.COSMIC_RUNE, Runes.LAW_RUNE, Runes.SOUL_RUNE, Runes.ASTRAL_RUNE);

    /** academy: the Fist of Guthix and Stealing Creation runes stand in for one rune of any of their kinds each, so a spell's needs add up. */
    public boolean standsInForEach() {
        return this == ELEMENTAL_RUNE || this == CATALYTIC_RUNE;
    }

    public Runes[] types;
    public int id;
    CombinationRune(int id, Runes... types){
        this.id = id;
        this.types = types;
    }

}
