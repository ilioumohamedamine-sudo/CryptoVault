package com.cryptovault.controller;

import com.cryptovault.model.User;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.AuthService;
import com.cryptovault.service.impl.AuthServiceImpl;
import javafx.application.Platform;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.CheckBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.HBox;
import javafx.stage.Stage;

import java.io.IOException;
import java.net.URL;
import java.util.ResourceBundle;
import java.util.prefs.Preferences;

public class LoginController {

    private static final String REMEMBER_PREFS = "rememberedEmail";

    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private TextField plainPasswordField;
    @FXML private Button togglePasswordBtn;
    @FXML private CheckBox rememberMe;
    @FXML private Label errorLabel;
    @FXML private Button loginButton;

    private final AuthService authService = new AuthServiceImpl();
    private boolean passwordVisible;

    @FXML
    public void initialize() {
        Preferences prefs = Preferences.userNodeForPackage(LoginController.class);
        String remembered = prefs.get(REMEMBER_PREFS, null);
        if (remembered != null) {
            emailField.setText(remembered);
            rememberMe.setSelected(true);
        }
        togglePasswordBtn.setOnAction(e -> togglePasswordVisibility());
        emailField.setOnAction(e -> attemptLogin());
        passwordField.setOnAction(e -> attemptLogin());
        plainPasswordField.setOnAction(e -> attemptLogin());
        clearErrorOnEdit();
    }

    @FXML
    private void onLogin() {
        attemptLogin();
    }

    private void attemptLogin() {
        hideError();
        String email = emailField.getText().trim();
        String password = currentPassword();

        if (email.isEmpty()) {
            showError("Please enter your email address.");
            emailField.requestFocus();
            return;
        }
        if (password.isEmpty()) {
            showError("Please enter your password.");
            passwordField.requestFocus();
            return;
        }

        setLoading(true);
        Task<User> task = new Task<>() {
            @Override
            protected User call() {
                return authService.login(email, password);
            }
        };
        task.setOnSucceeded(e -> {
            setLoading(false);
            User user = task.getValue();
            persistRememberedEmail(email);
            openMainWindow(user);
        });
        task.setOnFailed(e -> {
            setLoading(false);
            Throwable cause = task.getException();
            showError(friendlyMessage(cause));
        });
        new Thread(task, "auth-login").start();
    }

    @FXML
    private void onGoRegister() {
        navigate("/fxml/register.fxml", "Create Account — CryptoVault");
    }

    @FXML
    private void onForgotPassword() {
        showInfo("Password reset is not available in this demo build. "
                + "Contact your administrator or use the demo credentials below.");
    }

    @FXML
    private void onFillDemo() {
        emailField.setText("demo@cryptovault.local");
        setPassword("DemoPass123!");
        passwordField.requestFocus();
    }

    @FXML
    private void onFillAdmin() {
        emailField.setText("admin@cryptovault.local");
        setPassword("AdminPass123!");
        passwordField.requestFocus();
    }

    private void setPassword(String value) {
        if (passwordVisible) {
            plainPasswordField.setText(value);
        } else {
            passwordField.setText(value);
        }
        hideError();
    }

    private void togglePasswordVisibility() {
        passwordVisible = !passwordVisible;
        if (passwordVisible) {
            plainPasswordField.setText(passwordField.getText());
            passwordField.setVisible(false);
            passwordField.setManaged(false);
            plainPasswordField.setVisible(true);
            plainPasswordField.setManaged(true);
            plainPasswordField.requestFocus();
            togglePasswordBtn.setText("Hide");
        } else {
            passwordField.setText(plainPasswordField.getText());
            plainPasswordField.setVisible(false);
            plainPasswordField.setManaged(false);
            passwordField.setVisible(true);
            passwordField.setManaged(true);
            passwordField.requestFocus();
            togglePasswordBtn.setText("Show");
        }
    }

    private String currentPassword() {
        return passwordVisible ? plainPasswordField.getText() : passwordField.getText();
    }

    private void setLoading(boolean loading) {
        loginButton.setDisable(loading);
        loginButton.setText(loading ? "Signing in…" : "Sign In");
    }

    private void persistRememberedEmail(String email) {
        Preferences prefs = Preferences.userNodeForPackage(LoginController.class);
        if (rememberMe.isSelected()) {
            prefs.put(REMEMBER_PREFS, email);
        } else {
            prefs.remove(REMEMBER_PREFS);
        }
    }

    private String friendlyMessage(Throwable t) {
        Throwable c = t;
        while (c != null) {
            if (c instanceof com.cryptovault.service.AuthException ae) {
                return ae.getMessage();
            }
            c = c.getCause();
        }
        return "Sign-in failed. Check your connection and try again.";
    }

    private void showError(String msg) {
        errorLabel.setText(msg);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void showInfo(String msg) {
        showError(msg);
    }

    private void hideError() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
    }

    private void clearErrorOnEdit() {
        emailField.textProperty().addListener((o, a, b) -> hideError());
        passwordField.textProperty().addListener((o, a, b) -> hideError());
        plainPasswordField.textProperty().addListener((o, a, b) -> hideError());
    }

    private void openMainWindow(User user) {
        try {
            FXMLLoader loader = new FXMLLoader(getClass().getResource("/fxml/main.fxml"));
            Parent root = loader.load();
            // MainController reads the authenticated user from SessionManager.

            Stage stage = (Stage) loginButton.getScene().getWindow();
            Scene scene = new Scene(root, 1280, 800);
            scene.getStylesheets().add(getClass().getResource("/css/theme.css").toExternalForm());
            stage.setScene(scene);
            stage.setTitle("CryptoVault — " + user.getFullName());
            stage.setMinWidth(1100);
            stage.setMinHeight(700);
        } catch (IOException e) {
            showError("Failed to open workspace: " + e.getMessage());
        }
    }

    private void navigate(String fxml, String title) {
        try {
            Parent root = FXMLLoader.load(getClass().getResource(fxml));
            Stage stage = (Stage) loginButton.getScene().getWindow();
            Scene scene = new Scene(root, stage.getWidth(), stage.getHeight());
            scene.getStylesheets().add(getClass().getResource("/css/auth.css").toExternalForm());
            stage.setScene(scene);
            stage.setTitle(title);
        } catch (IOException e) {
            showError("Navigation failed: " + e.getMessage());
        }
    }
}
