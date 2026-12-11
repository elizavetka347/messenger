
package ru.sut.messenger.common;

import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Представляет сообщение протокола мессенджера.
 * Содержит команду и список аргументов, а также обеспечивает
 * кодирование и декодирование сообщений.
 */
public final class Message {

    private static final Pattern COMMAND_PATTERN = Pattern.compile("[A-Z]{2,12}");

    private final String command;
    private final List<String> args;

    /**
     * Создаёт сообщение; используется только фабричными методами класса.
     *
     * @param command название команды
     * @param args неизменяемый список аргументов
     */
    private Message(String command, List<String> args) {
        this.command = command;
        this.args = args;
    }

    /**
     * Создаёт сообщение с указанной командой и аргументами.
     *
     * @param command название команды
     * @param args аргументы команды
     * @return созданное сообщение
     * @throws IllegalArgumentException если название команды некорректно
     */
    public static Message of(String command, String... args) {
        if (command == null || !COMMAND_PATTERN.matcher(command).matches()) {
            throw new IllegalArgumentException("Некорректная команда: " + command);
        }

        return new Message(command, List.of(args));
    }

    /**
     * Преобразует строку протокола в объект сообщения.
     *
     * @param line строка с командой и аргументами
     * @return декодированное сообщение
     * @throws MessengerException если строка пустая, команда некорректна
     *                             или аргумент имеет неправильное кодирование
     */
    public static Message decode(String line) throws MessengerException {
        if (line == null || line.isBlank()) {
            throw new MessengerException(Protocol.BAD_REQUEST, "Пустая команда");
        }

        String[] parts = line.split(" ", -1);

        if (!COMMAND_PATTERN.matcher(parts[0]).matches()) {
            throw new MessengerException(Protocol.BAD_REQUEST, "Некорректный формат команды");
        }

        List<String> args = new ArrayList<>();

        for (int i = 1; i < parts.length; i++) {
            try {
                args.add(URLDecoder.decode(parts[i], StandardCharsets.UTF_8));
            } catch (IllegalArgumentException e) {
                throw new MessengerException(Protocol.BAD_REQUEST, "Некорректное кодирование аргумента");
            }
        }

        return new Message(parts[0], List.copyOf(args));
    }

    /**
     * Кодирует сообщение в строку протокола.
     * Аргументы кодируются в формате URL с использованием UTF-8.
     *
     * @return строка, готовая для передачи по сети
     */
    public String encode() {
        StringBuilder sb = new StringBuilder(command);

        for (String arg : args) {
            sb.append(' ').append(URLEncoder.encode(arg, StandardCharsets.UTF_8));
        }

        return sb.toString();
    }

    /**
     * Возвращает название команды.
     *
     * @return название команды
     */
    public String command() {
        return command;
    }

    /**
     * Возвращает список аргументов сообщения.
     *
     * @return неизменяемый список аргументов
     */
    public List<String> args() {
        return args;
    }

    /**
     * Возвращает количество аргументов сообщения.
     *
     * @return количество аргументов
     */
    public int argCount() {
        return args.size();
    }

    /**
     * Возвращает аргумент по указанному индексу.
     *
     * @param index индекс аргумента
     * @return значение аргумента
     * @throws IndexOutOfBoundsException если индекс находится вне границ списка
     */
    public String arg(int index) {
        return args.get(index);
    }

    /**
     * Проверяет равенство двух сообщений по команде и аргументам.
     *
     * @param o объект для сравнения
     * @return true, если сообщения равны
     */
    @Override
    public boolean equals(Object o) {
        return o instanceof Message other
                && command.equals(other.command)
                && args.equals(other.args);
    }

    /**
     * Вычисляет хеш-код сообщения.
     *
     * @return хеш-код сообщения
     */
    @Override
    public int hashCode() {
        return Objects.hash(command, args);
    }

    // Аргументы не выводятся, так как могут содержать пароль.

    /**
     * Возвращает краткое текстовое представление сообщения.
     * Значения аргументов не выводятся, чтобы не раскрывать конфиденциальные данные.
     *
     * @return строковое представление сообщения
     */
    @Override
    public String toString() {
        return "Message[" + command + ", args=" + args.size() + "]";
    }
}
