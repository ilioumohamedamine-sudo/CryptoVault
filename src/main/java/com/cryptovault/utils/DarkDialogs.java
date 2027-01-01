package com.cryptovault.utils;

import javafx.scene.control.Alert;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.TextInputDialog;

/**
 * Factory for application dialogs styled with the dark/gold theme.
 * Stock Modena dialogs render light — every Alert / TextInputDialog in the
 * app must go through here (or {@link #style(Dialog)}) so confirmations,
 * warnings and prompts match the rest of the UI.
 */
public final class DarkDialogs {

    private DarkDialogs() { }

    private static final String THEME_CSS =
            DarkDialogs.class.getResource("/css/theme.css").toExternalForm();

    /** New styled {@link Alert} of the given type. */
    public static Alert alert(Alert.AlertType type) {
        Alert a = new Alert(type);
        style(a);
        return a;
    }

    /** Styled information alert. */
    public static Alert info(String title, String content) {
        return alert(Alert.AlertType.INFORMATION, title, null, content);
    }

    /** Styled warning alert. */
    public static Alert warning(String title, String content) {
        return alert(Alert.AlertType.WARNING, title, null, content);
    }

    /** Styled error alert. */
    public static Alert error(String title, String content) {
        return alert(Alert.AlertType.ERROR, title, null, content);
    }

    /** Styled confirmation alert; returns the dialog for showAndWait(). */
    public static Alert confirm(String title, String header, String content) {
        Alert a = alert(Alert.AlertType.CONFIRMATION);
        a.setTitle(title);
        a.setHeaderText(header);
        a.setContentText(content);
        return a;
    }

    /** Fully configured styled alert. */
    public static Alert alert(Alert.AlertType type, String title,
                              String header, String content) {
        Alert a = alert(type);
        a.setTitle(title);
        a.setHeaderText(header);
        a.setContentText(content);
        return a;
    }

    /** New styled {@link TextInputDialog}. */
    public static TextInputDialog input(String title, String header, String initial) {
        TextInputDialog d = new TextInputDialog(initial);
        d.setTitle(title);
        d.setHeaderText(header);
        style(d);
        // TextInputDialog's content node is the TextField itself.
        var content = d.getDialogPane().lookup(".content");
        if (content instanceof javafx.scene.control.TextField tf) {
            tf.getStyleClass().add("text-field");
        }
        return d;
    }

    /** Apply the dark theme to any dialog (Alert, TextInputDialog, custom). */
    public static void style(Dialog<?> dialog) {
        var pane = dialog.getDialogPane();
        pane.getStyleClass().add("dark-dialog");
        pane.getStylesheets().add(THEME_CSS);
        // Map stock button types onto our theme classes.
        for (ButtonType bt : pane.getButtonTypes()) {
            var btn = (javafx.scene.control.Button) pane.lookupButton(bt);
            if (btn != null) {
                btn.getStyleClass().remove("dialog-button");
                btn.getStyleClass().add(
                        bt == ButtonType.OK ? "btn-primary" : "btn-secondary");
            }
        }
    }
}
