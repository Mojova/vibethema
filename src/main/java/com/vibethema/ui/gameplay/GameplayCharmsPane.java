package com.vibethema.ui.gameplay;

import com.vibethema.viewmodel.gameplay.GameplayCharmsViewModel;
import com.vibethema.viewmodel.gameplay.GameplayCharmsViewModel.OwnedCharm;
import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ListView;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.ScrollPane.ScrollBarPolicy;
import javafx.scene.control.cell.CheckBoxListCell;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.layout.VBox;

final class GameplayCharmsPane extends VBox {
    GameplayCharmsPane(GameplayCharmsViewModel viewModel) {
        super(8);
        setMinWidth(260);
        setPrefWidth(460);
        setMaxWidth(540);

        var list = new ListView<>(viewModel.ownedCharms());
        list.setId("gameplay_owned_charms");
        list.setAccessibleText("Purchased Charms");
        list.setAccessibleHelp(
                "Use the arrow keys to inspect and Space to include or remove a Charm.");
        list.setPlaceholder(new Label("No purchased Charms."));
        list.setMinHeight(130);
        list.setPrefHeight(225);
        list.setCellFactory(ignored ->
                new CheckBoxListCell<>(OwnedCharm::includedProperty) {
                    @Override
                    public void updateItem(OwnedCharm row, boolean empty) {
                        super.updateItem(row, empty);
                        if (!empty && row != null) {
                            getGraphic().setAccessibleText("Include " + row + " in the cost");
                        }
                    }
                });
        list.getSelectionModel()
                .selectedItemProperty()
                .addListener((obs, old, row) -> viewModel.inspect(row));
        list.addEventFilter(
                KeyEvent.KEY_PRESSED,
                event -> {
                    var row = list.getSelectionModel().getSelectedItem();
                    if (event.getCode() == KeyCode.SPACE
                            && event.getTarget() == list
                            && row != null) {
                        row.includedProperty().set(!row.includedProperty().get());
                        event.consume();
                    }
                });

        Label heading = new Label("Purchased Charms");
        heading.setLabelFor(list);
        heading.getStyleClass().add("section-title");
        Label help =
                new Label("Click a Charm to inspect it. Tick its box to include it in the cost.");
        help.setWrapText(true);

        Label total = new Label();
        total.setId("gameplay_charm_cost_total");
        total.getStyleClass().add("vbtm-status-accent");
        total.setWrapText(true);
        total.textProperty().bind(viewModel.totalTextProperty());

        Label name = new Label();
        name.getStyleClass().add("subsection-title");
        name.setWrapText(true);
        Label metadata = new Label();
        metadata.setWrapText(true);
        Label description = new Label();
        description.setId("gameplay_charm_description");
        description.setWrapText(true);
        description.managedProperty().bind(description.textProperty().isNotEmpty());
        description.visibleProperty().bind(description.managedProperty());

        VBox detailContent = new VBox(10, name, metadata, description);
        detailContent.setPadding(new Insets(8));
        ScrollPane details = new ScrollPane(detailContent);
        details.setId("gameplay_charm_details");
        details.getStyleClass().add("scroll-pane-custom");
        details.setFitToWidth(true);
        details.setHbarPolicy(ScrollBarPolicy.NEVER);
        details.setPrefHeight(250);
        var inspection = viewModel.inspectionProperty();
        details.visibleProperty().bind(inspection.isNotNull());
        details.managedProperty().bind(details.visibleProperty());
        name.textProperty()
                .bind(inspection.map(GameplayCharmsViewModel.Inspection::title).orElse(""));
        metadata.textProperty()
                .bind(inspection.map(GameplayCharmsViewModel.Inspection::metadata).orElse(""));
        description
                .textProperty()
                .bind(inspection.map(GameplayCharmsViewModel.Inspection::description).orElse(""));
        inspection.addListener((obs, old, current) -> {
            if (current == null) list.getSelectionModel().clearSelection();
            if (old == null || current == null || !old.title().equals(current.title()))
                details.setVvalue(0);
        });

        getChildren().addAll(heading, help, list, total, details);
    }
}
