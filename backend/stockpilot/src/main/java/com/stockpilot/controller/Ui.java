package com.stockpilot.controller;

import javafx.application.Platform;
import javafx.beans.property.ReadOnlyObjectWrapper;
import javafx.beans.property.SimpleStringProperty;
import javafx.concurrent.Task;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;
import javafx.util.StringConverter;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Shared building blocks for the Sprint 2 workspaces: background tasks that respect the JavaFX thread,
 * dialogs, table columns and formatting. Controllers only call services; they never touch SQL.
 */
final class Ui {
    static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");
    static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyy-MM-dd");

    private Ui() {
    }

    // ------------------------------------------------------------- threading

    /** Runs {@code work} off the JavaFX thread, then {@code success} on it. Errors are shown in a dialog. */
    static <T> void run(Label status, String message, Supplier<T> work, Consumer<T> success) {
        if (status != null) {
            status.setText(message);
        }
        Task<T> task = new Task<>() {
            @Override
            protected T call() {
                return work.get();
            }
        };
        task.setOnSucceeded(event -> success.accept(task.getValue()));
        task.setOnFailed(event -> {
            if (status != null) {
                status.setText("Action failed.");
            }
            error(task.getException() == null ? null : task.getException().getMessage());
        });
        Thread thread = new Thread(task, "stockpilot-operation");
        thread.setDaemon(true);
        thread.start();
    }

    static void runAction(Label status, String message, Runnable work, Runnable success) {
        run(status, message, () -> {
            work.run();
            return Boolean.TRUE;
        }, ignored -> success.run());
    }

    // ---------------------------------------------------------------- dialogs

    static void error(String message) {
        Platform.runLater(() -> {
            Alert alert = new Alert(Alert.AlertType.ERROR,
                    message == null ? "The requested action could not be completed." : message, ButtonType.OK);
            alert.setHeaderText("StockPilot");
            alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
            alert.showAndWait();
        });
    }

    static void info(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        alert.setHeaderText(null);
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        alert.showAndWait();
    }

