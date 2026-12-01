package com.vibethema.ui;

import com.vibethema.viewmodel.equipment.AttackPoolRowViewModel;
import javafx.geometry.Pos;
import javafx.scene.control.Label;
import javafx.scene.control.MenuButton;
import javafx.scene.control.MenuItem;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;

/** UI row for an attack pool, bound to an AttackPoolRowViewModel. */
public class AttackPoolRowView extends HBox {
    public AttackPoolRowView(AttackPoolRowViewModel viewModel) {
        setSpacing(15);
        setAlignment(Pos.CENTER_LEFT);
        getStyleClass().add("attack-pool-row");

        Label status = new Label();
        status.textProperty().bind(viewModel.statusProperty());
        status.getStyleClass().add("status-marker");
        status.setPrefWidth(20);

        Label name = new Label();
        name.textProperty().bind(viewModel.nameProperty());
        name.getStyleClass().add("weapon-name");
        name.setPrefWidth(120);

        MenuButton ability = new MenuButton();
        ability.setId(viewModel.getAbilitySelectorId());
        ability.setAccessibleText("Attack Ability");
        ability.setTooltip(
                new Tooltip(
                        "Choose an Ability or a Martial Arts style compatible with this weapon."));
        ability.setPrefWidth(150);
        ability.setMaxWidth(150);
        ability.textProperty().bind(viewModel.abilityProperty());
        ability.disableProperty().bind(viewModel.styleSelectionDisabled());
        ability.setOnShowing(event -> {
            MenuItem defaultAbility =
                    new MenuItem(viewModel.getDefaultAbilityName() + " (default)");
            defaultAbility.setOnAction(action -> viewModel.chooseStyle(null));
            ability.getItems().setAll(defaultAbility);
            for (var style : viewModel.getLearnedStyles()) {
                MenuItem item = new MenuItem(style.getStyleName());
                item.setOnAction(action -> viewModel.chooseStyle(style));
                ability.getItems().add(item);
            }
        });

        Label withering = new Label();
        withering.textProperty().bind(viewModel.witheringProperty());
        withering.setPrefWidth(165);

        Label decisive = new Label();
        decisive.textProperty().bind(viewModel.decisiveProperty());
        decisive.setPrefWidth(60);

        Label damage = new Label();
        damage.textProperty().bind(viewModel.damageProperty());
        damage.setPrefWidth(60);

        Label parry = new Label();
        parry.textProperty().bind(viewModel.parryProperty());
        parry.setPrefWidth(50);

        getChildren().addAll(status, name, ability, withering, decisive, damage, parry);
    }
}
