
package ru.sut.messenger.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.sut.messenger.common.Message;
import ru.sut.messenger.common.MessengerException;
import ru.sut.messenger.common.Protocol;

/**
 * Управляет лобби мессенджера, участниками и историей сообщений.
 * Обеспечивает проверку доступа, сохранение настроек и передачу сообщений.
 */
public class LobbyManager {

    private static final Logger LOG = LogManager.getLogger(LobbyManager.class);
    private static final Pattern NAME_PATTERN = Pattern.compile("[a-z0-9_-]{2,20}");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm:ss");
    private static final int MAX_HISTORY = 100;

    /**
     * Хранит информацию об отдельном лобби: его название, тип доступа,
     * разрешённых пользователей и текущих участников.
     */
    private static final class Lobby {
        final String name;
        final boolean isPublic;
        final Set<String> allowed = new LinkedHashSet<>();
        final Map<String, Session> members = new LinkedHashMap<>();

        /**
         * Создаёт лобби с указанным названием и типом доступа.
         *
         * @param name название лобби
         * @param isPublic true, если лобби публичное
         */
        Lobby(String name, boolean isPublic) {
            this.name = name;
            this.isPublic = isPublic;
        }

        /**
         * Проверяет, разрешён ли пользователю доступ к лобби.
         *
         * @param login логин пользователя
         * @return true, если доступ разрешён
         */
        boolean canAccess(String login) {
            return isPublic || allowed.contains(key(login));
        }
    }

    private final Path file;
    private final Path historyDir;
    private final Map<String, List<Message>> messageHistory = new HashMap<>();
    private final Map<String, Lobby> lobbies = new LinkedHashMap<>();
    private final Map<String, String> currentLobby = new HashMap<>();

    /**
     * Создаёт менеджер лобби и загружает сохранённые настройки и историю.
     * Если файл настроек отсутствует, создаёт публичное лобби general
     * и закрытое лобби staff.
     *
     * @param file путь к файлу настроек лобби
     * @throws IOException если произошла ошибка работы с файлами
     */
    public LobbyManager(Path file) throws IOException {
        this.file = file;
        this.historyDir = file.toAbsolutePath().getParent().resolve("history");
        Files.createDirectories(historyDir);

        if (Files.exists(file)) {
            load();
        } else {
            lobbies.put("general", new Lobby("general", true));
            lobbies.put("staff", new Lobby("staff", false));
            save();
        }

        LOG.info("Загружено лобби: {}", lobbies.size());
    }

    /**
     * Приводит строку к нижнему регистру для единообразного сравнения.
     *
     * @param s исходная строка
     * @return строка в нижнем регистре
     */
    private static String key(String s) {
        return s.toLowerCase(Locale.ROOT);
    }

    /**
     * Загружает настройки лобби и их историю из файлов.
     *
     * @throws IOException если произошла ошибка чтения настроек
     */
    private void load() throws IOException {
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            String[] p = line.split(";", -1);

            if (p.length < 2 || !NAME_PATTERN.matcher(p[0]).matches()) {
                continue;
            }

            Lobby lobby = new Lobby(p[0], "PUBLIC".equals(p[1]));

            if (p.length > 2 && !p[2].isBlank()) {
                for (String login : p[2].split(",")) {
                    lobby.allowed.add(key(login.trim()));
                }
            }

            lobbies.put(lobby.name, lobby);
        }

