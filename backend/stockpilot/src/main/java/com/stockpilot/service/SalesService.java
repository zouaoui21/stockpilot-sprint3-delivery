package com.stockpilot.service;

import com.stockpilot.command.CommandExecutor;
import com.stockpilot.command.CompleteSaleCommand;
import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.document.InvoiceDocument;
import com.stockpilot.model.Customer;
import com.stockpilot.model.Sale;
import com.stockpilot.model.SaleLine;
import com.stockpilot.model.SaleableProduct;
import com.stockpilot.model.SalesInvoice;
import com.stockpilot.repository.LookupRepository;
import com.stockpilot.repository.SalesRepository;
import com.stockpilot.security.SessionContext;

import java.math.BigDecimal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Customers, checkout, sales history and sales invoices. */
public class SalesService extends ServiceSupport {
    static final int MAX_LINE_QUANTITY = 100_000;

    private final SalesRepository repository;
    private final LookupRepository lookups;
    private final InventoryService inventory;
    private final CommandExecutor executor;

    public SalesService(SalesRepository repository, LookupRepository lookups, InventoryService inventory,
                        CommandExecutor executor, ConnectionProvider connections, TransactionManager transactions,
                        SessionContext session) {
        super(connections, transactions, session);
        this.repository = repository;
        this.lookups = lookups;
        this.inventory = inventory;
        this.executor = executor;
    }

    // -------------------------------------------------------------- customers

    public List<Customer> customers(String search, boolean includeInactive) {
        authorize("CUSTOMER_VIEW");
        return read(c -> repository.customers(c, search, includeInactive));
    }

    public long saveCustomer(Long id, CustomerInput input) {
        authorize(id == null ? "CUSTOMER_CREATE" : "CUSTOMER_EDIT");
        String name = Text.required(input.name(), "Customer name", 150);
        String email = Text.optional(input.email(), "Email", 254);
        if (email != null && !email.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$")) {
            throw new BusinessRuleException("Enter a valid email address.");
        }
        CustomerInput clean = new CustomerInput(name, email, Text.optional(input.phone(), "Phone", 40),
                Text.optional(input.address(), "Address", 5000));
        return write(c -> repository.saveCustomer(c, id, clean));
    }

    public void setCustomerActive(long id, boolean active) {
        authorize("CUSTOMER_EDIT");
        write(c -> {
            repository.setCustomerActive(c, id, active);
            return null;
        });
    }

    // --------------------------------------------------------------- checkout

    /** Active products with their price and the quantity available in the chosen warehouse. */
    public List<SaleableProduct> saleableProducts(long warehouseId, String search) {
        authorize("SALE_CREATE");
        return read(c -> repository.saleableProducts(c, warehouseId, search));
    }

    public CompleteSaleCommand.Result completeSale(SaleInput input) {
        authorize("SALE_CREATE");
        if (input == null || input.warehouseId() == null) {
            throw new BusinessRuleException("Choose the warehouse the goods leave from.");
        }
        if (input.lines().isEmpty()) {
            throw new BusinessRuleException("Add at least one product to the sale.");
        }
        Set<Long> products = new HashSet<>();
        for (ProductQuantity line : input.lines()) {
            if (!products.add(line.productId())) {
                throw new BusinessRuleException("Each product can appear only once in the cart; change its quantity instead.");
            }
            if (line.quantity() <= 0 || line.quantity() > MAX_LINE_QUANTITY) {
                throw new BusinessRuleException("Quantities must be between 1 and " + MAX_LINE_QUANTITY + ".");
            }
        }
        return executor.execute(new CompleteSaleCommand(input, repository, lookups, inventory));
    }

    // ---------------------------------------------------------------- history

    public List<Sale> sales(String search) {
        authorize("SALE_VIEW");
        return read(c -> repository.sales(c, search));
    }

    public List<SaleLine> saleLines(long saleId) {
        authorize("SALE_VIEW");
        return read(c -> repository.saleLines(c, saleId));
    }

    public List<SalesInvoice> invoices(String search) {
        authorize("INVOICE_VIEW");
        return read(c -> repository.invoices(c, search));
    }

    public InvoiceDocument invoiceDocument(long saleId) {
        authorize("INVOICE_VIEW");
        return read(c -> {
            Sale sale = repository.sale(c, saleId)
                    .orElseThrow(() -> new BusinessRuleException("The sale no longer exists."));
            if (sale.invoiceNumber() == null) {
                throw new BusinessRuleException("No invoice was issued for this sale.");
            }
            List<SaleLine> lines = repository.saleLines(c, saleId);
            InvoiceDocument.Builder builder = InvoiceDocument.builder()
                    .number(sale.invoiceNumber())
                    .sale(sale.saleNumber())
                    .issuedAt(sale.soldAt())
                    .customer(sale.customerName())
                    .warehouse(sale.warehouseName())
                    .soldBy(sale.soldBy());
            BigDecimal refunded = BigDecimal.ZERO;
            for (SaleLine line : lines) {
                builder.line(line.sku(), line.productName(), line.quantity(), line.unitPrice());
                refunded = refunded.add(line.unitPrice().multiply(BigDecimal.valueOf(line.returnedQuantity())));
            }
            return builder.refunded(refunded.setScale(3, java.math.RoundingMode.HALF_UP)).build();
        });
    }
}
