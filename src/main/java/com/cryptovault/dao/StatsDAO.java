package com.cryptovault.dao;

public interface StatsDAO {

    long countUsers();

    long countWallets();

    long countTransactions();

    long countCryptocurrencies();

    long countNotifications();
}
