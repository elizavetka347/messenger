
package ru.sut.messenger.server;

import ru.sut.messenger.common.Message;

/**
 * Описывает пользовательскую сессию, через которую сервер взаимодействует
 * с подключённым клиентом.
 */
public interface Session {

    /**
     * Возвращает логин пользователя текущей сессии.
     *
     * @return логин пользователя
     */
    String login();

    /**
     * Отправляет сообщение подключённому клиенту.
     *
     * @param message сообщение для отправки
     */
    void send(Message message);
}
