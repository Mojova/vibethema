package com.vibethema.ui;

import com.vibethema.service.SourceManifest;
import com.vibethema.service.pdf.PdfBookRegistry;
import com.vibethema.ui.util.ViewCache;
import com.vibethema.viewmodel.MainViewModel;
import com.vibethema.viewmodel.StartScreenViewModel;
import com.vibethema.viewmodel.util.Messenger;
import de.saxsys.mvvmfx.InjectViewModel;
import de.saxsys.mvvmfx.JavaView;
import de.saxsys.mvvmfx.ViewTuple;
import java.io.File;
import javafx.application.Platform;
import javafx.geometry.Pos;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Region;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;
import javafx.stage.Stage;

/** View for the initial start screen, implementing JavaView for StartScreenViewModel. */
public class StartScreen extends StackPane implements JavaView<StartScreenViewModel> {

    @InjectViewModel private StartScreenViewModel viewModel;

    private final Button newBtn = new Button("_Create New Character");
    private final Button loadBtn = new Button("_Load Existing Character");
    private final Button importBtn = new Button("_Import Core PDF");
    private final Label statusLabel = new Label();
    private ViewTuple<MainView, MainViewModel> characterView;

    public StartScreen() {
        getStyleClass().add("start-screen");

        VBox card = new VBox(15);
        card.getStyleClass().add("start-card");
        card.setMaxSize(800, 500);
        card.setAlignment(Pos.CENTER);

        Label title = new Label("VIBETHEMA");
        title.getStyleClass().add("start-title");

        Label subtitle = new Label("Exalted 3rd Edition Character Builder");
        subtitle.getStyleClass().add("start-subtitle");

        Region spacer = new Region();
        spacer.setPrefHeight(60);

        HBox buttonBox = new HBox(30);
        buttonBox.setAlignment(Pos.CENTER);

        newBtn.getStyleClass().add("start-button");
        newBtn.setPrefWidth(280);

        loadBtn.getStyleClass().add("start-button-secondary");
        loadBtn.setPrefWidth(280);

        importBtn.getStyleClass().add("start-button-secondary");
        importBtn.setPrefWidth(280);

        // Accessibility settings
        newBtn.setMnemonicParsing(true);
        newBtn.setTooltip(new Tooltip("Start a new character creation process"));
        newBtn.setAccessibleHelp("Disabled until Core Rulebook data is imported");

        loadBtn.setMnemonicParsing(true);
        loadBtn.setTooltip(new Tooltip("Open an existing .vbtm character save file"));
        loadBtn.setAccessibleHelp("Disabled until Core Rulebook data is imported");

        importBtn.setMnemonicParsing(true);
        importBtn.setTooltip(
                new Tooltip("Parse the official Core Rulebook PDF to populate character data"));

        statusLabel.getStyleClass().add("problematic-warning"); // Reuse existing warning style
        statusLabel.setWrapText(true);
        statusLabel.setMaxWidth(600);

        buttonBox.getChildren().addAll(newBtn, loadBtn);

        card.getChildren().addAll(title, subtitle, spacer, buttonBox, importBtn, statusLabel);
        getChildren().add(card);
    }

    /** Initializes the view listeners and subscriptions. */
    public void initialize() {
        // Now that the ViewModel is injected, we can perform bindings and set actions
        newBtn.setOnAction(e -> viewModel.onNewCharacter());
        newBtn.disableProperty().bind(viewModel.coreDataImportedProperty().not());

        loadBtn.setOnAction(e -> viewModel.onLoadCharacter());
        loadBtn.disableProperty().bind(viewModel.coreDataImportedProperty().not());

        importBtn.setOnAction(e -> viewModel.onImportPdf());

        statusLabel.textProperty().bind(viewModel.statusMessageProperty());
        statusLabel.visibleProperty().bind(viewModel.coreDataImportedProperty().not());
        statusLabel.managedProperty().bind(statusLabel.visibleProperty());

        // Handle transition to main view (either new or loaded)
        Messenger.subscribe(
                "show_main_view",
                (name, payload) -> {
                    if (getScene() == null) return;
                    if (payload != null && payload.length > 0 && payload[0] instanceof File file) {
                        openCharacter(file);
                    } else {
                        showCharacter(null, null);
                    }
                });

        // Handle file open dialog request
        Messenger.subscribe(
                "request_load_file_start",
                (name, payload) -> {
                    FileChooser fileChooser = new FileChooser();
                    fileChooser.setTitle("Load Character");
                    fileChooser
                            .getExtensionFilters()
                            .add(new FileChooser.ExtensionFilter("Vibethema Save File", "*.vbtm"));
                    File file = fileChooser.showOpenDialog(getScene().getWindow());
                    viewModel.onLoadFileSelected(file);
                });

        // Handle PDF import request
        Messenger.subscribe(
                "request_import_pdf",
                (name, payload) -> {
                    var core =
                            PdfBookRegistry.standard()
                                    .find(SourceManifest.CORE_SOURCE_ID)
                                    .orElseThrow();
                    PdfImportHelper.importBook(
                            getScene().getWindow(),
                            core,
                            () -> {
                                Platform.runLater(() -> viewModel.refreshStatus());
                            });
                });

        // Focus management: focus the most relevant action
        // and ensure ENTER triggers the focused button
        newBtn.defaultButtonProperty().bind(newBtn.focusedProperty());
        loadBtn.defaultButtonProperty().bind(loadBtn.focusedProperty());
        importBtn.defaultButtonProperty().bind(importBtn.focusedProperty());

        Platform.runLater(() -> {
            if (viewModel.coreDataImportedProperty().get()) {
                newBtn.requestFocus();
            } else {
                importBtn.requestFocus();
            }
        });
    }

    public boolean showCharacter(File file, String selectedTab) {
        if (!isCoreDataImported()) return false;
        preloadCharacterView();

        MainViewModel character = characterView.getViewModel();
        if (file == null) {
            character.resetToNew();
        } else if (!character.loadCharacter(file)) {
            return false;
        }

        MainView view = (MainView) characterView.getView();
        view.selectTab(selectedTab);
        var scene = getScene();
        scene.setRoot(view);
        if (scene.getWindow() instanceof Stage stage) {
            stage.setTitle(character.windowTitleProperty().get());
        }
        characterView = null;
        return true;
    }

    public void openCharacter(File file) {
        if (showCharacter(file, null)) return;

        String message =
                isCoreDataImported()
                        ? "Could not load character: " + file.getName()
                        : "Import the Exalted 3rd Edition Core PDF before loading characters.";
        Alert alert = new Alert(Alert.AlertType.ERROR, message);
        alert.initOwner(getScene().getWindow());
        alert.showAndWait();
    }

    public void preloadCharacterView() {
        if (characterView == null && isCoreDataImported()) {
            characterView = ViewCache.get(MainView.class);
        }
    }

    private boolean isCoreDataImported() {
        return viewModel.coreDataImportedProperty().get();
    }
}
