package net.teko.discordbridge;

import net.minecraft.commands.CommandSource;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

public final class CommandRunner {
    private CommandRunner() {}

    public static CompletableFuture<String> run(MinecraftServer server, String command, int delayMs) {
        List<String> output = new CopyOnWriteArrayList<>();
        CommandSource capture = new CommandSource() {
            @Override
            public void sendSystemMessage(Component message) {
                output.add(message.getString());
            }

            @Override
            public boolean acceptsSuccess() {
                return true;
            }

            @Override
            public boolean acceptsFailure() {
                return true;
            }

            @Override
            public boolean shouldInformAdmins() {
                return false;
            }
        };
        CommandSourceStack source = server.createCommandSourceStack().withSource(capture).withPermission(4);

        return CompletableFuture
                .runAsync(() -> server.getCommands().performPrefixedCommand(source, command), server)
                .thenCompose(ignored -> CompletableFuture.supplyAsync(
                        () -> String.join("\n", output).replaceAll("§.", ""),
                        CompletableFuture.delayedExecutor(delayMs, TimeUnit.MILLISECONDS)));
    }
}
