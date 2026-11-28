package com.vibethema.model.gameplay;

import com.vibethema.model.gameplay.DiceRoller.Result;
import java.util.Objects;
import java.util.Set;

public record DiceRerollRule(Mode mode, Target target, Set<Integer> faces, int limit, Keep keep) {
    public enum Mode {
        OFF("Off"),
        ONCE("Once"),
        UNTIL_NONE_MATCH("Until none match");

        private final String label;

        Mode(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Target {
        FACES("Selected faces"),
        FAILURES("Failures"),
        SUCCESSES("Successes");

        private final String label;

        Target(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public enum Keep {
        NEW("Use new result"),
        HIGHER("Keep higher face"),
        LOWER("Keep lower face"),
        RETAIN_SUCCESSES("Retain original successes");

        private final String label;

        Keep(String label) {
            this.label = label;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public DiceRerollRule {
        Objects.requireNonNull(mode);
        Objects.requireNonNull(target);
        Objects.requireNonNull(keep);
        faces = Set.copyOf(faces);
        if (limit < 0 || limit > DiceRoller.MAX_DICE) {
            throw new IllegalArgumentException(
                    "Enter a reroll limit from 1 to "
                            + DiceRoller.MAX_DICE
                            + " or leave it blank.");
        }
        if (faces.stream().anyMatch(face -> face < 1 || face > 10)) {
            throw new IllegalArgumentException("Select die faces from 1 to 10.");
        }
        if (mode != Mode.OFF && target == Target.FACES && faces.isEmpty()) {
            throw new IllegalArgumentException("Select at least one die face to reroll.");
        }
        if (mode == Mode.UNTIL_NONE_MATCH && target == Target.FACES && faces.size() == 10) {
            throw new IllegalArgumentException(
                    "Leave at least one face unselected for repeated rerolls.");
        }
        if (mode == Mode.UNTIL_NONE_MATCH && (keep == Keep.HIGHER || keep == Keep.LOWER)) {
            throw new IllegalArgumentException(
                    "Keep higher or lower is available for one-time rerolls.");
        }
    }

    boolean matches(int face, Result result) {
        return switch (target) {
            case FACES -> faces.contains(face);
            case FAILURES -> result.successesFor(face) == 0;
            case SUCCESSES -> result.successesFor(face) > 0;
        };
    }
}
