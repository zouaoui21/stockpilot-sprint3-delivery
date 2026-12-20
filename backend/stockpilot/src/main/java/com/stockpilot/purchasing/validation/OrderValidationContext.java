package com.stockpilot.purchasing.validation;

import com.stockpilot.service.PurchaseOrderInput;

import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

/**
 * Everything the validation rules need, loaded once by the service. Rules stay pure and unit-testable.
 * An empty Optional means the record does not exist; a present value tells whether it is active.
 */
public record OrderValidationContext(PurchaseOrderInput order, LocalDate orderDate,
                                     Optional<Boolean> supplierActive, Optional<Boolean> warehouseActive,
                                     Map<Long, Boolean> productActive) {
    public OrderValidationContext {
        productActive = Map.copyOf(productActive);
    }
}
