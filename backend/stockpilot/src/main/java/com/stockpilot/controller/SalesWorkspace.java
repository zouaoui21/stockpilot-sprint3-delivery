package com.stockpilot.controller;

import com.stockpilot.model.Customer;
import com.stockpilot.model.Sale;
import com.stockpilot.model.SaleLine;
import com.stockpilot.model.SaleableProduct;
import com.stockpilot.model.Warehouse;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.ProductQuantity;
import com.stockpilot.service.ReferenceDataService;
import com.stockpilot.service.SaleInput;
import com.stockpilot.service.SalesService;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/** Checkout with live availability (F15), automatic invoice (F16) and sales history. */
public final class SalesWorkspace {
    private record CartLine(SaleableProduct product, int quantity) {
        BigDecimal total() {
            return product.salePrice().multiply(BigDecimal.valueOf(quantity));
        }
    }

    private final SalesService service;
    private final ReferenceDataService referenceData;
    private final SessionContext session;
    private final VBox root;
    private final ComboBox<Warehouse> warehouse = Ui.combo("Warehouse", w -> w.code() + " — " + w.name());
    private final ComboBox<Customer> customer = Ui.combo("Counter sale (no named customer)", Customer::name);
    private final ComboBox<SaleableProduct> product = Ui.combo("Select a product",
            p -> p.sku() + " — " + p.name() + " — " + Ui.amount(p.salePrice()) + " — " + p.available() + " available");
    private final TextField quantity = Ui.field("Qty");
    private final TableView<CartLine> cart = Ui.table("The cart is empty. Choose a warehouse, then add products.");
    private final Label total = new Label("Total: 0.000");
    private final TableView<Sale> history = Ui.table("No sales recorded.");
    private final TextField historySearch = Ui.search("Search sale, invoice or customer", this::refreshHistory);
    private final Label status = Ui.status();

    public SalesWorkspace(SalesService service, ReferenceDataService referenceData, SessionContext session) {
        this.service = service;
        this.referenceData = referenceData;
        this.session = session;
        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        if (session.hasPermission("SALE_CREATE")) {
            tabs.getTabs().add(new Tab("Checkout", checkout()));
        }
        tabs.getTabs().add(new Tab("Sales history", historyTab()));
        tabs.getSelectionModel().selectedItemProperty().addListener((obs, old, tab) -> {
            if (tab != null && tab.getText().equals("Sales history")) {
                refreshHistory();
            }
        });
        root = Ui.workspace(Ui.header("Sales & checkout",
                "Build a multi-product sale. Stock is checked again when the sale is completed; if any line is short, "
                        + "nothing is recorded."), tabs, status);
        if (session.hasPermission("SALE_CREATE")) {
            loadCheckoutData();
        } else {
            refreshHistory();
        }
    }

    public Node node() {
        return root;
    }

    // --------------------------------------------------------------- checkout

    private Node checkout() {
        warehouse.setPrefWidth(240);
        customer.setPrefWidth(260);
        warehouse.setOnAction(event -> warehouseChanged());
        Button counterSale = Ui.button("Counter sale", () -> customer.setValue(null));
        product.setPrefWidth(460);
        quantity.setPrefColumnCount(5);
        quantity.setOnAction(event -> addToCart());
        HBox entry = Ui.toolbar(product, quantity, Ui.button("Add to cart", this::addToCart));
        HBox.setHgrow(product, Priority.ALWAYS);

        Ui.column(cart, "SKU", l -> l.product().sku());
        Ui.column(cart, "Product", l -> l.product().name());
        Ui.numberColumn(cart, "Available", l -> l.product().available());
        Ui.numberColumn(cart, "Quantity", CartLine::quantity);
        Ui.column(cart, "Unit price", l -> Ui.amount(l.product().salePrice()));
        Ui.column(cart, "Line total", l -> Ui.amount(l.total()));
        total.getStyleClass().add("workspace-heading");
        Button remove = Ui.button("Remove line", () -> {
            cart.getItems().remove(cart.getSelectionModel().getSelectedItem());
            updateTotal();
        });
        Button clear = Ui.button("Clear cart", () -> {
            cart.getItems().clear();
            updateTotal();
        });
        Button complete = Ui.visibleIf(Ui.primary("Complete sale", this::completeSale),
                session.hasPermission("SALE_COMPLETE"));
        return Ui.workspace(
                Ui.toolbar(new Label("From"), warehouse, new Label("Customer"), customer, counterSale),
                entry, cart, Ui.toolbar(remove, clear, total, complete));
    }

    private void loadCheckoutData() {
        Ui.run(status, "Loading warehouses...", () -> new Object[]{referenceData.warehouses("", false),
                session.hasPermission("CUSTOMER_VIEW") ? service.customers("", false) : List.<Customer>of()}, data -> {
            @SuppressWarnings("unchecked") List<Warehouse> warehouses = (List<Warehouse>) data[0];
            @SuppressWarnings("unchecked") List<Customer> customers = (List<Customer>) data[1];
            warehouse.getItems().setAll(warehouses);
            customer.getItems().setAll(customers);
            if (warehouses.size() == 1) {
                warehouse.setValue(warehouses.getFirst());
                warehouseChanged();
            }
            status.setText(warehouses.isEmpty() ? "Create an active warehouse before selling." : "");
        });
    }

