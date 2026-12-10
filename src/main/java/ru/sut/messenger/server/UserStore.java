
package ru.sut.messenger.server;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import ru.sut.messenger.common.MessengerException;
import ru.sut.messenger.common.Protocol;

/**
 * Хранит учётные записи пользователей и выполняет операции регистрации
 * и проверки паролей. Данные пользователей сохраняются в файл.
 */
public class UserStore {

    private static final Logger LOG = LogManager.getLogger(UserStore.class);
    private static final Pattern LOGIN_PATTERN = Pattern.compile("[A-Za-z0-9_]{3,20}");
    private static final int MIN_PASSWORD = 6;
    private static final int MAX_PASSWORD = 64;
    private static final String DUMMY_SALT = PasswordHasher.newSalt();

    /**
     * Представляет учётную запись пользователя.
     *
     * @param login логин пользователя
     * @param salt соль для хеширования пароля
     * @param hash хеш пароля
     */
    private record Account(String login, String salt, String hash) {
    }

    private final Path file;
    private final Map<String, Account> accounts = new LinkedHashMap<>();

    /**
     * Создаёт хранилище пользователей и загружает сохранённые учётные записи.
     *
     * @param file путь к файлу с данными пользователей
     * @throws IOException если не удалось прочитать файл
     */
    public UserStore(Path file) throws IOException {
        this.file = file;

        if (Files.exists(file)) {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                String[] parts = line.split(":");

                if (parts.length == 3) {
                    accounts.put(
                            key(parts[0]),
                            new Account(parts[0], parts[1], parts[2]));
                }
            }
        }

        LOG.info("Загружено пользователей: {}", accounts.size());
    }

    /**
     * Приводит логин к нижнему регистру для сравнения без учёта регистра.
     *
     * @param login логин пользователя
     * @return логин в нижнем регистре
     */
    private static String key(String login) {
        return login.toLowerCase(Locale.ROOT);
    }

    /**
     * Регистрирует нового пользователя и сохраняет его данные.
     *
     * @param login логин нового пользователя
     * @param password пароль нового пользователя
     * @throws MessengerException если логин или пароль некорректны,
     *                             логин уже занят или данные не удалось сохранить
     */
    public void register(String login, String password) throws MessengerException {
        if (login == null || !LOGIN_PATTERN.matcher(login).matches()) {
            throw new MessengerException(
                    Protocol.INVALID_LOGIN,
                    "Логин: 3-20 символов, латиница, цифры и подчеркивание");
        }

        if (password == null
                || password.length() < MIN_PASSWORD
                || password.length() > MAX_PASSWORD) {
            throw new MessengerException(
                    Protocol.WEAK_PASSWORD,
                    "Длина пароля должна быть от "
                            + MIN_PASSWORD + " до " + MAX_PASSWORD + " символов");
        }

        String salt = PasswordHasher.newSalt();
        Account account = new Account(
                login, salt, PasswordHasher.hash(password, salt));

        synchronized (this) {
            if (accounts.containsKey(key(login))) {
                throw new MessengerException(
                        Protocol.LOGIN_EXISTS, "Такой логин уже занят");
            }

            accounts.put(key(login), account);

            try {
                save();
            } catch (IOException e) {
                accounts.remove(key(login));
                LOG.error("Не удалось сохранить пользователей", e);
                throw new MessengerException(
                        Protocol.INTERNAL, "Не удалось сохранить данные");
            }
        }

        LOG.info("Зарегистрирован пользователь {}", login);
    }

    /**
     * Проверяет правильность логина и пароля пользователя.
     *
     * @param login логин пользователя
     * @param password введённый пароль
     * @return true, если учётные данные верны
     */
    public boolean authenticate(String login, String password) {
        Account account;

        synchronized (this) {
            account = login == null ? null : accounts.get(key(login));
        }

        if (account == null) {
            PasswordHasher.hash(password, DUMMY_SALT);
            return false;
        }

        return PasswordHasher.verify(password, account.salt(), account.hash());
    }

    /**
     * Возвращает сохранённый вариант написания логина.
     *
     * @param login логин для поиска
     * @return исходный логин пользователя или null, если пользователь не найден
     */
    public synchronized String canonicalLogin(String login) {
        Account account = accounts.get(key(login));
        return account == null ? null : account.login();
    }

    /**
     * Проверяет наличие пользователя в хранилище.
     *
     * @param login логин пользователя
     * @return true, если пользователь зарегистрирован
     */
    public synchronized boolean exists(String login) {
        return accounts.containsKey(key(login));
    }

    /**
     * Возвращает список логинов всех зарегистрированных пользователей.
     *
     * @return список логинов
     */
    public synchronized List<String> logins() {
        return accounts.values().stream()
                .map(Account::login)
                .toList();
    }

    /**
     * Сохраняет учётные записи пользователей в файл.
     *
     * @throws IOException если не удалось записать данные
     */
    private void save() throws IOException {
        List<String> lines = new ArrayList<>();

        for (Account account : accounts.values()) {
            lines.add(account.login() + ":"
                    + account.salt() + ":"
                    + account.hash());
        }

        Files.write(file, lines, StandardCharsets.UTF_8);
    }
}