    static boolean confirm(String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.CANCEL, ButtonType.OK);
        alert.setHeaderText(null);
        alert.getDialogPane().setMinHeight(Region.USE_PREF_SIZE);
        return alert.showAndWait().filter(button -> button == ButtonType.OK).isPresent();
    }

    static Optional<String> askText(String title, String prompt) {
        TextInputDialog dialog = new TextInputDialog();
        dialog.setTitle(title);
        dialog.setHeaderText(null);
        dialog.setContentText(prompt);
        return dialog.showAndWait().map(String::trim);
    }

    /** Lets the user pick one item from a list, shown with a readable label. */
    static <T> Optional<T> choose(String title, String header, List<T> items, Function<T, String> label) {
        ComboBox<T> box = combo("Select", label);
        box.getItems().setAll(items);
        box.setPrefWidth(520);
        if (!items.isEmpty()) {
            box.setValue(items.getFirst());
        }
        Dialog<T> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.setHeaderText(header);
        dialog.getDialogPane().getButtonTypes().addAll(ButtonType.CANCEL, ButtonType.OK);
        dialog.getDialogPane().setContent(box);
        dialog.setResultConverter(button -> button == ButtonType.OK ? box.getValue() : null);
        return dialog.showAndWait();
    }

    /** A row of action buttons that wraps when the window is narrow. */
    static javafx.scene.layout.FlowPane actions(Node... nodes) {
        javafx.scene.layout.FlowPane pane = new javafx.scene.layout.FlowPane(8, 8, nodes);
        pane.setAlignment(Pos.CENTER_LEFT);
        return pane;
    }

    /** Read-only table of rows in a simple dialog. */
    static <T> void showTable(String title, String subtitle, List<T> rows, List<Col<T>> columns) {
        TableView<T> table = table("No lines.");
        columns.forEach(column -> column(table, column.title(), column.value()));
        table.getItems().setAll(rows);
        table.setPrefSize(760, 360);
        Label caption = new Label(subtitle);
        caption.getStyleClass().add("text-secondary");
        caption.setWrapText(true);
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle(title);
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().setContent(new VBox(10, caption, table));
        dialog.setResizable(true);
        dialog.showAndWait();
    }

    record Col<T>(String title, Function<T, String> value) {
    }

    static <T> Col<T> col(String title, Function<T, String> value) {
        return new Col<>(title, value);
    }

    // ----------------------------------------------------------------- layout

    static VBox header(String title, String subtitle) {
        Label heading = new Label(title);
        heading.getStyleClass().add("workspace-heading");
        Label caption = new Label(subtitle);
        caption.getStyleClass().add("text-secondary");
        caption.setWrapText(true);
        return new VBox(4, heading, caption);
    }

    static HBox toolbar(Node... nodes) {
        HBox box = new HBox(10, nodes);
        box.setAlignment(Pos.CENTER_LEFT);
        for (Node node : nodes) {
            if (node.getProperties().containsKey("grow")) {
                HBox.setHgrow(node, Priority.ALWAYS);
            }
        }
        return box;
    }

    static VBox workspace(Node... nodes) {
        VBox root = new VBox(14, nodes);
        root.setPadding(new Insets(4));
        for (Node node : nodes) {
            if (node instanceof TableView<?> || node instanceof TabPane) {
                VBox.setVgrow(node, Priority.ALWAYS);
            }
        }
        return root;
    }

    static Button primary(String text, Runnable action) {
        Button button = new Button(text);
        button.getStyleClass().add("primary-button");
        button.setOnAction(event -> action.run());
        return button;
    }

    static Button button(String text, Runnable action) {
        Button button = new Button(text);
        button.setOnAction(event -> action.run());
        return button;
    }

    /** Hides and unmanages a control the user has no permission for (the service still enforces the rule). */
    static <N extends Node> N visibleIf(N node, boolean visible) {
        node.setVisible(visible);
        node.setManaged(visible);
        return node;
    }

    static TextField search(String prompt, Runnable onEnter) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.setAccessibleText(prompt);
        field.setOnAction(event -> onEnter.run());
        field.getProperties().put("grow", Boolean.TRUE);
        return field;
    }

    static Label status() {
        Label label = new Label();
        label.getStyleClass().add("text-secondary");
        return label;
    }

    // ----------------------------------------------------------------- tables

    static <T> TableView<T> table(String placeholder) {
        TableView<T> table = new TableView<>();
        table.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        table.setPlaceholder(new Label(placeholder));
        return table;
    }

    static <T> TableColumn<T, String> column(TableView<T> table, String title, Function<T, String> value) {
        TableColumn<T, String> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new SimpleStringProperty(value.apply(cell.getValue())));
        table.getColumns().add(column);
        return column;
    }

    /** Numeric column that sorts by value rather than text. */
    static <T> TableColumn<T, Number> numberColumn(TableView<T> table, String title, Function<T, Number> value) {
        TableColumn<T, Number> column = new TableColumn<>(title);
        column.setCellValueFactory(cell -> new ReadOnlyObjectWrapper<>(value.apply(cell.getValue())));
        column.setStyle("-fx-alignment: CENTER-RIGHT;");
        table.getColumns().add(column);
        return column;
    }

    // ------------------------------------------------------------- formatting

    static String text(String value) {
        return value == null || value.isBlank() ? "—" : value;
    }

    static String amount(BigDecimal value) {
        return value == null ? "—" : value.setScale(3, RoundingMode.HALF_UP).toPlainString();
    }

    static String cost(BigDecimal value) {
        return value == null ? "—" : value.setScale(4, RoundingMode.HALF_UP).toPlainString();
    }

    static String dateTime(LocalDateTime value) {
        return value == null ? "—" : DATE_TIME.format(value);
    }

    static String date(LocalDate value) {
        return value == null ? "—" : DATE.format(value);
    }

    static int parseQuantity(String value, String label) {
        String text = value == null ? "" : value.trim();
        if (text.isEmpty()) {
            return 0;
        }
        try {
            return Integer.parseInt(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(label + " must be a whole number.");
        }
    }

    static BigDecimal parseAmount(String value, String label, boolean required) {
        String text = value == null ? "" : value.trim().replace(',', '.');
        if (text.isEmpty()) {
            if (required) {
                throw new IllegalArgumentException(label + " is required.");
            }
            return null;
        }
        try {
            return new BigDecimal(text);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException(label + " must be a number.");
        }
    }

    static <T> StringConverter<T> converter(Function<T, String> label) {
        return new StringConverter<>() {
            @Override
            public String toString(T value) {
                return value == null ? "" : label.apply(value);
            }

            @Override
            public T fromString(String text) {
                return null;
            }
        };
    }

    static <T> ComboBox<T> combo(String prompt, Function<T, String> label) {
        ComboBox<T> box = new ComboBox<>();
        box.setPromptText(prompt);
        box.setAccessibleText(prompt);
        box.setConverter(converter(label));
        box.setMaxWidth(Double.MAX_VALUE);
        return box;
    }

    static TextField field(String prompt) {
        TextField field = new TextField();
        field.setPromptText(prompt);
        field.setAccessibleText(prompt);
        return field;
    }
}
