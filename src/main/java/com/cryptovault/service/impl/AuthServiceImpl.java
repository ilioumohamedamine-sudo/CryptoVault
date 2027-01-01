package com.cryptovault.service.impl;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.WalletAssetDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletAssetDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.database.DatabaseManager;
import com.cryptovault.model.Cryptocurrency;
import com.cryptovault.model.Role;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.PasswordHasher;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.AccountSuspendedException;
import com.cryptovault.service.AuthException;
import com.cryptovault.service.AuthService;
import com.cryptovault.service.DuplicateEmailException;
import com.cryptovault.service.InvalidCredentialsException;
import com.cryptovault.utils.AuditMeta;
import com.cryptovault.validation.EmailValidator;
import com.cryptovault.validation.PasswordValidator;
import com.cryptovault.validation.ValidationException;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.Optional;
import java.util.UUID;

public class AuthServiceImpl implements AuthService {

    private static final int MAX_FAILED_ATTEMPTS = 5;
    private static final int LOCK_MINUTES = 15;
    /** Virtual USD credited to every new account (simulated funds). */
    private static final BigDecimal STARTING_FUNDS_USD = new BigDecimal("10000");
    private static final String CASH_SYMBOL = "USD";
    // Precomputed hash used to equalize timing when the email does not exist.
    private static final String DUMMY_HASH = PasswordHasher.hash(UUID.randomUUID().toString());

    private final UserDAO userDAO;
    private final WalletDAO walletDAO;
    private final AuditDAO auditDAO;
    private final CryptoDAO cryptoDAO;
    private final WalletAssetDAO assetDAO;
    private final TransactionDAO txDAO;

    /** Optional notifier. Null unless wired (tests may inject). */
    private com.cryptovault.service.NotificationService notificationService;

    public AuthServiceImpl() {
        this(new UserDAOImpl(), new WalletDAOImpl(), new AuditDAOImpl());
        this.notificationService = new com.cryptovault.service.impl.NotificationServiceImpl();
    }

    /** Wire the notification producer (production wiring / tests). */
    public void setNotificationService(com.cryptovault.service.NotificationService s) {
        this.notificationService = s;
    }

    public AuthServiceImpl(UserDAO userDAO, WalletDAO walletDAO, AuditDAO auditDAO) {
        this(userDAO, walletDAO, auditDAO,
                new CryptoDAOImpl(), new WalletAssetDAOImpl(), new TransactionDAOImpl());
    }

    /** Full DAO injection — tests may substitute failing collaborators. */
    public AuthServiceImpl(UserDAO userDAO, WalletDAO walletDAO, AuditDAO auditDAO,
                           CryptoDAO cryptoDAO, WalletAssetDAO assetDAO,
                           TransactionDAO txDAO) {
        this.userDAO = userDAO;
        this.walletDAO = walletDAO;
        this.auditDAO = auditDAO;
        this.cryptoDAO = cryptoDAO;
        this.assetDAO = assetDAO;
        this.txDAO = txDAO;
    }

    @Override
    public User register(String fullName, String email, String password, String confirmPassword) {
        // ---- validation ----
        if (fullName == null || fullName.isBlank() || fullName.length() > 150) {
            throw new ValidationException("Full name is required (max 150 characters)");
        }
        EmailValidator.requireValid(email);
        PasswordValidator.requireValid(password);
        if (!password.equals(confirmPassword)) {
            throw new ValidationException("Passwords do not match");
        }

        String normalizedEmail = email.trim().toLowerCase();
        if (userDAO.existsByEmail(normalizedEmail)) {
            throw new DuplicateEmailException();
        }

        // Public registration can ONLY create USER accounts — never ADMIN.
        User user = new User();
        user.setUsername(uniqueUsername(normalizedEmail));
        user.setEmail(normalizedEmail);
        user.setFullName(fullName.trim());
        user.setPasswordHash(PasswordHasher.hash(password));
        user.setRole(Role.USER);
        user.setStatus(UserStatus.ACTIVE);

        try (Connection conn = DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                long userId = userDAO.create(conn, user);
                long walletId = walletDAO.create(conn, userId, "Main Wallet",
                        Wallet.WalletType.SPOT, true);
                creditStartingFunds(conn, userId, walletId);
                auditDAO.log(conn, userId, user.getUsername(),
                        "USER_REGISTER", "USER", userId,
                        "{\"role\":\"USER\",\"via\":\"public_registration\"}",
                        AuditMeta.LOCAL_IP);
                conn.commit();
            } catch (RuntimeException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            throw new IllegalStateException("Registration failed", e);
        }

        return user.withoutCredentials();
    }

