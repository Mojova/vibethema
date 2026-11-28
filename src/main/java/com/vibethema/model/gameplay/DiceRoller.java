package com.vibethema.model.gameplay;

import com.vibethema.model.gameplay.DiceRerollRule.Keep;
import com.vibethema.model.gameplay.DiceRerollRule.Mode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;
import java.util.stream.IntStream;

public final class DiceRoller {
    public static final int MAX_DICE = 1_000;
    public static final int MIN_TARGET_NUMBER = 4;
    public static final int MAX_TARGET_NUMBER = 9;
    private static final int MAX_REROLL_ATTEMPTS = 100_000;

    public enum Doubling {
        OFF(0),
        TENS(10),
        NINES(9),
        EIGHTS(8),
        SEVENS(7);

        private final int minimumFace;

        Doubling(int minimumFace) {
            this.minimumFace = minimumFace;
        }

        boolean doubles(int face) {
            return this != OFF && face >= minimumFace;
        }

        @Override
        public String toString() {
            return this == OFF ? "Off" : "Double " + minimumFace + "s";
        }
    }

    public record Rules(int targetNumber, Doubling doubling, boolean canBotch) {
        public static final Rules DEFAULT = new Rules(7, Doubling.TENS, true);

        public Rules {
            if (targetNumber < MIN_TARGET_NUMBER || targetNumber > MAX_TARGET_NUMBER) {
                throw new IllegalArgumentException("Target number must be between 4 and 9.");
            }
            Objects.requireNonNull(doubling);
        }

        private int successesFor(int face) {
            if (face < targetNumber) return 0;
            return doubling.doubles(face) ? 2 : 1;
        }
    }

    public record Reroll(int dieIndex, int previous, int rolled, int kept, int retainedSuccesses) {}

    public record Result(
            List<Integer> faces, int successes, boolean botch, Rules rules, List<Reroll> rerolls) {
        public Result {
            faces = List.copyOf(faces);
            rerolls = List.copyOf(rerolls);
        }

        public Result(List<Integer> faces, int successes, boolean botch, Rules rules) {
            this(faces, successes, botch, rules, List.of());
        }

        public int successesFor(int face) {
            return rules.successesFor(face);
        }
    }

    private DiceRoller() {}

    public static Result roll(int pool, Rules rules, RandomGenerator random) {
        if (pool < 0 || pool > MAX_DICE) {
            throw new IllegalArgumentException("Dice pool must be between 0 and " + MAX_DICE + ".");
        }
        List<Integer> faces = new ArrayList<>(pool);
        for (int i = 0; i < pool; i++) {
            faces.add(random.nextInt(1, 11));
        }
        return score(faces, rules, List.of());
    }

    public static Result reroll(Result original, DiceRerollRule rule, RandomGenerator random) {
        if (rule.mode() == Mode.OFF) return original;
        var matching =
                IntStream.range(0, original.faces().size())
                        .filter(index -> rule.matches(original.faces().get(index), original))
                        .boxed();
        if (rule.limit() > 0) {
            matching =
                    matching.sorted(Comparator.comparingInt(original.faces()::get))
                            .limit(rule.limit());
        }
        List<Integer> indices = matching.toList();
        if (indices.isEmpty()) return original;

        var faces = new ArrayList<>(original.faces());
        var rerolls = new ArrayList<>(original.rerolls());
        for (int index : indices) {
            int rolled;
            do {
                if (rerolls.size() - original.rerolls().size() >= MAX_REROLL_ATTEMPTS) {
                    throw new IllegalStateException(
                            "Too many reroll attempts. Try applying the reroll again.");
                }
                int previous = faces.get(index);
                rolled = random.nextInt(1, 11);
                int kept =
                        switch (rule.keep()) {
                            case HIGHER -> Math.max(previous, rolled);
                            case LOWER -> Math.min(previous, rolled);
                            default -> rolled;
                        };
                int retained =
                        rule.keep() == Keep.RETAIN_SUCCESSES ? original.successesFor(previous) : 0;
                faces.set(index, kept);
                rerolls.add(new Reroll(index, previous, rolled, kept, retained));
            } while (rule.mode() == Mode.UNTIL_NONE_MATCH && rule.matches(rolled, original));
        }
        return score(faces, original.rules(), rerolls);
    }

    private static Result score(List<Integer> faces, Rules rules, List<Reroll> rerolls) {
        int successes =
                faces.stream().mapToInt(rules::successesFor).sum()
                        + rerolls.stream().mapToInt(Reroll::retainedSuccesses).sum();
        return new Result(
                faces,
                successes,
                rules.canBotch() && successes == 0 && faces.contains(1),
                rules,
                rerolls);
    }
}
