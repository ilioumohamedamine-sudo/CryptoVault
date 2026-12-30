package com.cryptovault.utils;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DevModeTest {

    @Test
    void disabledByDefault() {
        String prev = System.getProperty("cryptovault.dev");
        try {
            System.clearProperty("cryptovault.dev");
            assertFalse(DevMode.isEnabled());
        } finally {
            restore(prev);
        }
    }

    @Test
    void enabledOnlyByExplicitTrue() {
        String prev = System.getProperty("cryptovault.dev");
        try {
            System.setProperty("cryptovault.dev", "true");
            assertTrue(DevMode.isEnabled());
            System.setProperty("cryptovault.dev", "yes");
            assertFalse(DevMode.isEnabled());
            System.setProperty("cryptovault.dev", "1");
            assertFalse(DevMode.isEnabled());
        } finally {
            restore(prev);
        }
    }

    private static void restore(String prev) {
        if (prev == null) System.clearProperty("cryptovault.dev");
        else System.setProperty("cryptovault.dev", prev);
    }
}