        for (String lobbyName : lobbies.keySet()) {
            loadHistory(lobbyName);
        }
    }

    /**
     * Сохраняет настройки всех лобби в файл.
     *
     * @throws IOException если произошла ошибка записи
     */
    private void save() throws IOException {
        List<String> lines = new ArrayList<>();

        for (Lobby lobby : lobbies.values()) {
            lines.add(lobby.name + ";"
                    + (lobby.isPublic ? "PUBLIC" : "PRIVATE") + ";"
                    + String.join(",", lobby.allowed));
        }

        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    /**
     * Возвращает список лобби, доступных пользователю.
     *
     * @param login логин пользователя
     * @return список доступных лобби
     */
    public synchronized List<String> accessibleLobbies(String login) {
        return lobbies.values().stream()
                .filter(lobby -> lobby.canAccess(login))
                .map(lobby -> lobby.name)
                .toList();
    }

    /**
     * Создаёт новое лобби.
     *
     * @param name название лобби
     * @param isPublic true для публичного лобби
     * @throws MessengerException если имя некорректно или лобби уже существует
     */
    public synchronized void createLobby(String name, boolean isPublic)
            throws MessengerException {
        String n = name == null ? "" : key(name);

        if (!NAME_PATTERN.matcher(n).matches()) {
            throw new MessengerException(
                    Protocol.INVALID_LOBBY,
                    "Имя лобби: 2-20 символов a-z, 0-9, _ и -");
        }

        if (lobbies.containsKey(n)) {
            throw new MessengerException(Protocol.LOBBY_EXISTS, "Лобби уже существует");
        }

        lobbies.put(n, new Lobby(n, isPublic));
        persist();

        LOG.info("Создано лобби {} ({})", n, isPublic ? "публичное" : "закрытое");
    }

    /**
     * Выдаёт пользователю доступ к закрытому лобби.
     *
     * @param login логин пользователя
     * @param lobbyName название лобби
     * @throws MessengerException если лобби не найдено или настройки не удалось сохранить
     */
    public synchronized void grant(String login, String lobbyName)
            throws MessengerException {
        findLobby(lobbyName).allowed.add(key(login));
        persist();

        LOG.info("Пользователю {} выдан доступ к лобби {}", login, lobbyName);
    }

    /**
     * Отзывает у пользователя доступ к закрытому лобби.
     * Если пользователь находится в этом лобби, он удаляется из него.
     *
     * @param login логин пользователя
     * @param lobbyName название лобби
     * @throws MessengerException если лобби не найдено или настройки не удалось сохранить
     */
    public synchronized void revoke(String login, String lobbyName)
            throws MessengerException {
        Lobby lobby = findLobby(lobbyName);
        lobby.allowed.remove(key(login));
        persist();

        Session session = lobby.members.get(key(login));

        if (session != null && !lobby.canAccess(login)) {
            session.send(Message.of(
                    Protocol.SYS, lobby.name, "Ваш доступ к лобби отозван"));
            removeFromCurrent(login);
        }

        LOG.info("У пользователя {} отозван доступ к лобби {}", login, lobbyName);
    }

    /**
     * Добавляет пользователя в указанное лобби.
     *
     * @param session сессия пользователя
     * @param lobbyName название лобби
     * @throws MessengerException если лобби не найдено или доступ запрещён
     */
    public synchronized void join(Session session, String lobbyName)
            throws MessengerException {
        Lobby lobby = findLobby(lobbyName);
        String login = session.login();

        if (!lobby.canAccess(login)) {
            LOG.warn("Отказ в доступе: {} -> {}", login, lobby.name);
            throw new MessengerException(
                    Protocol.ACCESS_DENIED, "Нет доступа к лобби " + lobby.name);
        }

        if (lobby.name.equals(currentLobby.get(key(login)))) {
            return;
        }

        removeFromCurrent(login);
        lobby.members.put(key(login), session);
        currentLobby.put(key(login), lobby.name);
        broadcastSystem(lobby, login + " присоединился к лобби");

        LOG.info("{} вошел в лобби {}", login, lobby.name);
    }

    /**
     * Удаляет пользователя из текущего лобби.
     *
     * @param session сессия пользователя
     */
    public synchronized void leave(Session session) {
        if (session.login() != null) {
            removeFromCurrent(session.login());
        }
    }

    /**
     * Проверяет и отправляет сообщение участникам текущего лобби.
     * Успешно отправленное сообщение сохраняется в истории.
     *
     * @param session сессия отправителя
     * @param text текст сообщения
     * @throws MessengerException если пользователь не находится в лобби
     *                             или текст сообщения некорректен
     */
    public synchronized void post(Session session, String text)
            throws MessengerException {
        String lobbyName = currentLobby.get(key(session.login()));

        if (lobbyName == null) {
            throw new MessengerException(
                    Protocol.NOT_IN_LOBBY, "Сначала войдите в лобби");
        }

        if (text == null || text.isBlank()) {
            throw new MessengerException(Protocol.EMPTY_MESSAGE, "Пустое сообщение");
        }

        if (text.length() > Protocol.MAX_TEXT_LENGTH) {
            throw new MessengerException(
                    Protocol.MESSAGE_TOO_LONG,
                    "Сообщение длиннее " + Protocol.MAX_TEXT_LENGTH + " символов");
        }

        Message message = Message.of(
                Protocol.MSG,
                lobbyName,
                session.login(),
                TIME.format(LocalTime.now()),
                text.strip());

        rememberMessage(lobbyName, message);
        lobbies.get(lobbyName).members.values().forEach(m -> m.send(message));
    }

    /**
     * Возвращает название текущего лобби пользователя.
     *
     * @param login логин пользователя
     * @return название лобби или null, если пользователь не находится в лобби
     */
    public synchronized String currentLobby(String login) {
        return currentLobby.get(key(login));
    }

    /**
     * Возвращает отсортированный список участников лобби.
     *
     * @param lobbyName название лобби
     * @return список логинов участников или пустой список, если лобби не найдено
     */
    public synchronized List<String> members(String lobbyName) {
        Lobby lobby = lobbies.get(lobbyName);

        if (lobby == null) {
            return List.of();
        }

        return lobby.members.values().stream()
                .map(Session::login)
                .sorted()
                .toList();
    }

    /**
     * Возвращает текстовое описание всех лобби и их участников.
     *
     * @return список описаний лобби
     */
    public synchronized List<String> describe() {
        return lobbies.values().stream()
                .map(lobby -> lobby.name
                        + (lobby.isPublic
                        ? " (публичное)"
                        : " (закрытое: " + String.join(", ", lobby.allowed) + ")")
                        + ", участников: " + lobby.members.size())
                .toList();
    }

    /**
     * Находит лобби по названию.
     *
     * @param name название лобби
     * @return найденное лобби
     * @throws MessengerException если лобби не существует
     */
    private Lobby findLobby(String name) throws MessengerException {
        Lobby lobby = name == null ? null : lobbies.get(key(name));

        if (lobby == null) {
            throw new MessengerException(
                    Protocol.NO_SUCH_LOBBY, "Лобби не найдено: " + name);
        }

        return lobby;
    }

    /**
     * Удаляет пользователя из его текущего лобби и уведомляет участников.
     *
     * @param login логин пользователя
     */
    private void removeFromCurrent(String login) {
        String name = currentLobby.remove(key(login));
        Lobby lobby = name == null ? null : lobbies.get(name);

        if (lobby != null) {
            lobby.members.remove(key(login));
            broadcastSystem(lobby, login + " покинул лобби");
            LOG.info("{} покинул лобби {}", login, lobby.name);
        }
    }

    /**
     * Отправляет системное сообщение всем участникам лобби.
     *
     * @param lobby лобби, участникам которого отправляется сообщение
     * @param text текст системного сообщения
     */
    private void broadcastSystem(Lobby lobby, String text) {
        Message message = Message.of(Protocol.SYS, lobby.name, text);
        lobby.members.values().forEach(m -> m.send(message));
    }

    /**
     * Сохраняет настройки лобби и обрабатывает ошибки записи.
     *
     * @throws MessengerException если сохранить настройки не удалось
     */
    private void persist() throws MessengerException {
        try {
            save();
        } catch (IOException e) {
            LOG.error("Не удалось сохранить лобби", e);
            throw new MessengerException(
                    Protocol.INTERNAL, "Не удалось сохранить конфигурацию лобби");
        }
    }

    /**
     * Загружает историю сообщений лобби из файла.
     * Повреждённые записи пропускаются.
     *
     * @param lobbyName название лобби
     */
    private void loadHistory(String lobbyName) {
        Path historyFile = historyDir.resolve(lobbyName + ".txt");
        List<Message> history = new ArrayList<>();

        if (Files.exists(historyFile)) {
            try {
                for (String line : Files.readAllLines(
                        historyFile, StandardCharsets.UTF_8)) {
                    try {
                        Message message = Message.decode(line);

                        if (message.command().equals(Protocol.MSG)
                                && message.argCount() == 4) {
                            history.add(message);
                        }
                    } catch (MessengerException e) {
                        LOG.warn(
                                "Пропущена поврежденная запись истории лобби {}",
                                lobbyName);
                    }
                }
            } catch (IOException e) {
                LOG.error("Не удалось загрузить историю лобби {}", lobbyName, e);
            }
        }

        if (history.size() > MAX_HISTORY) {
            history = new ArrayList<>(
                    history.subList(history.size() - MAX_HISTORY, history.size()));
        }

        messageHistory.put(lobbyName, history);
    }

    /**
     * Сохраняет историю сообщений лобби в файл.
     *
     * @param lobbyName название лобби
     */
    private void saveHistory(String lobbyName) {
        Path historyFile = historyDir.resolve(lobbyName + ".txt");
        List<Message> history = messageHistory.get(lobbyName);

        if (history == null) {
            return;
        }

        try {
            List<String> lines = history.stream()
                    .map(Message::encode)
                    .toList();

            Files.write(historyFile, lines, StandardCharsets.UTF_8);
        } catch (IOException e) {
            LOG.error("Не удалось сохранить историю лобби {}", lobbyName, e);
        }
    }

    /**
     * Добавляет сообщение в историю лобби и сохраняет её.
     * Количество сохранённых сообщений ограничено последними 100 записями.
     *
     * @param lobbyName название лобби
     * @param message сообщение для сохранения
     */
    private void rememberMessage(String lobbyName, Message message) {
        List<Message> history = messageHistory.computeIfAbsent(
                lobbyName, name -> new ArrayList<>());

        history.add(message);

        if (history.size() > MAX_HISTORY) {
            history.remove(0);
        }

        saveHistory(lobbyName);
    }

    /**
     * Отправляет пользователю историю сообщений его текущего лобби.
     *
     * @param session сессия пользователя
     */
    public synchronized void sendHistory(Session session) {
        String lobbyName = currentLobby.get(key(session.login()));

        if (lobbyName == null) {
            return;
        }

        List<Message> history = messageHistory.get(lobbyName);

        if (history == null) {
            return;
        }

        for (Message message : history) {
            session.send(message);
        }
    }
}
