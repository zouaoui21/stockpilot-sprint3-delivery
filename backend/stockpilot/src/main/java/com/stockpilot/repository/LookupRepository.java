package com.stockpilot.repository;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;

/** Existence and active-status lookups used by validation rules. Empty means the record does not exist. */
public interface LookupRepository {
    enum Entity { SUPPLIER, WAREHOUSE, PRODUCT, CUSTOMER }

    Optional<Boolean> isActive(Connection connection, Entity entity, Long id) throws SQLException;

    /** Active flag for each existing product among the given identifiers. */
    Map<Long, Boolean> productsActive(Connection connection, Collection<Long> productIds) throws SQLException;
}
