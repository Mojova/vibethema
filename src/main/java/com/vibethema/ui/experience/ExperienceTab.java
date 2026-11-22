package com.vibethema.ui.experience;

import com.vibethema.model.logic.*;
import com.vibethema.viewmodel.experience.ExperienceViewModel;
import com.vibethema.viewmodel.experience.XpAwardRowViewModel;
import de.saxsys.mvvmfx.InjectViewModel;
import de.saxsys.mvvmfx.JavaView;
import javafx.collections.ListChangeListener;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.*;
import javafx.scene.layout.*;

/** Experience tab View — shows the XP award log and the dynamically computed spend breakdown. */
public class ExperienceTab extends ScrollPane implements JavaView<ExperienceViewModel> {

    @InjectViewModel private ExperienceViewModel viewModel;

    private VBox awardsListContainer;
    private VBox spendLogContainer;
    private Label regularSummaryLabel;
    private Label solarSummaryLabel;

    public ExperienceTab() {
        setFitToWidth(true);
        getStyleClass().add("scroll-pane-custom");
    }

    public void initialize() {
        setContent(createContent());
    }

    // ── Layout ────────────────────────────────────────────────────────────────

    private HBox createContent() {
        HBox root = new HBox(20);
        root.getStyleClass().add("content-area");
        root.setPadding(new Insets(20));

        root.getChildren().addAll(createAwardsPanel(), createSpendLogPanel());
        return root;
    }

    // Left panel: manual award entries
    private VBox createAwardsPanel() {
        VBox panel = new VBox(12);
        panel.setPrefWidth(380);
        panel.setMinWidth(300);

        Label title = new Label("XP Awards");
        title.getStyleClass().add("section-title");

        awardsListContainer = new VBox(8);
        awardsListContainer.getStyleClass().add("merit-row-container");
        awardsListContainer.setId("experience_log");

        viewModel
                .getAwards()
                .addListener((ListChangeListener<XpAwardRowViewModel>) c -> refreshAwardsList());
        refreshAwardsList();

        // Totals summary
        regularSummaryLabel = new Label();
        regularSummaryLabel.setStyle("-fx-text-fill: white; -fx-font-size: 0.9em;");
        solarSummaryLabel = new Label();
        solarSummaryLabel.setStyle("-fx-text-fill: #d4af37; -fx-font-size: 0.9em;");

        updateSummaryLabels();
        viewModel
                .experienceStatusProperty()
                .addListener((obs, oldV, newV) -> updateSummaryLabels());

        panel.getChildren()
                .addAll(
                        title,
                        awardsListContainer,
                        new Separator(),
                        createEntryForm(false),
                        new HBox(20, regularSummaryLabel, solarSummaryLabel));
        return panel;
    }

    // Right panel: computed spend breakdown
    private VBox createSpendLogPanel() {
        VBox panel = new VBox(12);
        HBox.setHgrow(panel, Priority.ALWAYS);

        Label title = new Label("XP Spending Breakdown");
        title.getStyleClass().add("section-title");

        spendLogContainer = new VBox(5);
        spendLogContainer.setId("experience_spending");
        spendLogContainer.getStyleClass().add("merit-row-container");

        ScrollPane logScroll = new ScrollPane(spendLogContainer);
        logScroll.setFitToWidth(true);
        logScroll.getStyleClass().add("scroll-pane-custom");
        VBox.setVgrow(logScroll, Priority.ALWAYS);

        viewModel.experienceStatusProperty().addListener((obs, oldV, newV) -> refreshSpendLog());
        refreshSpendLog();

        panel.getChildren().addAll(title, createEntryForm(true), logScroll);
        return panel;
    }

    private HBox createEntryForm(boolean expenditure) {
        TextField description = new TextField();
        description.setPromptText(expenditure ? "e.g. Sorcerous working" : "e.g. Session 5");
        description.setAccessibleText(
                expenditure ? "Expenditure description" : "Award description");
        HBox.setHgrow(description, Priority.ALWAYS);

        int initialAmount = expenditure ? 1 : 5;
        Spinner<Integer> amount = new Spinner<>(1, 999, initialAmount);
        amount.setEditable(true);
        amount.setPrefWidth(75);
        amount.setAccessibleText("XP amount");

        CheckBox solar = new CheckBox("Solar XP");
        Button add = new Button(expenditure ? "Record spending" : "Add award");
        add.getStyleClass().addAll("action-btn", "add-btn");
        add.disableProperty()
                .bind(
                        javafx.beans.binding.Bindings.createBooleanBinding(
                                () -> description.getText().isBlank(), description.textProperty()));
        add.setOnAction(event -> {
            try {
                amount.commitValue();
            } catch (NumberFormatException invalidAmount) {
                amount.getEditor().requestFocus();
                return;
            }
            boolean recorded =
                    expenditure
                            ? viewModel.addExpenditure(
                                    description.getText(), amount.getValue(), solar.isSelected())
                            : viewModel.addAward(
                                    description.getText(), amount.getValue(), solar.isSelected());
            if (recorded) {
                description.clear();
                amount.getValueFactory().setValue(initialAmount);
                solar.setSelected(false);
            }
        });
        HBox row = new HBox(8, description, amount, solar, add);
        row.setAlignment(Pos.CENTER_LEFT);
        return row;
    }

