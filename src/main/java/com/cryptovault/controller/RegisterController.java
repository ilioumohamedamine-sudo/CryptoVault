package com.cryptovault.controller;

import com.cryptovault.model.User;
import com.cryptovault.service.AuthService;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.validation.EmailValidator;
import com.cryptovault.validation.PasswordValidator;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.fxml.FXMLLoader;
import javafx.scene.Parent;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.stage.Stage;

import java.io.IOException;

public class RegisterController {

    @FXML private TextField fullNameField;
    @FXML private TextField emailField;
    @FXML private PasswordField passwordField;
    @FXML private TextField plainPasswordField;
    @FXML private Button togglePasswordBtn;
    @FXML private PasswordField confirmField;
    @FXML private Label errorLabel;
    @FXML private Label infoLabel;
    @FXML private Button registerButton;

    private final AuthService authService = new AuthServiceImpl();
    private boolean passwordVisible;

    @FXML
    public void initialize() {
        togglePasswordBtn.setOnAction(e -> togglePasswordVisibility());
        fullNameField.setOnAction(e -> onRegister());
        emailField.setOnAction(e -> onRegister());
        passwordField.setOnAction(e -> onRegister());
        plainPasswordField.setOnAction(e -> onRegister());
        confirmField.setOnAction(e -> onRegister());
    }

    @FXML
    private void onRegister() {
        hideMessages();

        String fullName = fullNameField.getText().trim();
        String email = emailField.getText().trim();
        String password = currentPassword();
        String confirm = confirmField.getText();

        try {
            if (fullName.isEmpty()) throw new com.cryptovault.validation.ValidationException("Full name is required");
            EmailValidator.requireValid(email);
            PasswordValidator.requireValid(password);
            if (!password.equals(confirm)) {
                throw new com.cryptovault.validation.ValidationException("Passwords do not match");
            }
        } catch (com.cryptovault.validation.ValidationException ve) {
            showError(ve.getMessage());
            return;
        }

        setLoading(true);
        Task<User> task = new Task<>() {
            @Override
            protected User call() {
                return authService.register(fullName, email, password, confirm);
            }
        };
        task.setOnSucceeded(e -> {
            setLoading(false);
            infoLabel.setText("Account created successfully! Redirecting to sign in…");
            infoLabel.setVisible(true);
            infoLabel.setManaged(true);
            javafx.application.Platform.runLater(() -> {
                try {
                    Thread.sleep(900);
                } catch (InterruptedException ignored) {
                    Thread.currentThread().interrupt();
                }
                goToLogin();
            });
        });
        task.setOnFailed(e -> {
            setLoading(false);
            Throwable c = task.getException();
            while (c != null && !(c instanceof com.cryptovault.service.AuthException)
                    && !(c instanceof com.cryptovault.validation.ValidationException)) {
                c = c.getCause();
            }
            showError(c != null ? c.getMessage() : "Registration failed. Please try again.");
        });
        new Thread(task, "auth-register").start();
    }

    @FXML
    private void onGoLogin() {
        goToLogin();
    }

    private void togglePasswordVisibility() {
        passwordVisible = !passwordVisible;
        if (passwordVisible) {
            plainPasswordField.setText(passwordField.getText());
            passwordField.setVisible(false);
            passwordField.setManaged(false);
            plainPasswordField.setVisible(true);
            plainPasswordField.setManaged(true);
            togglePasswordBtn.setText("Hide");
        } else {
            passwordField.setText(plainPasswordField.getText());
            plainPasswordField.setVisible(false);
            plainPasswordField.setManaged(false);
            passwordField.setVisible(true);
            passwordField.setManaged(true);
            togglePasswordBtn.setText("Show");
        }
    }

    private String currentPassword() {
        return passwordVisible ? plainPasswordField.getText() : passwordField.getText();
    }

    private void setLoading(boolean loading) {
        registerButton.setDisable(loading);
        registerButton.setText(loading ? "Creating account…" : "Create Account");
    }

    private void showError(String msg) {
        errorLabel.setText(msg);
        errorLabel.setVisible(true);
        errorLabel.setManaged(true);
    }

    private void hideMessages() {
        errorLabel.setVisible(false);
        errorLabel.setManaged(false);
        infoLabel.setVisible(false);
        infoLabel.setManaged(false);
    }

    private void goToLogin() {
        try {
            Parent root = FXMLLoader.load(getClass().getResource("/fxml/login.fxml"));
            Stage stage = (Stage) registerButton.getScene().getWindow();
            Scene scene = new Scene(root, stage.getWidth(), stage.getHeight());
            scene.getStylesheets().add(getClass().getResource("/css/auth.css").toExternalForm());
            stage.setScene(scene);
            stage.setTitle("Sign In — CryptoVault");
        } catch (IOException e) {
            showError("Navigation failed: " + e.getMessage());
        }
    }
}
