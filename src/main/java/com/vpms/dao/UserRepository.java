package com.vpms.dao;

import java.sql.SQLException;
import java.util.Optional;

public interface UserRepository {
    Optional<LoginAccount> findByUsername(String username) throws SQLException;
}
