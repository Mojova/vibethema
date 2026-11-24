package com.vibethema.model.mystic;

import com.vibethema.model.*;
import java.util.Map;

public class SolarCharm extends Charm {
    public static final String SPECIAL_GROUP = "Special";
    private transient String ability;
    private int minAbility;
    private Map<String, Integer> additionalAbilityMinimums;
    private boolean storytellerApprovalRequired;
    private Integer repurchaseEssence;

    public SolarCharm() {
        super();
        setFamily(CharmKind.EXALTED, ExaltType.SOLAR);
    }

    @Override
    public void setAbility(String ability) {
        this.ability = ability;
    }

    @Override
    public String getAbility() {
        return ability;
    }

    @Override
    public void setMinAbility(int minAbility) {
        this.minAbility = minAbility;
    }

    @Override
    public int getMinAbility() {
        return minAbility;
    }

    public boolean isSpecial() {
        return SPECIAL_GROUP.equals(ability);
    }

    public Map<String, Integer> getAdditionalAbilityMinimums() {
        return additionalAbilityMinimums == null ? Map.of() : additionalAbilityMinimums;
    }

    public void setAdditionalAbilityMinimums(Map<String, Integer> minimums) {
        additionalAbilityMinimums = new java.util.LinkedHashMap<>(minimums);
    }

    public boolean isStorytellerApprovalRequired() {
        return storytellerApprovalRequired;
    }

    public void setStorytellerApprovalRequired(boolean required) {
        storytellerApprovalRequired = required;
    }

    public Integer getRepurchaseEssence() {
        return repurchaseEssence;
    }

    public void setRepurchaseEssence(int essence) {
        repurchaseEssence = essence;
    }

    @Override
    public boolean isEligible(CharacterData data) {
        if (data == null) return false;

        if (getEffectiveEssence(data) < getMinEssence()) return false;
        if (!isSpecial() && data.getAbilityRatingByName(ability) < minAbility) return false;
        if (!getAdditionalAbilityMinimums().entrySet().stream()
                .allMatch(minimum ->
                        data.getAbilityRatingByName(minimum.getKey()) >= minimum.getValue()))
            return false;

        return getPrerequisites() == null || getPrerequisites().isSatisfied(data);
    }

    public int getEffectiveEssence(CharacterData data) {
        int effectiveEssence = data.essenceProperty().get();
        String supernal = data.supernalAbilityProperty().get();

        // Handle Supernal Ability
        if (ability != null && !isSpecial() && !supernal.isEmpty()) {
            boolean isSupernal = ability.equalsIgnoreCase(supernal);
            // Supernal Martial Arts covers all styles
            if (!isSupernal
                    && "Martial Arts".equalsIgnoreCase(supernal)
                    && data.isMartialArtsStyle(ability)) {
                isSupernal = true;
            }
            // Supernal Craft covers all expertise types
            if (!isSupernal
                    && "Craft".equalsIgnoreCase(supernal)
                    && data.isCraftExpertise(ability)) {
                isSupernal = true;
            }

            // Exception: Sorcery Circle Charms always require Essence minimums
            if (isSupernal
                    && ("Celestial Circle Sorcery".equalsIgnoreCase(getName())
                            || "Solar Circle Sorcery".equalsIgnoreCase(getName()))) {
                isSupernal = false;
            }

            if (isSupernal) {
                effectiveEssence = 5;
            }
        }

        return effectiveEssence;
    }
}
