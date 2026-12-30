package com.cryptovault.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class PasswordValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {"password1", "Abcdefg1", "x9y8z7w6"})
    void acceptsValidPasswords(String pw) {
        assertTrue(PasswordValidator.isValid(pw));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "short1", "abcdefgh", "12345678", "password"})
    void rejectsInvalidPasswords(String pw) {
        assertFalse(PasswordValidator.isValid(pw));
    }

    @Test
    void rejectsNullPassword() {
        assertFalse(PasswordValidator.isValid(null));
    }

    @Test
    void requireValidThrows() {
        assertThrows(ValidationException.class,
                () -> PasswordValidator.requireValid("weak"));
    }
}
