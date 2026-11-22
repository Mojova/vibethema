package com.vibethema.model.progression;

import java.util.UUID;

/** A player-recorded XP expense that is independent of a change to the character sheet. */
public record XpExpenditure(String id, String description, int amount, boolean solar) {
    public XpExpenditure(String description, int amount, boolean solar) {
        this(UUID.randomUUID().toString(), description, amount, solar);
    }
}
