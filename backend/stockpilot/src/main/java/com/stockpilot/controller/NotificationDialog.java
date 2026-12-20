package com.stockpilot.controller;

import com.stockpilot.model.Notification;
import com.stockpilot.service.NotificationService;
import javafx.geometry.Insets;
import javafx.scene.control.*;
import javafx.scene.layout.VBox;

import java.util.List;

/** Low-stock alerts and order status changes visible to the signed-in user (F19). */
final class NotificationDialog {
    private NotificationDialog() {
    }

    static void show(NotificationService service, Runnable afterClose) {
        Ui.run(null, "", service::notifications, notifications -> open(service, notifications, afterClose));
    }

    private static void open(NotificationService service, List<Notification> notifications, Runnable afterClose) {
        ListView<Notification> list = new ListView<>();
        list.setPlaceholder(new Label("No notifications."));
        list.getItems().setAll(notifications);
        list.setPrefSize(640, 420);
        list.setCellFactory(view -> new ListCell<>() {
            @Override
            protected void updateItem(Notification item, boolean empty) {
                super.updateItem(item, empty);
                if (empty || item == null) {
                    setGraphic(null);
                    setText(null);
                    return;
                }
                Label title = new Label((item.read() ? "" : "● ") + item.title());
                title.setStyle("-fx-font-weight: bold;");
                Label message = new Label(item.message());
                message.setWrapText(true);
                message.setMaxWidth(580);
                Label time = new Label(Ui.dateTime(item.createdAt()));
                time.getStyleClass().add("text-secondary");
                VBox box = new VBox(2, title, message, time);
                box.setPadding(new Insets(4));
                setGraphic(box);
                setText(null);
            }
        });
        Dialog<ButtonType> dialog = new Dialog<>();
        dialog.setTitle("Notifications");
        long unread = notifications.stream().filter(n -> !n.read()).count();
        dialog.setHeaderText(unread == 0 ? "You are up to date." : unread + " unread notification(s)");
        ButtonType markRead = new ButtonType("Mark all as read", ButtonBar.ButtonData.OTHER);
        dialog.getDialogPane().getButtonTypes().addAll(markRead, ButtonType.CLOSE);
        dialog.getDialogPane().setContent(list);
        dialog.setResizable(true);
        dialog.showAndWait().filter(button -> button == markRead)
                .ifPresentOrElse(button -> Ui.runAction(null, "", service::markAllRead, afterClose), afterClose);
    }
}
