package com.cryptovault.service;

import com.cryptovault.dao.AuditDAO;
import com.cryptovault.dao.CryptoDAO;
import com.cryptovault.dao.StatsDAO;
import com.cryptovault.dao.UserDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.AuditDAOImpl;
import com.cryptovault.dao.impl.CryptoDAOImpl;
import com.cryptovault.dao.impl.StatsDAOImpl;
import com.cryptovault.dao.impl.UserDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.model.AdminStats;
import com.cryptovault.model.Role;
import com.cryptovault.model.User;
import com.cryptovault.model.UserStatus;
import com.cryptovault.security.AccessDeniedException;
import com.cryptovault.security.NotAuthenticatedException;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.impl.AdminServiceImpl;
import com.cryptovault.service.impl.AuthServiceImpl;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/** Admin service — authorization enforced inside the service layer. */
class AdminServiceImplTest {

    private static AdminServiceImpl adminService;
    private static AuthServiceImpl authService;
    private static UserDAO userDAO;

    private final List<Long> createdUserIds = new java.util.ArrayList<>();

    @BeforeAll
    static void setup() {
        try {
            com.cryptovault.database.DatabaseManager.testConnection();
        } catch (Exception e) {
            assumeTrue(false, "MariaDB not reachable — skipping: " + e.getMessage());
            return;
        }
        userDAO = new UserDAOImpl();
        adminService = new AdminServiceImpl(userDAO, new CryptoDAOImpl(),
                new StatsDAOImpl(), new AuditDAOImpl());
        authService = new AuthServiceImpl(userDAO, new WalletDAOImpl(), new AuditDAOImpl());
    }

    @AfterEach
    void cleanup() {
        SessionManager.logout();
        for (long id : createdUserIds) {
            try { userDAO.deleteById(id); } catch (Exception ignored) { }
        }
        createdUserIds.clear();
    }

    private User newUser(String role) {
        String email = "adm-" + UUID.randomUUID() + "@cryptovault.test";
        if ("USER".equals(role)) {
            User u = authService.register("Test " + role, email, "Passw0rd!", "Passw0rd!");
            createdUserIds.add(u.getId());
            return u;
        }
        // ADMIN cannot self-register — insert directly for tests.
        User u = new User();
        u.setUsername("adm-" + UUID.randomUUID().toString().substring(0, 8));
        u.setEmail(email);
        u.setFullName("Test Admin");
        u.setPasswordHash(com.cryptovault.security.PasswordHasher.hash("Passw0rd!"));
        u.setRole(Role.ADMIN);
        u.setStatus(UserStatus.ACTIVE);
        long id = userDAO.create(u);
        createdUserIds.add(id);
        u.setId(id);
        return u;
    }

    private void loginAs(User u) {
        // SessionManager stores credential-stripped copies — build one.
        User safe = new User();
        safe.setId(u.getId());
        safe.setUsername(u.getUsername());
        safe.setEmail(u.getEmail());
        safe.setFullName(u.getFullName());
        safe.setRole(u.getRole());
        safe.setStatus(u.getStatus());
        SessionManager.login(safe);
    }

    @Test
    void unauthenticatedCallsAreDenied() {
        SessionManager.logout();
        assertThrows(NotAuthenticatedException.class, () -> adminService.listUsers());
        assertThrows(NotAuthenticatedException.class, adminService::dashboardStats);
        assertThrows(NotAuthenticatedException.class,
                () -> adminService.setUserStatus(1, UserStatus.SUSPENDED));
    }

    @Test
    void regularUserIsDenied() {
        User u = newUser("USER");
        loginAs(u);
        assertThrows(AccessDeniedException.class, () -> adminService.listUsers());
        assertThrows(AccessDeniedException.class, adminService::dashboardStats);
        assertThrows(AccessDeniedException.class,
                () -> adminService.setUserStatus(1, UserStatus.SUSPENDED));
    }

    @Test
    void adminCanListUsersAndStats() {
        User admin = newUser("ADMIN");
        loginAs(admin);
        List<User> users = adminService.listUsers();
        assertFalse(users.isEmpty());
        AdminStats stats = adminService.dashboardStats();
        assertTrue(stats.users() >= 1);
    }

    @Test
    void suspendWritesStatusAndAuditAtomically() {
        User admin = newUser("ADMIN");
        User target = newUser("USER");
        loginAs(admin);

        adminService.setUserStatus(target.getId(), UserStatus.SUSPENDED);

        User after = userDAO.findById(target.getId()).orElseThrow();
        assertEquals(UserStatus.SUSPENDED, after.getStatus());

        List<com.cryptovault.model.AuditLog> logs = adminService.recentAuditLogs(50);
        assertTrue(logs.stream().anyMatch(l -> "USER_SUSPEND".equals(l.getAction())
                && l.getEntityId() != null && l.getEntityId() == target.getId()));

        adminService.setUserStatus(target.getId(), UserStatus.ACTIVE);
        assertEquals(UserStatus.ACTIVE,
                userDAO.findById(target.getId()).orElseThrow().getStatus());
    }

    @Test
    void cannotSuspendAdminOrSelf() {
        User admin = newUser("ADMIN");
        User other = newUser("ADMIN");
        loginAs(admin);

        assertThrows(AccessDeniedException.class,
                () -> adminService.setUserStatus(other.getId(), UserStatus.SUSPENDED));
        assertThrows(AccessDeniedException.class,
                () -> adminService.setUserStatus(admin.getId(), UserStatus.SUSPENDED));
    }

    @Test
    void noOpStatusChangeWritesNoAudit() {
        User admin = newUser("ADMIN");
        User target = newUser("USER"); // already ACTIVE
        loginAs(admin);
        int before = adminService.recentAuditLogs(500).size();
        adminService.setUserStatus(target.getId(), UserStatus.ACTIVE);
        assertEquals(before, adminService.recentAuditLogs(500).size());
    }
}
