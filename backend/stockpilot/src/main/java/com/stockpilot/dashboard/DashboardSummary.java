package com.stockpilot.dashboard;

import com.stockpilot.model.StockMovement;

import java.math.BigDecimal;
import java.util.List;

/**
 * The indicators of the dashboard (F24). A figure is {@code null} when the signed-in user is not allowed to see it,
 * so the screen can leave that card out instead of showing a misleading zero.
 */
public record DashboardSummary(Long activeProducts, Integer lowStockPositions, Long unreadAlerts, Long openOrders,
                               Integer salesToday, BigDecimal salesTodayTotal, BigDecimal stockValue,
                               List<StockMovement> recentMovements) {
    public DashboardSummary {
        recentMovements = recentMovements == null ? List.of() : List.copyOf(recentMovements);
    }
}
