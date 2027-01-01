package com.cryptovault.controller;

import com.cryptovault.model.User;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.AuthService;
import com.cryptovault.service.impl.AuthServiceImpl;
import com.cryptovault.validation.PasswordValidator;
import com.cryptovault.validation.ValidationException;
import javafx.concurrent.Task;
import javafx.fxml.FXML;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;

import java.time.format.DateTimeFormatter;

public class ProfileController {

    @FXML private Label avatar;
    @FXML private Label fullName;
    @FXML private Label email;
    @FXML private Label username;
    @FXML private Label role;
    @FXML private Label status;
    @FXML private Label memberSince;
    @FXML private Label lastLogin;

    @FXML private PasswordField currentPw;
    @FXML private PasswordField newPw;
    @FXML private PasswordField confirmPw;
    @FXML private Label pwError;
    @FXML private Label pwSuccess;
    @FXML private javafx.scene.control.Button changePwBtn;

    @FXML private javafx.scene.control.TextField nameField;
    @FXML private Label nameError;
    @FXML private Label nameSuccess;
    @FXML private javafx.scene.control.Button saveNameBtn;
    @FXML private javafx.scene.layout.HBox avatarPicker;

    /** Preset avatar glyphs stored in users.avatar_url (emoji or null=initials). */
    private static final String[] AVATARS = {
            "🐉", "🦊", "🐺", "🦁", "🐯", "🐻", "🦄", "🐬", "⚡", "💎", "🚀", "🌙"};
    private String selectedAvatar;

    private static final DateTimeFormatter FMT =
            DateTimeFormatter.ofPattern("MMM d, yyyy", java.util.Locale.US);

    private final AuthService authService = new AuthServiceImpl();

    @FXML
    public void initialize() {
        User u = SessionManager.currentUser();
        avatar.setText(initials(u.getFullName()));
        fullName.setText(u.getFullName());
        email.setText(u.getEmail());
        username.setText(u.getUsername());
        role.setText(u.getRole().name());
        status.setText("ACTIVE");
        memberSince.setText(u.getCreatedAt() != null ? u.getCreatedAt().format(FMT) : "—");
        lastLogin.setText(u.getLastLoginAt() != null ? u.getLastLoginAt().format(FMT) : "—");
        nameField.setText(u.getFullName());
        selectedAvatar = u.getAvatarUrl();
        renderAvatar(u);
        buildAvatarPicker(u.getAvatarUrl());
    }

    private void renderAvatar(User u) {
        String av = u.getAvatarUrl();
        boolean emoji = av != null && av.codePoints().anyMatch(cp -> cp > 0x2000);
        avatar.setText(emoji ? av : initials(u.getFullName()));
    }

    private void buildAvatarPicker(String current) {
        avatarPicker.getChildren().clear();
        // "None" option first — falls back to initials.
        avatarPicker.getChildren().add(avatarOption("Aa", current == null || current.isBlank()));
        for (String glyph : AVATARS) {
            avatarPicker.getChildren().add(avatarOption(glyph, glyph.equals(current)));
        }
    }

    private javafx.scene.control.Button avatarOption(String glyph, boolean selected) {
        javafx.scene.control.Button b = new javafx.scene.control.Button(glyph);
        b.setStyle("-fx-font-size: 18px; -fx-background-radius: 10; -fx-padding: 6 9; "
                + "-fx-cursor: hand; -fx-border-width: 1; -fx-border-radius: 10; "
                + (selected
                    ? "-fx-background-color: #38301F; -fx-border-color: #D4AF6A;"
                    : "-fx-background-color: #1B1A17; -fx-border-color: #2C2A26;"));
        b.setOnAction(e -> {
            selectedAvatar = "Aa".equals(glyph) ? null : glyph;
            buildAvatarPicker(selectedAvatar);
        });
        return b;
    }

    @FXML
    private void onSaveProfile() {
        nameError.setVisible(false); nameError.setManaged(false);
        nameSuccess.setVisible(false); nameSuccess.setManaged(false);
        saveNameBtn.setDisable(true);
        saveNameBtn.setText("Saving…");
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() {
                authService.updateProfile(nameField.getText());
                authService.updateAvatar(selectedAvatar);
                return null;
            }
        };
        task.setOnSucceeded(e -> {
            saveNameBtn.setDisable(false);
            saveNameBtn.setText("Save changes");
            User u = SessionManager.currentUser();
            fullName.setText(u.getFullName());
            renderAvatar(u);
            nameSuccess.setText("Profile updated.");
            nameSuccess.setVisible(true);
            nameSuccess.setManaged(true);
        });
        task.setOnFailed(e -> {
            saveNameBtn.setDisable(false);
            saveNameBtn.setText("Save changes");
            Throwable c = task.getException();
            while (c != null && !(c instanceof com.cryptovault.service.AuthException)
                    && !(c instanceof ValidationException)) {
                c = c.getCause();
            }
            nameError.setText(c != null ? c.getMessage() : "Could not update profile.");
            nameError.setVisible(true);
            nameError.setManaged(true);
        });
        new Thread(task, "profile-update").start();
    }

    @FXML
    private void onChangePassword() {
        hideMessages();
        String current = currentPw.getText();
        String next = newPw.getText();
        String confirm = confirmPw.getText();

        try {
            PasswordValidator.requireValid(next);
            if (!next.equals(confirm)) {
                throw new ValidationException("New passwords do not match");
            }
        } catch (ValidationException ve) {
            showError(ve.getMessage());
            return;
        }

        changePwBtn.setDisable(true);
        changePwBtn.setText("Updating…");
        Task<Void> task = new Task<>() {
            @Override
            protected Void call() {
                authService.changePassword(current, next);
                return null;
            }
        };
        task.setOnSucceeded(e -> {
            resetButton();
            currentPw.clear(); newPw.clear(); confirmPw.clear();
            pwSuccess.setText("Password updated successfully.");
            pwSuccess.setVisible(true);
            pwSuccess.setManaged(true);
        });
        task.setOnFailed(e -> {
            resetButton();
            Throwable c = task.getException();
            while (c != null && !(c instanceof com.cryptovault.service.AuthException)
                    && !(c instanceof ValidationException)) {
                c = c.getCause();
            }
            showError(c != null ? c.getMessage() : "Password change failed.");
        });
        new Thread(task, "pw-change").start();
    }

    private void resetButton() {
        changePwBtn.setDisable(false);
        changePwBtn.setText("Update password");
    }

    private void showError(String msg) {
        pwError.setText(msg);
        pwError.setVisible(true);
        pwError.setManaged(true);
    }

    private void hideMessages() {
        pwError.setVisible(false);
        pwError.setManaged(false);
        pwSuccess.setVisible(false);
        pwSuccess.setManaged(false);
    }

    private String initials(String name) {
        if (name == null || name.isBlank()) return "?";
        String[] parts = name.trim().split("\\s+");
        StringBuilder sb = new StringBuilder();
        sb.append(Character.toUpperCase(parts[0].charAt(0)));
        if (parts.length > 1) sb.append(Character.toUpperCase(parts[parts.length - 1].charAt(0)));
        return sb.toString();
    }
}
