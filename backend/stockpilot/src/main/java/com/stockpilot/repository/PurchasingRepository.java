package com.stockpilot.repository;

import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.GoodsReceipt;
import com.stockpilot.model.PurchaseOrder;
import com.stockpilot.model.PurchaseOrderLine;
import com.stockpilot.model.PurchaseOrderStatus;
import com.stockpilot.model.SupplierInvoice;
import com.stockpilot.service.PurchaseOrderInput;
import com.stockpilot.service.SupplierInvoiceInput;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PurchasingRepository {
    DocumentId insertOrder(Connection connection, PurchaseOrderInput input, LocalDate orderDate, long userId)
            throws SQLException;

    void updateOrderHeader(Connection connection, long orderId, PurchaseOrderInput input) throws SQLException;

    void replaceLines(Connection connection, long orderId, PurchaseOrderInput input) throws SQLException;

    /** Locks the purchase_orders row (FOR UPDATE) and returns its status. */
    Optional<PurchaseOrderStatus> lockOrder(Connection connection, long orderId) throws SQLException;

    Optional<PurchaseOrder> order(Connection connection, long orderId) throws SQLException;

    List<PurchaseOrder> orders(Connection connection, String search, PurchaseOrderStatus status) throws SQLException;

    List<PurchaseOrderLine> lines(Connection connection, long orderId) throws SQLException;

    void updateStatus(Connection connection, long orderId, PurchaseOrderStatus status, long userId, String reason)
            throws SQLException;

    DocumentId insertReceipt(Connection connection, long orderId, long warehouseId, String notes, long userId)
            throws SQLException;

    void insertReceiptLine(Connection connection, long receiptId, long orderLineId, long productId, int quantity,
                           BigDecimal unitCost) throws SQLException;

    void addReceivedQuantity(Connection connection, long orderLineId, int quantity) throws SQLException;

    List<GoodsReceipt> receipts(Connection connection, String search, Long orderId) throws SQLException;

    List<DocumentLine> receiptLines(Connection connection, long receiptId) throws SQLException;

    long insertSupplierInvoice(Connection connection, SupplierInvoiceInput input, long userId) throws SQLException;

    List<SupplierInvoice> supplierInvoices(Connection connection, String search, Long orderId) throws SQLException;
}
