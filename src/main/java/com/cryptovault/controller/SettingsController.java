package com.cryptovault.controller;

import com.cryptovault.model.User;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.AuthService;
import com.cryptovault.service.impl.AuthServiceImpl;
import javafx.fxml.FXML;
import javafx.scene.control.Label;

public class SettingsController {

    @FXML private Label sessionUser;

    private final AuthService authService = new AuthServiceImpl();

    @FXML
    public void initialize() {
        User u = SessionManager.currentUser();
        sessionUser.setText(u.getFullName() + " — " + u.getEmail());
    }

    @FXML
    private void onLogout() {
        authService.logout();
        // Return to login — reuse the shell's navigation by reloading login screen.
        try {
            javafx.scene.Parent root = javafx.fxml.FXMLLoader.load(
                    getClass().getResource("/fxml/login.fxml"));
            javafx.stage.Stage stage = (javafx.stage.Stage) sessionUser.getScene().getWindow();
            javafx.scene.Scene scene = new javafx.scene.Scene(root, 1100, 700);
            scene.getStylesheets().add(getClass().getResource("/css/auth.css").toExternalForm());
            stage.setScene(scene);
            stage.setTitle("CryptoVault — Sign In");
        } catch (java.io.IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
