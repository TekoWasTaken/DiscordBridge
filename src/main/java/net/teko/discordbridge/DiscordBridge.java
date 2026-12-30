package net.teko.discordbridge;

import com.mojang.logging.LogUtils;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.ServerChatEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;
import org.slf4j.Logger;

@Mod(value = "discordbridge", dist = Dist.DEDICATED_SERVER)
public final class DiscordBridge {
    private static final Logger LOGGER = LogUtils.getLogger();
    private DiscordBot bot;

    public DiscordBridge() {
        NeoForge.EVENT_BUS.addListener(this::onStarted);
        NeoForge.EVENT_BUS.addListener(this::onStopping);
        NeoForge.EVENT_BUS.addListener(this::onCommands);
        NeoForge.EVENT_BUS.addListener(this::onChat);
        NeoForge.EVENT_BUS.addListener(this::onJoin);
        NeoForge.EVENT_BUS.addListener(this::onLeave);
        NeoForge.EVENT_BUS.addListener(this::onDeath);
        NeoForge.EVENT_BUS.addListener(this::onAdvancement);
    }

    private boolean connect(MinecraftServer server) {
        try {
            DiscordBot created = new DiscordBot(server, BridgeConfig.load());
            created.start();
            bot = created;
            return true;
        } catch (Exception exception) {
            LOGGER.error("Discord Bridge não conectou", exception);
            return false;
        }
    }

    private void disconnect() {
        if (bot == null) {
            return;
        }
        try {
            bot.stop();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
        bot = null;
    }

    private void onStarted(ServerStartedEvent event) {
        if (connect(event.getServer())) {
            bot.send(bot.formats().started());
        }
    }

    private void onStopping(ServerStoppingEvent event) {
        if (bot != null) {
            bot.send(bot.formats().stopped());
            disconnect();
        }
    }

    private void onCommands(RegisterCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("discordbridge")
                .requires(source -> source.hasPermission(3))
                .then(Commands.literal("reload").executes(context -> reload(context.getSource()))));
    }

    private int reload(CommandSourceStack source) {
        disconnect();
        if (connect(source.getServer())) {
            source.sendSuccess(() -> Component.literal("Discord Bridge recarregado"), true);
            return 1;
        }
        source.sendFailure(Component.literal("Falha ao recarregar, veja o log"));
        return 0;
    }

    private void onChat(ServerChatEvent event) {
        if (bot != null) {
            bot.send(bot.formats().toDiscord()
                    .replace("{player}", event.getUsername())
                    .replace("{message}", event.getRawText()));
        }
    }

    private void onJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (bot != null) {
            bot.send(bot.formats().join().replace("{player}", event.getEntity().getScoreboardName()));
        }
    }

    private void onLeave(PlayerEvent.PlayerLoggedOutEvent event) {
        if (bot != null) {
            bot.send(bot.formats().leave().replace("{player}", event.getEntity().getScoreboardName()));
        }
    }

    private void onDeath(LivingDeathEvent event) {
        if (bot != null && event.getEntity() instanceof ServerPlayer player) {
            String message = player.getCombatTracker().getDeathMessage().getString();
            bot.send(bot.formats().death().replace("{message}", message));
        }
    }

    private void onAdvancement(AdvancementEvent.AdvancementEarnEvent event) {
        if (bot == null) {
            return;
        }
        event.getAdvancement().value().display()
                .filter(display -> display.shouldAnnounceChat())
                .ifPresent(display -> bot.send(bot.formats().advancement()
                        .replace("{player}", event.getEntity().getScoreboardName())
                        .replace("{advancement}", display.getTitle().getString())));
    }
}
