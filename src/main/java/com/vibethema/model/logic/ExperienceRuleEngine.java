package com.vibethema.model.logic;

import com.vibethema.model.CharacterData;
import com.vibethema.model.CharacterSaveState;
import com.vibethema.model.SystemData;
import com.vibethema.model.mystic.PurchasedCharm;
import com.vibethema.model.mystic.Spell;
import com.vibethema.model.progression.XpAward;
import com.vibethema.model.progression.XpExpenditure;
import com.vibethema.model.traits.*;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.function.IntUnaryOperator;

public class ExperienceRuleEngine {

    public static class ExperienceStatus {
        public int totalRegularXpAwarded;
        public int totalSolarXpAwarded;
        public int regularXpSpent;
        public int solarXpSpent;
        public List<ExperiencePurchase> log = new ArrayList<>();
        private final Map<String, Integer> allocations = new LinkedHashMap<>();

        public int getRegularXpRemaining() {
            return totalRegularXpAwarded - regularXpSpent;
        }

        public int getSolarXpRemaining() {
            return totalSolarXpAwarded - solarXpSpent;
        }

        public Map<String, Integer> solarAllocations() {
            return Map.copyOf(allocations);
        }

        private void add(ExperiencePurchase purchase) {
            log.add(purchase);
            regularXpSpent += purchase.regularSpent();
            solarXpSpent += purchase.solarSpent();
        }
    }

    private record Charge(String key, String description, int cost, boolean solarEligible) {}

    public static ExperienceStatus calculateStatus(
            CharacterData current, CharacterSaveState snapshot) {
        if (snapshot != null
                && snapshot == current.getCreationSnapshot()
                && current.isExperienced()) {
            return current.getExperienceStatus();
        }
        return calculateStatus(current, snapshot, id -> null, Map.of());
    }

    public static ExperienceStatus calculateStatus(
            CharacterData current,
            CharacterSaveState snapshot,
            Function<String, MeritReference> meritLookup,
            Map<String, Integer> previousAllocations) {
        ExperienceStatus status = new ExperienceStatus();
        for (XpAward award : current.getXpAwards()) {
            if (award.isSolar()) status.totalSolarXpAwarded += award.getAmount();
            else status.totalRegularXpAwarded += award.getAmount();
        }

        List<Charge> charges = new ArrayList<>();
        if (snapshot != null) {
            addTraitCharges(current, snapshot, charges);
            addMeritCharges(current, snapshot, meritLookup, charges);
            addSpecialtyCharges(current, snapshot, charges);
            addCharmCharges(current, snapshot, charges);
            addSpellCharges(current, snapshot, charges);
        }

        allocateXp(current.getXpExpenditures(), charges, previousAllocations, status);
        return status;
    }

    private static void addTraitCharges(
            CharacterData current, CharacterSaveState snapshot, List<Charge> charges) {
        for (Attribute attribute : SystemData.ATTRIBUTES) {
            addRatingCharges(
                    charges,
                    "attribute:" + attribute.name(),
                    attribute.getDisplayName(),
                    rating(snapshot.attributes, attribute.name(), 1),
                    current.getAttribute(attribute).get(),
                    old -> old * 4);
        }
        for (Ability ability : SystemData.ABILITIES) {
            addRatingCharges(
                    charges,
                    "ability:" + ability.name(),
                    ability.getDisplayName(),
                    rating(snapshot.abilities, ability.name(), 0),
                    current.getAbility(ability).get(),
                    abilityCost(discounted(current, ability)));
        }
        for (CraftAbility craft : current.getCrafts()) {
            String id = craft.getId().toString();
            int base =
                    orEmpty(snapshot.crafts).stream()
                            .filter(saved ->
                                    sameItem(saved.id, saved.expertise, id, craft.getExpertise()))
                            .mapToInt(saved -> saved.rating)
                            .findFirst()
                            .orElse(0);
            addRatingCharges(
                    charges,
                    "craft:" + id,
                    "Craft (" + craft.getExpertise() + ")",
                    base,
                    craft.getRating(),
                    abilityCost(discounted(current, Ability.CRAFT)));
        }
        for (MartialArtsStyle style : current.getMartialArtsStyles()) {
            int base =
                    orEmpty(snapshot.martialArts).stream()
                            .filter(saved ->
                                    sameItem(
                                            saved.id,
                                            saved.styleName,
                                            style.getId(),
                                            style.getStyleName()))
                            .mapToInt(saved -> saved.rating)
                            .findFirst()
                            .orElse(0);
            addRatingCharges(
                    charges,
                    "martial-arts:" + style.getId(),
                    "Martial Arts (" + style.getStyleName() + ")",
                    base,
                    style.getRating(),
                    abilityCost(style.isCaste() || style.isFavored()));
        }
        addRatingCharges(
                charges,
                "willpower",
                "Willpower",
                snapshot.willpower > 0 ? snapshot.willpower : 5,
                current.willpowerProperty().get(),
                old -> 8);
    }

