package com.vibethema.ui;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

import com.vibethema.model.*;
import com.vibethema.model.equipment.Armor;
import com.vibethema.model.equipment.Weapon;
import com.vibethema.model.gameplay.DiceRerollRule.Mode;
import com.vibethema.model.gameplay.DiceRoller;
import com.vibethema.model.gameplay.DiceRoller.Doubling;
import com.vibethema.model.gameplay.DiceRoller.Reroll;
import com.vibethema.model.gameplay.DiceRoller.Rules;
import com.vibethema.model.logic.CreationTestCharacters;
import com.vibethema.model.traits.Ability;
import com.vibethema.model.traits.Attribute;
import com.vibethema.model.traits.MartialArtsStyle;
import com.vibethema.service.CharmDataService;
import com.vibethema.service.EquipmentDataService;
import com.vibethema.service.PdfExportService;
import com.vibethema.service.SystemDataService;
import com.vibethema.ui.experience.ExperienceTab;
import com.vibethema.ui.gameplay.GameplayTab;
import com.vibethema.viewmodel.MainViewModel;
import com.vibethema.viewmodel.StatsViewModel;
import com.vibethema.viewmodel.experience.ExperienceViewModel;
import com.vibethema.viewmodel.gameplay.GameplayViewModel;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.collections.ListChangeListener;
import javafx.scene.AccessibleAttribute;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DialogPane;
import javafx.scene.control.Label;
import javafx.scene.control.Labeled;
import javafx.scene.control.ListCell;
import javafx.scene.control.ListView;
import javafx.scene.control.MenuButton;
import javafx.scene.control.ScrollPane;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TextField;
import javafx.scene.control.TitledPane;
import javafx.scene.control.ToggleButton;
import javafx.scene.input.KeyCode;
import javafx.scene.input.KeyEvent;
import javafx.scene.input.MouseButton;
import javafx.scene.input.MouseEvent;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.Text;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import javafx.stage.Window;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

public class MainViewTest {
    @org.junit.jupiter.api.io.TempDir java.nio.file.Path dataDirectory;
    private String previousDataDirectory;

    @org.junit.jupiter.api.BeforeEach
    void isolateInstalledData() {
        previousDataDirectory = System.getProperty("vibethema.data.dir");
        System.setProperty("vibethema.data.dir", dataDirectory.toString());
    }

    @org.junit.jupiter.api.AfterEach
    void restoreDataDirectory() {
        if (previousDataDirectory == null) System.clearProperty("vibethema.data.dir");
        else System.setProperty("vibethema.data.dir", previousDataDirectory);
    }

