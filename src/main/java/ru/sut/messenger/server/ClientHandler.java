
package ru.sut.messenger.server;

import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.sut.messenger.common.LineReader;
import ru.sut.messenger.common.Message;
import ru.sut.messenger.common.MessengerException;
import ru.sut.messenger.common.Protocol;

/**
 * Обрабатывает соединение с отдельным клиентом мессенджера.
 * Принимает команды, проверяет права пользователя и отправляет ответы.
 */
public class ClientHandler implements Runnable, Session {

    private static final Logger LOG = LogManager.getLogger(ClientHandler.class);
    private static final int IDLE_TIMEOUT_MS = 120_000;
    private static final int MAX_FAILED_LOGINS = 5;
    private static final int QUEUE_CAPACITY = 500;
    private static final Message CLOSE_MARKER = Message.of("CLOSE");

    private final Socket socket;
    private final MessengerServer server;
    private final BlockingQueue<Message> outgoing =
            new LinkedBlockingQueue<>(QUEUE_CAPACITY);
    private final AtomicBoolean closed = new AtomicBoolean(false);

    private volatile String login;
    private int failedLogins;

    /**
     * Создаёт обработчик подключения клиента.
     *
     * @param socket сетевое соединение с клиентом
     * @param server сервер мессенджера
     */
    public ClientHandler(Socket socket, MessengerServer server) {
        this.socket = socket;
        this.server = server;
    }

    /**
     * Возвращает логин авторизованного пользователя.
     *
     * @return логин пользователя или null, если вход ещё не выполнен
     */
    @Override
    public String login() {
        return login;
    }

    /**
     * Добавляет сообщение в очередь отправки клиенту.
     * Если очередь переполнена, соединение закрывается.
     *
     * @param message сообщение для отправки
     */
    @Override
    public void send(Message message) {
        if (!outgoing.offer(message)) {
            LOG.warn("Очередь клиента {} переполнена, соединение закрывается", login);
            closeSocket();
        }
    }

    /**
     * Запускает обработку соединения с клиентом.
     * Читает входящие команды и завершает соединение при отключении клиента.
     */
    @Override
    public void run() {
        String remote = String.valueOf(socket.getRemoteSocketAddress());
        LOG.info("Подключился клиент {}", remote);

        try {
            socket.setSoTimeout(IDLE_TIMEOUT_MS);
            server.execute(this::writeLoop);

            LineReader reader = new LineReader(
                    socket.getInputStream(), Protocol.MAX_LINE_LENGTH);

            String line;
            while ((line = reader.readLine()) != null) {
                if (!processLine(line)) {
                    break;
                }
            }
        } catch (LineReader.LineTooLongException e) {
            LOG.warn("Клиент {} прислал слишком длинную строку", remote);
            send(Message.of(Protocol.ERR, Protocol.BAD_REQUEST, "Слишком длинная строка"));
        } catch (SocketTimeoutException e) {
            LOG.info("Клиент {} отключен по таймауту неактивности", remote);
        } catch (IOException e) {
            LOG.info("Соединение с {} прервано: {}", remote, e.getMessage());
        } finally {
            shutdown();
            LOG.info("Клиент {} отключился", remote);
        }
    }

    /**
     * Преобразует входящую строку в сообщение и передаёт его обработчику.
     *
     * @param line строка протокола от клиента
     * @return true, если соединение следует продолжить
     */
    private boolean processLine(String line) {
        try {
            return handle(Message.decode(line));
        } catch (MessengerException e) {
            send(Message.of(Protocol.ERR, e.getCode(), e.getMessage()));
            return !Protocol.TOO_MANY_ATTEMPTS.equals(e.getCode());
        } catch (RuntimeException e) {
            LOG.error("Внутренняя ошибка при обработке запроса", e);
            send(Message.of(Protocol.ERR, Protocol.INTERNAL, "Внутренняя ошибка сервера"));
            return true;
        }
    }

    /**
     * Обрабатывает команду, полученную от клиента.
     *
     * @param m декодированное сообщение
     * @return true, если соединение следует продолжить
     * @throws MessengerException если команда некорректна или не выполнены условия её обработки
     */
    private boolean handle(Message m) throws MessengerException {
        switch (m.command()) {
            case Protocol.REGISTER -> {
                requireArgs(m, 2);
                server.users().register(m.arg(0), m.arg(1));
                send(Message.of(Protocol.OK, Protocol.REGISTER));
            }
            case Protocol.LOGIN -> handleLogin(m);
            case Protocol.LOBBIES -> {
                requireAuth();
                send(Message.of(
                        Protocol.LOBBIES,
                        toArray(server.lobbies().accessibleLobbies(login))));
            }
            case Protocol.JOIN -> {
                requireAuth();
                requireArgs(m, 1);
                server.lobbies().join(this, m.arg(0));
                send(Message.of(Protocol.OK, Protocol.JOIN, m.arg(0).toLowerCase()));
                server.lobbies().sendHistory(this);
            }
            case Protocol.LEAVE -> {
                requireAuth();
                server.lobbies().leave(this);
                send(Message.of(Protocol.OK, Protocol.LEAVE));
            }
            case Protocol.USERS -> handleUsers();
            case Protocol.MSG -> {
                requireAuth();
                requireArgs(m, 1);
                server.lobbies().post(this, m.arg(0));
            }
            case Protocol.PING -> send(Message.of(Protocol.PONG));
            case Protocol.QUIT -> {
                send(Message.of(Protocol.BYE));
                return false;
            }
            default -> throw new MessengerException(
                    Protocol.BAD_REQUEST, "Неизвестная команда: " + m.command());
        }

        return true;
    }