    private static void addRatingCharges(
            List<Charge> charges,
            String key,
            String name,
            int base,
            int rating,
            IntUnaryOperator costAtPreviousRating) {
        for (int old = base; old < rating; old++) {
            charges.add(
                    new Charge(
                            key + ":" + (old + 1),
                            name + " " + old + "→" + (old + 1),
                            costAtPreviousRating.applyAsInt(old),
                            true));
        }
    }

    private static void addMeritCharges(
            CharacterData current,
            CharacterSaveState snapshot,
            Function<String, MeritReference> meritLookup,
            List<Charge> charges) {
        for (Merit merit : current.getMerits()) {
            if (blank(merit.getName())) continue;
            MeritReference definition =
                    merit.getDefinitionId() == null
                            ? null
                            : meritLookup.apply(merit.getDefinitionId());
            if (definition != null
                    && ("Story".equalsIgnoreCase(definition.getCategory())
                            || "Innate".equalsIgnoreCase(definition.getCategory()))) continue;

            int base =
                    orEmpty(snapshot.merits).stream()
                            .filter(saved ->
                                    sameItem(saved.id, saved.name, merit.getId(), merit.getName()))
                            .mapToInt(saved -> saved.rating)
                            .findFirst()
                            .orElse(0);
            List<Integer> allowedRatings = definition == null ? null : definition.getRatings();
            int previous = base;
            for (int rating = base + 1; rating <= merit.getRating(); rating++) {
                if (allowedRatings != null
                        && !allowedRatings.isEmpty()
                        && !allowedRatings.contains(rating)) continue;
                charges.add(
                        new Charge(
                                "merit:" + merit.getId() + ":" + rating,
                                "Merit: " + merit.getName() + " " + previous + "→" + rating,
                                rating * 3,
                                true));
                previous = rating;
            }
        }
    }

    private static void addSpecialtyCharges(
            CharacterData current, CharacterSaveState snapshot, List<Charge> charges) {
        for (Specialty specialty : current.getSpecialties()) {
            if (blank(specialty.getName())
                    || orEmpty(snapshot.specialties).stream()
                            .anyMatch(saved ->
                                    saved.id != null
                                            ? Objects.equals(saved.id, specialty.getId())
                                            : Objects.equals(saved.ability, specialty.getAbility())
                                                    && Objects.equals(
                                                            saved.name, specialty.getName())))
                continue;
            charges.add(
                    new Charge(
                            "specialty:" + specialty.getId(),
                            "Specialty: "
                                    + specialty.getName()
                                    + " ("
                                    + specialty.getAbility()
                                    + ")",
                            3,
                            true));
        }
    }

    private static void addCharmCharges(
            CharacterData current, CharacterSaveState snapshot, List<Charge> charges) {
        Map<String, Integer> baseline = new HashMap<>();
        for (PurchasedCharm charm : snapshot.allUnlockedCharms()) {
            baseline.merge(charm.id(), 1, Integer::sum);
        }
        Map<String, Integer> counts = new HashMap<>();
        for (PurchasedCharm charm : current.getUnlockedCharms()) {
            int count = counts.merge(charm.id(), 1, Integer::sum);
            if (count <= baseline.getOrDefault(charm.id(), 0)) continue;

            String key = "charm:" + charm.id() + ":" + count;
            if (current.isArtifactEvocation(charm)) {
                charges.add(new Charge(key, "Evocation: " + charm.name(), 10, true));
                continue;
            }
            Ability ability = Ability.fromString(charm.ability());
            if (ability == null && current.isCraftExpertise(charm.ability()))
                ability = Ability.CRAFT;
            if (ability != null) {
                charges.add(
                        new Charge(
                                key,
                                "Solar Charm: " + charm.name(),
                                discounted(current, ability) ? 8 : 10,
                                false));
            } else if (current.isMartialArtsStyle(charm.ability())) {
                boolean discounted =
                        discounted(current, Ability.BRAWL)
                                || current.getMartialArtsStyles().stream()
                                        .anyMatch(style ->
                                                Objects.equals(
                                                                style.getStyleName(),
                                                                charm.ability())
                                                        && (style.isCaste() || style.isFavored()));
                charges.add(
                        new Charge(
                                key,
                                "Martial Arts Charm: " + charm.name(),
                                discounted ? 8 : 10,
                                true));
            } else {
                // Older saves can contain Evocations from before artifact instances were
                // introduced.
                charges.add(new Charge(key, charm.name(), 10, true));
            }
        }
    }

