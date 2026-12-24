package com.example.probe.client;

import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.Connection;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.network.protocol.game.GameProtocols;
import net.minecraft.network.protocol.game.ServerboundPlayerLoadedPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.CommonListenerCookie;
import net.minecraft.server.players.NameAndId;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.storage.TagValueInput;
import org.bukkit.Location;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.entity.Player;

import java.net.InetSocketAddress;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * An online player without a network client, for runtime checks that need one. It joins through
 * {@code PlayerList#placeNewPlayer} like a real login, so it is in {@code getOnlinePlayers()} and fires join/quit events.
 *
 * <p>The connection is a real PLAY pipeline on an {@link EmbeddedChannel}: every clientbound packet is encoded (a packet
 * that cannot be encoded disconnects the player, as it would a real one) and recorded, with bundles already unpacked.
 * Main thread only.
 */
public final class TestClient {

    private static final String TAP = "probe_tap";

    private final ServerPlayer handle;
    private final Connection connection;
    private final List<Packet<?>> received = new CopyOnWriteArrayList<>();

    private TestClient(ServerPlayer handle, Connection connection) {
        this.handle = handle;
        this.connection = connection;
    }

    public static TestClient join(Location at, String name) {
        return join(at, name, false);
    }

    /** Joins with the data of the player file, like a player who comes back; {@link #join} always starts as a new player. */
    public static TestClient rejoin(Location at, String name) {
        return join(at, name, true);
    }

    private static TestClient join(Location at, String name, boolean saved) {
        ServerLevel level = ((CraftWorld) at.getWorld()).getHandle();
        MinecraftServer server = level.getServer();
        GameProfile profile = new GameProfile(UUIDUtil.createOfflinePlayerUUID(name), name);
        CommonListenerCookie cookie = CommonListenerCookie.createInitial(profile, false);
        ServerPlayer handle = new ServerPlayer(server, level, profile, cookie.clientInformation());
        if (saved) {
            server.getPlayerList().loadPlayerData(new NameAndId(profile))
                    .ifPresent(tag -> handle.load(TagValueInput.create(ProblemReporter.DISCARDING, server.registryAccess(), tag)));
        }
        handle.snapTo(at.getX(), at.getY(), at.getZ(), at.getYaw(), at.getPitch());

        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel();
        Connection.configureSerialization(channel.pipeline(), PacketFlow.SERVERBOUND, false, null);
        connection.configurePacketHandler(channel.pipeline());
        channel.pipeline().fireChannelActive();
        connection.address = new InetSocketAddress("127.0.0.1", 0);
        connection.setupOutboundProtocol(
                GameProtocols.CLIENTBOUND_TEMPLATE.bind(RegistryFriendlyByteBuf.decorator(server.registryAccess())));

        TestClient client = new TestClient(handle, connection);
        // right after the encoder, seen from the server: bundles have been split, and the packet is encoded next
        channel.pipeline().addAfter("encoder", TAP, client.new Tap());
        channel.pipeline().addFirst(new Sink());
        server.getPlayerList().placeNewPlayer(connection, handle, cookie);
        handle.connection.handleAcceptPlayerLoad(new ServerboundPlayerLoadedPacket());   // otherwise it is invulnerable for 60 ticks
        return client;
    }

    public Player player() {
        return handle.getBukkitEntity();
    }

    public Channel channel() {
        return connection.channel;
    }

    public boolean connected() {
        return connection.isConnected();
    }

    /** Leaves at once, with PlayerQuitEvent. The server ticks only connections of its listener, so this one is closed by hand. */
    public void quit() {
        handle.connection.disconnect(net.kyori.adventure.text.Component.text("probe done"));
        ((EmbeddedChannel) connection.channel).runPendingTasks();
        connection.handleDisconnection();
    }

    /** Packets of one type received since the last {@link #clear()}. */
    public <T extends Packet<?>> List<T> received(Class<T> type) {
        return received.stream().filter(type::isInstance).map(type::cast).toList();
    }

    public void clear() {
        received.clear();
    }

    /** How many chat or action bar messages contain {@code text}. */
    public long messages(String text) {
        return received(ClientboundSystemChatPacket.class).stream().filter(p -> p.content().getString().contains(text)).count();
    }

    private final class Tap extends ChannelOutboundHandlerAdapter {
        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) throws Exception {
            if (msg instanceof Packet<?> packet) {
                received.add(packet);
            }
            super.write(ctx, msg, promise);
        }
    }

    /** Drops the encoded bytes; an EmbeddedChannel would keep them all. */
    private static final class Sink extends ChannelOutboundHandlerAdapter {
        @Override
        public void write(ChannelHandlerContext ctx, Object msg, ChannelPromise promise) {
            ReferenceCountUtil.release(msg);
            promise.trySuccess();
        }
    }
}
