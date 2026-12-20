package com.stockpilot.purchasing.validation;

import com.stockpilot.service.BusinessRuleException;
import com.stockpilot.service.PurchaseOrderInput;
import com.stockpilot.service.PurchaseOrderLineInput;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

class OrderValidationChainTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 1);
    private final OrderValidationHandler chain = OrderValidationHandler.defaultChain();

    private static OrderValidationContext context(PurchaseOrderInput input, Optional<Boolean> supplier,
                                                  Optional<Boolean> warehouse, Map<Long, Boolean> products) {
        return new OrderValidationContext(input, TODAY, supplier, warehouse, products);
    }

    private static PurchaseOrderInput order(LocalDate expected, PurchaseOrderLineInput... lines) {
        return new PurchaseOrderInput(1L, 2L, expected, null, List.of(lines));
    }

    @Test
    void acceptsAValidOrder() {
        var input = order(TODAY.plusDays(3), new PurchaseOrderLineInput(10, 5, new BigDecimal("2.5")));
        assertDoesNotThrow(() -> chain.validate(context(input, Optional.of(true), Optional.of(true), Map.of(10L, true))));
    }

    @Test
    void everyRuleInTheChainReportsItsProblem() {
        var input = order(TODAY.minusDays(1),
                new PurchaseOrderLineInput(10, 0, new BigDecimal("1")),
                new PurchaseOrderLineInput(10, 1, new BigDecimal("-1")),
                new PurchaseOrderLineInput(11, 1, new BigDecimal("1.12345")));
        List<String> problems = chain.collect(context(input, Optional.of(false), Optional.empty(),
                Map.of(10L, true, 11L, false)));
        assertTrue(problems.contains("The selected supplier is inactive."));
        assertTrue(problems.contains("Choose a destination warehouse."));
        assertTrue(problems.stream().anyMatch(p -> p.contains("expected delivery date")));
        assertTrue(problems.stream().anyMatch(p -> p.startsWith("Line 1: the quantity")));
        assertTrue(problems.stream().anyMatch(p -> p.startsWith("Line 2: the same product")));
        assertTrue(problems.stream().anyMatch(p -> p.startsWith("Line 2: the unit cost must be zero")));
        assertTrue(problems.stream().anyMatch(p -> p.equals("Line 3: the product is inactive.")));
        assertTrue(problems.stream().anyMatch(p -> p.startsWith("Line 3: the unit cost can have at most 4")));
    }

    @Test
    void emptyOrdersAreRejectedWithOneMessage() {
        BusinessRuleException error = assertThrows(BusinessRuleException.class, () -> chain.validate(
                context(order(null), Optional.of(true), Optional.of(true), Map.of())));
        assertEquals("Add at least one product line.", error.getMessage());
    }

    @Test
    void customChainsRunOnlyTheirRules() {
        OrderValidationHandler supplierOnly = OrderValidationHandler.chain(new SupplierActiveRule());
        assertEquals(List.of("Choose a supplier."),
                supplierOnly.collect(context(order(null), Optional.empty(), Optional.empty(), Map.of())));
    }
}
