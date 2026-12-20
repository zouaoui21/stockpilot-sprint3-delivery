package com.stockpilot.repository;

import com.stockpilot.model.Customer;
import com.stockpilot.model.SaleableProduct;
import com.stockpilot.model.Sale;
import com.stockpilot.model.SaleLine;
import com.stockpilot.model.SalesInvoice;
import com.stockpilot.service.CustomerInput;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;

public interface SalesRepository {
    record ProductPrice(String sku, String name, BigDecimal salePrice, boolean active) {
    }

    List<Customer> customers(Connection connection, String search, boolean includeInactive) throws SQLException;

    long saveCustomer(Connection connection, Long id, CustomerInput input) throws SQLException;

    void setCustomerActive(Connection connection, long id, boolean active) throws SQLException;

    List<SaleableProduct> saleableProducts(Connection connection, long warehouseId, String search) throws SQLException;

    Map<Long, ProductPrice> productPrices(Connection connection, Collection<Long> productIds) throws SQLException;

    DocumentId insertSale(Connection connection, long warehouseId, Long customerId, BigDecimal total, long userId)
            throws SQLException;

    long insertSaleLine(Connection connection, long saleId, long productId, int quantity, BigDecimal unitPrice,
                        BigDecimal unitCost, BigDecimal lineTotal) throws SQLException;

    DocumentId insertInvoice(Connection connection, long saleId, BigDecimal total) throws SQLException;

    /** Locks the sales row so concurrent returns on the same sale are serialized. */
    boolean lockSale(Connection connection, long saleId) throws SQLException;

    Optional<Sale> sale(Connection connection, long saleId) throws SQLException;

    List<Sale> sales(Connection connection, String search) throws SQLException;

    List<SaleLine> saleLines(Connection connection, long saleId) throws SQLException;

    List<SalesInvoice> invoices(Connection connection, String search) throws SQLException;
}
