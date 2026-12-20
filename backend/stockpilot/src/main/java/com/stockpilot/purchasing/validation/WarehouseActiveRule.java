package com.stockpilot.purchasing.validation;

import java.util.List;

public class WarehouseActiveRule extends OrderValidationHandler {
    @Override
    protected void check(OrderValidationContext context, List<String> problems) {
        if (context.warehouseActive().isEmpty()) {
            problems.add("Choose a destination warehouse.");
        } else if (!context.warehouseActive().get()) {
            problems.add("The destination warehouse is inactive and cannot receive new operations.");
        }
    }
}