    @Override
    public User login(String email, String password) {
        String normalizedEmail = email == null ? "" : email.trim().toLowerCase();

        Optional<User> found = userDAO.findByEmail(normalizedEmail);
        if (found.isEmpty()) {
            // Burn equivalent CPU to reduce user-enumeration timing oracle.
            PasswordHasher.verify(DUMMY_HASH, password == null ? "x" : password);
            throw new InvalidCredentialsException();
        }

        User user = found.get();

        // Account lockout check (before password verify to avoid oracle).
        if (user.getLockedUntil() != null
                && user.getLockedUntil().isAfter(LocalDateTime.now())) {
            throw new AuthException("Account temporarily locked. Try again later.");
        }

        if (!PasswordHasher.verify(user.getPasswordHash(), password)) {
            userDAO.incrementFailedAttempts(user.getId());
            if (user.getFailedLoginAttempts() + 1 >= MAX_FAILED_ATTEMPTS) {
                userDAO.lockAccount(user.getId(),
                        LocalDateTime.now().plusMinutes(LOCK_MINUTES));
            }
            auditDAO.log(user.getId(), user.getUsername(),
                    "LOGIN_FAILED", "USER", user.getId(),
                    "{\"reason\":\"invalid_credentials\"}", AuditMeta.LOCAL_IP);
            throw new InvalidCredentialsException();
        }

        // Password OK — now enforce account state.
        if (user.getStatus() == UserStatus.SUSPENDED) {
            userDAO.resetFailedAttempts(user.getId());
            auditDAO.log(user.getId(), user.getUsername(),
                    "LOGIN_SUSPENDED", "USER", user.getId(),
                    "{\"reason\":\"account_suspended\"}", AuditMeta.LOCAL_IP);
            throw new AccountSuspendedException();
        }
        if (user.getStatus() != UserStatus.ACTIVE) {
            throw new AuthException("Account is not active. Contact support.");
        }

        userDAO.resetFailedAttempts(user.getId());
        userDAO.updateLastLogin(user.getId(), LocalDateTime.now());
        auditDAO.log(user.getId(), user.getUsername(),
                "LOGIN_SUCCESS", "USER", user.getId(),
                "{\"method\":\"password\"}", AuditMeta.LOCAL_IP);

        SessionManager.login(user);
        return user.withoutCredentials();
    }

    @Override
    public void logout() {
        User u = SessionManager.currentUser();
        if (u != null) {
            auditDAO.log(u.getId(), u.getUsername(), "LOGOUT", "USER", u.getId(),
                    AuditMeta.desktop(), AuditMeta.LOCAL_IP);
        }
        SessionManager.logout();
    }

    @Override
    public void changePassword(String currentPassword, String newPassword) {
        Authorization.requireAuthenticated();
        long userId = SessionManager.currentUser().getId();

        User user = userDAO.findById(userId)
                .orElseThrow(() -> new AuthException("User no longer exists"));
        if (!PasswordHasher.verify(user.getPasswordHash(), currentPassword)) {
            throw new InvalidCredentialsException();
        }
        PasswordValidator.requireValid(newPassword);
        userDAO.updatePasswordHash(userId, PasswordHasher.hash(newPassword));
        auditDAO.log(userId, user.getUsername(),
                "PASSWORD_CHANGE", "USER", userId,
                "{\"via\":\"profile\"}", AuditMeta.LOCAL_IP);
        notifyPasswordChangedQuietly(userId);
    }

