package com.vibethema.ui.gameplay;

import com.vibethema.model.gameplay.DicePoolExpression.Completion;
import com.vibethema.model.gameplay.DicePoolExpression.Suggestion;
import com.vibethema.model.gameplay.DiceRerollRule.Keep;
import com.vibethema.model.gameplay.DiceRerollRule.Mode;
import com.vibethema.model.gameplay.DiceRerollRule.Target;
import com.vibethema.model.gameplay.DiceRoller;
import com.vibethema.model.gameplay.DiceRoller.Doubling;
import com.vibethema.model.gameplay.DiceRoller.Reroll;
import com.vibethema.model.gameplay.DiceRoller.Result;
import com.vibethema.viewmodel.gameplay.GameplayViewModel;
import de.saxsys.mvvmfx.InjectViewModel;
import de.saxsys.mvvmfx.JavaView;
import java.net.URL;
import java.util.List;
import java.util.ResourceBundle;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import javafx.collections.SetChangeListener;
import javafx.fxml.Initializable;
import javafx.geometry.Bounds;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Control;
import javafx.scene.control.Label;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.Tooltip;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Popup;

public class GameplayTab extends ScrollPane implements JavaView<GameplayViewModel>, Initializable {
    @InjectViewModel private GameplayViewModel viewModel;

    private final TextField expression = new TextField();
    private final ListView<Suggestion> suggestions = new ListView<>();
    private final Popup popup = new Popup();
    private Completion completion;
    private boolean acceptingSuggestion;

    @Override
    public void initialize(URL location, ResourceBundle resources) {
        setFitToWidth(true);
        getStyleClass().add("scroll-pane-custom");

        expression.setId("gameplay_dice_pool");
        expression.setPromptText("13, 13 + 4 + 2, or dex + melee + excellency");
        expression.setAccessibleText("Dice pool expression");
        expression.setAccessibleHelp("Use Up and Down to highlight a trait suggestion.");
        expression.textProperty().bindBidirectional(viewModel.expressionProperty());
        expression.setOnAction(event -> roll());
        HBox.setHgrow(expression, Priority.ALWAYS);
        configureSuggestions();

        Label fieldLabel = new Label("Dice pool");
        fieldLabel.setLabelFor(expression);
        Button roll = new Button("Roll");
        roll.setId("gameplay_roll");
        roll.setAccessibleText("Roll dice");
        roll.getStyleClass().addAll("action-btn", "add-btn");
        roll.disableProperty().bind(viewModel.poolProperty().isNull());
        roll.setOnAction(event -> roll());

        Label preview = new Label();
        preview.setId("gameplay_pool_preview");
        preview.setWrapText(true);
        preview.textProperty().bind(viewModel.poolMessageProperty());
        preview.managedProperty().bind(preview.textProperty().isNotEmpty());
        preview.visibleProperty().bind(preview.managedProperty());

        Label rerollMessage = new Label();
        rerollMessage.setId("gameplay_reroll_message");
        rerollMessage.setWrapText(true);
        rerollMessage.textProperty().bind(viewModel.rerollMessageProperty());
        rerollMessage.visibleProperty().bind(rerollMessage.textProperty().isNotEmpty());
        rerollMessage.managedProperty().bind(rerollMessage.visibleProperty());

        Label outcome = new Label();
        outcome.setId("gameplay_outcome");
        outcome.getStyleClass().add("subsection-title");
        outcome.setWrapText(true);
        TextFlow faces = new TextFlow();
        faces.setId("gameplay_faces");
        Label rerolls = new Label();
        rerolls.setId("gameplay_reroll_history");
        rerolls.setWrapText(true);
        rerolls.visibleProperty().bind(rerolls.textProperty().isNotEmpty());
        rerolls.managedProperty().bind(rerolls.visibleProperty());
        VBox result = new VBox(4, outcome, faces, rerolls);
        result.visibleProperty().bind(viewModel.resultProperty().isNotNull());
        result.managedProperty().bind(result.visibleProperty());
        viewModel
                .resultProperty()
                .addListener(
                        (obs, old, newResult) -> showResult(newResult, outcome, faces, rerolls));

        HBox fieldRow = new HBox(8, expression, roll);
        fieldRow.setAlignment(Pos.CENTER_LEFT);
        VBox form =
                new VBox(
                        10,
                        fieldLabel,
                        fieldRow,
                        preview,
                        createRollOptions(),
                        createRerollOptions(),
                        rerollMessage,
                        result);
        form.setMaxWidth(680);
        VBox diceColumn = new VBox(form);
        HBox.setHgrow(diceColumn, Priority.ALWAYS);
        HBox content = new HBox(24, diceColumn, new GameplayCharmsPane(viewModel.charms()));
        content.setPadding(new Insets(20));
        setContent(content);
    }

