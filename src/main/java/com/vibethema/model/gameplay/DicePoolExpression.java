package com.vibethema.model.gameplay;

import com.vibethema.model.gameplay.DicePoolTraits.Trait;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Pattern;

public final class DicePoolExpression {
    private static final int MAX_EXPRESSION_LENGTH = 512;
    private static final String EXCELLENCY = "excellency";
    private static final String EXCELLENCY_POOL_ERROR =
            "Use one Attribute and one Ability before excellency, e.g. dex + melee + excellency.";
    private static final String QUALIFIED_PREFIX = "(craft|ma)\\s*\\(\\s*";
    private static final String QUOTED_CONTENT = "((?:\\\\[\"\\\\]|[^\"\\\\])*+)";
    private static final Pattern QUALIFIED_TRAIT =
            Pattern.compile(
                    QUALIFIED_PREFIX + "\"" + QUOTED_CONTENT + "\"\\s*\\)",
                    Pattern.CASE_INSENSITIVE);
    // Match unfinished quoted traits as well, so completion can replace the whole operand.
    private static final Pattern COMPLETION_TOKEN =
            Pattern.compile(
                    "(?<![\\p{L}\\p{N}_])(?:"
                            + QUALIFIED_PREFIX
                            + "(?:\""
                            + QUOTED_CONTENT
                            + "(?:\"(?:\\s*\\))?)?)?|[a-z]+)",
                    Pattern.CASE_INSENSITIVE);
    private static final Pattern TRAIT_NAME = Pattern.compile("[a-z]+", Pattern.CASE_INSENSITIVE);
    private static final Pattern INTEGER = Pattern.compile("[0-9]+");

    public record Suggestion(String expression, String label) {}

    public record Completion(int start, int end, List<Suggestion> suggestions) {}

    private record AppliedExcellency(int dice, int end) {}

    private final String input;
    private final DicePoolTraits traits;
    private final List<Trait> usedTraits = new ArrayList<>(2);
    private int position;
    private AppliedExcellency excellency;

    private DicePoolExpression(String input, DicePoolTraits traits) {
        this.input = input;
        this.traits = traits;
    }

    public static int evaluate(String input, DicePoolTraits traits) {
        Fraction result = new DicePoolExpression(input, traits).parse();
        BigInteger[] value = result.numerator().divideAndRemainder(result.denominator());
        if (value[1].signum() != 0) {
            throw new IllegalArgumentException("The dice pool must be a whole number.");
        }
        if (value[0].compareTo(BigInteger.valueOf(DiceRoller.MAX_DICE)) > 0) {
            throw new IllegalArgumentException(
                    "Roll at most " + DiceRoller.MAX_DICE + " dice at a time.");
        }
        return value[0].max(BigInteger.ZERO).intValue();
    }

    private Fraction parse() {
        if (input.length() > MAX_EXPRESSION_LENGTH) {
            throw new IllegalArgumentException(
                    "Enter at most " + MAX_EXPRESSION_LENGTH + " characters.");
        }
        Fraction result = expression(1);
        skipWhitespace();
        if (position != input.length()) {
            throw syntaxError("Unexpected '" + input.charAt(position) + "'");
        }
        return result;
    }

    public static Optional<Completion> complete(String input, int caret, DicePoolTraits traits) {
        if (caret <= 0 || caret > input.length() || input.length() > MAX_EXPRESSION_LENGTH) {
            return Optional.empty();
        }
        var matcher = COMPLETION_TOKEN.matcher(input);
        while (matcher.find() && matcher.start() < caret) {
            if (caret > matcher.end() || !startsOperand(input, matcher.start())) continue;

            String qualifier = matcher.group(1);
            String prefix;
            if (qualifier == null) {
                qualifier = "";
                prefix = input.substring(matcher.start(), caret);
            } else if (matcher.start(2) == -1 || caret <= matcher.start(2)) {
                prefix = "";
            } else {
                prefix =
                        unescape(
                                input.substring(matcher.start(2), Math.min(caret, matcher.end(2))));
            }
            String current = matcher.group();
            List<Suggestion> suggestions = new ArrayList<>();
            if (qualifier.isEmpty()
                    && !EXCELLENCY.equalsIgnoreCase(current)
                    && EXCELLENCY.regionMatches(true, 0, prefix, 0, prefix.length())) {
                suggestExcellency(input, matcher.start(), traits).ifPresent(suggestions::add);
            }
            traits.suggestions(qualifier, prefix).stream()
                    .filter(trait ->
                            !trait.expression().equalsIgnoreCase(current)
                                    && !trait.alias().equalsIgnoreCase(current))
                    .map(trait ->
                            new Suggestion(
                                    trait.expression(),
                                    trait.displayName()
                                            + " · "
                                            + trait.rating()
                                            + (trait.rating() == 1 ? " dot" : " dots")))
                    .forEach(suggestions::add);
            if (!suggestions.isEmpty()) {
                return Optional.of(
                        new Completion(matcher.start(), matcher.end(), List.copyOf(suggestions)));
            }
        }
        return Optional.empty();
    }

