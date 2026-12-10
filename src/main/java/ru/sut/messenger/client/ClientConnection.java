package ru.sut.messenger.client;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.sut.messenger.common.LineReader;
import ru.sut.messenger.common.Message;
import ru.sut.messenger.common.MessengerException;
import ru.sut.messenger.common.Protocol;

/**
 * Сетевое соединение клиента с сервером. Принимает сообщения в фоновом потоке
 * и передает их обработчику; периодически отправляет PING, чтобы сервер не
 * закрыл соединение по таймауту неактивности.
 */
public class ClientConnection implements AutoCloseable {
    private static final Logger LOG = LogManager.getLogger(ClientConnection.class);
    private static final int CONNECT_TIMEOUT_MS = 5000;
    private static final int KEEP_ALIVE_SECONDS = 30;

    private final Consumer<Message> onMessage;
    private final Runnable onClosed;
    private final AtomicBoolean closedNotified = new AtomicBoolean(false);
    private Socket socket;
    private OutputStream out;
    private ScheduledExecutorService keepAlive;

    /**
     * Создает соединение (без подключения).
     *
     * @param onMessage обработчик входящих сообщений (вызывается в потоке чтения)
     * @param onClosed  обработчик закрытия соединения
     */
    public ClientConnection(Consumer<Message> onMessage, Runnable onClosed) {
        this.onMessage = onMessage;
        this.onClosed = onClosed;
    }

    /**
     * Подключается к серверу и запускает чтение сообщений.
     *
     * @param host адрес сервера
     * @param port порт сервера
     * @throws IOException если подключиться не удалось
     */
    public void connect(String host, int port) throws IOException {
        socket = new Socket();
        socket.connect(new InetSocketAddress(host, port), CONNECT_TIMEOUT_MS);
        out = socket.getOutputStream();
        Thread reader = new Thread(this::readLoop, "client-reader");
        reader.setDaemon(true);
        reader.start();
        keepAlive = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "client-keepalive");
            t.setDaemon(true);
            return t;
        });
        keepAlive.scheduleAtFixedRate(() -> {
            try {
                send(Message.of(Protocol.PING));
            } catch (IOException e) {
                LOG.debug("PING не отправлен", e);
            }
        }, KEEP_ALIVE_SECONDS, KEEP_ALIVE_SECONDS, TimeUnit.SECONDS);
    }

    /**
     * Отправляет сообщение серверу.
     *
     * @param message сообщение
     * @throws IOException при ошибке записи в сокет
     */
    public synchronized void send(Message message) throws IOException {
        if (out == null) {
            throw new IOException("Нет соединения с сервером");
        }
        out.write((message.encode() + "\n").getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    /**
     * Проверяет, активно ли соединение.
     *
     * @return {@code true}, если сокет открыт
     */
    public boolean isConnected() {
        return socket != null && !socket.isClosed();
    }
    /**
     * Читает входящие сообщения от сервера и передаёт их обработчику.
     * При завершении чтения закрывает соединение и уведомляет обработчик.
     */
    private void readLoop() {
        try {
            LineReader reader = new LineReader(socket.getInputStream(), Protocol.MAX_LINE_LENGTH * 4);
            String line;
            while ((line = reader.readLine()) != null) {
                try {
                    onMessage.accept(Message.decode(line));
                } catch (MessengerException e) {
                    LOG.warn("Некорректное сообщение от сервера: {}", e.getMessage());
                }
            }
        } catch (IOException e) {
            LOG.info("Чтение остановлено: {}", e.getMessage());
        } finally {
            close();
            if (closedNotified.compareAndSet(false, true)) {
                onClosed.run();
            }
        }
    }

    /**
     * Закрывает сокет и останавливает задачу отправки проверочных сообщений.
     */
    @Override
    public void close() {
        if (keepAlive != null) {
            keepAlive.shutdownNow();
        }
        try {
            if (socket != null) {
                socket.close();
            }
        } catch (IOException e) {
            LOG.debug("Ошибка при закрытии сокета", e);
        }
    }
}
