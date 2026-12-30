package com.cryptovault.components;

import javafx.scene.control.Button;

/** Secondary outlined action button. */
public class SecondaryButton extends Button {
    public SecondaryButton(String text) {
        super(text);
        getStyleClass().add("btn-secondary");
    }
}
