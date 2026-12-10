
package ru.sut.messenger.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.sut.messenger.common.Message;
import ru.sut.messenger.common.MessengerException;
import ru.sut.messenger.common.Protocol;

class LobbyManagerTest {

    private static final class FakeSession implements Session {
        private final String login;
        private final List<Message> received = new ArrayList<>();

        FakeSession(String login) {
            this.login = login;
        }

        @Override
        public String login() {
            return login;
        }

        @Override
        public void send(Message message) {
            received.add(message);
        }

        boolean got(String command) {
            return received.stream()
                    .anyMatch(message -> message.command().equals(command));
        }
    }

    @Test
    void defaultLobbiesAndAccessList(@TempDir Path dir) throws Exception {
        LobbyManager lobbies = new LobbyManager(dir.resolve("lobbies.txt"));

        assertEquals(List.of("general"), lobbies.accessibleLobbies("alice"));

        lobbies.grant("alice", "staff");

        assertEquals(
                List.of("general", "staff"),
                lobbies.accessibleLobbies("ALICE"));

        lobbies.revoke("alice", "staff");

        assertEquals(List.of("general"), lobbies.accessibleLobbies("alice"));
    }

    @Test
    void joinPrivateLobbyIsDeniedWithoutGrant(@TempDir Path dir)
            throws Exception {
        LobbyManager lobbies = new LobbyManager(dir.resolve("lobbies.txt"));
        FakeSession alice = new FakeSession("alice");

        assertEquals(
                Protocol.ACCESS_DENIED,
                assertThrows(
                        MessengerException.class,
                        () -> lobbies.join(alice, "staff")).getCode());

        assertEquals(
                Protocol.NO_SUCH_LOBBY,
                assertThrows(
                        MessengerException.class,
                        () -> lobbies.join(alice, "nope")).getCode());

        lobbies.grant("alice", "staff");
        lobbies.join(alice, "staff");

        assertEquals("staff", lobbies.currentLobby("alice"));
    }

    @Test
    void messagesReachOnlyMembersOfTheSameLobby(@TempDir Path dir)
            throws Exception {
        LobbyManager lobbies = new LobbyManager(dir.resolve("lobbies.txt"));
        lobbies.createLobby("games", true);

        FakeSession alice = new FakeSession("alice");
        FakeSession bob = new FakeSession("bob");
        FakeSession carol = new FakeSession("carol");

        lobbies.join(alice, "general");
        lobbies.join(bob, "general");
        lobbies.join(carol, "games");

        lobbies.post(alice, "Привет всем");

        assertTrue(alice.got(Protocol.MSG));
        assertTrue(bob.got(Protocol.MSG));
        assertFalse(carol.got(Protocol.MSG));

        Message msg = bob.received.stream()
                .filter(message -> message.command().equals(Protocol.MSG))
                .findFirst()
                .orElseThrow();

        assertEquals("general", msg.arg(0));
        assertEquals("alice", msg.arg(1));
        assertEquals("Привет всем", msg.arg(3));
    }

    @Test
    void postValidation(@TempDir Path dir) throws Exception {
        LobbyManager lobbies = new LobbyManager(dir.resolve("lobbies.txt"));
        FakeSession alice = new FakeSession("alice");

        assertEquals(
                Protocol.NOT_IN_LOBBY,
                assertThrows(
                        MessengerException.class,
                        () -> lobbies.post(alice, "hi")).getCode());

        lobbies.join(alice, "general");

        assertEquals(
                Protocol.EMPTY_MESSAGE,
                assertThrows(
                        MessengerException.class,
                        () -> lobbies.post(alice, "   ")).getCode());

        String tooLong = "x".repeat(Protocol.MAX_TEXT_LENGTH + 1);

        assertEquals(
                Protocol.MESSAGE_TOO_LONG,
                assertThrows(
                        MessengerException.class,
                        () -> lobbies.post(alice, tooLong)).getCode());
    }

    @Test
    void revokeKicksMemberAndLeaveNotifiesOthers(@TempDir Path dir)
            throws Exception {
        LobbyManager lobbies = new LobbyManager(dir.resolve("lobbies.txt"));
        FakeSession alice = new FakeSession("alice");
        FakeSession bob = new FakeSession("bob");

        lobbies.grant("alice", "staff");
        lobbies.grant("bob", "staff");
        lobbies.join(alice, "staff");
        lobbies.join(bob, "staff");

        lobbies.revoke("alice", "staff");

        assertNull(lobbies.currentLobby("alice"));
        assertEquals(List.of("bob"), lobbies.members("staff"));
        assertTrue(alice.got(Protocol.SYS));

        lobbies.leave(bob);

        assertEquals(List.of(), lobbies.members("staff"));
    }

    @Test
    void configurationIsPersisted(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("lobbies.txt");

        LobbyManager first = new LobbyManager(file);
        first.createLobby("dev", false);
        first.grant("alice", "dev");

        LobbyManager second = new LobbyManager(file);

        assertEquals(
                List.of("general", "dev"),
                second.accessibleLobbies("alice"));
        assertEquals(
                List.of("general"),
                second.accessibleLobbies("bob"));

        assertEquals(
                Protocol.LOBBY_EXISTS,
                assertThrows(
                        MessengerException.class,
                        () -> second.createLobby("dev", true)).getCode());

        assertEquals(
                Protocol.INVALID_LOBBY,
                assertThrows(
                        MessengerException.class,
                        () -> second.createLobby("Bad Name", true)).getCode());
    }
}
