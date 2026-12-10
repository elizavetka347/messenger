
package ru.sut.messenger.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.sut.messenger.common.MessengerException;
import ru.sut.messenger.common.Protocol;

class UserStoreTest {

    @Test
    void hashingIsSaltedAndVerifiable() {
        String salt1 = PasswordHasher.newSalt();
        String salt2 = PasswordHasher.newSalt();

        String hash = PasswordHasher.hash("secret1", salt1);

        assertNotEquals(salt1, salt2);
        assertNotEquals(hash, PasswordHasher.hash("secret1", salt2));
        assertTrue(PasswordHasher.verify("secret1", salt1, hash));
        assertFalse(PasswordHasher.verify("secret2", salt1, hash));
    }

    @Test
    void registerAndAuthenticate(@TempDir Path dir) throws Exception {
        UserStore store = new UserStore(dir.resolve("users.txt"));

        store.register("Alice", "password1");

        assertTrue(store.authenticate("alice", "password1"));
        assertFalse(store.authenticate("alice", "wrong-pass"));
        assertFalse(store.authenticate("nobody", "password1"));
        assertEquals("Alice", store.canonicalLogin("ALICE"));
    }

    @Test
    void passwordIsNotStoredInPlainText(@TempDir Path dir)
            throws Exception {
        Path file = dir.resolve("users.txt");

        new UserStore(file).register("bob_1", "my-secret-pass");

        assertFalse(Files.readString(file).contains("my-secret-pass"));
    }

    @Test
    void usersSurviveRestart(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("users.txt");

        new UserStore(file).register("carol", "password1");

        UserStore reloaded = new UserStore(file);

        assertTrue(reloaded.authenticate("carol", "password1"));
        assertEquals(1, reloaded.logins().size());
    }

    @Test
    void invalidRegistrationsAreRejected(@TempDir Path dir)
            throws Exception {
        UserStore store = new UserStore(dir.resolve("users.txt"));

        store.register("dave", "password1");

        assertEquals(
                Protocol.LOGIN_EXISTS,
                assertThrows(
                        MessengerException.class,
                        () -> store.register("DAVE", "password2")).getCode());

        assertEquals(
                Protocol.INVALID_LOGIN,
                assertThrows(
                        MessengerException.class,
                        () -> store.register("a b", "password1")).getCode());

        assertEquals(
                Protocol.INVALID_LOGIN,
                assertThrows(
                        MessengerException.class,
                        () -> store.register("ab", "password1")).getCode());

        assertEquals(
                Protocol.WEAK_PASSWORD,
                assertThrows(
                        MessengerException.class,
                        () -> store.register("erin", "123")).getCode());
    }
}
