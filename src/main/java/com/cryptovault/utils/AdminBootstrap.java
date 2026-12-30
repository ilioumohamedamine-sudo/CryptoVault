package com.cryptovault.utils;

import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.validation.EmailValidator;
import com.cryptovault.validation.PasswordValidator;

import java.io.Console;
import java.util.Arrays;

/**
 * Secure admin bootstrap — run from the command line AFTER `mvn compile`:
 *
 *   java -cp "target/classes;<deps>" com.cryptovault.utils.AdminBootstrap <username> <email>
 *
 * The password is ALWAYS prompted interactively via {@link Console#readPassword}
 * — it never appears in shell history, process args, environment variables,
 * system properties, SQL files, or logs. There is no command-line password
 * argument: exactly two arguments (username, email) are accepted and an
 * interactive terminal is required. Existing users get their password
 * reset and role elevated to ADMIN.
 */
public final class AdminBootstrap {

    /**
     * Source of the admin password. Production supplies a console-backed
     * reader; tests may inject a fake. Implementations must return the
     * password chars or null when no interactive input is available.
     */
    @FunctionalInterface
    interface PasswordReader {
        char[] readPassword();
    }

    private AdminBootstrap() {
    }

    public static void main(String[] args) {
        String[] creds;
        try {
            creds = credentials(args);
        } catch (IllegalArgumentException e) {
            System.err.println(e.getMessage());
            System.exit(1);
            return;
        }
        bootstrap(creds[0], creds[1], consolePasswordReader(), new UserDAOImpl());
    }

    /**
     * Validates the CLI contract: exactly {@code <username> <email>}.
     * A third argument is rejected — passwords must never be passed on
     * the command line.
     */
    static String[] credentials(String[] args) {
        if (args == null || args.length != 2) {
            throw new IllegalArgumentException(
                    "Usage: AdminBootstrap <username> <email> — the admin password "
                            + "is prompted interactively and cannot be passed as an argument");
        }
        return new String[]{args[0].trim(), args[1].trim()};
    }

    /**
     * Console-backed password reader. Fails fast with a clear message
     * when no interactive terminal is available — there is deliberately
     * no fallback to argv/env/sysprops.
     */
    static PasswordReader consolePasswordReader() {
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException(
                    "AdminBootstrap requires an interactive terminal to prompt "
                            + "for the admin password (System.console() is unavailable)");
        }
        return () -> console.readPassword("Admin password: ");
    }

    /**
     * Creates or resets the admin account. Package-private for tests —
     * the password comes only from {@code reader}, is validated, hashed
     * with BCrypt, and the char[] is wiped immediately after use.
     */
    static void bootstrap(String username, String email, PasswordReader reader, UserDAO dao) {
        EmailValidator.requireValid(email);

        char[] pw = reader.readPassword();
        if (pw == null) {
            throw new IllegalStateException(
                    "Could not read the admin password — an interactive terminal is required");
        }
        String password;
        try {
            password = new String(pw);
        } finally {
            Arrays.fill(pw, ' ');
        }
        PasswordValidator.requireValid(password);

        User user = dao.findByUsername(username).orElseGet(User::new);
        boolean isNew = user.getId() == 0;

        user.setUsername(username);
        user.setEmail(email.toLowerCase());
        if (user.getFullName() == null) user.setFullName("Administrator");
        user.setPasswordHash(PasswordHasher.hash(password));
        user.setRole(Role.ADMIN);
        user.setStatus(UserStatus.ACTIVE);

        if (isNew) {
            dao.create(user);
        } else {
            dao.updatePasswordHash(user.getId(), user.getPasswordHash());
            dao.updateStatus(user.getId(), UserStatus.ACTIVE);
        }
        System.out.println("Admin " + (isNew ? "created" : "updated") + ": " + username);
    }
}
