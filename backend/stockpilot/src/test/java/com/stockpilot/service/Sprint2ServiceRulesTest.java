package com.stockpilot.service;

import com.stockpilot.command.BusinessCommand;
import com.stockpilot.command.CommandExecutor;
import com.stockpilot.model.AuthenticatedUser;
import com.stockpilot.security.AccessDeniedException;
import com.stockpilot.security.SessionContext;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Rules enforced before any database access: services are built with null repositories on purpose. */
class Sprint2ServiceRulesTest {

    private static SessionContext sessionWith(String... permissions) {
        SessionContext session = new SessionContext();
        session.signIn(new AuthenticatedUser(1, "user", "Test", "User", Set.of("TEST"), Set.of(permissions)));
        return session;
    }

    @Test
    void salesRequirePermissionAndAValidCart() {
        assertThrows(AccessDeniedException.class, () -> new SalesService(null, null, null, null, null, null,
                new SessionContext()).completeSale(new SaleInput(1L, null, List.of(new ProductQuantity(1, 1)))));
        SalesService sales = new SalesService(null, null, null, null, null, null, sessionWith("SALE_CREATE"));
        assertThrows(BusinessRuleException.class, () -> sales.completeSale(new SaleInput(null, null,
                List.of(new ProductQuantity(1, 1)))));
        assertThrows(BusinessRuleException.class, () -> sales.completeSale(new SaleInput(1L, null, List.of())));
        assertThrows(BusinessRuleException.class, () -> sales.completeSale(new SaleInput(1L, null,
                List.of(new ProductQuantity(1, 1), new ProductQuantity(1, 2)))));
        assertThrows(BusinessRuleException.class, () -> sales.completeSale(new SaleInput(1L, null,
                List.of(new ProductQuantity(1, 0)))));
    }

    @Test
    void transfersNeedTwoDifferentWarehouses() {
        TransferService transfers = new TransferService(null, null, null, null, null, sessionWith("TRANSFER_CREATE"));
        assertThrows(BusinessRuleException.class, () -> transfers.transfer(new TransferInput(1L, 1L, null,
                List.of(new ProductQuantity(1, 1)))));
        assertThrows(BusinessRuleException.class, () -> transfers.transfer(new TransferInput(1L, null, null,
                List.of(new ProductQuantity(1, 1)))));
    }

    @Test
    void stockThresholdsMustBeNonNegative() {
        InventoryService inventory = new InventoryService(null, null, null, null, null, sessionWith("STOCK_THRESHOLD_EDIT"));
        assertThrows(BusinessRuleException.class, () -> inventory.setMinimumQuantity(1, 1, -1));
    }

    @Test
    void cancellingAnOrderNeedsAReason() {
        PurchaseOrderService orders = new PurchaseOrderService(null, null, null, null, null, null, null, null,
                sessionWith("PURCHASE_ORDER_CANCEL"), java.time.Clock.systemUTC());
        assertThrows(BusinessRuleException.class, () -> orders.cancel(1, "  "));
    }

    @Test
    void returnsNeedAReasonAndStocktakeCountsCannotBeNegative() {
        ReturnService returns = new ReturnService(null, null, null, null, null, null, null,
                sessionWith("CUSTOMER_RETURN_CREATE"));
        assertThrows(BusinessRuleException.class, () -> returns.createCustomerReturn(
                new CustomerReturnInput(1, "", List.of(new CustomerReturnLineInput(1, 1, true)))));
        StocktakeService stocktakes = new StocktakeService(null, null, null, null, null, null,
                sessionWith("STOCKTAKE_CREATE"));
        assertThrows(BusinessRuleException.class, () -> stocktakes.saveCounts(1, List.of(new StocktakeCount(1, -3))));
    }

    @Test
    void commandExecutorChecksThePermissionBeforeOpeningATransaction() {
        CommandExecutor executor = new CommandExecutor(null, sessionWith("SALE_VIEW"));
        BusinessCommand<String> command = new BusinessCommand<>() {
            @Override public String permission() { return "STOCK_ADJUST"; }
            @Override public String description() { return "test"; }
            @Override public String execute(Connection connection, AuthenticatedUser user) { return "ran"; }
        };
        assertThrows(AccessDeniedException.class, () -> executor.execute(command));
    }
}
