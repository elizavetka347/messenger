
package ru.sut.messenger.server;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import ru.sut.messenger.common.Protocol;

/**
 * Содержит точку входа для запуска серверной части мессенджера.
 * Создаёт необходимые хранилища и запускает сервер с консолью администратора.
 */
public final class ServerMain {

    /**
     * Закрытый конструктор, запрещающий создание экземпляров класса.
     */
    private ServerMain() {
    }

    /**
     * Запускает сервер мессенджера.
     * Порт и каталог данных можно передать в качестве аргументов командной строки.
     *
     * @param args аргументы запуска: порт и каталог данных
     * @throws IOException если не удалось создать каталог или запустить сервер
     */
    public static void main(String[] args) throws IOException {
        int port;

        try {
            port = args.length > 0
                    ? Integer.parseInt(args[0])
                    : Protocol.DEFAULT_PORT;
        } catch (NumberFormatException e) {
            System.err.println(
                    "Использование: java -jar server.jar [порт] [каталог_данных]");
            return;
        }

        Path dir = Path.of(args.length > 1 ? args[1] : "data");
        Files.createDirectories(dir);

        UserStore users = new UserStore(dir.resolve("users.txt"));
        LobbyManager lobbies = new LobbyManager(dir.resolve("lobbies.txt"));

        MessengerServer server = new MessengerServer(port, users, lobbies);
        server.start();

        new AdminConsole(server, users, lobbies).run(System.in, System.out);
    }
}
