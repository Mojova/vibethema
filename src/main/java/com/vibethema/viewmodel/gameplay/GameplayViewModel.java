package com.vibethema.viewmodel.gameplay;

import com.vibethema.model.CharacterData;
import com.vibethema.model.gameplay.DicePoolExpression;
import com.vibethema.model.gameplay.DicePoolExpression.Completion;
import com.vibethema.model.gameplay.DicePoolTraits;
import com.vibethema.model.gameplay.DiceRerollRule;
import com.vibethema.model.gameplay.DiceRerollRule.Keep;
import com.vibethema.model.gameplay.DiceRerollRule.Mode;
import com.vibethema.model.gameplay.DiceRerollRule.Target;
import com.vibethema.model.gameplay.DiceRoller;
import com.vibethema.model.gameplay.DiceRoller.Doubling;
import com.vibethema.model.gameplay.DiceRoller.Rules;
import com.vibethema.model.mystic.Charm;
import de.saxsys.mvvmfx.ViewModel;
import java.util.Optional;
import java.util.function.Function;
import java.util.random.RandomGenerator;
import javafx.beans.InvalidationListener;
import javafx.beans.property.BooleanProperty;
import javafx.beans.property.ObjectProperty;
import javafx.beans.property.ReadOnlyObjectProperty;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.ReadOnlyStringProperty;
import javafx.beans.property.ReadOnlyStringWrapper;
import javafx.beans.property.SimpleBooleanProperty;
import javafx.beans.property.SimpleObjectProperty;
import javafx.beans.property.SimpleStringProperty;
import javafx.beans.property.StringProperty;
import javafx.collections.FXCollections;
import javafx.collections.ObservableSet;

public class GameplayViewModel implements ViewModel {
    private final CharacterData character;
    private final RandomGenerator random;
    private final GameplayCharmsViewModel charms;
    private final StringProperty expression = new SimpleStringProperty("");
    private final ObjectProperty<Integer> targetNumber =
            new SimpleObjectProperty<>(Rules.DEFAULT.targetNumber());
    private final ObjectProperty<Doubling> doubling =
            new SimpleObjectProperty<>(Rules.DEFAULT.doubling());
    private final BooleanProperty canBotch = new SimpleBooleanProperty(Rules.DEFAULT.canBotch());
    private final ObjectProperty<Mode> rerollMode = new SimpleObjectProperty<>(Mode.OFF);
    private final ObjectProperty<Target> rerollTarget = new SimpleObjectProperty<>(Target.FACES);
    private final ObservableSet<Integer> rerollFaces = FXCollections.observableSet();
    private final StringProperty rerollLimit = new SimpleStringProperty("");
    private final ObjectProperty<Keep> rerollKeep = new SimpleObjectProperty<>(Keep.NEW);
    private final ReadOnlyStringWrapper rerollMessage = new ReadOnlyStringWrapper("");
    private final ReadOnlyObjectWrapper<Integer> pool = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyStringWrapper poolMessage = new ReadOnlyStringWrapper("");
    private final ReadOnlyObjectWrapper<DiceRoller.Result> result = new ReadOnlyObjectWrapper<>();

    public GameplayViewModel(CharacterData character) {
        this(character, id -> null, RandomGenerator.getDefault());
    }

    GameplayViewModel(CharacterData character, RandomGenerator random) {
        this(character, id -> null, random);
    }

    public GameplayViewModel(CharacterData character, Function<String, Charm> resolveCharm) {
        this(character, resolveCharm, RandomGenerator.getDefault());
    }

    private GameplayViewModel(
            CharacterData character, Function<String, Charm> resolveCharm, RandomGenerator random) {
        this.character = character;
        this.random = random;
        this.charms = new GameplayCharmsViewModel(character, resolveCharm);
        InvalidationListener refresh = observable -> refreshPool();
        expression.addListener(refresh);
        character.getAttributes().values().forEach(rating -> rating.addListener(refresh));
        character.getAbilities().values().forEach(rating -> rating.addListener(refresh));
        character.getCasteAbilities().values().forEach(favored -> favored.addListener(refresh));
        character.getFavoredAbilities().values().forEach(favored -> favored.addListener(refresh));
        character.getCrafts().addListener(refresh);
        character.getMartialArtsStyles().addListener(refresh);
        character.getUnlockedCharms().addListener(refresh);
        character.exaltTypeProperty().addListener(refresh);

        InvalidationListener clearRerollMessage = observable -> rerollMessage.set("");
        rerollMode.addListener(clearRerollMessage);
        rerollTarget.addListener(clearRerollMessage);
        rerollFaces.addListener(clearRerollMessage);
        rerollLimit.addListener(clearRerollMessage);
        rerollKeep.addListener(clearRerollMessage);
    }

