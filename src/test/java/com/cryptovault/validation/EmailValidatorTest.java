package com.cryptovault.validation;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class EmailValidatorTest {

    @ParameterizedTest
    @ValueSource(strings = {
            "user@example.com",
            "first.last+tag@sub.domain.co",
            "a@b.io"
    })
    void acceptsValidEmails(String email) {
        assertTrue(EmailValidator.isValid(email));
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "", "not-an-email", "@example.com", "user@", "user @example.com",
            "user@example", "a b@c.com", "user@.com"
    })
    void rejectsInvalidEmails(String email) {
        assertFalse(EmailValidator.isValid(email));
    }

    @Test
    void requireValidThrowsOnBadEmail() {
        assertThrows(ValidationException.class,
                () -> EmailValidator.requireValid("nope"));
    }
}
