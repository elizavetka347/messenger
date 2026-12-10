package ru.sut.messenger.common;

/**
 * Содержит общие настройки, команды и коды ошибок протокола мессенджера.
 * Используется клиентом и сервером для обмена данными.
 */
public final class Protocol {

    /** Порт сервера по умолчанию. */
    public static final int DEFAULT_PORT = 5555;

    /** Максимальная длина строки протокола. */
    public static final int MAX_LINE_LENGTH = 4096;

    /** Максимальная длина текста сообщения. */
    public static final int MAX_TEXT_LENGTH = 1000;

    // Команды клиента

    /** Команда регистрации пользователя. */
    public static final String REGISTER = "REGISTER";

    /** Команда входа пользователя. */
    public static final String LOGIN = "LOGIN";

    /** Запрос списка лобби. */
    public static final String LOBBIES = "LOBBIES";

    /** Команда входа в лобби. */
    public static final String JOIN = "JOIN";

    /** Команда выхода из лобби. */
    public static final String LEAVE = "LEAVE";

    /** Запрос списка участников лобби. */
    public static final String USERS = "USERS";

    /** Команда отправки сообщения. */
    public static final String MSG = "MSG";

    /** Команда проверки соединения. */
    public static final String PING = "PING";

    /** Команда завершения соединения. */
    public static final String QUIT = "QUIT";

    // Ответы и события сервера

    /** Успешный ответ сервера. */
    public static final String OK = "OK";

    /** Ответ сервера об ошибке. */
    public static final String ERR = "ERR";

    /** Системное сообщение сервера. */
    public static final String SYS = "SYS";

    /** Ответ на команду проверки соединения. */
    public static final String PONG = "PONG";

    /** Подтверждение завершения соединения. */
    public static final String BYE = "BYE";

    // Коды ошибок

    /** Некорректный запрос. */
    public static final String BAD_REQUEST = "BAD_REQUEST";

    /** Некорректный логин. */
    public static final String INVALID_LOGIN = "INVALID_LOGIN";

    /** Слишком слабый пароль. */
    public static final String WEAK_PASSWORD = "WEAK_PASSWORD";

    /** Логин уже занят. */
    public static final String LOGIN_EXISTS = "LOGIN_EXISTS";

    /** Неверные учётные данные. */
    public static final String INVALID_CREDENTIALS = "INVALID_CREDENTIALS";

    /** Пользователь уже вошёл в систему. */
    public static final String ALREADY_LOGGED = "ALREADY_LOGGED";

    /** Пользователь уже находится в сети. */
    public static final String ALREADY_ONLINE = "ALREADY_ONLINE";

    /** Пользователь не авторизован. */
    public static final String NOT_AUTHENTICATED = "NOT_AUTHENTICATED";

    /** Указанное лобби не существует. */
    public static final String NO_SUCH_LOBBY = "NO_SUCH_LOBBY";

    /** Некорректное название лобби. */
    public static final String INVALID_LOBBY = "INVALID_LOBBY";

    /** Лобби с таким названием уже существует. */
    public static final String LOBBY_EXISTS = "LOBBY_EXISTS";

    /** Нет доступа к лобби. */
    public static final String ACCESS_DENIED = "ACCESS_DENIED";

    /** Пользователь не находится в лобби. */
    public static final String NOT_IN_LOBBY = "NOT_IN_LOBBY";

    /** Отправлено пустое сообщение. */
    public static final String EMPTY_MESSAGE = "EMPTY_MESSAGE";

    /** Превышена допустимая длина сообщения. */
    public static final String MESSAGE_TOO_LONG = "MESSAGE_TOO_LONG";

    /** Превышено допустимое количество попыток. */
    public static final String TOO_MANY_ATTEMPTS = "TOO_MANY_ATTEMPTS";

    /** Внутренняя ошибка сервера. */
    public static final String INTERNAL = "INTERNAL";

    /**
     * Закрытый конструктор, запрещающий создание экземпляров класса.
     */
    private Protocol() {
    }
}