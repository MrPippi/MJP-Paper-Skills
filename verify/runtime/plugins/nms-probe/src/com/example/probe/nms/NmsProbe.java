package com.example.probe.nms;

import com.example.block.BlockEntityHelper;
import com.example.block.CustomBlockEntities;
import com.example.bot.BotNames;
import com.example.bot.BotService;
import com.example.display.BossBarManager;
import com.example.display.RaceCountdown;
import com.example.display.ScoreboardManager;
import com.example.display.SidebarDisplay;
import com.example.entities.CustomEntityReloader;
import com.example.entities.CustomZombie;
import com.example.entities.EntitySpawner;
import com.example.nbt.EntityNbtHelper;
import com.example.network.InterceptorManager;
import com.example.network.PacketFilter;
import com.example.probe.Probe;
import com.example.probe.client.TestClient;
import com.example.rpg.AttributeUtil;
import com.example.rpg.ModifierBuilder;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.game.ClientboundAddEntityPacket;
import net.minecraft.network.protocol.game.ClientboundBossEventPacket;
import net.minecraft.network.protocol.game.ClientboundSystemChatPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import org.bukkit.Location;
import org.bukkit.Material;
import org.bukkit.NamespacedKey;
import org.bukkit.World;
import org.bukkit.block.Barrel;
import org.bukkit.block.Block;
import org.bukkit.craftbukkit.CraftWorld;
import org.bukkit.craftbukkit.entity.CraftEntity;
import org.bukkit.entity.ArmorStand;
import org.bukkit.entity.LivingEntity;
import org.bukkit.entity.SpawnCategory;
import org.bukkit.entity.Zombie;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageByEntityEvent;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public final class NmsProbe extends Probe implements Listener {

    private final Set<UUID> attackers = new HashSet<>();
    private World world;
    private Location spawn;
    private Block generator;

    @EventHandler
    public void onDamage(EntityDamageByEntityEvent event) {
        attackers.add(event.getDamager().getUniqueId());
    }

    @Override
    protected void start() throws Exception {
        getServer().getPluginManager().registerEvents(this, this);
        world = getServer().getWorlds().get(0);
        world.setSpawnLimit(SpawnCategory.MONSTER, 0);       // at night, natural monsters can hurt the custom zombie before the restart
        world.setTime(18000L);
        spawn = world.getSpawnLocation().add(0.5, 0, 0.5);
        world.addPluginChunkTicket(spawn.getBlockX() >> 4, spawn.getBlockZ() >> 4, this);
        CustomEntityReloader reloader = new CustomEntityReloader();
        getServer().getPluginManager().registerEvents(reloader, this);
        reloader.reloadAll(getServer());
        CustomBlockEntities generators = new CustomBlockEntities(this);
        generators.start();
        generator = world.getSpawnLocation().add(6, 0, 6).getBlock();

        Path marker = getDataFolder().toPath().resolve("restarted");
        if (Files.exists(marker)) {
            later(60L, () -> {
                var restored = BlockEntityHelper.getCustom(generator.getLocation());
                log("generator after restart: " + restored.map(be -> be.getOwnerName() + " " + be.getStoredEnergy()));
                check("custom block keeps its class, owner and contents after a restart",
                        restored.filter(be -> be.getOwnerName().equals("Steve")).isPresent() && contents() == 3);
                check("custom block still ticks after a restart", restored.filter(be -> be.getStoredEnergy() > 520).isPresent());
                zombieAfterRestart(10);
            });
            return;
        }
        Files.createDirectories(marker.getParent());
        Files.writeString(marker, "x");
        generator(generators);
        zombie();
    }

    /** Entities load separately from their chunk, on another thread: a slow machine gets a few more tries. */
    private void zombieAfterRestart(int tries) {
        List<Zombie> zombies = world.getEntitiesByClass(Zombie.class).stream()
                .filter(z -> z.getPersistentDataContainer().has(new NamespacedKey("myplugin", "custom_entity"))).toList();
        if (zombies.isEmpty() && tries > 0) {
            later(20L, () -> zombieAfterRestart(tries - 1));
            return;
        }
        log("custom zombies after restart " + zombies.size());
        check("custom zombie is still the custom class after a restart", zombies.size() == 1
                && ((CraftEntity) zombies.getFirst()).getHandle() instanceof CustomZombie);
        daylight();
    }

    /** The fix the skill documents for mobs that burn in daylight, next to the API flag that does not help. */
    private void daylight() {
        world.setStorm(false);
        world.setTime(6000L);
        ServerLevel level = ((CraftWorld) world).getHandle();
        TestClient.join(spawn, "Sunbather");                    // mobs far from every player hardly tick
        CustomZombie plain = spawned(3);
        CustomZombie flagged = spawned(8);
        ((Zombie) flagged.getBukkitEntity()).setShouldBurnInDay(false);
        @SuppressWarnings("unchecked")                               // the constant's class differs between the versions
        var type = (EntityType<? extends net.minecraft.world.entity.monster.zombie.Zombie>) plain.getType();
        CustomZombie overridden = new CustomZombie(type, level) {
            @Override
            public boolean isSunBurnTick() {
                return false;
            }
        };
        Location at = inSpawnChunk(12);
        overridden.snapTo(at.getX(), at.getY(), at.getZ(), 0F, 0F);
        overridden.setPersistenceRequired();
        level.addFreshEntity(overridden);
        later(200L, () -> {
            log("fire ticks at noon: plain=" + plain.getRemainingFireTicks() + " setShouldBurnInDay(false)=" + flagged.getRemainingFireTicks()
                    + " isSunBurnTick override=" + overridden.getRemainingFireTicks());
            check("overriding isSunBurnTick stops the daylight burning", plain.getRemainingFireTicks() > 0
                    && overridden.isAlive() && overridden.getRemainingFireTicks() <= 0);
            finish();
        });
    }

    private CustomZombie spawned(int x) {
        return (CustomZombie) ((CraftEntity) EntitySpawner.spawnCustomZombie(inSpawnChunk(x))).getHandle();
    }

    /** In the chunk that has the plugin ticket; its neighbors do not tick entities by themselves. */
    private Location inSpawnChunk(int x) {
        return new Location(world, (spawn.getBlockX() >> 4 << 4) + x + 0.5, spawn.getY(), (spawn.getBlockZ() >> 4 << 4) + 12.5);
    }

    private void generator(CustomBlockEntities generators) {
        generator.setType(Material.BARREL);
        ((Barrel) generator.getState()).getInventory().addItem(new org.bukkit.inventory.ItemStack(Material.DIAMOND, 3));
        generators.place(generator, "Steve").setStoredEnergy(500);
        later(50L, () -> check("custom block keeps the contents of the barrel and ticks", contents() == 3
                && BlockEntityHelper.getCustom(generator.getLocation()).filter(be -> be.getStoredEnergy() == 520).isPresent()));
    }

    private int contents() {
        return ((Barrel) generator.getState()).getInventory().all(Material.DIAMOND).values().stream()
                .mapToInt(org.bukkit.inventory.ItemStack::getAmount).sum();
    }

    private void zombie() {
        TestClient victim = TestClient.join(spawn, "Victim");
        LivingEntity zombie = (LivingEntity) EntitySpawner.spawnCustomZombie(spawn.clone().add(4, 0, 0));
        check("custom zombie has its own max health", zombie.getHealth() == 40.0 && AttributeUtil.getMaxHealth(zombie) == 40.0);
        check("custom zombie has its own attack damage", AttributeUtil.getAttackDamage(zombie) == 8.0);
        later(160L, () -> {
            check("custom zombie attacks the player it follows", attackers.contains(zombie.getUniqueId()));
            nbt(zombie, victim);
            victim.quit();
            attributes(zombie);
        });
    }

    private void nbt(LivingEntity zombie, TestClient victim) {
        Location before = zombie.getLocation();
        UUID id = zombie.getUniqueId();
        CompoundTag other = EntityNbtHelper.getTag(world.spawn(spawn.clone().add(-5, 0, -5), ArmorStand.class));
        CompoundTag patch = new CompoundTag();
        patch.putFloat("Health", 12.0F);
        patch.put("UUID", other.get("UUID"));
        patch.put("Pos", other.get("Pos"));
        EntityNbtHelper.mergeTag(zombie, patch);
        check("merging NBT changes the value", zombie.getHealth() == 12.0);
        check("merging NBT keeps UUID and position", zombie.getUniqueId().equals(id) && zombie.getLocation().distance(before) < 0.01);
        boolean rejected = false;
        try {
            EntityNbtHelper.mergeTag(victim.player(), new CompoundTag());
        } catch (IllegalArgumentException e) {
            rejected = true;
        }
        check("merging NBT into a player is rejected", rejected);
    }

    private void attributes(LivingEntity zombie) {
        TestClient client = TestClient.join(spawn, "Buffed");
        AttributeUtil.addModifier(client.player(), Attributes.MOVEMENT_SPEED, ModifierBuilder.multiplyBase("probe", "speed_buff", 0.5));
        check("buff applies", AttributeUtil.getMovementSpeed(client.player()) > AttributeUtil.getBaseValue(client.player(), Attributes.MOVEMENT_SPEED));
        check("buff is not written to the player file", !EntityNbtHelper.getTag(client.player()).toString().contains("speed_buff"));

        ScoreboardManager sidebars = new ScoreboardManager();
        sidebars.setLine(client.player(), "coins", "Coins: 10", 1);
        sidebars.setLine(client.player(), "coins", "Coins: 20", 1);
        SidebarView view = SidebarView.of(client);
        log("sidebar " + view.lines());
        check("updating a sidebar line shows exactly the new text", view.valid() && view.lines().equals(List.of("Coins: 20")));
        new SidebarDisplay("Title", List.of("-", "Level", "-")).show(sidebars, client.player());
        view = SidebarView.of(client);
        check("a new sidebar replaces the old one and keeps equal lines", view.valid() && view.lines().equals(List.of("-", "Level", "-")));
        sidebars.remove(client.player());
        check("removing the sidebar hides it", SidebarView.of(client).lines().isEmpty());

        client.clear();
        new RaceCountdown(this, new BossBarManager(this), 2).start();
        later(50L, () -> {
            long packets = client.received(ClientboundBossEventPacket.class).size();
            log("boss bar packets " + packets);
            check("countdown boss bar is shown, updated and removed", packets >= 4);
            client.quit();
            network(zombie);
        });
    }

    private void network(LivingEntity zombie) {
        TestClient client = TestClient.join(spawn, "Filtered");
        List<Class<?>> seen = new ArrayList<>();
        InterceptorManager manager = new InterceptorManager(getLogger(), PacketFilter.PASS, (player, packet) -> {
            seen.add(packet.getClass());
            if (packet instanceof ClientboundSystemChatPacket chat && chat.content().getString().contains("explode")) {
                throw new IllegalStateException("broken filter");
            }
            return packet;
        });
        manager.inject(client.player());
        later(40L, () -> {
            world.spawn(spawn.clone().add(2, 0, 2), ArmorStand.class);
            later(20L, () -> {
                check("client was sent the armor stand", !client.received(ClientboundAddEntityPacket.class).isEmpty());
                check("outbound filter sees packets inside bundles", seen.contains(ClientboundAddEntityPacket.class));
                client.player().sendMessage("explode");
                check("a failing filter lets the packet pass", client.connected() && client.messages("explode") == 1);
                manager.uninjectAll(getServer().getOnlinePlayers());
                check("handlers are removed", client.channel().pipeline().get("myplugin_interceptor") == null);
                cancelled(client);
                bots(zombie);
            });
        });
    }

    /** A cancelled packet must not reach the client, and whoever waits for it to be sent must still be told. */
    private void cancelled(TestClient client) {
        InterceptorManager manager = new InterceptorManager(getLogger(), PacketFilter.PASS, (player, packet) ->
                packet instanceof ClientboundSystemChatPacket chat && chat.content().getString().contains("secret") ? null : packet);
        manager.inject(client.player());
        client.player().sendMessage("secret");
        var write = client.channel().writeAndFlush(new ClientboundSystemChatPacket(net.minecraft.network.chat.Component.literal("secret"), false));
        check("a cancelled packet is not sent but completes", client.messages("secret") == 0 && write.isSuccess());
        manager.uninject(client.player());
    }

    private void bots(LivingEntity zombie) {
        TestClient client = TestClient.join(spawn, "Viewer");
        BotService bots = new BotService(this);
        bots.spawn(spawn.clone().add(0, 0, 3), "LongPlayerName16_Bot", client.player());
        later(10L, () -> {
            check("an over-long bot name does not disconnect viewers", client.connected());
            check("a bot named after a 16-character player spawns", BotNames.forPlayer("LongPlayerName16").equals("LongPlayerNa_Bot")
                    && bots.spawn(spawn, BotNames.forPlayer("LongPlayerName16"), client.player()).isPresent() && client.connected());
            bots.shutdown();
            log("custom zombie before the restart: alive=" + zombie.isValid() + " health=" + zombie.getHealth() + " last damage="
                    + (zombie.getLastDamageCause() == null ? "none" : zombie.getLastDamageCause().getDamageSource()));
            finish();
        });
    }
}
