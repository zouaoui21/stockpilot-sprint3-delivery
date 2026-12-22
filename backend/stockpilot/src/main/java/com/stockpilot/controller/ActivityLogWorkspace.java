package com.stockpilot.controller;

import com.stockpilot.model.ActivityLogEntry;
import com.stockpilot.report.export.CsvReportExporter;
import com.stockpilot.service.ActivityLogFilter;
import com.stockpilot.service.ActivityLogService;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.time.LocalDate;
import java.util.List;

/** Read-only, filterable record of sensitive operations: user, date, action and affected object (F28). */
public final class ActivityLogWorkspace {
    private final ActivityLogService log;
    private final VBox root;
    private final TableView<ActivityLogEntry> table = Ui.table("No activity matches these filters.");
    private final DatePicker from = new DatePicker(LocalDate.now().minusDays(30));
    private final DatePicker to = new DatePicker(LocalDate.now());
    private final TextField user = Ui.search("User", this::refresh);
    private final TextField text = Ui.search("Action or details", this::refresh);
    private final Label status = Ui.status();
    private List<ActivityLogEntry> current = List.of();

    public ActivityLogWorkspace(ActivityLogService log) {
        this.log = log;
        from.setPromptText("From");
        to.setPromptText("To");
        from.setPrefWidth(130);
        to.setPrefWidth(130);
        Ui.column(table, "Date", e -> Ui.dateTime(e.createdAt()));
        Ui.column(table, "User", ActivityLogEntry::username);
        Ui.column(table, "Action", ActivityLogEntry::actionType);
        Ui.column(table, "Details", ActivityLogEntry::description);

        Button clear = Ui.button("Clear filters", () -> {
            from.setValue(null);
            to.setValue(null);
            user.clear();
            text.clear();
            refresh();
        });
        root = Ui.workspace(
                Ui.header("Activity log", "Who did what and when. Entries cannot be edited or deleted. The "
                        + ActivityLogService.ENTRY_LIMIT + " most recent matching entries are shown."),
                Ui.toolbar(new Label("From"), from, new Label("To"), to, user, text),
                Ui.toolbar(Ui.primary("Apply filters", this::refresh), clear,
                        Ui.button("Export to CSV", this::export), status),
                table);
        refresh();
    }

    public Node node() {
        return root;
    }

    private void refresh() {
        ActivityLogFilter filter = new ActivityLogFilter(from.getValue(), to.getValue(), user.getText(),
                text.getText());
        Ui.run(status, "Loading activity...", () -> log.entries(filter), entries -> {
            current = entries;
            table.getItems().setAll(entries);
            status.setText(entries.size() + " entr" + (entries.size() == 1 ? "y." : "ies."));
        });
    }

    private void export() {
        if (current.isEmpty()) {
            Ui.error("There is no activity to export for the current filters.");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Export activity log");
        chooser.setInitialFileName("activity-log.csv");
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("CSV files", "*.csv"));
        File file = chooser.showSaveDialog(root.getScene() == null ? null : root.getScene().getWindow());
        if (file == null) {
            return;
        }
        List<ActivityLogEntry> snapshot = current;
        Ui.runAction(status, "Exporting...", () -> log.export(snapshot, new CsvReportExporter(),
                file.toPath()), () -> status.setText("Saved " + file.getName() + "."));
    }
}
