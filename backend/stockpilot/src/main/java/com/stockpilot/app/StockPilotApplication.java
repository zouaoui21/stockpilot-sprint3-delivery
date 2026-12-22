package com.stockpilot.app;

import com.stockpilot.activity.ActivityLogListener;
import com.stockpilot.command.CommandExecutor;
import com.stockpilot.controller.ActivityLogWorkspace;
import com.stockpilot.controller.CustomerWorkspace;
import com.stockpilot.controller.DashboardWorkspace;
import com.stockpilot.controller.GoodsReceiptWorkspace;
import com.stockpilot.controller.InventoryWorkspace;
import com.stockpilot.controller.InvoiceWorkspace;
import com.stockpilot.controller.LoginController;
import com.stockpilot.controller.MainShellController;
import com.stockpilot.controller.MovementHistoryWorkspace;
import com.stockpilot.controller.PurchaseOrderWorkspace;
import com.stockpilot.controller.ReferenceDataWorkspace;
import com.stockpilot.controller.ReportsWorkspace;
import com.stockpilot.controller.ReturnWorkspace;
import com.stockpilot.controller.SalesWorkspace;
import com.stockpilot.controller.StocktakeWorkspace;
import com.stockpilot.controller.TransferWorkspace;
import com.stockpilot.controller.UserManagementWorkspace;
import com.stockpilot.database.ConnectionProvider;
import com.stockpilot.database.DatabaseConfig;
import com.stockpilot.database.DatabaseInitializer;
import com.stockpilot.database.SmtpConfig;
import com.stockpilot.dashboard.DashboardFacade;
import com.stockpilot.database.TransactionManager;
import com.stockpilot.inventory.LowStockObserver;
import com.stockpilot.inventory.StockEventPublisher;
import com.stockpilot.inventory.WeightedAverageCostStrategy;
import com.stockpilot.notification.NotificationFactory;
import com.stockpilot.repository.JdbcActivityLogRepository;
import com.stockpilot.repository.JdbcDashboardRepository;
import com.stockpilot.repository.JdbcInventoryRepository;
import com.stockpilot.repository.JdbcLookupRepository;
import com.stockpilot.repository.JdbcNotificationRepository;
import com.stockpilot.repository.JdbcOperationsRepository;
import com.stockpilot.repository.JdbcPasswordRecoveryRepository;
import com.stockpilot.repository.JdbcPurchasingRepository;
import com.stockpilot.repository.JdbcReferenceDataRepository;
import com.stockpilot.repository.JdbcReportRepository;
import com.stockpilot.repository.JdbcSalesRepository;
import com.stockpilot.repository.JdbcUserManagementRepository;
import com.stockpilot.repository.JdbcUserRepository;
import com.stockpilot.report.GrossProfitReportGenerator;
import com.stockpilot.report.PurchasesReportGenerator;
import com.stockpilot.report.SalesReportGenerator;
import com.stockpilot.report.StockValuationReportGenerator;
import com.stockpilot.security.PasswordHasher;
import com.stockpilot.security.SessionContext;
import com.stockpilot.service.ActivityLogService;
import com.stockpilot.service.AuthenticationService;
import com.stockpilot.service.InventoryService;
import com.stockpilot.service.NotificationService;
import com.stockpilot.service.PasswordRecoveryService;
import com.stockpilot.service.PurchaseOrderService;
import com.stockpilot.service.ReferenceDataService;
import com.stockpilot.service.ReportService;
import com.stockpilot.service.ReturnService;
import com.stockpilot.service.SalesService;
import com.stockpilot.service.SmtpEmailSender;
import com.stockpilot.service.StocktakeService;
import com.stockpilot.service.TransferService;
import com.stockpilot.service.UserManagementService;
import javafx.application.Application;
import javafx.fxml.FXMLLoader;
import javafx.scene.Scene;
import javafx.stage.Stage;

import java.io.IOException;
import java.sql.DriverManager;
import java.time.Clock;
import java.util.List;

public class StockPilotApplication extends Application {
    private static final double WINDOW_WIDTH = 1366;
    private static final double WINDOW_HEIGHT = 840;
    private static final double MINIMUM_WINDOW_WIDTH = 1180;
    private static final double MINIMUM_WINDOW_HEIGHT = 720;
    private static final double LOGIN_WINDOW_WIDTH = 900;
    private static final double LOGIN_WINDOW_HEIGHT = 680;

