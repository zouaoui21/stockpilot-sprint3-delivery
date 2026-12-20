package com.stockpilot.controller;

import com.stockpilot.document.InvoiceDocument;
import javafx.print.PrinterJob;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;
import javafx.scene.text.Font;
import javafx.scene.text.Text;

/** Shows a sales invoice and prints it through the JavaFX printing API. */
final class InvoiceViewer {
    private InvoiceViewer() {
    }

    static void show(InvoiceDocument invoice) {
        TextArea text = new TextArea(invoice.render());
        text.setEditable(false);
        text.setFont(Font.font("Monospaced", 13));
        text.setPrefSize(720, 440);
        Button print = Ui.button("Print…", () -> print(invoice));
        Dialog<Void> dialog = new Dialog<>();
        dialog.setTitle("Invoice " + invoice.invoiceNumber());
        dialog.getDialogPane().getButtonTypes().add(ButtonType.CLOSE);
        dialog.getDialogPane().setContent(new VBox(10, text, print));
        dialog.setResizable(true);
        dialog.showAndWait();
    }

    private static void print(InvoiceDocument invoice) {
        PrinterJob job = PrinterJob.createPrinterJob();
        if (job == null) {
            Ui.error("No printer is available on this computer.");
            return;
        }
        Text page = new Text(invoice.render());
        page.setFont(Font.font("Monospaced", 9));
        if (job.showPrintDialog(null) && job.printPage(page)) {
            job.endJob();
        }
    }
}
