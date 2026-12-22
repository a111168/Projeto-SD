package client;

import protocol.Notification;

/**
 * Callback usado pela UI (ou testes) para receber notificações de bloqueio e
 * retoma de tarefas sem acoplar a biblioteca cliente à interface de utilizador.
 */
@FunctionalInterface
public interface NotificationListener {
    void onNotification(Notification notification);
}
