package com.stockpilot.purchasing.validation;

import java.util.List;

public class SupplierActiveRule extends OrderValidationHandler {
    @Override
    protected void check(OrderValidationContext context, List<String> problems) {
        if (context.supplierActive().isEmpty()) {
            problems.add("Choose a supplier.");
        } else if (!context.supplierActive().get()) {
            problems.add("The selected supplier is inactive.");
        }
    }
}
