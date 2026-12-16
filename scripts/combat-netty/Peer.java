import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.phys.Vec3;
import java.net.InetSocketAddress;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.client.multiplayer.RegistryDataCollector;
import net.minecraft.client.multiplayer.ClientRegistryLayer;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.*;
import net.minecraft.network.protocol.*;
import net.minecraft.network.protocol.login.*;
import net.minecraft.network.protocol.configuration.*;
import net.minecraft.network.protocol.common.*;
import net.minecraft.network.protocol.game.*;
import net.minecraft.network.chat.Component;
import net.minecraft.server.packs.resources.ResourceProvider;
import net.minecraft.server.level.ClientInformation;
import net.minecraft.server.network.EventLoopGroupHolder;

/** Synthetic Minecraft protocol client for the isolated server, with no rendering. */
public final class Peer implements InvocationHandler {
    private static final String HOST = "127.0.0.1";
    private static final int PORT = Integer.getInteger("semion.qa.port");
    private static final List<Peer> CLIENTS = new CopyOnWriteArrayList<>();
    private static RegistryAccess.Frozen registries;
    private static String packHash;

    private final RegistryDataCollector data = new RegistryDataCollector();
    private final String name;
    private final Connection connection;
    private volatile boolean playing;
    private volatile long received;
    private PositionMoveRotation pose = new PositionMoveRotation(Vec3.ZERO, Vec3.ZERO, 0, 0);

    private Peer(int index) {
        name = "NetQA" + index;
        connection = Connection.connectToServer(new InetSocketAddress(HOST, PORT), EventLoopGroupHolder.remote(false), null);
        connection.initiateServerboundPlayConnection(HOST, PORT, handler(ClientLoginPacketListener.class));
        UUID uuid = UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
        connection.send(new ServerboundHelloPacket(name, uuid));
    }

    private <T> T handler(Class<T> api) {
        return api.cast(Proxy.newProxyInstance(Peer.class.getClassLoader(), new Class<?>[]{api}, this));
    }

    private void finishConfiguration() {
        synchronized (Peer.class) {
            if (registries == null) {
                registries = data.collectGameRegistries(ResourceProvider.EMPTY,
                        ClientRegistryLayer.createRegistryAccess().compositeAccess(), false);
            }
        }
        var decorator = RegistryFriendlyByteBuf.decorator(registries);
        connection.setupInboundProtocol(GameProtocols.CLIENTBOUND_TEMPLATE.bind(decorator),
                handler(ClientGamePacketListener.class));
        connection.send(ServerboundFinishConfigurationPacket.INSTANCE);
        connection.setupOutboundProtocol(GameProtocols.SERVERBOUND_TEMPLATE.bind(decorator, new GameProtocols.Context() {
            public boolean hasInfiniteMaterials() { return false; }
            public boolean canUseCommandBlocks() { return false; }
        }));
    }

    private void packet(Packet<?> msg) {
        received++;
        switch (msg) {
            case ClientboundLoginCompressionPacket p -> connection.setupCompression(p.getCompressionThreshold(), false);
            case ClientboundLoginFinishedPacket ignored -> {
                connection.setupInboundProtocol(ConfigurationProtocols.CLIENTBOUND,
                        handler(ClientConfigurationPacketListener.class));
                connection.send(ServerboundLoginAcknowledgedPacket.INSTANCE);
                connection.setupOutboundProtocol(ConfigurationProtocols.SERVERBOUND);
                connection.send(new ServerboundClientInformationPacket(ClientInformation.createDefault()));
            }
            case ClientboundCustomQueryPacket p -> connection.send(new ServerboundCustomQueryAnswerPacket(p.transactionId(), null));
            case ClientboundSelectKnownPacks ignored -> connection.send(new ServerboundSelectKnownPacks(List.of()));
            case ClientboundRegistryDataPacket p -> data.appendContents(p.registry(), p.entries());
            case ClientboundUpdateTagsPacket p when !playing -> data.appendTags(p.tags());
            case ClientboundFinishConfigurationPacket ignored -> finishConfiguration();
            case ClientboundResourcePackPushPacket p -> {
                if (!p.hash().isEmpty() && !p.hash().equalsIgnoreCase(packHash)) {
                    throw new IllegalStateException("Local QA pack mismatch");
                }
                // The receiver acknowledges the local pack without initializing a renderer.
                for (var action : List.of(ServerboundResourcePackPacket.Action.ACCEPTED,
                        ServerboundResourcePackPacket.Action.DOWNLOADED,
                        ServerboundResourcePackPacket.Action.SUCCESSFULLY_LOADED)) {
                    connection.send(new ServerboundResourcePackPacket(p.id(), action));
                }
            }
            case ClientboundLoginPacket ignored -> {
                connection.send(new ServerboundPlayerLoadedPacket());
                playing = true;
            }
            case ClientboundPlayerPositionPacket p -> {
                pose = PositionMoveRotation.calculateAbsolute(pose, p.change(), p.relatives());
                connection.send(new ServerboundAcceptTeleportationPacket(p.id(), pose.position().x, pose.position().y,
                        pose.position().z, pose.yRot(), pose.xRot()));
            }
            case ClientboundChunkBatchFinishedPacket ignored -> connection.send(new ServerboundChunkBatchReceivedPacket(14));
            case ClientboundKeepAlivePacket p -> connection.send(new ServerboundKeepAlivePacket(p.getId()));
            case ClientboundPingPacket p -> connection.send(new ServerboundPongPacket(p.getId()));
            case ClientboundBundlePacket p -> p.subPackets().forEach(this::packet);
            case ClientboundLoginDisconnectPacket p -> System.err.println(name + " " + p.reason().getString());
            case ClientboundDisconnectPacket p -> System.err.println(name + " " + p.reason().getString());
            default -> { }
        }
    }

