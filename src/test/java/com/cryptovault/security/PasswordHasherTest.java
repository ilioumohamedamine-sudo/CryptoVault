package com.cryptovault.security;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {

    @Test
    void hashProducesBcryptFormat() {
        String hash = PasswordHasher.hash("Str0ngPass!");
        assertTrue(hash.startsWith("$2"), "Expected bcrypt hash, got: " + hash);
        assertNotEquals("Str0ngPass!", hash);
    }

    @Test
    void verifyReturnsTrueForCorrectPassword() {
        String hash = PasswordHasher.hash("Str0ngPass!");
        assertTrue(PasswordHasher.verify(hash, "Str0ngPass!"));
    }

    @Test
    void verifyReturnsFalseForWrongPassword() {
        String hash = PasswordHasher.hash("Str0ngPass!");
        assertFalse(PasswordHasher.verify(hash, "Wr0ngPass!"));
    }

    @Test
    void samePasswordProducesDifferentHashes() {
        String h1 = PasswordHasher.hash("Str0ngPass!");
        String h2 = PasswordHasher.hash("Str0ngPass!");
        assertNotEquals(h1, h2, "BCrypt should salt each hash");
        assertTrue(PasswordHasher.verify(h1, "Str0ngPass!"));
        assertTrue(PasswordHasher.verify(h2, "Str0ngPass!"));
    }

    @Test
    void verifyHandlesMalformedHash() {
        assertFalse(PasswordHasher.verify("not-a-bcrypt-hash", "anything"));
        assertFalse(PasswordHasher.verify(null, "anything"));
        assertFalse(PasswordHasher.verify("$2a$10$abc", null));
    }

    @Test
    void hashRejectsEmptyPassword() {
        assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(""));
        assertThrows(IllegalArgumentException.class, () -> PasswordHasher.hash(null));
    }
}
