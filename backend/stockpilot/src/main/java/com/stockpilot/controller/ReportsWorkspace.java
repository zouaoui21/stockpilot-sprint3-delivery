package com.stockpilot.controller;

import com.stockpilot.report.ReportTable;
import com.stockpilot.report.ReportType;
import com.stockpilot.report.export.CsvReportExporter;
import com.stockpilot.service.ReportService;
import javafx.beans.property.SimpleStringProperty;
import javafx.scene.Node;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableCell;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Sales, purchases, gross profit and stock value reports, with CSV export (F25, F27). */
public final class ReportsWorkspace {
    private static final String COMMA_CHOICE = "Comma (,)";
    private static final String SEMICOLON_CHOICE = "Semicolon (;) for Excel in French";

    private final ReportService reports;
    private final VBox root;
    private final ComboBox<ReportType> type = Ui.combo("Report", ReportType::label);
    private final DatePicker from = new DatePicker(LocalDate.now().withDayOfMonth(1));
    private final DatePicker to = new DatePicker(LocalDate.now());
    private final ComboBox<String> separator = Ui.combo("Separator", choice -> choice);
    private final TableView<List<String>> table = Ui.table("Choose a report and press Run.");
    private final Label notes = new Label();
    private final Label status = Ui.status();
    private ReportTable current;

    public ReportsWorkspace(ReportService reports) {
        this.reports = reports;
        from.setPromptText("From");
        to.setPromptText("To");
        from.setPrefWidth(130);
        to.setPrefWidth(130);
        type.setPrefWidth(240);
        separator.getItems().setAll(COMMA_CHOICE, SEMICOLON_CHOICE);
        separator.setValue(COMMA_CHOICE);
        separator.setPrefWidth(260);
        notes.setWrapText(true);
        notes.getStyleClass().add("text-secondary");
        type.valueProperty().addListener((observable, old, selected) -> {
            boolean periodBased = selected != null && selected.usesPeriod();
            from.setDisable(!periodBased);
            to.setDisable(!periodBased);
        });
        Ui.run(status, "Loading...", reports::availableReports, available -> {
            type.getItems().setAll(available);
            if (!available.isEmpty()) {
                type.setValue(available.getFirst());
            }
            status.setText("");
        });

        root = Ui.workspace(
                Ui.header("Reports", "Business figures for a chosen period. Costs are the values saved at the time "
                        + "of each transaction, so past results do not change when prices change."),
                Ui.toolbar(type, new Label("From"), from, new Label("To"), to, Ui.primary("Run", this::run)),
                Ui.toolbar(separator, Ui.button("Export to CSV", this::export), status),
                table, notes);
    }

    public Node node() {
        return root;
    }

    private void run() {
        ReportType chosen = type.getValue();
        LocalDate start = from.getValue();
        LocalDate end = to.getValue();
        Ui.run(status, "Running report...", () -> reports.generate(chosen, start, end), result -> {
            show(result);
            status.setText(result.rows().size() + " row(s).");
        });
    }

    private void show(ReportTable result) {
        current = result;
        table.getColumns().clear();
        for (int index = 0; index < result.headers().size(); index++) {
            final int cell = index;
            TableColumn<List<String>, String> column = new TableColumn<>(result.headers().get(index));
            column.setCellValueFactory(row -> new SimpleStringProperty(row.getValue().get(cell)));
            column.setCellFactory(col -> new TableCell<>() {
                @Override
                protected void updateItem(String item, boolean empty) {
                    super.updateItem(item, empty);
                    setText(empty ? null : item);
                    boolean number = !empty && item != null && item.matches("-?\\d+(\\.\\d+)?( %)?");
                    setStyle(number ? "-fx-alignment: CENTER-RIGHT;" : "");
                }
            });
            table.getColumns().add(column);
        }
        List<List<String>> lines = new ArrayList<>(result.rows());
        if (result.hasTotals()) {
            lines.add(result.totals());
        }
        table.getItems().setAll(lines);
        notes.setText(String.join("\n", result.notes()));
    }

    private void export() {
        if (current == null) {
            Ui.error("Run a report before exporting it.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export report");
        chooser.setInitialFileName(current.title().replaceAll("[^A-Za-z0-9]+", "-") + ".csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        File file = chooser.showSaveDialog(root.getScene() == null ? null : root.getScene().getWindow());
        if (file == null) {
            return;
        }
        ReportTable snapshot = current;
        char delimiter = SEMICOLON_CHOICE.equals(separator.getValue()) ? CsvReportExporter.SEMICOLON
                : CsvReportExporter.COMMA;
        Ui.runAction(status, "Exporting...", () -> reports.export(snapshot, new CsvReportExporter(delimiter),
                file.toPath()), () -> status.setText("Saved " + file.getName() + "."));
    }
}