    // ── Refresh helpers ───────────────────────────────────────────────────────

    private void refreshAwardsList() {
        if (awardsListContainer == null) return;
        awardsListContainer.getChildren().clear();

        for (XpAwardRowViewModel vm : viewModel.getAwards()) {
            HBox row = new HBox(10);
            row.getStyleClass().add("merit-row");
            row.setAlignment(Pos.CENTER_LEFT);

            String typeTag = vm.isSolar() ? " ☀ Solar" : " Regular";
            String textStyle = vm.isSolar() ? "-fx-text-fill: #d4af37;" : "-fx-text-fill: white;";

            Label descLabel = new Label(vm.getDescription());
            descLabel.getStyleClass().add("merit-name");
            HBox.setHgrow(descLabel, Priority.ALWAYS);

            Label amountLabel = new Label("+" + vm.getAmount() + " XP" + typeTag);
            amountLabel.setStyle(textStyle + " -fx-font-size: 0.9em;");

            Button delBtn = new Button("🗑");
            delBtn.getStyleClass().add("remove-btn");
            delBtn.setAccessibleText("Remove XP award " + vm.getDescription());
            delBtn.setOnAction(e -> viewModel.removeAward(vm.getAward()));

            row.getChildren().addAll(descLabel, amountLabel, delBtn);
            awardsListContainer.getChildren().add(row);
        }

        if (viewModel.getAwards().isEmpty()) {
            Label empty = new Label("No XP awards recorded yet.");
            empty.setStyle("-fx-text-fill: #888; -fx-font-style: italic;");
            awardsListContainer.getChildren().add(empty);
        }
    }

    private void refreshSpendLog() {
        if (spendLogContainer == null) return;
        spendLogContainer.getChildren().clear();

        var status = viewModel.getExperienceStatus();
        for (ExperiencePurchase purchase : status.log) {
            HBox row = new HBox();
            row.setAlignment(Pos.CENTER_LEFT);
            row.setPadding(new Insets(3, 8, 3, 8));

            Label descLabel = new Label(purchase.getDescription());
            descLabel.setStyle("-fx-text-fill: #ccc;");
            HBox.setHgrow(descLabel, Priority.ALWAYS);

            String poolText =
                    purchase.solarSpent() == 0
                            ? purchase.regularSpent() + " regular XP"
                            : purchase.regularSpent() == 0
                                    ? purchase.solarSpent() + " Solar XP"
                                    : purchase.solarSpent()
                                            + " Solar + "
                                            + purchase.regularSpent()
                                            + " regular XP";
            Label costLabel = new Label(poolText);
            row.getChildren().addAll(descLabel, costLabel);
            if (purchase.manualExpense() != null) {
                Button remove = new Button("🗑");
                remove.getStyleClass().add("remove-btn");
                remove.setAccessibleText("Remove XP expenditure " + purchase.getDescription());
                remove.setOnAction(event -> viewModel.removeExpenditure(purchase.manualExpense()));
                row.setSpacing(8);
                row.getChildren().add(remove);
            }
            spendLogContainer.getChildren().add(row);
        }

        if (status.log.isEmpty()) {
            Label empty = new Label("No XP expenditures recorded.");
            empty.setStyle("-fx-text-fill: #888; -fx-font-style: italic; -fx-padding: 8;");
            spendLogContainer.getChildren().add(empty);
        }

        Label totalReg =
                new Label(
                        String.format(
                                "Regular XP: %d spent / %d awarded",
                                status.regularXpSpent, status.totalRegularXpAwarded));
        totalReg.setStyle(
                "-fx-text-fill: "
                        + (status.getRegularXpRemaining() < 0 ? "red" : "white")
                        + "; -fx-padding: 6 0 0 8;");

        Label totalSol =
                new Label(
                        String.format(
                                "Solar XP: %d spent / %d awarded",
                                status.solarXpSpent, status.totalSolarXpAwarded));
        totalSol.setStyle(
                "-fx-text-fill: "
                        + (status.getSolarXpRemaining() < 0 ? "red" : "#d4af37")
                        + "; -fx-padding: 6 0 0 8;");

        spendLogContainer.getChildren().addAll(new Separator(), totalReg, totalSol);
    }

    private void updateSummaryLabels() {
        if (regularSummaryLabel == null) return;
        var status = viewModel.getExperienceStatus();
        regularSummaryLabel.setText("Regular: " + status.totalRegularXpAwarded + " XP awarded");
        solarSummaryLabel.setText("Solar: " + status.totalSolarXpAwarded + " XP awarded");
    }
}
