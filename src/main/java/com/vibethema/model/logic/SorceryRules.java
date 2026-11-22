package com.vibethema.model.logic;

import com.vibethema.model.CharacterData;
import com.vibethema.model.SystemData;
import com.vibethema.model.mystic.Spell;

public final class SorceryRules {
    private SorceryRules() {}

    public static String initiationCharm(Spell.Circle circle) {
        return switch (circle) {
            case TERRESTRIAL -> SystemData.TERRESTRIAL_CIRCLE_SORCERY;
            case CELESTIAL -> SystemData.CELESTIAL_CIRCLE_SORCERY;
            case SOLAR -> SystemData.SOLAR_CIRCLE_SORCERY;
        };
    }

    public static boolean isInitiated(CharacterData data, Spell.Circle circle) {
        return data.hasCharmByName(initiationCharm(circle));
    }

    public static boolean isFreeControlSpell(CharacterData data, Spell spell) {
        var circle = Spell.Circle.fromString(spell.getCircle());
        return circle != null && isInitiated(data, circle) && data.isControlSpell(spell);
    }
}
