package kim.biryeong.semiontd.persistence;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.*;

class SQLitePlayerConnectionLogTest {
    @TempDir Path configDir;

    @Test
    void keepsEachJoinAcrossSharedAddressesReconnectsNameChangesAndRestarts() throws Exception {
        var first = UUID.randomUUID();
        var second = UUID.randomUUID();
        var ipv4 = InetAddress.getByAddress("ignored.example", new byte[]{(byte) 192, 0, 2, 17});
        long before = System.currentTimeMillis();
        try (var log = new SQLitePlayerConnectionLog(configDir)) {
            log.recordJoin(first, "First", new InetSocketAddress(ipv4, 19000));
            log.recordJoin(second, "Second", new InetSocketAddress(ipv4, 19001));
            log.recordJoin(first, "First", new InetSocketAddress(ipv4, 19002));
        }
        try (var log = new SQLitePlayerConnectionLog(configDir)) {
            log.recordJoin(first, "Renamed", new InetSocketAddress("2001:db8::42", 19003));
        }
        long after = System.currentTimeMillis();

        assertFalse(Files.exists(configDir.resolve("semiontd.db")));
        var database = configDir.resolve("private/player-connections.db");
        assertTrue(Files.isRegularFile(database));
        try (var db = SQLiteSupport.connect(database); var statement = db.createStatement();
             var rows = statement.executeQuery("SELECT * FROM player_connections ORDER BY id")) {
            for (var name : new String[]{"First", "Second", "First", "Renamed"}) {
                assertTrue(rows.next());
                assertEquals(name, rows.getString("player_name"));
                assertEquals((name.equals("Second") ? second : first).toString(), rows.getString("player_id"));
                assertEquals(name.equals("Renamed") ? "2001:db8::42" : "192.0.2.17", rows.getString("ip_address"));
                assertTrue(rows.getLong("joined_at") >= before && rows.getLong("joined_at") <= after);
            }
            assertFalse(rows.next());
        }
    }

    @Test
    void skipsEmbeddedAndUnresolvedAddressesInsteadOfInventingASharedIp() {
        try (var log = new SQLitePlayerConnectionLog(configDir)) {
            var id = UUID.randomUUID();
            log.recordJoin(id, "Mock", new SocketAddress() {});
            log.recordJoin(id, "Mock", InetSocketAddress.createUnresolved("unresolved.invalid", 1234));
            log.recordJoin(id, "Mock", new InetSocketAddress(1234));
            log.recordJoin(id, "Mock", null);
        }
        assertFalse(Files.exists(configDir.resolve("private")));
    }

    @Test
    void unavailableStorageAndShutdownDoNotFailAJoin() throws Exception {
        var blocked = Files.writeString(configDir.resolve("private"), "existing file");
        var remote = new InetSocketAddress("192.0.2.18", 19000);
        var log = new SQLitePlayerConnectionLog(configDir);
        try (log) {
            assertDoesNotThrow(() -> log.recordJoin(UUID.randomUUID(), "First", remote));
        }
        assertDoesNotThrow(() -> log.recordJoin(UUID.randomUUID(), "Second", remote));
        assertEquals("existing file", Files.readString(blocked));
    }
}
