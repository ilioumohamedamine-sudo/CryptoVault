package com.cryptovault.service.impl;

import com.cryptovault.dao.InvestmentGoalDAO;
import com.cryptovault.dao.NotificationDAO;
import com.cryptovault.dao.impl.InvestmentGoalDAOImpl;
import com.cryptovault.dao.impl.NotificationDAOImpl;
import com.cryptovault.model.InvestmentGoal;
import com.cryptovault.model.Notification;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.InvestmentGoalService;
import com.cryptovault.service.PortfolioService;
import com.cryptovault.service.impl.PortfolioServiceImpl;
import com.cryptovault.validation.ValidationException;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

/**
 * Investment goals — private to the session user.
 *
 * Progress is measured against the live portfolio value (PortfolioService).
 * When a goal's target is reached for the first time, a SYSTEM notification
 * is created and the goal is flagged achieved_notified — no repeat spam,
 * and no implication of guaranteed returns (goals are targets, not advice).
 */
public class InvestmentGoalServiceImpl implements InvestmentGoalService {

    private final InvestmentGoalDAO goalDAO;
    private final NotificationDAO notificationDAO;
    private final PortfolioService portfolioService;

    public InvestmentGoalServiceImpl() {
        this(new InvestmentGoalDAOImpl(), new NotificationDAOImpl(), new PortfolioServiceImpl());
    }

    public InvestmentGoalServiceImpl(InvestmentGoalDAO goalDAO, NotificationDAO notificationDAO,
                                     PortfolioService portfolioService) {
        this.goalDAO = goalDAO;
        this.notificationDAO = notificationDAO;
        this.portfolioService = portfolioService;
    }

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    @Override
    public List<InvestmentGoal> listGoals() {
        long userId = currentUserId();
        List<InvestmentGoal> goals = goalDAO.findByUser(userId);
        if (goals.isEmpty()) return goals;

        BigDecimal current = portfolioService.getSummary().getTotalValueUsd();
        for (InvestmentGoal g : goals) {
            BigDecimal target = g.getTargetAmountUsd();
            if (target != null && target.signum() > 0) {
                g.setProgressPct(current.multiply(BigDecimal.valueOf(100))
                        .divide(target, 2, RoundingMode.HALF_UP));
                g.setAchieved(current.compareTo(target) >= 0);
            } else {
                g.setProgressPct(BigDecimal.ZERO);
                g.setAchieved(false);
            }
        }

        // Notify once per goal when the target is first reached. The flag
        // claim and the notification insert commit in ONE transaction: if
        // the insert fails the claim rolls back too, so the notification is
        // retried on the next listGoals call — never lost, never duplicated.
        for (InvestmentGoal g : goals) {
            if (g.isAchieved() && !g.isAchievedNotified()) {
                try {
                    notifyGoalReached(userId, g);
                } catch (Exception ignored) { /* retried on next listGoals */ }
            }
        }
        return goals;
    }

    /**
     * Atomically claims the goal's notification right and inserts the
     * notification in a single DB transaction. Concurrent callers serialize
     * on the row lock inside tryMarkNotified — exactly one wins; a failure
     * anywhere rolls back the claim so a later call retries cleanly.
     */
    private void notifyGoalReached(long userId, InvestmentGoal g) {
        try (java.sql.Connection conn = com.cryptovault.database.DatabaseManager.getConnection()) {
            conn.setAutoCommit(false);
            try {
                if (!goalDAO.tryMarkNotified(conn, g.getId())) {
                    conn.rollback(); // lost the race — nothing was written
                    return;
                }
                notificationDAO.insert(conn, userId, Notification.Type.SYSTEM,
                        "Goal reached: " + g.getName(),
                        "Your portfolio value has reached the target of $"
                                + g.getTargetAmountUsd().setScale(2, RoundingMode.HALF_UP)
                                + " for goal '" + g.getName() + "'.",
                        g.getId());
                conn.commit();
                g.setAchievedNotified(true);
                // Post-commit signal only — the atomic claim+insert above
                // is unchanged; listeners refresh the badge asynchronously.
                com.cryptovault.service.NotificationEvents.changed();
            } catch (Exception e) {
                conn.rollback();
                throw e;
            }
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Failed to send goal notification", e);
        }
    }

    @Override
    public InvestmentGoal createGoal(String name, BigDecimal targetAmountUsd, LocalDate targetDate) {
        long userId = currentUserId();
        validate(name, targetAmountUsd);

        InvestmentGoal g = new InvestmentGoal();
        g.setUserId(userId);
        g.setName(name.trim());
        g.setTargetAmountUsd(targetAmountUsd.setScale(8, RoundingMode.HALF_UP));
        g.setTargetDate(targetDate);
        long id = goalDAO.insert(g);
        g.setId(id);
        return g;
    }

    @Override
    public void updateGoal(long id, String name, BigDecimal targetAmountUsd, LocalDate targetDate) {
        long userId = currentUserId();
        InvestmentGoal g = goalDAO.findByIdForUser(id, userId)
                .orElseThrow(() -> new ValidationException("Goal not found"));
        validate(name, targetAmountUsd);
        g.setName(name.trim());
        g.setTargetAmountUsd(targetAmountUsd.setScale(8, RoundingMode.HALF_UP));
        g.setTargetDate(targetDate);
        goalDAO.update(g);
    }

    @Override
    public void deleteGoal(long id) {
        long userId = currentUserId();
        if (goalDAO.findByIdForUser(id, userId).isEmpty()) {
            throw new ValidationException("Goal not found");
        }
        goalDAO.delete(id);
    }

    private void validate(String name, BigDecimal target) {
        if (name == null || name.isBlank() || name.trim().length() > 120) {
            throw new ValidationException("Goal name must be 1–120 characters");
        }
        if (target == null || target.signum() <= 0) {
            throw new ValidationException("Target amount must be a positive USD value");
        }
    }
}
