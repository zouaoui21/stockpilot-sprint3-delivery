package com.stockpilot.controller;

import com.stockpilot.dashboard.DashboardFacade;
import com.stockpilot.dashboard.DashboardSummary;
import com.stockpilot.model.StockMovement;
import javafx.geometry.Insets;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.VBox;

/** Summary indicators and the latest stock movements (F24). Every figure comes from {@link DashboardFacade}. */
public final class DashboardWorkspace {
    private final DashboardFacade dashboard;
    private final VBox root;
    private final FlowPane cards = new FlowPane(12, 12);
    private final TableView<StockMovement> recent = Ui.table("No stock movements yet.");
    private final Label status = Ui.status();

    public DashboardWorkspace(DashboardFacade dashboard) {
        this.dashboard = dashboard;
        Ui.column(recent, "Date", m -> Ui.dateTime(m.createdAt()));
        Ui.column(recent, "Type", m -> m.type().label());
        Ui.column(recent, "SKU", StockMovement::sku);
        Ui.column(recent, "Product", StockMovement::productName);
        Ui.column(recent, "Warehouse", StockMovement::warehouseCode);
        Ui.numberColumn(recent, "Change", StockMovement::quantityChange);
        Ui.column(recent, "Reference", StockMovement::referenceCode);
        Ui.column(recent, "User", StockMovement::username);

        Label recentTitle = new Label("Recent stock movements");
        recentTitle.getStyleClass().add("workspace-heading");
        Button refresh = Ui.button("Refresh", this::refresh);
        root = Ui.workspace(
                Ui.header("Dashboard", "Key figures for the business, refreshed each time you open this page."),
                Ui.toolbar(refresh, status), cards, recentTitle, recent);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        Ui.run(status, "Loading...", dashboard::summary, this::show);
    }

    private void show(DashboardSummary summary) {
        cards.getChildren().clear();
        card("Active products", summary.activeProducts());
        card("Low-stock positions", summary.lowStockPositions());
        card("Unread alerts", summary.unreadAlerts());
        card("Open purchase orders", summary.openOrders());
        card("Sales today", summary.salesToday());
        card("Sales total today", summary.salesTodayTotal() == null ? null : Ui.amount(summary.salesTodayTotal()));
        card("Estimated stock value", summary.stockValue() == null ? null : Ui.amount(summary.stockValue()));
        recent.getItems().setAll(summary.recentMovements());
        status.setText("Up to date.");
    }

    /** A figure the user may not see is {@code null}: its card is left out rather than showing a misleading zero. */
    private void card(String title, Object value) {
        if (value == null) {
            return;
        }
        Label figure = new Label(String.valueOf(value));
        figure.setStyle("-fx-font-size: 24px; -fx-font-weight: 700; -fx-text-fill: -color-text-primary;");
        Label caption = new Label(title);
        caption.getStyleClass().add("text-secondary");
        VBox box = new VBox(4, figure, caption);
        box.setPadding(new Insets(14, 18, 14, 18));
        box.setPrefWidth(200);
        box.setStyle("-fx-background-color: -color-bg-surface; -fx-background-radius: 8; "
                + "-fx-border-color: -color-border; -fx-border-radius: 8;");
        cards.getChildren().add(box);
    }
}