    public StringProperty expressionProperty() {
        return expression;
    }

    public GameplayCharmsViewModel charms() {
        return charms;
    }

    public ObjectProperty<Integer> targetNumberProperty() {
        return targetNumber;
    }

    public ObjectProperty<Doubling> doublingProperty() {
        return doubling;
    }

    public BooleanProperty canBotchProperty() {
        return canBotch;
    }

    public ObjectProperty<Mode> rerollModeProperty() {
        return rerollMode;
    }

    public ObjectProperty<Target> rerollTargetProperty() {
        return rerollTarget;
    }

    public ObservableSet<Integer> rerollFaces() {
        return rerollFaces;
    }

    public StringProperty rerollLimitProperty() {
        return rerollLimit;
    }

    public ObjectProperty<Keep> rerollKeepProperty() {
        return rerollKeep;
    }

    public ReadOnlyStringProperty rerollMessageProperty() {
        return rerollMessage.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<Integer> poolProperty() {
        return pool.getReadOnlyProperty();
    }

    public ReadOnlyStringProperty poolMessageProperty() {
        return poolMessage.getReadOnlyProperty();
    }

    public ReadOnlyObjectProperty<DiceRoller.Result> resultProperty() {
        return result.getReadOnlyProperty();
    }

    public Optional<Completion> suggestionsAt(int caret) {
        return DicePoolExpression.complete(expression.get(), caret, new DicePoolTraits(character));
    }

    public void roll() {
        refreshPool();
        if (pool.get() != null) {
            var rules = new Rules(targetNumber.get(), doubling.get(), canBotch.get());
            applyReroll(rule ->
                    DiceRoller.reroll(DiceRoller.roll(pool.get(), rules, random), rule, random));
        }
    }

    public void rerollLast() {
        if (result.get() != null && rerollMode.get() != Mode.OFF) {
            applyReroll(rule -> DiceRoller.reroll(result.get(), rule, random));
        }
    }

    private void applyReroll(Function<DiceRerollRule, DiceRoller.Result> roll) {
        try {
            var rule =
                    new DiceRerollRule(
                            rerollMode.get(),
                            rerollTarget.get(),
                            rerollFaces,
                            rerollMode.get() == Mode.OFF ? 0 : readRerollLimit(),
                            rerollKeep.get());
            var next = roll.apply(rule);
            rerollMessage.set(next == result.get() ? "No dice matched the reroll." : "");
            result.set(next);
        } catch (IllegalArgumentException | IllegalStateException invalidReroll) {
            rerollMessage.set(invalidReroll.getMessage());
        }
    }

    private int readRerollLimit() {
        String limit = rerollLimit.get().trim();
        if (limit.isEmpty()) return 0;
        try {
            int value = Integer.parseInt(limit);
            if (value > 0 && value <= DiceRoller.MAX_DICE) return value;
        } catch (NumberFormatException ignored) {
            // Report a single validation message for malformed and out-of-range numbers.
        }
        throw new IllegalArgumentException(
                "Enter a reroll limit from 1 to " + DiceRoller.MAX_DICE + " or leave it blank.");
    }

    public void reset() {
        charms.reset();
        expression.set("");
        targetNumber.set(Rules.DEFAULT.targetNumber());
        doubling.set(Rules.DEFAULT.doubling());
        canBotch.set(Rules.DEFAULT.canBotch());
        rerollMode.set(Mode.OFF);
        rerollTarget.set(Target.FACES);
        rerollFaces.clear();
        rerollLimit.set("");
        rerollKeep.set(Keep.NEW);
        rerollMessage.set("");
        result.set(null);
    }

    private void refreshPool() {
        String input = expression.get();
        if (input.isBlank()) {
            pool.set(null);
            poolMessage.set("");
            return;
        }
        try {
            int dice = DicePoolExpression.evaluate(input, new DicePoolTraits(character));
            pool.set(dice);
            poolMessage.set(dice == 1 ? "1 die" : dice + " dice");
        } catch (IllegalArgumentException invalidExpression) {
            pool.set(null);
            poolMessage.set(invalidExpression.getMessage());
        }
    }
}
