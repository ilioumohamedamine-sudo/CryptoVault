package com.cryptovault.dao;

import com.cryptovault.model.InvestmentGoal;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

public interface InvestmentGoalDAO {

    long insert(InvestmentGoal goal);

    Optional<InvestmentGoal> findById(long id);

    /** Ownership-checked lookup: empty when the goal belongs to another user. */
    Optional<InvestmentGoal> findByIdForUser(long id, long userId);

    List<InvestmentGoal> findByUser(long userId);

    void update(InvestmentGoal goal);

    void delete(long id);

    /**
     * Atomically claim the one-time "goal reached" notification for a goal.
     * Returns true only for the caller that flipped achieved_notified 0→1 —
     * concurrent callers get false, guaranteeing a single notification.
     */
    boolean tryMarkNotified(long id);

    /**
     * Same atomic claim but on a caller-managed {@link Connection}, so the
     * claim and the notification insert can commit or roll back together.
     * The connection must have auto-commit disabled by the caller.
     */
    boolean tryMarkNotified(Connection conn, long id) throws SQLException;
}