    private FlowPane createRollOptions() {
        ComboBox<Integer> target = new ComboBox<>();
        target.setId("gameplay_target_number");
        target.getItems()
                .setAll(
                        IntStream.rangeClosed(
                                        DiceRoller.MIN_TARGET_NUMBER, DiceRoller.MAX_TARGET_NUMBER)
                                .boxed()
                                .toList());
        target.valueProperty().bindBidirectional(viewModel.targetNumberProperty());
        target.setAccessibleText("Target number");
        Label targetLabel = new Label("Target number");
        targetLabel.setLabelFor(target);

        ComboBox<Doubling> doubling = new ComboBox<>();
        doubling.setId("gameplay_double_successes");
        doubling.getItems().setAll(Doubling.values());
        doubling.valueProperty().bindBidirectional(viewModel.doublingProperty());
        doubling.setAccessibleText("Double successes");
        Label doublingLabel = new Label("Double successes");
        doublingLabel.setLabelFor(doubling);

        CheckBox canBotch = new CheckBox("Can botch");
        canBotch.setAccessibleText("Allow botches");
        canBotch.selectedProperty().bindBidirectional(viewModel.canBotchProperty());

        HBox targetOption = new HBox(6, targetLabel, target);
        targetOption.setAlignment(Pos.CENTER_LEFT);
        HBox doublingOption = new HBox(6, doublingLabel, doubling);
        doublingOption.setAlignment(Pos.CENTER_LEFT);
        return new FlowPane(16, 8, targetOption, doublingOption, canBotch);
    }

    private TitledPane createRerollOptions() {
        ComboBox<Mode> mode = new ComboBox<>();
        mode.setId("gameplay_reroll_mode");
        mode.getItems().setAll(Mode.values());
        mode.valueProperty().bindBidirectional(viewModel.rerollModeProperty());
        var off = mode.valueProperty().isEqualTo(Mode.OFF);

        ComboBox<Target> target = new ComboBox<>();
        target.setId("gameplay_reroll_target");
        target.getItems().setAll(Target.values());
        target.valueProperty().bindBidirectional(viewModel.rerollTargetProperty());

        ComboBox<Keep> keep = new ComboBox<>();
        keep.setId("gameplay_reroll_keep");
        keep.getItems().setAll(Keep.values());
        keep.valueProperty().bindBidirectional(viewModel.rerollKeepProperty());
        mode.valueProperty()
                .addListener((observable, oldMode, newMode) -> {
                    Keep previous = keep.getValue();
                    List<Keep> choices =
                            newMode == Mode.UNTIL_NONE_MATCH
                                    ? List.of(Keep.NEW, Keep.RETAIN_SUCCESSES)
                                    : List.of(Keep.values());
                    keep.getItems().setAll(choices);
                    keep.setValue(choices.contains(previous) ? previous : Keep.NEW);
                });

        TextField limit = new TextField();
        limit.setId("gameplay_reroll_limit");
        limit.setPrefColumnCount(5);
        limit.setPromptText("All");
        limit.setTooltip(
                new Tooltip(
                        "Leave blank for all matching dice. A limit starts with the lowest matching"
                                + " face."));
        limit.textProperty().bindBidirectional(viewModel.rerollLimitProperty());

        FlowPane options =
                new FlowPane(
                        12,
                        6,
                        labelledControl("Dice", target),
                        labelledControl("Die limit", limit),
                        labelledControl("Keep", keep));
        options.disableProperty().bind(off);

        FlowPane faces = new FlowPane(5, 5);
        faces.getChildren().add(new Label("Faces"));
        var selected = viewModel.rerollFaces();
        for (int i = 1; i <= 10; i++) {
            int face = i;
            ToggleButton toggle = new ToggleButton(Integer.toString(face));
            toggle.setId("gameplay_reroll_face_" + face);
            toggle.setAccessibleText("Reroll " + face + "s");
            toggle.setSelected(selected.contains(face));
            toggle.setOnAction(event -> {
                if (toggle.isSelected()) selected.add(face);
                else selected.remove(face);
            });
            selected.addListener(
                    (SetChangeListener<Integer>)
                            change -> toggle.setSelected(selected.contains(face)));
            faces.getChildren().add(toggle);
        }
        faces.visibleProperty().bind(target.valueProperty().isEqualTo(Target.FACES).and(off.not()));
        faces.managedProperty().bind(faces.visibleProperty());

        Button apply = new Button("Apply to last roll");
        apply.setId("gameplay_apply_reroll");
        apply.disableProperty().bind(off.or(viewModel.resultProperty().isNull()));
        apply.setOnAction(event -> viewModel.rerollLast());

        TitledPane panel =
                new TitledPane(
                        "Rerolls",
                        new VBox(8, labelledControl("Mode", mode), options, faces, apply));
        panel.setId("gameplay_rerolls");
        panel.setExpanded(false);
        panel.textProperty()
                .bind(
                        mode.valueProperty()
                                .map(value ->
                                        value == Mode.OFF ? "Rerolls" : "Rerolls · " + value));
        return panel;
    }

