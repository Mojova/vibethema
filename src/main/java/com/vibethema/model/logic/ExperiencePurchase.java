package com.vibethema.model.logic;

import com.vibethema.model.progression.XpExpenditure;

public record ExperiencePurchase(
        String description,
        int cost,
        boolean canUseSolarXp,
        int solarSpent,
        XpExpenditure manualExpense) {

    public String getDescription() {
        return description;
    }

    public int getCost() {
        return cost;
    }

    public int regularSpent() {
        return cost - solarSpent;
    }
}
