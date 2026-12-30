package com.cryptovault.validation;

/**
 * Password policy: minimum 8 characters, at least one letter and one digit.
 */
public final class PasswordValidator {

    public static final int MIN_LENGTH = 8;

    private PasswordValidator() {
    }

    public static boolean isValid(String password) {
        if (password == null || password.length() < MIN_LENGTH) {
            return false;
        }
        boolean hasLetter = false;
        boolean hasDigit = false;
        for (char c : password.toCharArray()) {
            if (Character.isLetter(c)) hasLetter = true;
            if (Character.isDigit(c)) hasDigit = true;
        }
        return hasLetter && hasDigit;
    }

    public static void requireValid(String password) {
        if (!isValid(password)) {
            throw new ValidationException(
                    "Password must be at least " + MIN_LENGTH
                            + " characters and contain letters and digits");
        }
    }
}
