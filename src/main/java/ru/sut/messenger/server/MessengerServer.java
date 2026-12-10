
package ru.sut.messenger.server;

import java.io.IOException;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

/**
 * Основной класс сервера мессенджера.
 * Принимает подключения клиентов и управляет их активными соединениями.
 */
public class MessengerServer implements AutoCloseable {

    private static final Logger LOG = LogManager.getLogger(MessengerServer.class);

    private final int port;
    private final UserStore users;
    private final LobbyManager lobbies;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final Map<String, ClientHandler> online = new ConcurrentHashMap<>();

    private ServerSocket serverSocket;
    private volatile boolean running;

    /**
     * Создаёт сервер с указанным портом и хранилищами пользователей и лобби.
     *
     * @param port    порт для подключения клиентов
     * @param users   хранилище пользователей
     * @param lobbies менеджер лобби
     */
    public MessengerServer(int port, UserStore users, LobbyManager lobbies) {
        this.port = port;
        this.users = users;
        this.lobbies = lobbies;
    }

    /**
     * Запускает сервер и начинает принимать подключения клиентов.
     *
     * @throws IOException если не удалось открыть серверный сокет
     */
    public void start() throws IOException {
        serverSocket = new ServerSocket(port);
        running = true;
        pool.execute(this::acceptLoop);
        LOG.info("Сервер запущен на порту {}", getPort());
    }

    /**
     * Возвращает фактический порт, на котором работает сервер.
     *
     * @return номер порта
     */
    public int getPort() {
        return serverSocket.getLocalPort();
    }

    /**
     * Ожидает подключения клиентов и передаёт их обработку отдельным задачам.
     */
    private void acceptLoop() {
        while (running) {
            try {
                Socket socket = serverSocket.accept();
                pool.execute(new ClientHandler(socket, this));
            } catch (IOException e) {
                if (running) {
                    LOG.error("Ошибка приема подключения", e);
                }
            }
        }
    }

    /**
     * Возвращает хранилище пользователей.
     *
     * @return хранилище пользователей
     */
    public UserStore users() {
        return users;
    }

    /**
     * Возвращает менеджер лобби.
     *
     * @return менеджер лобби
     */
    public LobbyManager lobbies() {
        return lobbies;
    }

    /**
     * Передаёт задачу в пул потоков сервера.
     *
     * @param task задача для выполнения
     */
    void execute(Runnable task) {
        pool.execute(task);
    }

    /**
     * Регистрирует подключённого пользователя в списке активных соединений.
     *
     * @param login   логин пользователя
     * @param handler обработчик соединения
     * @return true, если пользователь успешно добавлен
     */
    boolean registerOnline(String login, ClientHandler handler) {
        return online.putIfAbsent(login.toLowerCase(Locale.ROOT), handler) == null;
    }

    /**
     * Удаляет соединение пользователя из списка активных подключений.
     *
     * @param login   логин пользователя
     * @param handler обработчик соединения
     */
    void unregisterOnline(String login, ClientHandler handler) {
        online.remove(login.toLowerCase(Locale.ROOT), handler);
    }

    /**
     * Возвращает отсортированный список логинов подключённых пользователей.
     *
     * @return список активных пользователей
     */
    public List<String> onlineUsers() {
        return online.values().stream()
                .map(ClientHandler::login)
                .sorted()
                .toList();
    }

    /**
     * Останавливает сервер, закрывает подключения клиентов и завершает пул потоков.
     */

    @Override
    public void close() {
        running = false;

        if (serverSocket != null) {
            try {
                serverSocket.close();
            } catch (IOException e) {
                LOG.debug("Ошибка при закрытии серверного сокета", e);
            }
        }

        online.values().forEach(ClientHandler::closeSocket);
        pool.shutdownNow();

        LOG.info("Сервер остановлен");
    }
}