    @BeforeAll
    static void initToolkit() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);
        try {
            Platform.startup(latch::countDown);
        } catch (IllegalStateException e) {
            // Toolkit already started
            latch.countDown();
        }
        latch.await(5, TimeUnit.SECONDS);
        Platform.setImplicitExit(false);
    }

    @Test
    void attackPoolAbilityMenuUpdatesTheVisibleRow() throws Exception {
        var task =
                new FutureTask<Void>(() -> {
                    var data = new CharacterData();
                    var weapon = new Weapon("Staff");
                    data.getWeapons().add(weapon);
                    data.getAttribute(Attribute.DEXTERITY).set(3);
                    data.getAbility(Ability.MELEE).set(2);
                    var stats = new StatsViewModel(data);
                    var row = stats.getAttackPoolRows().getFirst();
                    var view = new AttackPoolRowView(row);
                    var stage = new Stage();
                    try {
                        stage.setScene(new Scene(view));
                        stage.show();
                        var selector = (MenuButton) view.lookup("#" + row.getAbilitySelectorId());
                        assertEquals("Melee", selector.getText());
                        assertTrue(selector.isDisabled());

                        var style = new MartialArtsStyle("staff-style", "Staff Style", 4);
                        data.getMartialArtsStyles().add(style);
                        assertFalse(selector.isDisabled());
                        selector.show();
                        assertTrue(selector.isShowing());
                        selector.getItems().getLast().fire();
                        selector.hide();
                        assertEquals("Staff Style", selector.getText());
                        assertEquals("7", row.decisiveProperty().get());
                        assertSame(row, stats.getAttackPoolRows().getFirst());

                        selector.show();
                        selector.getItems().getFirst().fire();
                        selector.hide();
                        assertEquals("Melee", selector.getText());
                        assertEquals("5", row.decisiveProperty().get());
                    } finally {
                        stage.close();
                    }
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @Test
    void equipmentPickersGroupTemplatesAndAddIndependentInstances() throws Exception {
        var task =
                new FutureTask<Void>(() -> {
                    var data = new CharacterData();
                    var weaponTemplate = new Weapon("Training Sword");
                    var secondMundaneWeapon = new Weapon("Wooden Shield");
                    weaponTemplate.setSourceId("test-source");
                    weaponTemplate.getTags().add("Balanced");
                    var artifactWeapon = new Weapon("Daiklave");
                    artifactWeapon.setType(Weapon.WeaponType.ARTIFACT);
                    var uniqueWeapon = new Weapon("Ancestral Blade");
                    uniqueWeapon.setType(Weapon.WeaponType.ARTIFACT);
                    var armorTemplate = new Armor("Training Plate");
                    var artifactArmor = new Armor("Artifact Plate");
                    artifactArmor.setType(Armor.ArmorType.ARTIFACT);
                    var uniqueArmor = new Armor("Ancestral Plate");
                    uniqueArmor.setType(Armor.ArmorType.ARTIFACT);
                    var equipment = Mockito.mock(EquipmentDataService.class);
                    when(equipment.getGlobalWeapons())
                            .thenReturn(
                                    List.of(
                                            uniqueWeapon,
                                            weaponTemplate,
                                            artifactWeapon,
                                            secondMundaneWeapon));
                    when(equipment.getGlobalArmors())
                            .thenReturn(List.of(uniqueArmor, armorTemplate, artifactArmor));
                    var charms = Mockito.mock(CharmDataService.class);
                    when(charms.getArtifactIdsWithEvocationCollections())
                            .thenReturn(Set.of(uniqueWeapon.getId(), uniqueArmor.getId()));
                    var vm =
                            new MainViewModel(
                                    data,
                                    Mockito.mock(SystemDataService.class),
                                    equipment,
                                    charms,
                                    Mockito.mock(PdfExportService.class));
                    var view =
                            de.saxsys.mvvmfx.FluentViewLoader.javaView(MainView.class)
                                    .viewModel(vm)
                                    .load()
                                    .getCodeBehind();
                    var owner = new Stage();
                    try {
                        var scene = new Scene(view, 1200, 800);
                        scene.getStylesheets()
                                .add(MainViewTest.class.getResource("/style.css").toExternalForm());
                        owner.setScene(scene);
                        owner.show();
                        var tabs = (TabPane) view.getCenter();
                        tabs.getSelectionModel()
                                .select(
                                        tabs.getTabs().stream()
                                                .filter(tab -> tab.getText().equals("Equipment"))
                                                .findFirst()
                                                .orElseThrow());
                        view.applyCss();
                        view.layout();
                        var addWeapon = findAddButton(view, "+ Add Weapon");
                        var addArmor = findAddButton(view, "+ Add Armor");
                        var weaponOrder =
                                List.of(
                                        weaponTemplate,
                                        secondMundaneWeapon,
                                        artifactWeapon,
                                        uniqueWeapon);
                        var armorOrder = List.of(armorTemplate, artifactArmor, uniqueArmor);

                        chooseEquipmentTemplate(addWeapon, weaponOrder, weaponTemplate, false);
                        assertTrue(
                                data.getWeapons().stream()
                                        .noneMatch(w -> w.getId().equals(weaponTemplate.getId())));
                        chooseEquipmentTemplate(addWeapon, weaponOrder, weaponTemplate, true);
                        chooseEquipmentTemplate(addWeapon, weaponOrder, weaponTemplate, true);
                        chooseEquipmentTemplate(addArmor, armorOrder, uniqueArmor, true);

                        var weapons =
                                data.getWeapons().stream()
                                        .filter(w -> w.getId().equals(weaponTemplate.getId()))
                                        .toList();
                        assertEquals(2, weapons.size());
                        var first = weapons.getFirst();
                        var second = weapons.getLast();
                        assertNotEquals(first.getInstanceId(), second.getInstanceId());
                        assertNotEquals(first.getInstanceId(), weaponTemplate.getInstanceId());
                        assertEquals(weaponTemplate.getSourceId(), first.getSourceId());
                        first.setName("Personal Sword");
                        first.getTags().clear();
                        assertEquals("Training Sword", second.getName());
                        assertEquals("Training Sword", weaponTemplate.getName());
                        assertEquals(List.of("Balanced"), second.getTags());
                        assertEquals(List.of("Balanced"), weaponTemplate.getTags());
                        assertEquals(uniqueArmor.getId(), data.getArmors().getFirst().getId());
                        assertNotEquals(
                                uniqueArmor.getInstanceId(),
                                data.getArmors().getFirst().getInstanceId());
                    } finally {
                        view.cleanup();
                        owner.close();
                    }
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    private static Button findAddButton(MainView view, String text) {
        return view.lookupAll(".add-btn").stream()
                .filter(node -> node instanceof Button button && button.getText().equals(text))
                .map(Button.class::cast)
                .findFirst()
                .orElseThrow();
    }

    private static void chooseEquipmentTemplate(
            Button addEquipment, List<?> expectedOrder, Object template, boolean confirm)
            throws Exception {
        var interactions = new ArrayList<FutureTask<Void>>();
        ListChangeListener<Window> interactWithPicker =
                change -> {
                    while (change.next()) {
                        for (Window window : change.getAddedSubList()) {
                            if (!(window.getScene().getRoot() instanceof DialogPane pane)) continue;
                            var interaction =
                                    new FutureTask<Void>(() -> {
                                        var cancel = (Button) pane.lookupButton(ButtonType.CANCEL);
                                        try {
                                            pane.applyCss();
                                            pane.layout();
                                            var items = (ListView<?>) pane.lookup(".list-view");
                                            assertEquals(expectedOrder, items.getItems());
                                            assertEquipmentSectionLayout(items);
                                            int row = items.getItems().indexOf(template);
                                            assertTrue(row >= 0);
                                            items.getSelectionModel().select(row);
                                            pane.applyCss();
                                            var selectedCell =
                                                    items
                                                            .lookupAll(".equipment-template-cell")
                                                            .stream()
                                                            .map(node -> (ListCell<?>) node)
                                                            .filter(ListCell::isSelected)
                                                            .findFirst()
                                                            .orElseThrow();
                                            assertTrue(
                                                    selectedCell.getBackground().getFills().stream()
                                                            .allMatch(fill ->
                                                                    Color.TRANSPARENT.equals(
                                                                            fill.getFill())));
                                            var selectedItem =
                                                    (Label)
                                                            selectedCell.lookup(
                                                                    ".equipment-template-item");
                                            assertTrue(
                                                    selectedItem.getBackground().getFills().stream()
                                                            .anyMatch(fill ->
                                                                    !Color.TRANSPARENT.equals(
                                                                            fill.getFill())));
                                            if (confirm) {
                                                ButtonType add =
                                                        pane.getButtonTypes().stream()
                                                                .filter(type ->
                                                                        type.getButtonData()
                                                                                .isDefaultButton())
                                                                .findFirst()
                                                                .orElseThrow();
                                                var confirmButton = (Button) pane.lookupButton(add);
                                                assertFalse(confirmButton.isDisabled());
                                                confirmButton.fire();
                                            } else {
                                                cancel.fire();
                                            }
                                        } finally {
                                            if (window.isShowing()) cancel.fire();
                                        }
                                        return null;
                                    });
                            interactions.add(interaction);
                            Platform.runLater(interaction);
                        }
                    }
                };
        Window.getWindows().addListener(interactWithPicker);
        try {
            addEquipment.fire();
        } finally {
            Window.getWindows().removeListener(interactWithPicker);
        }
        assertEquals(1, interactions.size(), "A single click should open one template picker");
        interactions.getFirst().get(0, TimeUnit.SECONDS);
    }

    private static void assertEquipmentSectionLayout(ListView<?> items) {
        var headings =
                items.lookupAll(".equipment-template-heading").stream()
                        .map(Label.class::cast)
                        .filter(Label::isVisible)
                        .toList();
        assertEquals(
                Set.of("Mundane Equipment", "Artifact Equipment", "Unique Artifacts"),
                headings.stream().map(Label::getText).collect(java.util.stream.Collectors.toSet()));
        assertTrue(headings.stream().allMatch(heading -> heading.getPadding().getTop() > 0));
        assertEquals(
                1,
                items.lookupAll(".equipment-template-item").stream()
                        .map(Label.class::cast)
                        .map(label -> label.localToScene(label.getInsets().getLeft(), 0).getX())
                        .distinct()
                        .count(),
                "Headings must not shift the item text");

        items.getSelectionModel().clearSelection();
        Label heading = headings.getFirst();
        heading.fireEvent(
                new MouseEvent(
                        MouseEvent.MOUSE_PRESSED,
                        4,
                        4,
                        4,
                        4,
                        MouseButton.PRIMARY,
                        1,
                        false,
                        false,
                        false,
                        false,
                        true,
                        false,
                        false,
                        false,
                        false,
                        true,
                        null));
        assertNull(items.getSelectionModel().getSelectedItem());
    }

    @Test
    void animaEffectsRendersGeneralAndCasteTextAndUpdatesWhenCasteChanges() throws Exception {
        var task =
                new java.util.concurrent.FutureTask<Void>(() -> {
                    var data = new CharacterData();
                    var service = Mockito.mock(com.vibethema.service.AnimaDataService.class);
                    var general =
                            new com.vibethema.model.mystic.AnimaAbility(
                                    "general",
                                    "source",
                                    java.util.List.of("SOLAR"),
                                    java.util.List.of(),
                                    "General effects",
                                    "Shared cost and conditions",
                                    java.util.List.of("Shared effect"));
                    var dawn =
                            new com.vibethema.model.mystic.AnimaAbility(
                                    "dawn",
                                    "source",
                                    java.util.List.of("SOLAR"),
                                    java.util.List.of("DAWN"),
                                    "Dawn effects",
                                    "",
                                    java.util.List.of("Dawn effect"));
                    var levels =
                            new com.vibethema.model.mystic.AnimaAbility(
                                    "levels",
                                    "source",
                                    java.util.List.of("SOLAR"),
                                    java.util.List.of(),
                                    "Anima Levels",
                                    "Intensifying",
                                    java.util.List.of("Fading"),
                                    java.util.List.of(
                                            new com.vibethema.model.mystic.AnimaLevel(
                                                    "Dim", "Hidden"),
                                            new com.vibethema.model.mystic.AnimaLevel(
                                                    "Glowing", "Visible")));
                    when(service.loadAbilities(ExaltType.SOLAR, Caste.DAWN))
                            .thenReturn(java.util.List.of(general, levels, dawn));
                    when(service.loadAbilities(ExaltType.SOLAR, Caste.NIGHT))
                            .thenReturn(java.util.List.of(general, levels));
                    data.casteProperty().set(Caste.DAWN);
                    var vm = new com.vibethema.viewmodel.AnimaEffectsViewModel(data, service);
                    var view =
                            de.saxsys.mvvmfx.FluentViewLoader.javaView(AnimaEffectsTab.class)
                                    .viewModel(vm)
                                    .load()
                                    .getView();
                    VBox content = (VBox) ((ScrollPane) view).getContent();
                    var message = (javafx.scene.control.Label) content.getChildren().get(0);
                    assertFalse(message.isVisible());
                    assertFalse(message.isManaged());
                    VBox groups = (VBox) content.getChildren().get(1);
                    assertEquals(3, groups.getChildren().size());
                    VBox generalSection = (VBox) groups.getChildren().get(0);
                    assertEquals(
                            java.util.List.of(
                                    "General effects",
                                    "Shared cost and conditions",
                                    "• Shared effect"),
                            generalSection.getChildren().stream()
                                    .map(node -> ((javafx.scene.control.Label) node).getText())
                                    .toList());
                    VBox levelSection = (VBox) groups.getChildren().get(1);
                    assertEquals(
                            java.util.List.of(
                                    "Anima Levels",
                                    "Intensifying",
                                    "Dim",
                                    "Hidden",
                                    "Glowing",
                                    "Visible",
                                    "• Fading"),
                            levelSection.getChildren().stream()
                                    .map(node -> ((javafx.scene.control.Label) node).getText())
                                    .toList());
                    VBox casteSection = (VBox) groups.getChildren().get(2);
                    assertEquals(
                            "Dawn effects",
                            ((javafx.scene.control.Label) casteSection.getChildren().get(0))
                                    .getText());
                    assertEquals(
                            "• Dawn effect",
                            ((javafx.scene.control.Label) casteSection.getChildren().get(1))
                                    .getText());
                    data.casteProperty().set(Caste.NIGHT);
                    assertEquals(2, groups.getChildren().size());
                    data.casteProperty().set(Caste.NONE);
                    assertTrue(groups.getChildren().isEmpty());
                    assertTrue(message.isVisible());
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @Test
    void animaEffectsTabFollowsStatsAndShowsCastePrompt() throws Exception {
        var task =
                new java.util.concurrent.FutureTask<Void>(() -> {
                    var data = new CharacterData();
                    var vm =
                            new MainViewModel(
                                    data,
                                    Mockito.mock(SystemDataService.class),
                                    Mockito.mock(EquipmentDataService.class),
                                    Mockito.mock(CharmDataService.class),
                                    Mockito.mock(PdfExportService.class));
                    MainView view =
                            (MainView)
                                    de.saxsys.mvvmfx.FluentViewLoader.javaView(MainView.class)
                                            .viewModel(vm)
                                            .load()
                                            .getView();
                    TabPane tabs = (TabPane) view.getCenter();
                    assertEquals("Stats", tabs.getTabs().get(0).getText());
                    Tab anima = tabs.getTabs().get(1);
                    assertEquals("Anima Effects", anima.getText());
                    assertNull(anima.getContent());
                    tabs.getSelectionModel().select(anima);
                    assertInstanceOf(AnimaEffectsTab.class, anima.getContent());
                    VBox content = (VBox) ((ScrollPane) anima.getContent()).getContent();
                    var message = (javafx.scene.control.Label) content.getChildren().getFirst();
                    assertEquals("Select caste to see anima effects", message.getText());
                    data.casteProperty().set(Caste.DAWN);
                    assertNotEquals("Select caste to see anima effects", message.getText());
                    data.casteProperty().set(Caste.NONE);
                    assertEquals("Select caste to see anima effects", message.getText());
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @Test
    void experienceFormLabelsFitAtNarrowWidth() throws Exception {
        var task =
                new FutureTask<Void>(() -> {
                    var model = new ExperienceViewModel(new CharacterData());
                    var view =
                            de.saxsys.mvvmfx.FluentViewLoader.javaView(ExperienceTab.class)
                                    .viewModel(model)
                                    .load()
                                    .getCodeBehind();
                    view.initialize();
                    var scene = new Scene(view, 560, 400);
                    scene.getStylesheets()
                            .add(MainViewTest.class.getResource("/style.css").toExternalForm());
                    view.applyCss();
                    view.layout();

                    var controls =
                            Stream.of(
                                            view.lookupAll(".check-box").stream(),
                                            view.lookupAll(".add-btn").stream(),
                                            Stream.of(
                                                    view.lookup("#experience_award_regular_label"),
                                                    view.lookup("#experience_award_solar_label")))
                                    .flatMap(nodes -> nodes)
                                    .map(Labeled.class::cast)
                                    .toList();
                    var viewport = view.lookup(".viewport");
                    var viewportBounds = viewport.localToScene(viewport.getLayoutBounds());
                    assertEquals(5, controls.size());
                    for (var control : controls) {
                        assertFalse(control.isTextTruncated(), control.getText());
                        var bounds = control.localToScene(control.getLayoutBounds());
                        assertTrue(bounds.getMaxX() <= viewportBounds.getMaxX(), control.getText());
                    }
                    var description = (TextField) view.lookup("#experience_award_description");
                    var regular = (TextField) view.lookup("#experience_award_regular");
                    var solar = (TextField) view.lookup("#experience_award_solar");
                    var award = (Button) view.lookup("#experience_award_add");
                    description.setText("Session 5");
                    assertTrue(award.isDisabled());
                    regular.setText("5");
                    solar.setText("4");
                    assertFalse(award.isDisabled());
                    award.fire();
                    assertEquals(5, model.getExperienceStatus().totalRegularXpAwarded);
                    assertEquals(4, model.getExperienceStatus().totalSolarXpAwarded);
                    assertTrue(description.getText().isEmpty());
                    assertTrue(regular.getText().isEmpty());
                    assertTrue(solar.getText().isEmpty());
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @Test
    void gameplayCompletesAndRollsFormulasOnlyForExperiencedCharacters() throws Exception {
        var task =
                new FutureTask<Void>(() -> {
                    var data = CreationTestCharacters.ready();
                    var charms = Mockito.mock(CharmDataService.class);
                    var definitions = CreationTestCharacters.definitions();
                    definitions.get(0).setCost("4m");
                    definitions.get(0).setFullText("First Charm description");
                    definitions.get(1).setCost("3m, 1wp");
                    definitions.get(1).setFullText("Second Charm description");
                    for (var charm : definitions) {
                        when(charms.findCharmById(charm.getId())).thenReturn(charm);
                    }
                    var vm =
                            new MainViewModel(
                                    data,
                                    Mockito.mock(SystemDataService.class),
                                    Mockito.mock(EquipmentDataService.class),
                                    charms,
                                    Mockito.mock(PdfExportService.class));
                    var view =
                            de.saxsys.mvvmfx.FluentViewLoader.javaView(MainView.class)
                                    .viewModel(vm)
                                    .load()
                                    .getCodeBehind();
                    var tabs = (TabPane) view.getCenter();
                    assertFalse(
                            tabs.getTabs().stream()
                                    .anyMatch(tab -> tab.getText().equals("Gameplay")));

                    vm.proceedWithFinalization();
                    var gameplay = tabs.getTabs().getLast();
                    assertEquals("Gameplay", gameplay.getText());
                    assertEquals(
                            "Experience", tabs.getTabs().get(tabs.getTabs().size() - 2).getText());
                    assertNull(gameplay.getContent());
                    tabs.getSelectionModel().select(gameplay);
                    assertInstanceOf(GameplayTab.class, gameplay.getContent());

                    var stage = new Stage();
                    try {
                        stage.setScene(new Scene(view, 1150, 750));
                        stage.show();
                        view.applyCss();
                        view.layout();
                        var field = (TextField) view.lookup("#gameplay_dice_pool");
                        var preview = (Label) view.lookup("#gameplay_pool_preview");
                        var faces = (TextFlow) view.lookup("#gameplay_faces");
                        var outcome = (Label) view.lookup("#gameplay_outcome");
                        var roll = (Button) view.lookup("#gameplay_roll");
                        var target = (ComboBox<?>) view.lookup("#gameplay_target_number");
                        var doubling = (ComboBox<?>) view.lookup("#gameplay_double_successes");
                        var owned = (ListView<?>) view.lookup("#gameplay_owned_charms");
                        var description = (Label) view.lookup("#gameplay_charm_description");
                        var total = (Label) view.lookup("#gameplay_charm_cost_total");
                        assertEquals(definitions.size(), owned.getItems().size());
                        assertTrue(
                                owned.localToScene(0, 0).getX() > field.localToScene(0, 0).getX());
                        owned.getSelectionModel().selectFirst();
                        assertEquals("First Charm description", description.getText());
                        assertEquals("Combined cost: —", total.getText());
                        for (String charmName : List.of("Test Charm 0", "Test Charm 1")) {
                            owned.lookupAll(".check-box").stream()
                                    .map(CheckBox.class::cast)
                                    .filter(check ->
                                            ("Include " + charmName + " · Melee in the cost")
                                                    .equals(check.getAccessibleText()))
                                    .findFirst()
                                    .orElseThrow()
                                    .fire();
                        }
                        assertEquals("Combined cost: 7m, 1wp", total.getText());
                        owned.getSelectionModel().selectNext();
                        assertEquals("Second Charm description", description.getText());
                        assertEquals("Combined cost: 7m, 1wp", total.getText());
                        assertEquals(List.of(4, 5, 6, 7, 8, 9), target.getItems());
                        assertEquals(
                                List.of(
                                        Doubling.OFF,
                                        Doubling.TENS,
                                        Doubling.NINES,
                                        Doubling.EIGHTS,
                                        Doubling.SEVENS),
                                doubling.getItems());
                        assertEquals(7, target.getValue());
                        assertEquals(Doubling.TENS, doubling.getValue());
                        var experienced = dataDirectory.resolve("experienced.vbtm").toFile();
                        vm.saveCharacter(experienced);

                        field.requestFocus();
                        field.setText("str + mel + 2");
                        field.positionCaret("str + mel".length());
                        pressKey(field, KeyCode.DOWN);
                        pressKey(field, KeyCode.ENTER);
                        assertEquals("str + melee + 2", field.getText());
                        assertTrue(faces.getChildren().isEmpty());
                        int basePool =
                                data.getAttribute(Attribute.STRENGTH).get()
                                        + data.getAbilityRating(Ability.MELEE);
                        int expectedPool = basePool + 2;
                        assertEquals(expectedPool + " dice", preview.getText());

                        pressKey(field, KeyCode.ENTER);
                        assertEquals(expectedPool, faces.getChildren().size());
                        assertTrue(outcome.getText().endsWith("TN 7 · Double 10s"));
                        assertFalse(data.isDirty());

                        field.setText("str + mel");
                        field.end();
                        pressKey(field, KeyCode.DOWN);
                        pressKey(field, KeyCode.ESCAPE);
                        pressKey(field, KeyCode.ENTER);
                        assertEquals("str + mel", field.getText());
                        assertEquals(expectedPool, faces.getChildren().size());
                        field.setText("str + mele");
                        field.end();
                        pressKey(field, KeyCode.DOWN);
                        pressKey(field, KeyCode.TAB);
                        assertEquals("str + melee", field.getText());

                        field.setText("str + melee + ex + 2");
                        field.positionCaret("str + melee + ex".length());
                        pressKey(field, KeyCode.DOWN);
                        pressKey(field, KeyCode.TAB);
                        assertEquals("str + melee + excellency + 2", field.getText());
                        assertEquals((2 * basePool + 2) + " dice", preview.getText());

                        field.setText("13 + 4 + 2");
                        target.getSelectionModel().selectFirst();
                        doubling.getSelectionModel().selectLast();
                        assertTrue(outcome.getText().endsWith("TN 7 · Double 10s"));
                        roll.fire();
                        assertEquals(19, faces.getChildren().size());
                        assertTrue(outcome.getText().endsWith("TN 4 · Double 7s"));
                        roll.fire();
                        assertTrue(outcome.getText().endsWith("TN 4 · Double 7s"));

                        vm.loadCharacter(experienced);
                        assertTrue(tabs.getTabs().contains(gameplay));
                        assertEquals("", field.getText());
                        assertEquals("Combined cost: —", total.getText());
                        assertTrue(owned.getSelectionModel().isEmpty());
                        assertTrue(faces.getChildren().isEmpty());
                        assertEquals(7, target.getValue());
                        assertEquals(Doubling.TENS, doubling.getValue());
                        vm.resetToNew();
                        assertFalse(tabs.getTabs().contains(gameplay));
                        vm.loadCharacter(experienced);
                        assertTrue(tabs.getTabs().contains(gameplay));
                    } finally {
                        stage.close();
                        view.cleanup();
                    }
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    private static void pressKey(TextField field, KeyCode key) {
        field.fireEvent(
                new KeyEvent(KeyEvent.KEY_PRESSED, "", "", key, false, false, false, false));
    }

    @Test
    void gameplayRerollsCanApplyToEitherTheNextRollOrTheLastRoll() throws Exception {
        var task =
                new FutureTask<Void>(() -> {
                    var vm = new GameplayViewModel(new CharacterData());
                    var view =
                            de.saxsys.mvvmfx.FluentViewLoader.javaView(GameplayTab.class)
                                    .viewModel(vm)
                                    .load()
                                    .getCodeBehind();
                    new Scene(view, 800, 500);
                    view.applyCss();
                    var panel = (TitledPane) view.lookup("#gameplay_rerolls");
                    panel.setExpanded(true);
                    view.applyCss();
                    var field = (TextField) view.lookup("#gameplay_dice_pool");
                    var roll = (Button) view.lookup("#gameplay_roll");
                    var mode = (ComboBox<?>) panel.lookup("#gameplay_reroll_mode");
                    var apply = (Button) panel.lookup("#gameplay_apply_reroll");
                    var limit = (TextField) panel.lookup("#gameplay_reroll_limit");
                    assertEquals(Mode.OFF, mode.getValue());
                    assertTrue(apply.isDisabled());
                    field.setText("2");
                    roll.fire();
                    assertTrue(vm.resultProperty().get().rerolls().isEmpty());

                    mode.getSelectionModel().select(1);
                    assertEquals(Mode.ONCE, vm.rerollModeProperty().get());
                    limit.setText("1");
                    for (int face = 1; face <= 10; face++) {
                        var toggle = (ToggleButton) panel.lookup("#gameplay_reroll_face_" + face);
                        toggle.fire();
                    }
                    assertFalse(apply.isDisabled());
                    apply.fire();
                    assertEquals(1, vm.resultProperty().get().rerolls().size());
                    var history = (Label) view.lookup("#gameplay_reroll_history");
                    assertEquals("1 reroll", history.getText());

                    roll.fire();
                    assertEquals(1, vm.resultProperty().get().rerolls().size());
                    var last = vm.resultProperty().get();
                    mode.getSelectionModel().selectLast();
                    roll.fire();
                    assertSame(last, vm.resultProperty().get());
                    assertTrue(
                            vm.rerollMessageProperty()
                                    .get()
                                    .contains("Leave at least one face unselected"));
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @Test
    void gameplayColoursKeptDiceAndShowsRerollChains() throws Exception {
        var task =
                new FutureTask<Void>(() -> {
                    var result = new ReadOnlyObjectWrapper<DiceRoller.Result>();
                    var vm = Mockito.spy(new GameplayViewModel(new CharacterData()));
                    when(vm.resultProperty()).thenReturn(result.getReadOnlyProperty());
                    var view =
                            de.saxsys.mvvmfx.FluentViewLoader.javaView(GameplayTab.class)
                                    .viewModel(vm)
                                    .load()
                                    .getCodeBehind();
                    var scene = new Scene(view, 800, 500);
                    scene.getStylesheets()
                            .add(MainViewTest.class.getResource("/style.css").toExternalForm());
                    var dice = List.of(1, 3, 6, 7, 9, 10);

                    result.set(
                            new DiceRoller.Result(
                                    dice, 7, false, new Rules(4, Doubling.SEVENS, true)));
                    view.applyCss();
                    var faces = (TextFlow) view.lookup("#gameplay_faces");
                    assertEquals(
                            List.of(
                                    Color.web("#ff7575"),
                                    Color.web("#cccccc"),
                                    Color.web("#73d88a"),
                                    Color.web("#78adff"),
                                    Color.web("#78adff"),
                                    Color.web("#78adff")),
                            faces.getChildren().stream()
                                    .map(Text.class::cast)
                                    .map(Text::getFill)
                                    .toList());

                    view.getStyleClass().add("theme-light");
                    result.set(
                            new DiceRoller.Result(
                                    dice, 4, false, new Rules(9, Doubling.SEVENS, true)));
                    view.applyCss();
                    assertEquals(
                            List.of(
                                    Color.web("#b42318"),
                                    Color.web("#333333"),
                                    Color.web("#333333"),
                                    Color.web("#333333"),
                                    Color.web("#165bbc"),
                                    Color.web("#165bbc")),
                            faces.getChildren().stream()
                                    .map(Text.class::cast)
                                    .map(Text::getFill)
                                    .toList());

                    result.set(
                            new DiceRoller.Result(
                                    dice, 2, false, new Rules(9, Doubling.OFF, false)));
                    view.applyCss();
                    assertEquals(
                            List.of(
                                    Color.web("#b42318"),
                                    Color.web("#333333"),
                                    Color.web("#333333"),
                                    Color.web("#333333"),
                                    Color.web("#1c6d36"),
                                    Color.web("#1c6d36")),
                            faces.getChildren().stream()
                                    .map(Text.class::cast)
                                    .map(Text::getFill)
                                    .toList());

                    result.set(
                            new DiceRoller.Result(
                                    List.of(10, 8, 7),
                                    6,
                                    false,
                                    Rules.DEFAULT,
                                    List.of(
                                            new Reroll(0, 1, 2, 2, 0), new Reroll(2, 10, 6, 6, 2),
                                            new Reroll(0, 2, 10, 10, 0), new Reroll(1, 8, 3, 8, 0),
                                            new Reroll(2, 6, 4, 6, 0), new Reroll(2, 6, 7, 7, 0))));
                    view.applyCss();
                    assertEquals(
                            "1 → 2 → 10, 8 → 3 (kept 8), 10 → 6 → 4 (kept 6) → 7 (+2 retained)",
                            faces.queryAccessibleAttribute(AccessibleAttribute.TEXT));
                    assertEquals(
                            List.of("10, ", "8", "7"),
                            faces.getChildren().stream()
                                    .map(Text.class::cast)
                                    .filter(face ->
                                            face.getFill().equals(Color.web("#165bbc"))
                                                    || face.getFill().equals(Color.web("#1c6d36")))
                                    .map(Text::getText)
                                    .toList());
                    return null;
                });
        Platform.runLater(task);
        task.get(10, TimeUnit.SECONDS);
    }

    @Test
    void testLazyLoadingTabs() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);

        Platform.runLater(() -> {
            try {
                CharacterData data = new CharacterData();
                SystemDataService systemDataService = Mockito.mock(SystemDataService.class);
                EquipmentDataService equipmentService = Mockito.mock(EquipmentDataService.class);
                CharmDataService charmDataService = Mockito.mock(CharmDataService.class);

                when(systemDataService.isCoreDataImported()).thenReturn(true);

                MainViewModel viewModel =
                        new MainViewModel(
                                data,
                                systemDataService,
                                equipmentService,
                                charmDataService,
                                Mockito.mock(PdfExportService.class));

                // We load MainView. Note: in real app we use ViewCache, but here we load
                // fresh for testing.
                de.saxsys.mvvmfx.ViewTuple<MainView, MainViewModel> viewTuple =
                        de.saxsys.mvvmfx.FluentViewLoader.javaView(MainView.class)
                                .viewModel(viewModel)
                                .load();

                MainView view = (MainView) viewTuple.getView();
                TabPane tabPane = (TabPane) view.getCenter();

                // 1. Check initially loaded tab (Stats)
                Tab statsTab =
                        tabPane.getTabs().stream()
                                .filter(t -> "Stats".equals(t.getText()))
                                .findFirst()
                                .orElseThrow();

                // Nest multiple Platform.runLater calls to match StatsTab's staggered
                // loading (4 pulses)
                Platform.runLater(() -> {
                    Platform.runLater(() -> {
                        Platform.runLater(() -> {
                            Platform.runLater(() -> {
                                ScrollPane scrollPane = (ScrollPane) statsTab.getContent();
                                VBox content = (VBox) scrollPane.getContent();
                                assertNotNull(
                                        content,
                                        "Stats tab should" + " eventually" + " load" + " content");
                                // Verify at least one
                                // section was added
                                assertFalse(
                                        content.getChildren().isEmpty(),
                                        "Stats content" + " should not" + " be empty");

                                // 2. Check lazy tab
                                // (Merits)
                                Tab meritsTab =
                                        tabPane.getTabs().stream()
                                                .filter(t -> "Merits".equals(t.getText()))
                                                .findFirst()
                                                .orElseThrow();
                                assertNull(
                                        meritsTab.getContent(),
                                        "Merits tab should" + " NOT be" + " loaded" + " initially");

                                // 3. Select Merits tab and
                                // verify it loads
                                tabPane.getSelectionModel().select(meritsTab);
                                assertNotNull(
                                        meritsTab.getContent(),
                                        "Merits tab should" + " load after" + " selection");

                                latch.countDown();
                            });
                        });
                    });
                });
            } catch (Exception e) {
                e.printStackTrace();
                latch.countDown();
            }
        });

        assertTrue(latch.await(10, TimeUnit.SECONDS), "Test timed out or failed");
    }

    @Test
    void testStaggeredStatsLoad() throws InterruptedException {
        CountDownLatch latch = new CountDownLatch(1);

        Platform.runLater(() -> {
            try {
                CharacterData data = new CharacterData();
                StatsTab statsTab =
                        (StatsTab)
                                de.saxsys.mvvmfx.FluentViewLoader.javaView(StatsTab.class)
                                        .viewModel(new com.vibethema.viewmodel.StatsViewModel(data))
                                        .load()
                                        .getView();

                // Pulse 1: Advantages + Initial setup (Step 1)
                Platform.runLater(() -> {
                    ScrollPane scrollPane = (ScrollPane) statsTab;
                    VBox content = (VBox) scrollPane.getContent();
                    assertNotNull(content, "Content should be initialized in first pulse");
                    assertEquals(
                            1, content.getChildren().size(), "Should have 1 section (Advantages)");

                    // Pulse 2: Attributes (Step 2)
                    Platform.runLater(() -> {
                        assertEquals(
                                2,
                                content.getChildren().size(),
                                "Should have 2 sections (Advantages +" + " Attributes)");

                        // Pulse 3: Abilities (Step 3)
                        Platform.runLater(() -> {
                            // Plus 1 for the separator added in
                            // step 3
                            assertEquals(
                                    4,
                                    content.getChildren().size(),
                                    "Should have added Abilities" + " and Separator");

                            // Pulse 4: Final stats (Step 4)
                            Platform.runLater(() -> {
                                assertEquals(
                                        7,
                                        content.getChildren().size(),
                                        "Should have added" + " all remaining" + " sections");
                                latch.countDown();
                            });
                        });
                    });
                });
            } catch (Exception e) {
                e.printStackTrace();
                latch.countDown();
            }
        });

        assertTrue(latch.await(10, TimeUnit.SECONDS), "Staggered load test timed out");
    }

    @Test
    void checklistLinksLoadTheTargetTabAndHighlightTheMeritRow() throws Exception {
        java.util.concurrent.atomic.AtomicReference<MainView> viewRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        var setup =
                new java.util.concurrent.FutureTask<Void>(() -> {
                    var data = new CharacterData();
                    data.getMerits()
                            .add(new com.vibethema.model.traits.Merit("navigate-test", "", 5));
                    var vm =
                            new MainViewModel(
                                    data,
                                    Mockito.mock(SystemDataService.class),
                                    Mockito.mock(EquipmentDataService.class),
                                    Mockito.mock(CharmDataService.class),
                                    Mockito.mock(PdfExportService.class));
                    MainView view =
                            (MainView)
                                    de.saxsys.mvvmfx.FluentViewLoader.javaView(MainView.class)
                                            .viewModel(vm)
                                            .load()
                                            .getView();
                    viewRef.set(view);
                    new javafx.scene.Scene(view, 1200, 850);
                    view.applyCss();
                    view.layout();
                    view.lookupAll(".titled-pane").stream()
                            .filter(n ->
                                    n instanceof javafx.scene.control.TitledPane pane
                                            && pane.getText().startsWith("Creation checklist"))
                            .forEach(n -> ((javafx.scene.control.TitledPane) n).setExpanded(true));
                    view.applyCss();
                    view.layout();
                    var issue =
                            vm.getFooterViewModel().getValidationIssues().stream()
                                    .filter(i -> i.code().equals("merit_name"))
                                    .findFirst()
                                    .orElseThrow();
                    var link =
                            view.lookupAll(".hyperlink").stream()
                                    .filter(n ->
                                            n instanceof javafx.scene.control.Hyperlink h
                                                    && h.getText().equals(issue.message()))
                                    .map(n -> (javafx.scene.control.Hyperlink) n)
                                    .findFirst()
                                    .orElseThrow();
                    link.fire();
                    return null;
                });
        Platform.runLater(setup);
        try {
            setup.get(10, TimeUnit.SECONDS);
            // Drain the queued lazy layout and highlight operations before asserting the result.
            for (int i = 0; i < 3; i++) {
                var pulse = new java.util.concurrent.FutureTask<Void>(() -> null);
                Platform.runLater(pulse);
                pulse.get(10, TimeUnit.SECONDS);
            }
            var verify =
                    new java.util.concurrent.FutureTask<Void>(() -> {
                        var view = viewRef.get();
                        var tabs = (javafx.scene.control.TabPane) view.getCenter();
                        assertEquals(
                                "Merits", tabs.getSelectionModel().getSelectedItem().getText());
                        var row = view.lookup("#merit_navigate-test");
                        assertNotNull(row);
                        assertTrue(row.getStyleClass().contains("pulse-highlight"));
                        return null;
                    });
            Platform.runLater(verify);
            verify.get(10, TimeUnit.SECONDS);
        } finally {
            var cleanup =
                    new java.util.concurrent.FutureTask<Void>(() -> {
                        if (viewRef.get() != null) viewRef.get().cleanup();
                        return null;
                    });
            Platform.runLater(cleanup);
            cleanup.get(10, TimeUnit.SECONDS);
        }
    }

    @Test
    void charmChecklistLinksSelectAndHighlightAbilityAndEvocationTrees() throws Exception {
        var solar = new com.vibethema.model.mystic.SolarCharm();
        solar.setName("Test Navigation Charm");
        solar.setId("navigate-charm");
        solar.setAbility("Melee");
        solar.setMinAbility(5);
        assertCharmIssueNavigates(solar);
        var evocation = new com.vibethema.model.mystic.Evocation();
        evocation.setName("Test Navigation Evocation");
        evocation.setId("navigate-evocation");
        evocation.setArtifactId("missing-artifact");
        assertCharmIssueNavigates(evocation);
    }

    private void assertCharmIssueNavigates(com.vibethema.model.mystic.Charm charm)
            throws Exception {
        java.util.concurrent.atomic.AtomicReference<MainView> viewRef =
                new java.util.concurrent.atomic.AtomicReference<>();
        var setup =
                new java.util.concurrent.FutureTask<Void>(() -> {
                    var data = new CharacterData();
                    if (charm instanceof com.vibethema.model.mystic.Evocation evocation) {
                        var artifact =
                                new com.vibethema.model.equipment.OtherEquipment(
                                        "Test Artifact", "");
                        artifact.setArtifact(true);
                        artifact.setInstanceId(evocation.getArtifactId());
                        data.getOtherEquipment().add(artifact);
                        data.saveEvocation(evocation);
                        data.getOtherEquipment().remove(artifact);
                    }
                    data.addCharm(
                            new com.vibethema.model.mystic.PurchasedCharm(
                                    charm.getId(), charm.getName(), charm.getAbility()));
                    var service = Mockito.mock(CharmDataService.class);
                    when(service.findCharmById(charm.getId())).thenReturn(charm);
                    when(service.loadCharmsForAbility("Melee", ExaltType.SOLAR))
                            .thenReturn(java.util.List.of(charm));
                    var vm =
                            new MainViewModel(
                                    data,
                                    Mockito.mock(SystemDataService.class),
                                    Mockito.mock(EquipmentDataService.class),
                                    service,
                                    Mockito.mock(PdfExportService.class));
                    var view =
                            (MainView)
                                    de.saxsys.mvvmfx.FluentViewLoader.javaView(MainView.class)
                                            .viewModel(vm)
                                            .load()
                                            .getView();
                    viewRef.set(view);
                    new javafx.scene.Scene(view, 1200, 850);
                    view.applyCss();
                    view.layout();
                    var issue =
                            vm.getFooterViewModel().getValidationIssues().stream()
                                    .filter(i -> i.code().equals("charm_requirements"))
                                    .findFirst()
                                    .orElseThrow();
                    vm.getFooterViewModel().navigateToIssue(issue);
                    return null;
                });
        Platform.runLater(setup);
        try {
            setup.get(10, TimeUnit.SECONDS);
            for (int i = 0; i < 3; i++) {
                var pulse = new java.util.concurrent.FutureTask<Void>(() -> null);
                Platform.runLater(pulse);
                pulse.get(10, TimeUnit.SECONDS);
            }
            var verify =
                    new java.util.concurrent.FutureTask<Void>(() -> {
                        var view = viewRef.get();
                        var tabs = (javafx.scene.control.TabPane) view.getCenter();
                        assertEquals(
                                "Solar Charms",
                                tabs.getSelectionModel().getSelectedItem().getText());
                        var node = view.lookup("#charm_" + charm.getId());
                        assertNotNull(node);
                        assertTrue(node.getStyleClass().contains("pulse-highlight"));
                        return null;
                    });
            Platform.runLater(verify);
            verify.get(10, TimeUnit.SECONDS);
        } finally {
            var cleanup =
                    new java.util.concurrent.FutureTask<Void>(() -> {
                        if (viewRef.get() != null) viewRef.get().cleanup();
                        return null;
                    });
            Platform.runLater(cleanup);
            cleanup.get(10, TimeUnit.SECONDS);
        }
    }
}
