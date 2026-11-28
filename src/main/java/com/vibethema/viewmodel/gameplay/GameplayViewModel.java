package com.vibethema.viewmodel.gameplay;

import com.vibethema.model.CharacterData;
import com.vibethema.model.gameplay.DicePoolExpression;
import com.vibethema.model.gameplay.DicePoolExpression.Completion;
import com.vibethema.model.gameplay.DicePoolTraits;
import com.vibethema.model.gameplay.DiceRoller;
import com.vibethema.model.gameplay.DiceRoller.Doubling;
import com.vibethema.model.gameplay.DiceRoller.Rules;
import de.saxsys.mvvmfx.ViewModel;
import java.util.Optional;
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

public class GameplayViewModel implements ViewModel {
    private final CharacterData character;
    private final RandomGenerator random;
    private final StringProperty expression = new SimpleStringProperty("");
    private final ObjectProperty<Integer> targetNumber =
            new SimpleObjectProperty<>(Rules.DEFAULT.targetNumber());
    private final ObjectProperty<Doubling> doubling =
            new SimpleObjectProperty<>(Rules.DEFAULT.doubling());
    private final BooleanProperty canBotch = new SimpleBooleanProperty(Rules.DEFAULT.canBotch());
    private final ReadOnlyObjectWrapper<Integer> pool = new ReadOnlyObjectWrapper<>();
    private final ReadOnlyStringWrapper poolMessage = new ReadOnlyStringWrapper("");
    private final ReadOnlyObjectWrapper<DiceRoller.Result> result = new ReadOnlyObjectWrapper<>();

    public GameplayViewModel(CharacterData character) {
        this(character, RandomGenerator.getDefault());
    }

    GameplayViewModel(CharacterData character, RandomGenerator random) {
        this.character = character;
        this.random = random;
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
    }

    public StringProperty expressionProperty() {
        return expression;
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
            result.set(DiceRoller.roll(pool.get(), rules, random));
        }
    }

    public void reset() {
        expression.set("");
        targetNumber.set(Rules.DEFAULT.targetNumber());
        doubling.set(Rules.DEFAULT.doubling());
        canBotch.set(Rules.DEFAULT.canBotch());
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
