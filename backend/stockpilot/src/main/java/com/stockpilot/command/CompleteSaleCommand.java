package com.stockpilot.command;

import com.stockpilot.inventory.StockKey;
import com.stockpilot.inventory.StockReference;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.model.MovementType;
import com.stockpilot.repository.DocumentId;
import com.stockpilot.repository.LookupRepository;
import com.stockpilot.repository.LookupRepository.Entity;
import com.stockpilot.repository.SalesRepository;
import com.stockpilot.repository.SalesRepository.ProductPrice;
import com.stockpilot.service.BusinessRuleException;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.InventoryService.StockLocks;
import com.stockpilot.service.ProductQuantity;
import com.stockpilot.service.SaleInput;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.Optional;

/**
 * Completes a sale atomically: checks availability, records the sale with the prices and costs of the moment,
 * decreases stock, writes SALE movements (which may raise low-stock alerts) and issues the invoice.
 * If any line lacks stock, nothing at all is saved.
 */
public class CompleteSaleCommand implements BusinessCommand<CompleteSaleCommand.Result> {
    public record Result(DocumentId sale, DocumentId invoice, BigDecimal total) {
    }

    private final SaleInput input;
    private final SalesRepository sales;
    private final LookupRepository lookups;
    private final InventoryService inventory;

    /** @param input already checked for shape by the service (lines present, distinct products, positive quantities) */
    public CompleteSaleCommand(SaleInput input, SalesRepository sales, LookupRepository lookups,
                               InventoryService inventory) {
        this.input = input;
        this.sales = sales;
        this.lookups = lookups;
        this.inventory = inventory;
    }

    @Override
    public String permission() {
        return "SALE_COMPLETE";
    }

    @Override
    public String description() {
        return "Complete sale";
    }

    @Override
    public Result execute(Connection c, AuthenticatedUser user) throws SQLException {
        long warehouseId = input.warehouseId();
        if (input.customerId() != null) {
            Optional<Boolean> customer = lookups.isActive(c, Entity.CUSTOMER, input.customerId());
            if (customer.isEmpty() || !customer.get()) {
                throw new BusinessRuleException("The selected customer is inactive or no longer exists.");
            }
        }
        Map<Long, ProductPrice> prices = sales.productPrices(c,
                input.lines().stream().map(ProductQuantity::productId).toList());
        BigDecimal total = BigDecimal.ZERO;
        for (ProductQuantity line : input.lines()) {
            ProductPrice price = prices.get(line.productId());
            if (price == null || !price.active()) {
                throw new BusinessRuleException("A product in the cart is inactive or no longer exists.");
            }
            total = total.add(lineTotal(price.salePrice(), line.quantity()));
        }

        StockLocks locks = inventory.lock(c, input.lines().stream()
                .map(line -> new StockKey(line.productId(), warehouseId)).toList());
        for (ProductQuantity line : input.lines()) {
            StockKey key = new StockKey(line.productId(), warehouseId);
            if (locks.quantity(key) < line.quantity()) {
                throw new BusinessRuleException("Not enough stock for " + locks.label(key) + ": "
                        + locks.quantity(key) + " available, " + line.quantity() + " in the cart.");
            }
        }

        DocumentId sale = sales.insertSale(c, warehouseId, input.customerId(), total, user.id());
        StockReference reference = new StockReference("SALE", sale.id(), sale.number());
        for (ProductQuantity line : input.lines()) {
            ProductPrice price = prices.get(line.productId());
            BigDecimal unitCost = inventory.issue(c, user, locks, new StockKey(line.productId(), warehouseId),
                    line.quantity(), MovementType.SALE, reference, null);
            sales.insertSaleLine(c, sale.id(), line.productId(), line.quantity(), price.salePrice(), unitCost,
                    lineTotal(price.salePrice(), line.quantity()));
        }
        DocumentId invoice = sales.insertInvoice(c, sale.id(), total);
        return new Result(sale, invoice, total);
    }

    static BigDecimal lineTotal(BigDecimal unitPrice, int quantity) {
        return unitPrice.multiply(BigDecimal.valueOf(quantity)).setScale(3, RoundingMode.HALF_UP);
    }
}