    private static Optional<Suggestion> suggestExcellency(
            String input, int start, DicePoolTraits traits) {
        String prefix = input.substring(0, start) + EXCELLENCY;
        var parser = new DicePoolExpression(prefix, traits);
        try {
            parser.parse();
        } catch (IllegalArgumentException invalidCompletion) {
            // A prefix can end inside parentheses after the modifier has been resolved.
        }
        AppliedExcellency applied = parser.excellency;
        if (applied == null || applied.end() != prefix.length()) return Optional.empty();
        int dice = applied.dice();
        return Optional.of(
                new Suggestion(
                        EXCELLENCY, "Excellency · +" + dice + (dice == 1 ? " die" : " dice")));
    }

    private static boolean startsOperand(String input, int start) {
        int previous = start - 1;
        while (previous >= 0 && Character.isWhitespace(input.charAt(previous))) previous--;
        return previous < 0 || "+-*/(".indexOf(input.charAt(previous)) >= 0;
    }

    private Fraction expression(int minimumPrecedence) {
        Fraction left = operand();
        while (true) {
            char operator = peek();
            int precedence =
                    switch (operator) {
                        case '+', '-' -> 1;
                        case '*', '/' -> 2;
                        default -> 0;
                    };
            if (precedence < minimumPrecedence) return left;
            position++;
            left = left.apply(operator, expression(precedence + 1));
        }
    }

    private Fraction operand() {
        char next = peek();
        if (next == '+' || next == '-') {
            position++;
            Fraction value = operand();
            return next == '-'
                    ? new Fraction(value.numerator().negate(), value.denominator())
                    : value;
        }
        if (next == '(') {
            position++;
            Fraction inside = expression(1);
            if (peek() != ')') throw syntaxError("Expected ')'");
            position++;
            return inside;
        }

        var number = INTEGER.matcher(input).region(position, input.length());
        if (number.lookingAt()) {
            position = number.end();
            return Fraction.of(new BigInteger(number.group()));
        }
        var qualified = QUALIFIED_TRAIT.matcher(input).region(position, input.length());
        if (qualified.lookingAt()) {
            position = qualified.end();
            return traitOperand(qualified.group(1), unescape(qualified.group(2)));
        }
        var trait = TRAIT_NAME.matcher(input).region(position, input.length());
        if (trait.lookingAt()) {
            position = trait.end();
            String name = trait.group();
            if (EXCELLENCY.equalsIgnoreCase(name)) return excellencyOperand();
            if ("craft".equalsIgnoreCase(name) || "ma".equalsIgnoreCase(name)) {
                throw syntaxError("Use " + name + "(\"name\") for a named trait");
            }
            return traitOperand("", name);
        }
        throw syntaxError("Expected a number or trait");
    }

    private Fraction traitOperand(String qualifier, String name) {
        if (excellency != null) throw new IllegalArgumentException(EXCELLENCY_POOL_ERROR);
        Trait trait = traits.resolve(qualifier, name);
        usedTraits.add(trait);
        return Fraction.of(BigInteger.valueOf(trait.rating()));
    }

    private Fraction excellencyOperand() {
        if (excellency != null) {
            throw new IllegalArgumentException("Use excellency once per roll.");
        }
        if (usedTraits.size() != 2) throw new IllegalArgumentException(EXCELLENCY_POOL_ERROR);
        Trait first = usedTraits.getFirst();
        Trait second = usedTraits.getLast();
        boolean attributeFirst = first.ability() == null;
        if (attributeFirst == (second.ability() == null)) {
            throw new IllegalArgumentException(EXCELLENCY_POOL_ERROR);
        }
        Trait attribute = attributeFirst ? first : second;
        Trait ability = attributeFirst ? second : first;
        int dice = traits.excellencyBonus(attribute, ability);
        excellency = new AppliedExcellency(dice, position);
        return Fraction.of(BigInteger.valueOf(dice));
    }

    private static String unescape(String name) {
        return name.replaceAll("\\\\([\"\\\\])", "$1");
    }

    private char peek() {
        skipWhitespace();
        return position < input.length() ? input.charAt(position) : '\0';
    }

    private void skipWhitespace() {
        while (position < input.length() && Character.isWhitespace(input.charAt(position)))
            position++;
    }

    private IllegalArgumentException syntaxError(String message) {
        return new IllegalArgumentException(message + " at position " + (position + 1) + ".");
    }

    // Preserve exact values through division and check that only the final pool is a whole number.
    private record Fraction(BigInteger numerator, BigInteger denominator) {
        static Fraction of(BigInteger value) {
            return new Fraction(value, BigInteger.ONE);
        }

        Fraction apply(char operator, Fraction right) {
            return switch (operator) {
                case '+', '-' -> {
                    BigInteger adjustedRight = right.numerator.multiply(denominator);
                    if (operator == '-') adjustedRight = adjustedRight.negate();
                    yield new Fraction(
                            numerator.multiply(right.denominator).add(adjustedRight),
                            denominator.multiply(right.denominator));
                }
                case '*' ->
                        new Fraction(
                                numerator.multiply(right.numerator),
                                denominator.multiply(right.denominator));
                case '/' -> {
                    if (right.numerator.signum() == 0)
                        throw new IllegalArgumentException("Cannot divide by zero.");
                    yield new Fraction(
                            numerator.multiply(right.denominator),
                            denominator.multiply(right.numerator));
                }
                default -> throw new IllegalArgumentException("Unknown operator: " + operator);
            };
        }
    }
}