    @Override
    public Object invoke(Object obj, Method method, Object[] args) throws Throwable {
        return switch (method.getName()) {
            case "isAcceptingMessages" -> connection.isConnected();
            case "toString" -> "Peer-" + name;
            case "hashCode" -> System.identityHashCode(obj);
            case "equals" -> obj == args[0];
            case "onDisconnect" -> {
                playing = false;
                yield null;
            }
            default -> {
                if (method.isDefault()) yield InvocationHandler.invokeDefault(obj, method, args);
                if (args != null && args.length == 1 && args[0] instanceof Packet<?> p) packet(p);
                yield null;
            }
        };
    }

    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var hash = java.security.MessageDigest.getInstance("SHA-1");
        try (var stream = Files.newInputStream(Path.of("polymer/resource_pack.zip"))) {
            stream.transferTo(new java.security.DigestOutputStream(java.io.OutputStream.nullOutputStream(), hash));
        }
        packHash = HexFormat.of().formatHex(hash.digest());

        var pool = Executors.newSingleThreadScheduledExecutor(Thread.ofPlatform().daemon().factory());
        try (var log = new java.io.PrintWriter(Files.newBufferedWriter(Path.of("peers.csv")));
             var input = new java.io.BufferedReader(new java.io.InputStreamReader(System.in))) {
            log.println("ms,player,connected,in_game,packets");
            pool.scheduleAtFixedRate(() -> {
                for (var p : CLIENTS) {
                    if (p.connection.isConnected()) {
                        p.connection.tick();
                        if (p.playing) p.connection.send(ServerboundClientTickEndPacket.INSTANCE);
                    }
                }
            }, 0, 50, TimeUnit.MILLISECONDS);
            pool.scheduleAtFixedRate(() -> {
                long now = System.currentTimeMillis();
                for (var p : CLIENTS) {
                    log.println(now + "," + p.name + "," + p.connection.isConnected() + "," + p.playing + "," + p.received);
                }
                log.flush();
            }, 0, 500, TimeUnit.MILLISECONDS);
            for (String op; (op = input.readLine()) != null && !op.equals("stop");) {
                int count = Integer.parseInt(op);
                if (count < 1 || count > 8) throw new IllegalArgumentException("Expected 1..8 clients");
                while (CLIENTS.size() < count) {
                    var peer = new Peer(CLIENTS.size() + 1);
                    CLIENTS.add(peer);
                    for (int i = 0; i < 80 && !peer.playing && peer.connection.isConnected(); i++) Thread.sleep(100);
                    if (!peer.playing) throw new IllegalStateException("Failed to join " + peer.name);
                    Thread.sleep(350);
                }
                System.out.println("NETQA_CONNECTED " + count);
            }
        } finally {
            pool.shutdownNow();
            for (var p : CLIENTS) p.connection.disconnect(Component.literal("Local test completed"));
        }
        System.exit(0);
    }
}
