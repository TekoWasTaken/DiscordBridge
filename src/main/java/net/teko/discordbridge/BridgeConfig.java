package net.teko.discordbridge;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.neoforged.fml.loading.FMLPaths;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;

public record BridgeConfig(
        String token,
        String guildId,
        String channelId,
        Formats formats,
        List<CustomCommand> commands
) {
    public record Formats(
            String toDiscord,
            String toMinecraft,
            String join,
            String leave,
            String death,
            String advancement,
            String started,
            String stopped
    ) {}

    public record Argument(String name, String description, boolean required) {}

    public record CustomCommand(
            String name,
            String description,
            String command,
            List<String> roles,
            boolean everyone,
            boolean ephemeral,
            int outputDelayMs,
            List<Argument> arguments
    ) {
        public CustomCommand {
            roles = Objects.requireNonNullElse(roles, List.of());
            arguments = Objects.requireNonNullElse(arguments, List.of());
        }
    }

    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    public static BridgeConfig load() throws IOException {
        Path path = FMLPaths.CONFIGDIR.get().resolve("discordbridge.json");
        if (Files.notExists(path)) {
            Files.writeString(path, GSON.toJson(defaults()));
        }
        return GSON.fromJson(Files.readString(path), BridgeConfig.class);
    }

    private static BridgeConfig defaults() {
        Formats formats = new Formats(
                "**{player}**: {message}",
                "§9[Discord] §f{user}: {message}",
                "➡️ **{player}** entrou",
                "⬅️ **{player}** saiu",
                "💀 {message}",
                "🏆 **{player}** conquistou **{advancement}**",
                "✅ Servidor ligado",
                "🛑 Servidor desligado"
        );
        List<CustomCommand> commands = List.of(
                new CustomCommand("tps", "TPS do servidor", "spark tps",
                        List.of(), true, false, 1500, List.of()),
                new CustomCommand("list", "Jogadores online", "list",
                        List.of(), true, false, 200, List.of()),
                new CustomCommand("whitelist", "Adiciona na whitelist", "whitelist add {player}",
                        List.of(), false, true, 1500,
                        List.of(new Argument("player", "Nick do jogador", true)))
        );
        return new BridgeConfig("TOKEN_DO_BOT", "0", "0", formats, commands);
    }
}
