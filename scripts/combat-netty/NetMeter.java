package local.combat;

import io.netty.buffer.ByteBuf;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.concurrent.SingleThreadEventExecutor;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.net.InetSocketAddress;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.network.Connection;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;

/** One handler at the socket end of each pipeline. Only its event loop mutates counters. */
final class NetMeter extends ChannelDuplexHandler {
    static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();
    private static final String NAME = "semion_network_fixture";
    private final String peer;
    private final Channel channel;
    private final AtomicBoolean queued = new AtomicBoolean();
    private long rx;
    private long tx;
    private long writes;
    private long flushes;
    private long blocked;
    private long blockedSince;
    private long blockedNs;
    private long peakBytes;
    private long failedWrites;

    private NetMeter(String peer, Channel channel) {
        this.peer = peer;
        this.channel = channel;
    }

    static NetMeter attach(ServerPlayer player) throws ReflectiveOperationException {
        var conn = ServerCommonPacketListenerImpl.class.getDeclaredField("connection");
        var socket = Connection.class.getDeclaredField("channel");
        conn.setAccessible(true);
        socket.setAccessible(true);
        Channel channel = (Channel) socket.get(conn.get(player.connection));
        String name = player.getGameProfile().name();
        if (!(channel.remoteAddress() instanceof InetSocketAddress a && a.getAddress().isLoopbackAddress())
                || !name.matches("NetQA[1-8]")) {
            throw new IllegalArgumentException("Expected a local synthetic client");
        }
        var existing = channel.pipeline().get(NAME);
        if (existing != null) return (NetMeter) existing;
        NetMeter meter = new NetMeter(name, channel);
        channel.pipeline().addFirst(NAME, meter);
        return meter;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
        if (message instanceof ByteBuf b) rx += b.readableBytes();
        ctx.fireChannelRead(message);
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) throws Exception {
        if (message instanceof ByteBuf b) {
            tx += b.readableBytes();
            writes++;
            if (!promise.isVoid()) promise.addListener(result -> {
                if (!result.isSuccess()) failedWrites++;
            });
        }
        ctx.write(message, promise);
    }

    private long pending() {
        var buffer = channel.unsafe().outboundBuffer();
        return buffer == null ? 0 : buffer.totalPendingWriteBytes();
    }

    @Override
    public void flush(ChannelHandlerContext ctx) throws Exception {
        peakBytes = Math.max(peakBytes, pending());
        flushes++;
        ctx.flush();
    }

    @Override
    public void channelWritabilityChanged(ChannelHandlerContext ctx) throws Exception {
        if (!channel.isWritable() && blockedSince == 0) {
            blocked++;
            blockedSince = System.nanoTime();
        } else if (channel.isWritable() && blockedSince != 0) {
            blockedNs += System.nanoTime() - blockedSince;
            blockedSince = 0;
        }
        ctx.fireChannelWritabilityChanged();
    }

    record Sample(String peer, long nanos, long delayNs, long thread, long cpuNs, int tasks,
                  long pending, long peakBytes, long rx, long tx, long writes, long flushes,
                  long blocked, long blockedNs, long failedWrites) {}

    private void submit(ConcurrentLinkedQueue<Sample> output) {
        if (!queued.compareAndSet(false, true)) return;
        long start = System.nanoTime();
        try {
            channel.eventLoop().execute(() -> {
                try {
                    long now = System.nanoTime();
                    long thread = Thread.currentThread().threadId();
                    int tasks = channel.eventLoop() instanceof SingleThreadEventExecutor e ? e.pendingTasks() : -1;
                    long cpu = THREADS.isCurrentThreadCpuTimeSupported() ? THREADS.getCurrentThreadCpuTime() : -1;
                    long paused = blockedNs + (blockedSince == 0 ? 0 : now - blockedSince);
                    output.add(new Sample(peer, now, now - start, thread, cpu, tasks, pending(), peakBytes,
                            rx, tx, writes, flushes, blocked, paused, failedWrites));
                    peakBytes = 0;
                } finally {
                    queued.set(false);
                }
            });
        } catch (RejectedExecutionException closed) {
            queued.set(false);
        }
    }

    static final class Sampler implements AutoCloseable {
        private final ScheduledExecutorService timer = Executors.newSingleThreadScheduledExecutor(
                Thread.ofPlatform().daemon().name("NetQA-sampler").factory());
        private final ConcurrentLinkedQueue<Sample> rows = new ConcurrentLinkedQueue<>();

        Sampler(List<ServerPlayer> players) throws ReflectiveOperationException {
            List<NetMeter> channels = new ArrayList<>();
            for (var player : players) channels.add(attach(player));
            timer.scheduleWithFixedDelay(() -> channels.forEach(w -> w.submit(rows)), 0, 25, TimeUnit.MILLISECONDS);
        }

        List<Sample> samples(long from, long until) {
            return rows.stream().filter(row -> row.nanos() >= from && row.nanos() <= until).toList();
        }

        @Override
        public void close() {
            timer.shutdownNow();
        }
    }
}
