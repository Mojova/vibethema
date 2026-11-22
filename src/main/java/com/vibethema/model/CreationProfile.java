package com.vibethema.model;

public enum CreationProfile {
    STANDARD_SOLAR("Standard Solar", 1, 10, 15, 15),
    EXPERIENCED_SOLAR("Experienced Solar", 2, 13, 20, 18);

    private final String label;
    private final int startingEssence;
    private final int meritDots;
    private final int charms;
    private final int bonusPoints;

    CreationProfile(String label, int startingEssence, int meritDots, int charms, int bonusPoints) {
        this.label = label;
        this.startingEssence = startingEssence;
        this.meritDots = meritDots;
        this.charms = charms;
        this.bonusPoints = bonusPoints;
    }

    public int startingEssence() {
        return startingEssence;
    }

    public int meritDots() {
        return meritDots;
    }

    public int charms() {
        return charms;
    }

    public int bonusPoints() {
        return bonusPoints;
    }

    @Override
    public String toString() {
        return label;
    }
}
