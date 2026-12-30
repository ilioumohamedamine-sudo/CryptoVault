package com.cryptovault.components;

import javafx.scene.control.Button;

/** Primary gradient action button. */
public class PrimaryButton extends Button {
    public PrimaryButton(String text) {
        super(text);
        getStyleClass().add("btn-primary");
    }
}
