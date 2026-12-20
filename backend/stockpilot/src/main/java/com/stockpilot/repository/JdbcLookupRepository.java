package com.stockpilot.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

public class JdbcLookupRepository implements LookupRepository {

    @Override
    public Optional<Boolean> isActive(Connection c, Entity entity, Long id) throws SQLException {
        if (id == null) {
            return Optional.empty();
        }
        String table = switch (entity) {
            case SUPPLIER -> "suppliers";
            case WAREHOUSE -> "warehouses";
            case PRODUCT -> "products";
            case CUSTOMER -> "customers";
        };
        try (PreparedStatement s = c.prepareStatement("SELECT active FROM " + table + " WHERE id=?")) {
            s.setLong(1, id);
            try (ResultSet r = s.executeQuery()) {
                return r.next() ? Optional.of(r.getBoolean(1)) : Optional.empty();
            }
        }
    }

    @Override
    public Map<Long, Boolean> productsActive(Connection c, Collection<Long> productIds) throws SQLException {
        if (productIds.isEmpty()) {
            return Map.of();
        }
        String placeholders = String.join(",", Collections.nCopies(productIds.size(), "?"));
        try (PreparedStatement s = c.prepareStatement("SELECT id, active FROM products WHERE id IN (" + placeholders + ")")) {
            JdbcSupport.bind(s, new ArrayList<>(productIds));
            try (ResultSet r = s.executeQuery()) {
                Map<Long, Boolean> result = new HashMap<>();
                while (r.next()) {
                    result.put(r.getLong("id"), r.getBoolean("active"));
                }
                return result;
            }
        }
    }
}