    private HBox labelledControl(String text, Control control) {
        Label label = new Label(text);
        label.setLabelFor(control);
        control.setAccessibleText(text);
        HBox option = new HBox(6, label, control);
        option.setAlignment(Pos.CENTER_LEFT);
        return option;
    }

    private void configureSuggestions() {
        suggestions.setId("gameplay_trait_suggestions");
        suggestions.setAccessibleText("Matching traits and modifiers");
        suggestions.setFocusTraversable(false);
        suggestions.setFixedCellSize(30);
        suggestions.setCellFactory(list ->
                new ListCell<>() {
                    {
                        setOnMouseClicked(event -> {
                            if (event.getButton() == MouseButton.PRIMARY && !isEmpty()) {
                                acceptSuggestion(getItem());
                                event.consume();
                            }
                        });
                    }

                    @Override
                    protected void updateItem(Suggestion suggestion, boolean empty) {
                        super.updateItem(suggestion, empty);
                        setText(empty || suggestion == null ? null : suggestion.label());
                    }
                });
        popup.getContent().add(suggestions);
        popup.setAutoHide(true);
        popup.setHideOnEscape(false);
        popup.setConsumeAutoHidingEvents(false);
        expression.textProperty().addListener((obs, old, value) -> updateSuggestions());
        expression.caretPositionProperty().addListener((obs, old, value) -> updateSuggestions());
        expression
                .focusedProperty()
                .addListener((obs, old, focused) -> {
                    if (!focused) popup.hide();
                });
        expression.addEventFilter(KeyEvent.KEY_PRESSED, this::handleSuggestionKey);
    }

    private void updateSuggestions() {
        if (acceptingSuggestion || !expression.isFocused()) return;

        completion = viewModel.suggestionsAt(expression.getCaretPosition()).orElse(null);
        if (completion == null) {
            popup.hide();
            return;
        }
        Bounds bounds = expression.localToScreen(expression.getBoundsInLocal());
        if (bounds == null) return;

        suggestions.getItems().setAll(completion.suggestions());
        suggestions.getSelectionModel().clearSelection();
        suggestions.setPrefSize(300, 2 + 30 * Math.min(suggestions.getItems().size(), 6));
        if (!popup.isShowing()) popup.show(expression, bounds.getMinX(), bounds.getMaxY());
    }

