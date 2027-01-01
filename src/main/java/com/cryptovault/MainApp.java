package com.cryptovault;

import com.cryptovault.database.DatabaseManager;
import com.cryptovault.security.SessionManager;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;

/**
 * CryptoVault entry point.
 *
 * Launches the authentication screen. On successful login the session is
 * established and the main workspace opens (see LoginController).
 */
public class MainApp extends Application {

    /**
     * Headless connectivity check:
     *   java com.cryptovault.MainApp --check-db
     */
    public static void main(String[] args) {
        if (args.length > 0 && "--check-db".equals(args[0])) {
            try {
                DatabaseManager.ConnectionInfo info = DatabaseManager.testConnection();
                System.out.println("DB CONNECTED: " + info);
                System.exit(0);
            } catch (Exception e) {
                System.out.println("DB CONNECTION FAILED: " + e.getMessage());
                System.exit(1);
            }
        }
        launch(args);
    }

    /** Bundled Obsidian & Gold fonts (SIL OFL — licences in /fonts). */
    private static final String[] FONT_RESOURCES = {
            "/fonts/Manrope-Regular.ttf",
            "/fonts/Manrope-SemiBold.ttf",
            "/fonts/Manrope-Bold.ttf",
            "/fonts/CormorantGaramond-Medium.ttf",
            "/fonts/CormorantGaramond-SemiBold.ttf",
            "/fonts/CormorantGaramond-Bold.ttf",
    };

    @Override
    public void start(Stage stage) throws IOException {
        // JavaFX's CSS @font-face cannot express font-weight — register the
        // bundled faces programmatically so "Manrope"/"Cormorant Garamond"
        // resolve per-weight, then reference them by family name in CSS.
        for (String res : FONT_RESOURCES) {
            try (var in = MainApp.class.getResourceAsStream(res)) {
                if (in != null) javafx.scene.text.Font.loadFont(in, 12);
            }
        }

        // Dev/testing hooks require -Dcryptovault.dev=true (see utils.DevMode).
        boolean dev = com.cryptovault.utils.DevMode.isEnabled();
        String screen = dev ? System.getProperty("cryptovault.screen", "login") : "login";

        // Dev-only auto-login for UI verification: -Dcryptovault.devlogin=email:password
        // Inert unless -Dcryptovault.dev=true is also set.
        String devLogin = dev ? System.getProperty("cryptovault.devlogin", "") : "";
        if (!devLogin.isBlank() && devLogin.contains(":")) {
            String[] parts = devLogin.split(":", 2);
            try {
                new com.cryptovault.service.impl.AuthServiceImpl().login(parts[0], parts[1]);
            } catch (Exception e) {
                System.err.println("devlogin failed: " + e.getMessage());
            }
        }

        // Dev-only: seed the demo dataset (holdings, snapshots, history,
        // notifications, audit variety, extra users). Idempotent, inert
        // unless -Dcryptovault.dev=true.
        if (dev) {
            com.cryptovault.utils.DemoDataSeeder.seedQuietly();
        }

        String fxml = switch (screen) {
            case "register" -> "/fxml/register.fxml";
            case "main" -> "/fxml/main.fxml";
            default -> "/fxml/login.fxml";
        };
        String css = fxml.equals("/fxml/main.fxml") ? "/css/theme.css" : "/css/auth.css";

        // Dev-only window size override: -Dcryptovault.size=1280x720
        double w = 1100, h = 700;
        String size = dev ? System.getProperty("cryptovault.size", "") : "";
        if (size.matches("\\d+x\\d+")) {
            String[] wh = size.split("x");
            w = Double.parseDouble(wh[0]);
            h = Double.parseDouble(wh[1]);
        }

        Parent root = FXMLLoader.load(getClass().getResource(fxml));
        Scene scene = new Scene(root, w, h);
        scene.getStylesheets().add(getClass().getResource(css).toExternalForm());

        stage.setTitle("CryptoVault — " + screen);
        stage.setScene(scene);
        stage.setMinWidth(980);
        stage.setMinHeight(640);

        // Clear any stale session when the application closes.
        stage.setOnCloseRequest(e -> SessionManager.logout());
        stage.show();

        // Dev-only screenshot hook: -Dcryptovault.snapshot=/path/out.png
        // Renders the full Scene (works even when the window is larger than
        // the physical display). Fires once after a settle delay.
        String snapshot = dev ? System.getProperty("cryptovault.snapshot", "") : "";
        if (!snapshot.isBlank()) {
            long delayMs;
            try {
                delayMs = Long.parseLong(
                        System.getProperty("cryptovault.snapshot.delay", "12000"));
            } catch (NumberFormatException e) {
                delayMs = 12000;
            }
            final long delay = delayMs;
            Thread t = new Thread(() -> {
                try { Thread.sleep(delay); } catch (InterruptedException ignored) { }
                javafx.application.Platform.runLater(() -> saveSceneSnapshot(scene, snapshot));
            }, "scene-snapshot");
            t.setDaemon(true);
            t.start();
        }
    }

    private void saveSceneSnapshot(Scene scene, String path) {
        try {
            // Dev-only: -Dcryptovault.snapshot.fullscreen=1 captures the whole
            // screen via AWT Robot so modal dialogs (e.g. trade confirmation)
            // are included. Otherwise captures just the Scene.
            if ("1".equals(System.getProperty("cryptovault.snapshot.fullscreen"))) {
                java.awt.Rectangle screen = new java.awt.Rectangle(
                        java.awt.Toolkit.getDefaultToolkit().getScreenSize());
                java.awt.image.BufferedImage bi =
                        new java.awt.Robot().createScreenCapture(screen);
                javax.imageio.ImageIO.write(bi, "png", new java.io.File(path));
                System.out.println("[snapshot] wrote " + path + " (fullscreen)");
                System.exit(0);
                return;
            }
            javafx.scene.image.WritableImage wi = scene.snapshot(null);
            int w = (int) wi.getWidth(), h = (int) wi.getHeight();
            java.awt.image.BufferedImage bi =
                    new java.awt.image.BufferedImage(w, h, java.awt.image.BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    bi.setRGB(x, y, wi.getPixelReader().getArgb(x, y));
                }
            }
            javax.imageio.ImageIO.write(bi, "png", new java.io.File(path));
            System.out.println("[snapshot] wrote " + path);
            System.exit(0);
        } catch (Exception e) {
            System.err.println("[snapshot] failed: " + e.getMessage());
        }
    }
}