    private Stage primaryStage;
    private AuthenticationService authenticationService;
    private SessionContext sessionContext;
    private ReferenceDataService referenceDataService;
    private UserManagementService userManagementService;
    private PasswordRecoveryService passwordRecoveryService;
    private InventoryService inventoryService;
    private PurchaseOrderService purchaseOrderService;
    private SalesService salesService;
    private TransferService transferService;
    private ReturnService returnService;
    private StocktakeService stocktakeService;
    private NotificationService notificationService;
    private ActivityLogService activityLogService;
    private ReportService reportService;
    private DashboardFacade dashboardFacade;

    @Override
    public void start(Stage stage) throws IOException {
        primaryStage = stage;
        ConnectionProvider connectionProvider = () -> {
            DatabaseConfig config = DatabaseConfig.load();
            return DriverManager.getConnection(config.url(), config.username(), config.password());
        };
        TransactionManager transactionManager = new TransactionManager(connectionProvider);
        sessionContext = new SessionContext();
        referenceDataService = new ReferenceDataService(new JdbcReferenceDataRepository(connectionProvider), connectionProvider, transactionManager, sessionContext);
        userManagementService = new UserManagementService(new JdbcUserManagementRepository(connectionProvider),transactionManager,sessionContext);
        PasswordHasher passwordHasher=new PasswordHasher();
        passwordRecoveryService = new PasswordRecoveryService(new JdbcPasswordRecoveryRepository(),connectionProvider,
                transactionManager,passwordHasher,()->new SmtpEmailSender(SmtpConfig.load()));
        JdbcUserRepository userRepository = new JdbcUserRepository(connectionProvider);
        authenticationService = new AuthenticationService(
                new DatabaseInitializer(connectionProvider, transactionManager),
                userRepository,
                transactionManager,
                passwordHasher);
        createSprint2Services(connectionProvider, transactionManager);

        primaryStage.setTitle("StockPilot");
        showLogin();
        stage.show();
    }

    /** Sprint 2: inventory engine, purchasing, sales, transfers, returns, stocktakes and notifications. */
    private void createSprint2Services(ConnectionProvider connections, TransactionManager transactions) {
        JdbcNotificationRepository notifications = new JdbcNotificationRepository();
        NotificationFactory notificationFactory = new NotificationFactory();
        StockEventPublisher stockEvents = new StockEventPublisher();
        stockEvents.subscribe(new LowStockObserver(notificationFactory, notifications));
        CommandExecutor commands = new CommandExecutor(transactions, sessionContext);
        JdbcLookupRepository lookups = new JdbcLookupRepository();
        JdbcPurchasingRepository purchasing = new JdbcPurchasingRepository();
        JdbcSalesRepository sales = new JdbcSalesRepository();
        JdbcOperationsRepository operations = new JdbcOperationsRepository();

        inventoryService = new InventoryService(new JdbcInventoryRepository(), new WeightedAverageCostStrategy(),
                stockEvents, connections, transactions, sessionContext);
        purchaseOrderService = new PurchaseOrderService(purchasing, lookups, inventoryService, commands,
                notificationFactory, notifications, connections, transactions, sessionContext, Clock.systemDefaultZone());
        salesService = new SalesService(sales, lookups, inventoryService, commands, connections, transactions, sessionContext);
        transferService = new TransferService(operations, inventoryService, commands, connections, transactions, sessionContext);
        returnService = new ReturnService(operations, sales, purchasing, inventoryService, commands, connections,
                transactions, sessionContext);
        stocktakeService = new StocktakeService(operations, lookups, inventoryService, commands, connections, transactions,
                sessionContext);
        notificationService = new NotificationService(notifications, connections, transactions, sessionContext);
        createSprint3Services(connections, transactions, commands);
    }

