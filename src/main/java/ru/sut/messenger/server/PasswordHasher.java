
package ru.sut.messenger.server;

import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Base64;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

/**
 * Обеспечивает создание соли, хеширование паролей и проверку паролей.
 * Использует алгоритм PBKDF2WithHmacSHA256.
 */
public final class PasswordHasher {

    private static final int ITERATIONS = 600_000;
    private static final int KEY_LENGTH_BITS = 256;
    private static final int SALT_BYTES = 16;
    private static final SecureRandom RANDOM = new SecureRandom();

    /**
     * Закрытый конструктор, запрещающий создание экземпляров класса.
     */
    private PasswordHasher() {
    }

    /**
     * Создаёт случайную соль и возвращает её в формате Base64.
     *
     * @return случайная соль в формате Base64
     */
    public static String newSalt() {
        byte[] salt = new byte[SALT_BYTES];
        RANDOM.nextBytes(salt);
        return Base64.getEncoder().encodeToString(salt);
    }

    /**
     * Вычисляет хеш пароля с использованием указанной соли.
     *
     * @param password пароль пользователя
     * @param saltBase64 соль в формате Base64
     * @return хеш пароля в формате Base64
     * @throws IllegalStateException если алгоритм PBKDF2 недоступен
     */
    public static String hash(String password, String saltBase64) {
        PBEKeySpec spec = new PBEKeySpec(
                password.toCharArray(),
                Base64.getDecoder().decode(saltBase64),
                ITERATIONS,
                KEY_LENGTH_BITS);

        try {
            byte[] hash = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
                    .generateSecret(spec)
                    .getEncoded();

            return Base64.getEncoder().encodeToString(hash);
        } catch (GeneralSecurityException e) {
            throw new IllegalStateException("PBKDF2 недоступен", e);
        } finally {
            spec.clearPassword();
        }
    }

    /**
     * Проверяет, соответствует ли введённый пароль сохранённому хешу.
     *
     * @param password введённый пароль
     * @param saltBase64 соль в формате Base64
     * @param expectedHash сохранённый хеш пароля
     * @return true, если пароль совпадает с сохранённым хешем
     */
    public static boolean verify(
            String password, String saltBase64, String expectedHash) {
        byte[] actual = hash(password, saltBase64)
                .getBytes(StandardCharsets.UTF_8);

        return MessageDigest.isEqual(
                actual,
                expectedHash.getBytes(StandardCharsets.UTF_8));
    }
}
