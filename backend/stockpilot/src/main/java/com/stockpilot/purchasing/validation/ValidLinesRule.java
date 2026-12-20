package com.stockpilot.purchasing.validation;

import com.stockpilot.service.PurchaseOrderLineInput;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public class ValidLinesRule extends OrderValidationHandler {
    static final int MAX_QUANTITY = 1_000_000;
    private static final BigDecimal MAX_COST = new BigDecimal("9999999999");

    @Override
    protected void check(OrderValidationContext context, List<String> problems) {
        List<PurchaseOrderLineInput> lines = context.order().lines();
        if (lines == null || lines.isEmpty()) {
            problems.add("Add at least one product line.");
            return;
        }
        Set<Long> seen = new HashSet<>();
        int number = 0;
        for (PurchaseOrderLineInput line : lines) {
            number++;
            String prefix = "Line " + number + ": ";
            Boolean active = context.productActive().get(line.productId());
            if (active == null) {
                problems.add(prefix + "choose a product.");
            } else if (!active) {
                problems.add(prefix + "the product is inactive.");
            }
            if (!seen.add(line.productId())) {
                problems.add(prefix + "the same product appears more than once; combine the quantities.");
            }
            if (line.quantity() <= 0 || line.quantity() > MAX_QUANTITY) {
                problems.add(prefix + "the quantity must be between 1 and " + MAX_QUANTITY + ".");
            }
            BigDecimal cost = line.unitCost();
            if (cost == null || cost.signum() < 0 || cost.compareTo(MAX_COST) > 0) {
                problems.add(prefix + "the unit cost must be zero or greater.");
            } else if (cost.stripTrailingZeros().scale() > 4) {
                problems.add(prefix + "the unit cost can have at most 4 decimal places.");
            }
        }
    }
}