    private void warehouseChanged() {
        if (!cart.getItems().isEmpty()) {
            cart.getItems().clear();
            updateTotal();
            status.setText("The cart was cleared because the warehouse changed.");
        }
        loadProducts();
    }

    private void loadProducts() {
        Warehouse selected = warehouse.getValue();
        if (selected == null) {
            product.getItems().clear();
            return;
        }
        Ui.run(status, "Loading products...", () -> service.saleableProducts(selected.id(), ""), list -> {
            product.getItems().setAll(list);
            status.setText(list.stream().filter(p -> p.available() > 0).count() + " product(s) in stock in "
                    + selected.code() + ".");
        });
    }

    private void addToCart() {
        try {
            SaleableProduct selected = product.getValue();
            if (selected == null) {
                throw new IllegalArgumentException("Choose a product.");
            }
            int qty = Ui.parseQuantity(quantity.getText().isBlank() ? "1" : quantity.getText(), "Quantity");
            int alreadyInCart = cart.getItems().stream().filter(l -> l.product().productId() == selected.productId())
                    .mapToInt(CartLine::quantity).sum();
            int newQuantity = alreadyInCart + qty;
            if (qty <= 0) {
                throw new IllegalArgumentException("Enter a quantity greater than zero.");
            }
            if (newQuantity > selected.available()) {
                throw new IllegalArgumentException("Only " + selected.available() + " unit(s) of " + selected.sku()
                        + " are available in this warehouse.");
            }
            cart.getItems().removeIf(l -> l.product().productId() == selected.productId());
            cart.getItems().add(new CartLine(selected, newQuantity));
            product.setValue(null);
            quantity.clear();
            updateTotal();
        } catch (IllegalArgumentException exception) {
            Ui.error(exception.getMessage());
        }
    }

    private void updateTotal() {
        BigDecimal sum = cart.getItems().stream().map(CartLine::total).reduce(BigDecimal.ZERO, BigDecimal::add);
        total.setText("Total: " + Ui.amount(sum));
    }

    private void completeSale() {
        if (warehouse.getValue() == null || cart.getItems().isEmpty()) {
            Ui.error("Choose a warehouse and add at least one product.");
            return;
        }
        SaleInput input = new SaleInput(warehouse.getValue().id(),
                customer.getValue() == null ? null : customer.getValue().id(),
                cart.getItems().stream().map(l -> new ProductQuantity(l.product().productId(), l.quantity())).toList());
        if (!Ui.confirm("Complete this sale for " + total.getText().replace("Total: ", "") + "?")) {
            return;
        }
        Ui.run(status, "Completing sale...", () -> service.completeSale(input), result -> {
            cart.getItems().clear();
            customer.setValue(null);
            updateTotal();
            loadProducts();
            status.setText("Sale " + result.sale().number() + " completed. Invoice " + result.invoice().number() + ".");
            if (session.hasPermission("INVOICE_VIEW")) {
                Ui.run(null, "", () -> service.invoiceDocument(result.sale().id()), InvoiceViewer::show);
            }
        });
    }

    // ---------------------------------------------------------------- history

    private Node historyTab() {
        Ui.column(history, "Sale", Sale::saleNumber);
        Ui.column(history, "Invoice", s -> Ui.text(s.invoiceNumber()));
        Ui.column(history, "Date", s -> Ui.dateTime(s.soldAt()));
        Ui.column(history, "Customer", s -> s.customerName() == null ? "Counter sale" : s.customerName());
        Ui.column(history, "Warehouse", Sale::warehouseName);
        Ui.column(history, "Total", s -> Ui.amount(s.totalAmount()));
        Ui.column(history, "Sold by", Sale::soldBy);
        Button invoice = Ui.visibleIf(Ui.button("View invoice", this::viewInvoice), session.hasPermission("INVOICE_VIEW"));
        return Ui.workspace(Ui.toolbar(historySearch, Ui.button("Search", this::refreshHistory),
                Ui.button("View lines", this::viewLines), invoice), history);
    }

    private void refreshHistory() {
        Ui.run(status, "Loading sales...", () -> service.sales(historySearch.getText()), list -> {
            history.getItems().setAll(list);
            status.setText(list.size() + " sale(s).");
        });
    }

    private void viewLines() {
        Sale sale = history.getSelectionModel().getSelectedItem();
        if (sale == null) {
            Ui.info("Select a sale first.");
            return;
        }
        Ui.run(status, "Loading lines...", () -> service.saleLines(sale.id()), lines -> Ui.showTable(
                "Sale " + sale.saleNumber(), Ui.dateTime(sale.soldAt()) + " · " + sale.warehouseName(), lines,
                List.of(Ui.col("SKU", SaleLine::sku), Ui.col("Product", SaleLine::productName),
                        Ui.col("Quantity", l -> String.valueOf(l.quantity())),
                        Ui.col("Returned", l -> String.valueOf(l.returnedQuantity())),
                        Ui.col("Unit price", l -> Ui.amount(l.unitPrice())),
                        Ui.col("Line total", l -> Ui.amount(l.lineTotal())))));
    }

    private void viewInvoice() {
        Sale sale = history.getSelectionModel().getSelectedItem();
        if (sale == null) {
            Ui.info("Select a sale first.");
            return;
        }
        Ui.run(status, "Loading invoice...", () -> service.invoiceDocument(sale.id()), InvoiceViewer::show);
    }
}