    /**
     * Проверяет данные пользователя и выполняет вход в систему.
     *
     * @param m сообщение с логином и паролем
     * @throws MessengerException если данные неверны или пользователь уже вошёл
     */
    private void handleLogin(Message m) throws MessengerException {
        requireArgs(m, 2);

        if (login != null) {
            throw new MessengerException(
                    Protocol.ALREADY_LOGGED, "Вы уже вошли в систему");
        }

        if (!server.users().authenticate(m.arg(0), m.arg(1))) {
            failedLogins++;
            LOG.warn("Неудачная попытка входа ({} из {})",
                    failedLogins, MAX_FAILED_LOGINS);

            if (failedLogins >= MAX_FAILED_LOGINS) {
                throw new MessengerException(
                        Protocol.TOO_MANY_ATTEMPTS,
                        "Слишком много неудачных попыток входа");
            }

            throw new MessengerException(
                    Protocol.INVALID_CREDENTIALS, "Неверный логин или пароль");
        }

        String canonical = server.users().canonicalLogin(m.arg(0));

        if (!server.registerOnline(canonical, this)) {
            throw new MessengerException(
                    Protocol.ALREADY_ONLINE,
                    "Пользователь уже подключен с другого устройства");
        }

        login = canonical;
        LOG.info("Пользователь {} вошел в систему", canonical);
        send(Message.of(Protocol.OK, Protocol.LOGIN, canonical));
    }

    /**
     * Отправляет клиенту список участников текущего лобби.
     *
     * @throws MessengerException если пользователь не авторизован или не находится в лобби
     */
    private void handleUsers() throws MessengerException {
        requireAuth();

        String lobby = server.lobbies().currentLobby(login);
        if (lobby == null) {
            throw new MessengerException(
                    Protocol.NOT_IN_LOBBY, "Сначала войдите в лобби");
        }

        List<String> args = new ArrayList<>();
        args.add(lobby);
        args.addAll(server.lobbies().members(lobby));

        send(Message.of(Protocol.USERS, toArray(args)));
    }

    /**
     * Проверяет, выполнил ли пользователь вход в систему.
     *
     * @throws MessengerException если пользователь не авторизован
     */
    private void requireAuth() throws MessengerException {
        if (login == null) {
            throw new MessengerException(
                    Protocol.NOT_AUTHENTICATED, "Сначала выполните вход");
        }
    }

    /**
     * Проверяет количество аргументов сообщения.
     *
     * @param m сообщение для проверки
     * @param count ожидаемое количество аргументов
     * @throws MessengerException если количество аргументов не совпадает
     */
    private static void requireArgs(Message m, int count) throws MessengerException {
        if (m.argCount() != count) {
            throw new MessengerException(
                    Protocol.BAD_REQUEST,
                    "Команда " + m.command() + " требует аргументов: " + count);
        }
    }

    /**
     * Преобразует список строк в массив.
     *
     * @param list список строк
     * @return массив строк
     */
    private static String[] toArray(List<String> list) {
        return list.toArray(new String[0]);
    }

    /**
     * Отправляет сообщения из очереди клиенту через сокет.
     * Метод выполняется в отдельном потоке.
     */
    private void writeLoop() {
        try {
            OutputStream out = socket.getOutputStream();

            while (true) {
                Message m = outgoing.take();

                if (m == CLOSE_MARKER) {
                    break;
                }

                out.write((m.encode() + "\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (IOException e) {
            LOG.info("Ошибка отправки клиенту {}: {}", login, e.getMessage());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } finally {
            closeSocket();
        }
    }

    /**
     * Завершает работу обработчика и освобождает связанные ресурсы.
     * При необходимости удаляет пользователя из лобби и списка подключённых.
     */
    private void shutdown() {
        if (closed.compareAndSet(false, true)) {
            if (login != null) {
                server.lobbies().leave(this);
                server.unregisterOnline(login, this);
            }

            if (!outgoing.offer(CLOSE_MARKER)) {
                closeSocket();
            }
        }
    }

    /**
     * Закрывает сетевой сокет клиента.
     */
    void closeSocket() {
        try {
            socket.close();
        } catch (IOException e) {
            LOG.debug("Ошибка при закрытии сокета", e);
        }
    }
}
