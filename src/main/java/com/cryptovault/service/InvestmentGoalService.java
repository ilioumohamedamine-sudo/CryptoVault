package com.cryptovault.service;

import com.cryptovault.model.InvestmentGoal;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** User-private investment goals with progress tracking. */
public interface InvestmentGoalService {

    /** Goals for the session user with live progress vs current portfolio value. */
    List<InvestmentGoal> listGoals();

    InvestmentGoal createGoal(String name, BigDecimal targetAmountUsd, LocalDate targetDate);

    void updateGoal(long id, String name, BigDecimal targetAmountUsd, LocalDate targetDate);

    void deleteGoal(long id);
}
