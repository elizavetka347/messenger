
package ru.sut.messenger.server;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import ru.sut.messenger.common.MessengerException;

/**
 * Обрабатывает команды администратора для управления сервером мессенджера.
 * Позволяет просматривать пользователей и лобби, управлять доступом
 * и останавливать сервер.
 */
public class AdminConsole {

    private static final String HELP = String.join("\n",
            "Команды:",
            "  users                           - список зарегистрированных пользователей",
            "  online                          - список подключенных пользователей",
            "  lobbies                         - список лобби",
            "  create <лобби> <public|private> - создать лобби",
            "  grant <логин> <лобби>           - выдать доступ к лобби",
            "  revoke <логин> <лобби>          - отозвать доступ к лобби",
            "  stop                            - остановить сервер");

    private final MessengerServer server;
    private final UserStore users;
    private final LobbyManager lobbies;

    /**
     * Создаёт консоль администратора.
     *
     * @param server сервер мессенджера
     * @param users хранилище пользователей
     * @param lobbies менеджер лобби
     */
    public AdminConsole(MessengerServer server, UserStore users, LobbyManager lobbies) {
        this.server = server;
        this.users = users;
        this.lobbies = lobbies;
    }

    /**
     * Запускает чтение и обработку команд администратора.
     *
     * @param in поток ввода команд
     * @param out поток вывода результатов
     * @throws IOException если произошла ошибка чтения
     */
    public void run(InputStream in, PrintStream out) throws IOException {
        BufferedReader reader = new BufferedReader(
                new InputStreamReader(in, StandardCharsets.UTF_8));

        out.println("Сервер запущен. Введите help для списка команд.");

        String line;
        while ((line = reader.readLine()) != null) {
            if ("stop".equalsIgnoreCase(line.trim())) {
                server.close();
                out.println("Сервер остановлен.");
                return;
            }

            out.println(execute(line));
        }
    }

    /**
     * Выполняет указанную команду администратора.
     *
     * @param line введённая команда
     * @return результат выполнения команды или сообщение об ошибке
     */
    public String execute(String line) {
        String[] t = line.trim().split("\\s+");

        if (t.length == 0 || t[0].isEmpty()) {
            return HELP;
        }

        try {
            switch (t[0].toLowerCase()) {
                case "help" -> {
                    return HELP;
                }
                case "users" -> {
                    needArgs(t, 1);
                    return "Пользователи: " + String.join(", ", users.logins());
                }
                case "online" -> {
                    needArgs(t, 1);
                    return "Онлайн: " + String.join(", ", server.onlineUsers());
                }
                case "lobbies" -> {
                    needArgs(t, 1);
                    return String.join("\n", lobbies.describe());
                }
                case "create" -> {
                    needArgs(t, 3);

                    if (!"public".equalsIgnoreCase(t[2])
                            && !"private".equalsIgnoreCase(t[2])) {
                        return "Укажите тип лобби: public или private.";
                    }

                    lobbies.createLobby(t[1], "public".equalsIgnoreCase(t[2]));
                    return "Лобби создано: " + t[1];
                }
                case "grant" -> {
                    needArgs(t, 3);

                    if (!users.exists(t[1])) {
                        return "Пользователь не найден: " + t[1];
                    }

                    lobbies.grant(t[1], t[2]);
                    return "Доступ выдан: " + t[1] + " -> " + t[2];
                }
                case "revoke" -> {
                    needArgs(t, 3);
                    lobbies.revoke(t[1], t[2]);
                    return "Доступ отозван: " + t[1] + " -> " + t[2];
                }
                default -> {
                    return "Неизвестная команда. Введите help.";
                }
            }
        } catch (MessengerException e) {
            return "Ошибка: " + e.getMessage();
        }
    }

    /**
     * Проверяет количество аргументов команды.
     *
     * @param tokens части введённой команды
     * @param count ожидаемое количество частей команды
     * @throws MessengerException если количество частей не совпадает
     */
    private static void needArgs(String[] tokens, int count) throws MessengerException {
        if (tokens.length != count) {
            throw new MessengerException("BAD_REQUEST",
                    "Неверное число аргументов. Введите help.");
        }
    }
}
