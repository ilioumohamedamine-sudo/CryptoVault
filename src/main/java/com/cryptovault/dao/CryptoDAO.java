package com.cryptovault.dao;

import com.cryptovault.model.Cryptocurrency;

import java.util.List;

public interface CryptoDAO {

    List<Cryptocurrency> findAll();

    List<Cryptocurrency> findActive();
}
