
package ru.sut.messenger.common;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * Читает входящий поток данных построчно в кодировке UTF-8.
 * Ограничивает максимальную длину одной строки.
 */
public final class LineReader {

    /**
     * Исключение, возникающее при превышении допустимой длины строки.
     */
    public static final class LineTooLongException extends IOException {
        private static final long serialVersionUID = 1L;

        /**
         * Создаёт исключение с указанием допустимой длины строки.
         *
         * @param limit максимальная длина строки в байтах
         */
        public LineTooLongException(int limit) {
            super("Строка длиннее " + limit + " байт");
        }
    }

    private final InputStream in;
    private final int maxLength;

    /**
     * Создаёт средство чтения строк из входящего потока.
     *
     * @param in входящий поток данных
     * @param maxLength максимальная длина строки в байтах
     */
    public LineReader(InputStream in, int maxLength) {
        this.in = new BufferedInputStream(in);
        this.maxLength = maxLength;
    }

    /**
     * Считывает одну строку из входящего потока.
     *
     * @return прочитанная строка или null, если поток закончился и данных нет
     * @throws IOException если произошла ошибка чтения
     * @throws LineTooLongException если длина строки превысила допустимый предел
     */
    public String readLine() throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        int b;

        while ((b = in.read()) != -1) {
            if (b == '\n') {
                return toText(buffer);
            }

            if (buffer.size() >= maxLength) {
                throw new LineTooLongException(maxLength);
            }

            buffer.write(b);
        }

        return buffer.size() == 0 ? null : toText(buffer);
    }

    /**
     * Преобразует прочитанные байты в строку UTF-8.
     * Удаляет символ возврата каретки в конце строки.
     *
     * @param buffer буфер с прочитанными байтами
     * @return строка в кодировке UTF-8
     */
    private static String toText(ByteArrayOutputStream buffer) {
        String text = buffer.toString(StandardCharsets.UTF_8);
        return text.endsWith("\r")
                ? text.substring(0, text.length() - 1)
                : text;
    }
}
