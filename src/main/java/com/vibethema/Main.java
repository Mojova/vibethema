package com.vibethema;

import com.vibethema.service.SessionStateService;
import com.vibethema.service.SessionStateService.SessionState;
import com.vibethema.service.SessionStateService.WindowBounds;
import com.vibethema.ui.MainView;
import com.vibethema.ui.StartScreen;
import de.saxsys.mvvmfx.FluentViewLoader;
import java.io.File;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicReference;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.beans.InvalidationListener;
import javafx.geometry.Rectangle2D;
import javafx.scene.Scene;
import javafx.scene.image.Image;
import javafx.scene.image.ImageView;
import javafx.scene.layout.StackPane;
import javafx.stage.Screen;
import javafx.stage.Stage;
import javafx.stage.StageStyle;

public class Main extends Application {
    private static final AtomicReference<File> pendingFile = new AtomicReference<>();
    private static volatile Main runningApplication;

    private final SessionStateService sessions = new SessionStateService();
    private Stage mainStage;
    private WindowBounds windowedBounds;
    private boolean sessionSaved;

    public static void setPendingFile(File file) {
        pendingFile.set(file);
        Main application = runningApplication;
        if (application != null) Platform.runLater(application::openPendingFile);
    }

    @Override
    public void start(Stage primaryStage) {
        mainStage = primaryStage;
        Stage splash = showSplash();
        Platform.runLater(() -> {
            try {
                showMainWindow();
            } finally {
                splash.close();
            }
        });
    }

    private Stage showSplash() {
        Stage splash = new Stage(StageStyle.UNDECORATED);
        ImageView splashView =
                new ImageView(new Image(getClass().getResourceAsStream("/splash.jpg")));
        splashView.setPreserveRatio(true);
        splashView.setFitWidth(800);
        splash.setScene(new Scene(new StackPane(splashView)));
        splash.getIcons().add(new Image(getClass().getResourceAsStream("/icon.png")));
        splash.show();
        return splash;
    }

    private void showMainWindow() {
        SessionState previous = sessions.load();
        StartScreen startScreen =
                (StartScreen) FluentViewLoader.javaView(StartScreen.class).load().getView();
        Scene scene = new Scene(startScreen, 1200, 800);
        scene.getStylesheets().add(getClass().getResource("/style.css").toExternalForm());
        mainStage.setTitle("Vibethema");
        mainStage.getIcons().add(new Image(getClass().getResourceAsStream("/icon.png")));
        mainStage.setScene(scene);
        restoreWindow(previous);
        mainStage.setOnCloseRequest(event -> {
            if (scene.getRoot() instanceof MainView view && !view.confirmDiscardChanges()) {
                event.consume();
            }
        });
        mainStage.setOnHiding(event -> saveSession());

        runningApplication = this;
        File requestedFile = pendingFile.getAndSet(null);
        if (requestedFile == null) {
            File lastCharacter = previous.characterFile();
            if (lastCharacter != null)
                startScreen.showCharacter(lastCharacter, previous.selectedTab());
        }

        mainStage.show();
        if (requestedFile != null) startScreen.openCharacter(requestedFile);
        if (scene.getRoot() == startScreen) startScreen.preloadCharacterView();
    }

    private void openPendingFile() {
        File file = pendingFile.getAndSet(null);
        if (file == null || !mainStage.isShowing()) return;

        mainStage.toFront();
        switch (mainStage.getScene().getRoot()) {
            case StartScreen view -> view.openCharacter(file);
            case MainView view -> view.openCharacter(file);
            default -> {}
        }
    }

    private void restoreWindow(SessionState previous) {
        WindowBounds saved = previous.windowBounds();
        if (saved != null && saved.isValid()) {
            double centerX = saved.x() + saved.width() / 2;
            double centerY = saved.y() + saved.height() / 2;
            Screen screen =
                    Screen.getScreens().stream()
                            .filter(candidate ->
                                    candidate.getVisualBounds().contains(centerX, centerY))
                            .findFirst()
                            .orElse(null);
            Rectangle2D available =
                    (screen == null ? Screen.getPrimary() : screen).getVisualBounds();
            double width = Math.min(saved.width(), available.getWidth());
            double height = Math.min(saved.height(), available.getHeight());
            double x =
                    screen == null
                            ? available.getMinX() + (available.getWidth() - width) / 2
                            : Math.clamp(
                                    saved.x(), available.getMinX(), available.getMaxX() - width);
            double y =
                    screen == null
                            ? available.getMinY() + (available.getHeight() - height) / 2
                            : Math.clamp(
                                    saved.y(), available.getMinY(), available.getMaxY() - height);
            mainStage.setX(x);
            mainStage.setY(y);
            mainStage.setWidth(width);
            mainStage.setHeight(height);
            rememberWindowedBounds();
        }
        mainStage.setMaximized(previous.maximized() && windowedBounds != null);

        InvalidationListener boundsChanged = observable -> rememberWindowedBounds();
        mainStage.xProperty().addListener(boundsChanged);
        mainStage.yProperty().addListener(boundsChanged);
        mainStage.widthProperty().addListener(boundsChanged);
        mainStage.heightProperty().addListener(boundsChanged);
    }

    private void rememberWindowedBounds() {
        if (mainStage.isMaximized() || mainStage.isIconified() || mainStage.isFullScreen()) return;
        WindowBounds bounds =
                new WindowBounds(
                        mainStage.getX(),
                        mainStage.getY(),
                        mainStage.getWidth(),
                        mainStage.getHeight());
        if (bounds.isValid()) windowedBounds = bounds;
    }

    private void saveSession() {
        if (sessionSaved || mainStage.getScene() == null) return;
        rememberWindowedBounds();
        File file = null;
        String tab = null;
        if (mainStage.getScene().getRoot() instanceof MainView view) {
            file = view.getCharacterFile();
            tab = view.getSelectedTab();
        }
        sessions.save(
                new SessionState(
                        file == null ? null : file.getAbsolutePath(),
                        tab,
                        windowedBounds,
                        mainStage.isMaximized()));
        sessionSaved = true;
    }

    @Override
    public void stop() {
        runningApplication = null;
        saveSession();
        if (mainStage.getScene() != null
                && mainStage.getScene().getRoot() instanceof MainView view) {
            view.cleanup();
        }
    }

    public static void main(String[] args) {
        Locale.setDefault(Locale.UK);
        System.setProperty("apple.awt.application.name", "Vibethema");
        launch(args);
    }
}