    /** Sprint 3: activity log (Observer on the command executor), reports (Strategy) and dashboard (Facade). */
    private void createSprint3Services(ConnectionProvider connections, TransactionManager transactions,
                                       CommandExecutor commands) {
        activityLogService = new ActivityLogService(new JdbcActivityLogRepository(), connections, transactions,
                sessionContext);
        commands.addListener(new ActivityLogListener(activityLogService));
        purchaseOrderService.setActivityRecorder(activityLogService);
        JdbcReportRepository reportData = new JdbcReportRepository();
        reportService = new ReportService(List.of(new SalesReportGenerator(reportData),
                new PurchasesReportGenerator(reportData), new GrossProfitReportGenerator(reportData),
                new StockValuationReportGenerator(reportData)), connections, transactions, sessionContext);
        dashboardFacade = new DashboardFacade(inventoryService, notificationService, new JdbcDashboardRepository(),
                connections, transactions, sessionContext, Clock.systemDefaultZone());
    }

    private void showLogin() {
        FXMLLoader loader = new FXMLLoader(StockPilotApplication.class.getResource("/fxml/LoginView.fxml"));
        loader.setControllerFactory(type -> {
            if (type == LoginController.class) {
                return new LoginController(authenticationService,passwordRecoveryService,sessionContext,user->showMainShell());
            }
            throw new IllegalArgumentException("Unsupported controller: " + type.getName());
        });
        setScene(loader, LOGIN_WINDOW_WIDTH, LOGIN_WINDOW_HEIGHT, 520, 520);
    }

    private void showMainShell() {
        FXMLLoader loader = new FXMLLoader(StockPilotApplication.class.getResource("/fxml/MainShell.fxml"));
        loader.setControllerFactory(type -> {
            if (type == MainShellController.class) {
                return new MainShellController(sessionContext, this::showLogin, this::loadWorkspace, notificationService);
            }
            throw new IllegalArgumentException("Unsupported controller: " + type.getName());
        });
        setScene(loader, WINDOW_WIDTH, WINDOW_HEIGHT, MINIMUM_WINDOW_WIDTH, MINIMUM_WINDOW_HEIGHT);
    }

    private javafx.scene.Node loadWorkspace(String name) {
        ReferenceDataWorkspace.Area area = switch (name) {
            case "Products" -> ReferenceDataWorkspace.Area.PRODUCTS;
            case "Categories" -> ReferenceDataWorkspace.Area.CATEGORIES;
            case "Suppliers" -> ReferenceDataWorkspace.Area.SUPPLIERS;
            case "Warehouses" -> ReferenceDataWorkspace.Area.WAREHOUSES;
            default -> null;
        };
        if(area!=null)return new ReferenceDataWorkspace(area,referenceDataService,sessionContext).node();
        return switch (name) {
            case "Users & roles" -> new UserManagementWorkspace(userManagementService, sessionContext).node();
            case "Customers" -> new CustomerWorkspace(salesService, sessionContext).node();
            case "Inventory" -> new InventoryWorkspace(inventoryService, referenceDataService, sessionContext).node();
            case "Stock movements" -> new MovementHistoryWorkspace(inventoryService, referenceDataService).node();
            case "Transfers" -> new TransferWorkspace(transferService, referenceDataService, sessionContext).node();
            case "Stocktakes" -> new StocktakeWorkspace(stocktakeService, referenceDataService, sessionContext).node();
            case "Purchase orders" -> new PurchaseOrderWorkspace(purchaseOrderService, referenceDataService, sessionContext).node();
            case "Goods receipts" -> new GoodsReceiptWorkspace(purchaseOrderService, sessionContext).node();
            case "Sales & checkout" -> new SalesWorkspace(salesService, referenceDataService, sessionContext).node();
            case "Invoices" -> new InvoiceWorkspace(salesService).node();
            case "Returns" -> new ReturnWorkspace(returnService, salesService, purchaseOrderService, sessionContext).node();
            case "Dashboard" -> new DashboardWorkspace(dashboardFacade).node();
            case "Reports" -> new ReportsWorkspace(reportService).node();
            case "Activity log" -> new ActivityLogWorkspace(activityLogService).node();
            default -> null;
        };
    }

    private void setScene(FXMLLoader loader, double width, double height, double minimumWidth,
                          double minimumHeight) {
        try {
            Scene scene = new Scene(loader.load(), width, height);
            scene.getStylesheets().add(StockPilotApplication.class
                    .getResource("/css/styles.css").toExternalForm());
            primaryStage.setMinWidth(minimumWidth);
            primaryStage.setMinHeight(minimumHeight);
            primaryStage.setScene(scene);
        } catch (IOException exception) {
            throw new IllegalStateException("A required application screen could not be loaded.", exception);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }
}
