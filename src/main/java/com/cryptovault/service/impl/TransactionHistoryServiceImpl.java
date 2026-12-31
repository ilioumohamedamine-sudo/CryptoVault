package com.cryptovault.service.impl;

import com.cryptovault.dao.TransactionDAO;
import com.cryptovault.dao.WalletDAO;
import com.cryptovault.dao.impl.TransactionDAOImpl;
import com.cryptovault.dao.impl.WalletDAOImpl;
import com.cryptovault.model.Transaction;
import com.cryptovault.model.Wallet;
import com.cryptovault.security.Authorization;
import com.cryptovault.security.SessionManager;
import com.cryptovault.service.TransactionHistoryService;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Session-scoped transaction history. The user id always comes from the
 * session — filters narrow within that user's rows only.
 */
public class TransactionHistoryServiceImpl implements TransactionHistoryService {

    private final TransactionDAO txDAO;
    private final WalletDAO walletDAO;

    public TransactionHistoryServiceImpl() {
        this(new TransactionDAOImpl(), new WalletDAOImpl());
    }

    public TransactionHistoryServiceImpl(TransactionDAO txDAO, WalletDAO walletDAO) {
        this.txDAO = txDAO;
        this.walletDAO = walletDAO;
    }

    private long currentUserId() {
        Authorization.requireAuthenticated();
        return SessionManager.currentUser().getId();
    }

    @Override
    public List<Transaction> list(String type, LocalDate from, LocalDate to,
                                  Long walletId, int offset, int limit) {
        long userId = currentUserId();
        return txDAO.search(userId, normalizeType(type),
                startOf(from), exclusiveEndOf(to), walletId, offset, limit);
    }

    @Override
    public int count(String type, LocalDate from, LocalDate to, Long walletId) {
        long userId = currentUserId();
        long n = txDAO.countSearch(userId, normalizeType(type),
                startOf(from), exclusiveEndOf(to), walletId);
        return (int) Math.min(n, Integer.MAX_VALUE);
    }

    @Override
    public List<Wallet> wallets() {
        return walletDAO.findByUser(currentUserId());
    }

    private static String normalizeType(String type) {
        return type == null || type.isBlank() ? null : type.trim().toUpperCase();
    }

    private static LocalDateTime startOf(LocalDate d) {
        return d == null ? null : d.atStartOfDay();
    }

    /** Inclusive end date → exclusive upper bound at next midnight. */
    private static LocalDateTime exclusiveEndOf(LocalDate d) {
        return d == null ? null : d.plusDays(1).atStartOfDay();
    }
}
