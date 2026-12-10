
package ru.sut.messenger.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class AdminConsoleTest {

    private record TestContext(
            UserStore users,
            LobbyManager lobbies,
            AdminConsole console) {
    }

    private TestContext createContext(Path dir) throws Exception {
        UserStore users = new UserStore(dir.resolve("users.txt"));
        LobbyManager lobbies = new LobbyManager(dir.resolve("lobbies.txt"));
        MessengerServer server = new MessengerServer(0, users, lobbies);
        AdminConsole console = new AdminConsole(server, users, lobbies);

        return new TestContext(users, lobbies, console);
    }

    @Test
    void helpCommandReturnsCommandList(@TempDir Path dir) throws Exception {
        TestContext context = createContext(dir);

        String result = context.console().execute("help");

        assertTrue(result.contains("users"));
        assertTrue(result.contains("online"));
        assertTrue(result.contains("lobbies"));
        assertTrue(result.contains("create"));
        assertTrue(result.contains("grant"));
        assertTrue(result.contains("revoke"));
    }

    @Test
    void usersCommandReturnsRegisteredUsers(@TempDir Path dir) throws Exception {
        TestContext context = createContext(dir);

        context.users().register("alice", "password1");
        context.users().register("bob", "password2");

        assertEquals("Пользователи: alice, bob",
                context.console().execute("users"));
    }

    @Test
    void onlineCommandReturnsEmptyListWhenNobodyIsOnline(@TempDir Path dir)
            throws Exception {
        TestContext context = createContext(dir);

        assertEquals("Онлайн: ", context.console().execute("online"));
    }

    @Test
    void lobbiesCommandReturnsDefaultLobbies(@TempDir Path dir) throws Exception {
        TestContext context = createContext(dir);

        String result = context.console().execute("lobbies");

        assertTrue(result.contains("general"));
        assertTrue(result.contains("staff"));
    }

    @Test
    void createCommandCreatesLobby(@TempDir Path dir) throws Exception {
        TestContext context = createContext(dir);

        String result = context.console().execute("create games public");

        assertEquals("Лобби создано: games", result);
        assertTrue(context.console().execute("lobbies").contains("games"));
    }

    @Test
    void grantAndRevokeCommandsManageAccess(@TempDir Path dir)
            throws Exception {
        TestContext context = createContext(dir);

        context.users().register("alice", "password1");

        assertEquals("Доступ выдан: alice -> staff",
                context.console().execute("grant alice staff"));

        assertTrue(context.lobbies().accessibleLobbies("alice").contains("staff"));

        assertEquals("Доступ отозван: alice -> staff",
                context.console().execute("revoke alice staff"));

        assertFalse(context.lobbies().accessibleLobbies("alice").contains("staff"));
    }

    @Test
    void grantRejectsUnknownUser(@TempDir Path dir) throws Exception {
        TestContext context = createContext(dir);

        assertEquals("Пользователь не найден: ghost",
                context.console().execute("grant ghost staff"));
    }

    @Test
    void unknownCommandReturnsError(@TempDir Path dir) throws Exception {
        TestContext context = createContext(dir);

        assertEquals("Неизвестная команда. Введите help.",
                context.console().execute("something"));
    }

    @Test
    void commandWithWrongNumberOfArgumentsReturnsError(@TempDir Path dir)
            throws Exception {
        TestContext context = createContext(dir);

        assertTrue(context.console().execute("create games").startsWith("Ошибка:"));
        assertTrue(context.console().execute("grant alice").startsWith("Ошибка:"));
        assertTrue(context.console().execute("revoke alice").startsWith("Ошибка:"));
    }
}