    @Override
    public void updateProfile(String fullName) {
        Authorization.requireAuthenticated();
        if (fullName == null || fullName.isBlank() || fullName.trim().length() > 150) {
            throw new ValidationException("Full name is required (max 150 characters)");
        }
        long userId = SessionManager.currentUser().getId();
        userDAO.updateFullName(userId, fullName.trim());
        userDAO.findById(userId).ifPresent(u -> {
            SessionManager.refresh(u);
            auditDAO.log(userId, u.getUsername(),
                    "PROFILE_UPDATE", "USER", userId,
                    "{\"field\":\"full_name\"}", AuditMeta.LOCAL_IP);
        });
    }

    @Override
    public void updateAvatar(String avatarUrl) {
        Authorization.requireAuthenticated();
        if (avatarUrl != null && avatarUrl.length() > 500) {
            throw new ValidationException("Avatar reference too long (max 500 characters)");
        }
        long userId = SessionManager.currentUser().getId();
        userDAO.updateAvatar(userId, avatarUrl);
        userDAO.findById(userId).ifPresent(u -> {
            SessionManager.refresh(u);
            auditDAO.log(userId, u.getUsername(),
                    "PROFILE_UPDATE", "USER", userId,
                    "{\"field\":\"avatar\"}", AuditMeta.LOCAL_IP);
        });
    }

    @Override
    public Optional<User> validateSession() {
        if (!SessionManager.isAuthenticated()) {
            return Optional.empty();
        }
        long userId = SessionManager.currentUser().getId();
        Optional<User> fresh = userDAO.findById(userId);
        if (fresh.isEmpty() || fresh.get().getStatus() != UserStatus.ACTIVE) {
            SessionManager.logout();
            return Optional.empty();
        }
        SessionManager.refresh(fresh.get());
        return Optional.of(fresh.get().withoutCredentials());
    }

    /**
     * Best-effort security notification after the password change commits.
     * Never throws and never includes password material.
     */
    private void notifyPasswordChangedQuietly(long userId) {
        if (notificationService == null) return;
        try {
            notificationService.notify(userId,
                    com.cryptovault.model.Notification.Type.SECURITY,
                    "Password changed",
                    "Your account password was changed. If this was not you, "
                            + "contact support immediately.",
                    null);
        } catch (Exception e) {
            System.err.println("Password-change notification failed: " + e.getMessage());
        }
    }

    /**
     * Credits the new wallet with virtual starting USD inside the
     * registration transaction: wallet_assets row (quantity = total_invested
     * = $10,000 so portfolio return starts at 0%) plus a DEPOSIT ledger row
     * labelled "Virtual starting funds". Any failure rolls back the whole
     * registration — a user is never left half-funded.
     */
    private void creditStartingFunds(Connection conn, long userId, long walletId) {
        Cryptocurrency usd = cryptoDAO.findAll().stream()
                .filter(c -> CASH_SYMBOL.equalsIgnoreCase(c.getSymbol()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "USD cash asset is not configured"));

        assetDAO.upsertAssetInTx(conn, walletId, usd.getId(),
                STARTING_FUNDS_USD, STARTING_FUNDS_USD);

        Transaction deposit = new Transaction();
        deposit.setTransactionUuid(UUID.randomUUID().toString());
        deposit.setUserId(userId);
        deposit.setWalletId(walletId);
        deposit.setCryptoId(usd.getId());
        deposit.setType("DEPOSIT");
        deposit.setQuantity(STARTING_FUNDS_USD);
        deposit.setPricePerUnit(BigDecimal.ONE);
        deposit.setTotalAmount(STARTING_FUNDS_USD);
        deposit.setFeeAmount(BigDecimal.ZERO);
        deposit.setFeeCurrency("USD");
        deposit.setStatus("COMPLETED");
        deposit.setDemo(true);
        deposit.setDescription("Virtual starting funds");
        deposit.setMetadataJson("{\"kind\":\"starting_funds\"}");
        txDAO.insert(conn, deposit);
    }

    /** Derive a unique username from the email local-part. */
    private String uniqueUsername(String email) {
        String local = email.substring(0, email.indexOf('@'));
        String base = local.replaceAll("[^a-zA-Z0-9_.-]", "_");
        if (base.length() > 40) base = base.substring(0, 40);
        if (base.isBlank()) base = "user";

        String candidate = base;
        int suffix = 1;
        while (userDAO.existsByUsername(candidate)) {
            candidate = base + "_" + (++suffix);
        }
        return candidate;
    }
}
