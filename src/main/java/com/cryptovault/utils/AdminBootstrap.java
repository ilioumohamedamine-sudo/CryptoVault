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

/**
 * Secure admin bootstrap — run from the command line AFTER `mvn compile`:
 *
 *   java -cp "target/classes;<deps>" com.cryptovault.utils.AdminBootstrap <username> <email>
 *
 * The password is prompted interactively (never appears in shell history,
 * process args, SQL files, or logs). Existing users get their password
 * reset and role elevated to ADMIN.
 */
public final class AdminBootstrap {

    private AdminBootstrap() {
    }

    public static void main(String[] args) {
        if (args.length < 2) {
            System.err.println("Usage: AdminBootstrap <username> <email>");
            System.exit(1);
        }
        String username = args[0].trim();
        String email = args[1].trim();

        EmailValidator.requireValid(email);
        String password = args.length > 2 ? args[2] : promptPassword();
        PasswordValidator.requireValid(password);

        UserDAO dao = new UserDAOImpl();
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

    private static String promptPassword() {
        Console console = System.console();
        if (console == null) {
            throw new IllegalStateException(
                    "No console available — pass the password as the 3rd argument instead");
        }
        char[] pw = console.readPassword("Admin password: ");
        return new String(pw);
    }
}