    private static void addSpellCharges(
            CharacterData current, CharacterSaveState snapshot, List<Charge> charges) {
        int cost = discounted(current, Ability.OCCULT) ? 8 : 10;
        for (Spell spell : current.getSpells()) {
            if (orEmpty(snapshot.spells).stream()
                    .anyMatch(saved -> Objects.equals(saved.id, spell.getId()))) continue;
            var circle = Spell.Circle.fromString(spell.getCircle());
            if (SorceryRules.isFreeControlSpell(current, spell)
                    && !hadControlSpellAtCreation(snapshot, circle)) continue;
            charges.add(
                    new Charge("spell:" + spell.getId(), "Spell: " + spell.getName(), cost, true));
        }
    }

    private static void allocateXp(
            List<XpExpenditure> manualExpenses,
            List<Charge> charges,
            Map<String, Integer> previousAllocations,
            ExperienceStatus status) {
        int manualSolar =
                manualExpenses.stream()
                        .filter(XpExpenditure::solar)
                        .mapToInt(XpExpenditure::amount)
                        .sum();
        int committedSolar =
                charges.stream()
                        .filter(Charge::solarEligible)
                        .mapToInt(charge ->
                                Math.min(
                                        charge.cost(),
                                        previousAllocations.getOrDefault(charge.key(), 0)))
                        .sum();
        int solarAvailable = Math.max(0, status.totalSolarXpAwarded - manualSolar - committedSolar);
        for (Charge charge : charges) {
            int solar = 0;
            if (charge.solarEligible()) {
                Integer assigned = previousAllocations.get(charge.key());
                if (assigned == null) {
                    solar = Math.min(charge.cost(), solarAvailable);
                    solarAvailable -= solar;
                } else {
                    solar = Math.min(charge.cost(), assigned);
                }
                status.allocations.put(charge.key(), solar);
            }
            status.add(
                    new ExperiencePurchase(
                            charge.description(),
                            charge.cost(),
                            charge.solarEligible(),
                            solar,
                            null));
        }
        for (XpExpenditure expense : manualExpenses) {
            status.add(
                    new ExperiencePurchase(
                            expense.description(),
                            expense.amount(),
                            expense.solar(),
                            expense.solar() ? expense.amount() : 0,
                            expense));
        }
    }

    private static boolean hadControlSpellAtCreation(
            CharacterSaveState snapshot, Spell.Circle circle) {
        if (snapshot.controlSpells != null) return snapshot.controlSpells.containsKey(circle);
        return orEmpty(snapshot.spells).stream()
                        .anyMatch(s -> circle == Spell.Circle.fromString(s.circle))
                && snapshot.allUnlockedCharms().stream()
                        .anyMatch(c ->
                                SorceryRules.initiationCharm(circle).equalsIgnoreCase(c.name()));
    }

    private static boolean discounted(CharacterData current, Ability ability) {
        return current.getCasteAbility(ability).get() || current.getFavoredAbility(ability).get();
    }

    private static IntUnaryOperator abilityCost(boolean discounted) {
        return old -> old == 0 ? 3 : old * 2 - (discounted ? 1 : 0);
    }

    private static int rating(Map<String, Integer> ratings, String name, int fallback) {
        return ratings == null ? fallback : ratings.getOrDefault(name, fallback);
    }

    private static boolean sameItem(String savedId, String savedName, String id, String name) {
        return savedId == null ? Objects.equals(savedName, name) : Objects.equals(savedId, id);
    }

    private static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    private static <T> List<T> orEmpty(List<T> items) {
        return items == null ? List.of() : items;
    }
}
