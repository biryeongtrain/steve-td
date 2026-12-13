package kim.biryeong.semiontd.persistence;

import com.google.common.net.InetAddresses;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** One local row per successful network join. Kept out of match data and rating backups. */
public final class SQLitePlayerConnectionLog implements AutoCloseable {
    private static final Logger LOGGER = LoggerFactory.getLogger(SQLitePlayerConnectionLog.class);
    private final Path database;
    private final ThreadPoolExecutor writer = new ThreadPoolExecutor(1, 1, 0, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(512), Thread.ofPlatform().daemon().name("semion-connection-log").factory());

    public SQLitePlayerConnectionLog(Path configDir) {
        database = configDir.resolve("private/player-connections.db");
    }

    public void recordJoin(UUID playerId, String playerName, SocketAddress remoteAddress) {
        if (!(remoteAddress instanceof InetSocketAddress remote) || remote.isUnresolved()
                || remote.getAddress().isAnyLocalAddress()) {
            return;
        }
        long joinedAt = System.currentTimeMillis();
        String ip = InetAddresses.toAddrString(remote.getAddress());
        try {
            writer.execute(() -> append(joinedAt, playerId, playerName, ip));
        } catch (RejectedExecutionException rejected) {
            LOGGER.warn("Connection log queue full or closed, skipped one join.");
        }
    }

    private void append(long joinedAt, UUID playerId, String playerName, String ip) {
        try {
            if (Files.notExists(database) && database.getFileSystem().supportedFileAttributeViews().contains("posix")) {
                Files.createDirectories(database.getParent(),
                        PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rwx------")));
                Files.createFile(database, PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
            }
            try (var connection = SQLiteSupport.connect(database); var schema = connection.createStatement()) {
                schema.execute("""
                        CREATE TABLE IF NOT EXISTS player_connections (
                            id INTEGER PRIMARY KEY,
                            joined_at INTEGER NOT NULL,
                            player_id TEXT NOT NULL,
                            player_name TEXT NOT NULL,
                            ip_address TEXT NOT NULL
                        )
                        """);
                schema.execute("CREATE INDEX IF NOT EXISTS idx_connections_ip ON player_connections(ip_address, joined_at)");
                schema.execute("CREATE INDEX IF NOT EXISTS idx_connections_player ON player_connections(player_id, joined_at)");
                try (var insert = connection.prepareStatement("""
                        INSERT INTO player_connections(joined_at, player_id, player_name, ip_address)
                        VALUES (?, ?, ?, ?)
                        """)) {
                    insert.setLong(1, joinedAt);
                    insert.setString(2, playerId.toString());
                    insert.setString(3, playerName);
                    insert.setString(4, ip);
                    insert.executeUpdate();
                }
            }
        } catch (IOException | SQLException | RuntimeException failure) {
            // Driver messages can contain bound values. Keep the fallback log free of player data.
            LOGGER.warn("Could not store a player join ({}).", failure.getClass().getSimpleName());
        }
    }

    @Override
    public void close() {
        writer.shutdown();
        try {
            if (!writer.awaitTermination(15, TimeUnit.SECONDS)) {
                LOGGER.warn("Connection log did not finish before shutdown. Pending joins may be lost.");
                writer.shutdownNow();
            }
        } catch (InterruptedException interrupted) {
            writer.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
