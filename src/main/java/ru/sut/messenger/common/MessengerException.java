
package ru.sut.messenger.common;

/**
 * Исключение, используемое для передачи ошибок приложения.
 * Содержит код ошибки и текстовое описание.
 */
public class MessengerException extends Exception {

    private static final long serialVersionUID = 1L;

    /**
     * Код ошибки, используемый для определения её типа.
     */
    private final String code;

    /**
     * Создаёт исключение с указанным кодом и сообщением.
     *
     * @param code код ошибки
     * @param message описание ошибки
     */
    public MessengerException(String code, String message) {
        super(message);
        this.code = code;
    }

    /**
     * Возвращает код ошибки.
     *
     * @return код ошибки
     */
    public String getCode() {
        return code;
    }
}
