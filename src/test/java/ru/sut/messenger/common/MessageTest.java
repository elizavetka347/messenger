
package ru.sut.messenger.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;

class MessageTest {

    @Test
    void roundTripPreservesSpacesUnicodeAndNewlines() throws Exception {
        Message original = Message.of(
                "MSG",
                "Привет, мир! a+b=c\nвторая строка",
                "x y");

        Message decoded = Message.decode(original.encode());

        assertEquals(original, decoded);
        assertEquals("Привет, мир! a+b=c\nвторая строка", decoded.arg(0));
    }

    @Test
    void emptyArgumentsAreKept() throws Exception {
        Message decoded = Message.decode(
                Message.of("MSG", "", "a", "").encode());

        assertEquals(3, decoded.argCount());
        assertEquals("", decoded.arg(2));
    }

    @Test
    void commandWithoutArguments() throws Exception {
        Message decoded = Message.decode("LOBBIES");

        assertEquals("LOBBIES", decoded.command());
        assertEquals(0, decoded.argCount());
    }

    @Test
    void invalidLinesAreRejected() {
        assertThrows(MessengerException.class, () -> Message.decode(""));
        assertThrows(MessengerException.class, () -> Message.decode("login a b"));
        assertThrows(MessengerException.class, () -> Message.decode("LOGIN %zz"));
        assertThrows(IllegalArgumentException.class, () -> Message.of("bad command"));
    }

    @Test
    void lineReaderSplitsLinesAndHandlesCrLf() throws IOException {
        byte[] data = "one\r\ntwo\nthree".getBytes(StandardCharsets.UTF_8);
        LineReader reader = new LineReader(
                new ByteArrayInputStream(data), 100);

        assertEquals("one", reader.readLine());
        assertEquals("two", reader.readLine());
        assertEquals("three", reader.readLine());
        assertNull(reader.readLine());
    }

    @Test
    void lineReaderRejectsTooLongLine() {
        byte[] data = ("x".repeat(50) + "\n").getBytes(StandardCharsets.UTF_8);
        LineReader reader = new LineReader(
                new ByteArrayInputStream(data), 10);

        assertThrows(LineReader.LineTooLongException.class, reader::readLine);
    }
}
