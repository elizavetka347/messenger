
package ru.sut.messenger.server;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.IOException;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import ru.sut.messenger.client.ClientConnection;
import ru.sut.messenger.common.LineReader;
import ru.sut.messenger.common.Message;
import ru.sut.messenger.common.Protocol;

class ServerIntegrationTest {

    private static final class TestClient implements AutoCloseable {
        private final BlockingQueue<Message> inbox = new LinkedBlockingQueue<>();
        private final ClientConnection connection =
                new ClientConnection(inbox::add, () -> { });

        TestClient(int port) throws IOException {
            connection.connect("localhost", port);
        }

        void send(String command, String... args) throws IOException {
            connection.send(Message.of(command, args));
        }

        Message next(String command) throws InterruptedException {
            long deadline = System.nanoTime()
                    + TimeUnit.SECONDS.toNanos(5);

            while (System.nanoTime() < deadline) {
                Message message = inbox.poll(200, TimeUnit.MILLISECONDS);

                if (message != null && message.command().equals(command)) {
                    return message;
                }
            }

            throw new AssertionError("Не получено сообщение " + command);
        }

        void login(String login, String password) throws Exception {
            send(Protocol.REGISTER, login, password);
            assertEquals(Protocol.REGISTER, next(Protocol.OK).arg(0));

            send(Protocol.LOGIN, login, password);
            assertEquals(login, next(Protocol.OK).arg(1));
        }

        @Override
        public void close() {
            connection.close();
        }
    }

    private MessengerServer startServer(Path dir) throws IOException {
        MessengerServer server = new MessengerServer(
                0,
                new UserStore(dir.resolve("users.txt")),
                new LobbyManager(dir.resolve("lobbies.txt")));

        server.start();
        return server;
    }

    @Test
    void twoUsersChatInPublicLobby(@TempDir Path dir) throws Exception {
        try (MessengerServer server = startServer(dir);
             TestClient alice = new TestClient(server.getPort());
             TestClient bob = new TestClient(server.getPort())) {

            alice.login("alice", "password1");
            bob.login("bob", "password2");

            alice.send(Protocol.LOBBIES);
            assertEquals("general", alice.next(Protocol.LOBBIES).arg(0));

            alice.send(Protocol.JOIN, "general");
            alice.next(Protocol.OK);

            bob.send(Protocol.JOIN, "general");
            bob.next(Protocol.OK);

            alice.send(Protocol.MSG, "Привет, Боб!");

            Message received = bob.next(Protocol.MSG);
            assertEquals("alice", received.arg(1));
            assertEquals("Привет, Боб!", received.arg(3));
            assertEquals("alice", alice.next(Protocol.MSG).arg(1));

            bob.send(Protocol.USERS);
            Message users = bob.next(Protocol.USERS);

            assertEquals("[general, alice, bob]", users.args().toString());
        }
    }

    @Test
    void privateLobbyRequiresGrant(@TempDir Path dir) throws Exception {
        try (MessengerServer server = startServer(dir);
             TestClient alice = new TestClient(server.getPort())) {

            alice.login("alice", "password1");

            alice.send(Protocol.JOIN, "staff");
            assertEquals(
                    Protocol.ACCESS_DENIED,
                    alice.next(Protocol.ERR).arg(0));

            server.lobbies().grant("alice", "staff");

            alice.send(Protocol.JOIN, "staff");
            assertEquals("staff", alice.next(Protocol.OK).arg(1));
        }
    }

    @Test
    void negativeScenarios(@TempDir Path dir) throws Exception {
        try (MessengerServer server = startServer(dir);
             TestClient c1 = new TestClient(server.getPort());
             TestClient c2 = new TestClient(server.getPort())) {

            c1.send(Protocol.MSG, "до входа");
            assertEquals(
                    Protocol.NOT_AUTHENTICATED,
                    c1.next(Protocol.ERR).arg(0));

            c1.send(Protocol.LOGIN, "ghost", "password1");
            assertEquals(
                    Protocol.INVALID_CREDENTIALS,
                    c1.next(Protocol.ERR).arg(0));

            c1.login("alice", "password1");

            c1.send(Protocol.LOGIN, "alice", "password1");
            assertEquals(
                    Protocol.ALREADY_LOGGED,
                    c1.next(Protocol.ERR).arg(0));

            c2.send(Protocol.REGISTER, "alice", "other-pass");
            assertEquals(
                    Protocol.LOGIN_EXISTS,
                    c2.next(Protocol.ERR).arg(0));

            c2.send(Protocol.LOGIN, "alice", "password1");
            assertEquals(
                    Protocol.ALREADY_ONLINE,
                    c2.next(Protocol.ERR).arg(0));

            c1.send(Protocol.MSG, "нет лобби");
            assertEquals(
                    Protocol.NOT_IN_LOBBY,
                    c1.next(Protocol.ERR).arg(0));

            c1.send("HACK", "x");
            assertEquals(
                    Protocol.BAD_REQUEST,
                    c1.next(Protocol.ERR).arg(0));

            c1.send(Protocol.PING);
            assertNotNull(c1.next(Protocol.PONG));
        }
    }

    @Test
    void connectionIsClosedAfterFiveFailedLogins(@TempDir Path dir)
            throws Exception {
        try (MessengerServer server = startServer(dir);
             TestClient client = new TestClient(server.getPort())) {

            for (int i = 0; i < 4; i++) {
                client.send(Protocol.LOGIN, "ghost", "password1");

                assertEquals(
                        Protocol.INVALID_CREDENTIALS,
                        client.next(Protocol.ERR).arg(0));
            }

            client.send(Protocol.LOGIN, "ghost", "password1");

            assertEquals(
                    Protocol.TOO_MANY_ATTEMPTS,
                    client.next(Protocol.ERR).arg(0));
        }
    }

    @Test
    void tooLongLineIsRejectedAndConnectionClosed(@TempDir Path dir)
            throws Exception {
        try (MessengerServer server = startServer(dir);
             Socket socket = new Socket("localhost", server.getPort())) {

            socket.setSoTimeout(5000);

            String line = "MSG "
                    + "a".repeat(Protocol.MAX_LINE_LENGTH + 100)
                    + "\n";

            socket.getOutputStream().write(
                    line.getBytes(StandardCharsets.UTF_8));
            socket.getOutputStream().flush();

            LineReader reader = new LineReader(
                    socket.getInputStream(), 1000);

            Message reply = Message.decode(reader.readLine());

            assertEquals(Protocol.ERR, reply.command());
            assertEquals(Protocol.BAD_REQUEST, reply.arg(0));
            assertNull(reader.readLine());
        }
    }

    @Test
    void userCanReconnectAfterDisconnect(@TempDir Path dir)
            throws Exception {
        try (MessengerServer server = startServer(dir)) {
            try (TestClient first = new TestClient(server.getPort())) {
                first.login("alice", "password1");

                first.send(Protocol.QUIT);
                first.next(Protocol.BYE);
            }

            Thread.sleep(300);

            try (TestClient second = new TestClient(server.getPort())) {
                second.send(Protocol.LOGIN, "alice", "password1");

                assertEquals("alice", second.next(Protocol.OK).arg(1));
            }
        }
    }
}
