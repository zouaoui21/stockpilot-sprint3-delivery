package com.stockpilot.repository;

import com.stockpilot.model.CustomerReturn;
import com.stockpilot.model.DocumentLine;
import com.stockpilot.model.StockTransfer;
import com.stockpilot.model.Stocktake;
import com.stockpilot.model.StocktakeLine;
import com.stockpilot.model.StocktakeStatus;
import com.stockpilot.model.SupplierReturn;
import com.stockpilot.model.SupplierReturnStatus;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Transfers, customer and supplier returns, and stocktakes. */
public interface OperationsRepository {
    record ReturnStockLine(long productId, int quantity) {
    }

    // transfers
    DocumentId insertTransfer(Connection connection, long sourceId, long destinationId, String notes, long userId)
            throws SQLException;

    void insertTransferLine(Connection connection, long transferId, long productId, int quantity, BigDecimal unitCost)
            throws SQLException;

    List<StockTransfer> transfers(Connection connection, String search) throws SQLException;

    List<DocumentLine> transferLines(Connection connection, long transferId) throws SQLException;

    // customer returns
    DocumentId insertCustomerReturn(Connection connection, long saleId, long warehouseId, String reason,
                                    BigDecimal refundAmount, long userId) throws SQLException;

    void insertCustomerReturnLine(Connection connection, long returnId, long saleLineId, long productId, int quantity,
                                  boolean restock, BigDecimal refundAmount) throws SQLException;

    List<CustomerReturn> customerReturns(Connection connection, String search) throws SQLException;

    List<DocumentLine> customerReturnLines(Connection connection, long returnId) throws SQLException;

    // supplier returns
    DocumentId insertSupplierReturn(Connection connection, long orderId, long supplierId, long warehouseId,
                                    String reason, long userId) throws SQLException;

    void insertSupplierReturnLine(Connection connection, long returnId, long orderLineId, long productId, int quantity,
                                  BigDecimal unitCost) throws SQLException;

    Optional<SupplierReturnStatus> lockSupplierReturn(Connection connection, long returnId) throws SQLException;

    Optional<SupplierReturn> supplierReturn(Connection connection, long returnId) throws SQLException;

    List<ReturnStockLine> supplierReturnStockLines(Connection connection, long returnId) throws SQLException;

    void setSupplierReturnStatus(Connection connection, long returnId, SupplierReturnStatus status, long userId)
            throws SQLException;

    List<SupplierReturn> supplierReturns(Connection connection, String search) throws SQLException;

    List<DocumentLine> supplierReturnLines(Connection connection, long returnId) throws SQLException;

    // stocktakes
    /** Locks the warehouse row so two stocktakes cannot be started for it at the same time. */
    void lockWarehouse(Connection connection, long warehouseId) throws SQLException;

    boolean hasOpenStocktake(Connection connection, long warehouseId) throws SQLException;

    DocumentId insertStocktake(Connection connection, long warehouseId, String notes, long userId) throws SQLException;

    /** Creates one line per countable product with the current system quantity as expected quantity. */
    int snapshotLines(Connection connection, long stocktakeId, long warehouseId) throws SQLException;

    Optional<StocktakeStatus> lockStocktake(Connection connection, long stocktakeId) throws SQLException;

    Optional<Stocktake> stocktake(Connection connection, long stocktakeId) throws SQLException;

    List<Stocktake> stocktakes(Connection connection, String search) throws SQLException;

    List<StocktakeLine> stocktakeLines(Connection connection, long stocktakeId) throws SQLException;

    void updateCount(Connection connection, long stocktakeId, long lineId, Integer countedQuantity) throws SQLException;

    void recordAdjustment(Connection connection, long lineId, int finalSystemQuantity, int adjustment)
            throws SQLException;

    void setStocktakeStatus(Connection connection, long stocktakeId, StocktakeStatus status, long userId)
            throws SQLException;
}