    private void handleSuggestionKey(KeyEvent event) {
        if (!popup.isShowing()) return;

        var selection = suggestions.getSelectionModel();
        KeyCode key = event.getCode();
        switch (key) {
            case UP, DOWN -> {
                if (selection.isEmpty()) {
                    if (key == KeyCode.UP) selection.selectLast();
                    else selection.selectFirst();
                } else if (key == KeyCode.UP) {
                    selection.selectPrevious();
                } else {
                    selection.selectNext();
                }
                suggestions.scrollTo(selection.getSelectedIndex());
            }
            case TAB, ENTER -> {
                if (selection.isEmpty()) return;
                acceptSuggestion(selection.getSelectedItem());
            }
            case ESCAPE -> popup.hide();
            default -> {
                return;
            }
        }
        event.consume();
    }

    private void acceptSuggestion(Suggestion suggestion) {
        acceptingSuggestion = true;
        try {
            popup.hide();
            expression.replaceText(completion.start(), completion.end(), suggestion.expression());
            expression.requestFocus();
        } finally {
            acceptingSuggestion = false;
        }
    }

    private void roll() {
        popup.hide();
        viewModel.roll();
    }

    private void showResult(Result result, Label outcome, TextFlow faces, Label rerolls) {
        faces.getChildren().clear();
        rerolls.setText("");
        if (result == null) {
            outcome.setText("");
            return;
        }
        int count = result.faces().size();
        String dice = count == 1 ? "1 die" : count + " dice";
        String successes =
                result.successes() == 1 ? "1 success" : result.successes() + " successes";
        var rules = result.rules();
        String doubling =
                rules.doubling() == Doubling.OFF ? "Doubling off" : rules.doubling().toString();
        outcome.setText(
                dice
                        + " rolled · "
                        + successes
                        + (result.botch() ? " · Botch" : "")
                        + " · TN "
                        + rules.targetNumber()
                        + " · "
                        + doubling
                        + (rules.canBotch() ? "" : " · No botches"));
        var attemptsByDie =
                result.rerolls().stream().collect(Collectors.groupingBy(Reroll::dieIndex));
        for (int i = 0; i < count; i++) {
            showDie(
                    faces,
                    result,
                    result.faces().get(i),
                    attemptsByDie.getOrDefault(i, List.of()),
                    i < count - 1 ? ", " : "");
        }
        int attempts = result.rerolls().size();
        if (attempts > 0) rerolls.setText(attempts + (attempts == 1 ? " reroll" : " rerolls"));
    }

    private void showDie(
            TextFlow faces, Result result, int face, List<Reroll> rerolls, String separator) {
        String suffix = "";
        if (!rerolls.isEmpty()) {
            var trace = new StringBuilder().append(rerolls.getFirst().previous());
            for (var attempt : rerolls.subList(0, rerolls.size() - 1)) {
                trace.append(" → ").append(attempt.rolled());
                if (attempt.rolled() != attempt.kept()) {
                    trace.append(" (kept ").append(attempt.kept()).append(')');
                }
            }
            var last = rerolls.getLast();
            trace.append(" → ");
            if (last.rolled() != last.kept()) {
                trace.append(last.rolled()).append(" (kept ");
                suffix = ")";
            }
            faces.getChildren().add(dieText(trace.toString()));

            int retained = rerolls.stream().mapToInt(Reroll::retainedSuccesses).sum();
            if (retained > 0) {
                suffix += " (+" + retained + " retained)";
            }
        }

        Text die = dieText(face + (suffix.isEmpty() ? separator : ""));
        switch (result.successesFor(face)) {
            case 2 -> die.getStyleClass().add("gameplay-die-double-success");
            case 1 -> die.getStyleClass().add("gameplay-die-success");
            default -> {
                if (face == 1) die.getStyleClass().add("gameplay-die-one");
            }
        }
        faces.getChildren().add(die);
        if (!suffix.isEmpty()) faces.getChildren().add(dieText(suffix + separator));
    }

    private static Text dieText(String text) {
        Text node = new Text(text);
        node.getStyleClass().add("gameplay-die");
        return node;
    }
}
