package com.stockpilot.purchasing.validation;

import com.stockpilot.service.BusinessRuleException;

import java.util.ArrayList;
import java.util.List;

/**
 * Chain of Responsibility: each rule checks one concern, records its problems and hands the order to the next
 * rule. Every rule runs, so the user sees all problems at once instead of fixing them one by one.
 */
public abstract class OrderValidationHandler {
    private OrderValidationHandler next;

    /** Builds a chain from the given handlers, in order, and returns its head. */
    public static OrderValidationHandler chain(OrderValidationHandler first, OrderValidationHandler... rest) {
        OrderValidationHandler current = first;
        for (OrderValidationHandler handler : rest) {
            current.next = handler;
            current = handler;
        }
        return first;
    }

    /** The default purchase-order rules in their evaluation order. */
    public static OrderValidationHandler defaultChain() {
        return chain(new SupplierActiveRule(), new WarehouseActiveRule(), new ExpectedDateRule(), new ValidLinesRule());
    }

    public final List<String> collect(OrderValidationContext context) {
        List<String> problems = new ArrayList<>();
        handle(context, problems);
        return problems;
    }

    public final void validate(OrderValidationContext context) {
        List<String> problems = collect(context);
        if (!problems.isEmpty()) {
            throw new BusinessRuleException(String.join("\n", problems));
        }
    }

    private void handle(OrderValidationContext context, List<String> problems) {
        check(context, problems);
        if (next != null) {
            next.handle(context, problems);
        }
    }

    protected abstract void check(OrderValidationContext context, List<String> problems);
}
