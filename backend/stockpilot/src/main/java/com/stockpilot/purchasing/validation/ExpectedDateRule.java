package com.stockpilot.purchasing.validation;

import java.util.List;

public class ExpectedDateRule extends OrderValidationHandler {
    @Override
    protected void check(OrderValidationContext context, List<String> problems) {
        var expected = context.order().expectedDate();
        if (expected != null && expected.isBefore(context.orderDate())) {
            problems.add("The expected delivery date cannot be before the order date.");
        }
    }
}
