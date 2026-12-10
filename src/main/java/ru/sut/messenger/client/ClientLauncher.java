package ru.sut.messenger.client;

import javafx.application.Application;

/**
 * Запускает графическое приложение мессенджера.
 */
public final class ClientLauncher {

    /**
     * Закрытый конструктор, запрещающий создание экземпляров класса.
     */
    private ClientLauncher() {
    }

    /**
     * Запускает JavaFX-приложение.
     *
     * @param args аргументы командной строки
     */
    public static void main(String[] args) {
        Application.launch(MessengerApp.class, args);
    }
}