package com.vibethema.model.gameplay;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.random.RandomGenerator;

public final class DiceRoller {
    public static final int MAX_DICE = 1_000;
    public static final int MIN_TARGET_NUMBER = 4;
    public static final int MAX_TARGET_NUMBER = 9;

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

    public record Result(List<Integer> faces, int successes, boolean botch, Rules rules) {
        public Result {
            faces = List.copyOf(faces);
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
        int successes = 0;
        boolean rolledOne = false;
        for (int i = 0; i < pool; i++) {
            int face = random.nextInt(1, 11);
            faces.add(face);
            successes += rules.successesFor(face);
            rolledOne |= face == 1;
        }
        return new Result(faces, successes, rules.canBotch() && successes == 0 && rolledOne, rules);
    }
}
