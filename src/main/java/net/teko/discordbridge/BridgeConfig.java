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
        String commandChannelId,
        String presence,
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

    public record Argument(
            String name,
            String description,
            boolean required,
            String pattern,
            List<String> choices
    ) {
        public Argument {
            pattern = Objects.requireNonNullElse(pattern, "[\\p{L}\\p{N}_ .,!?-]{1,100}");
            choices = Objects.requireNonNullElse(choices, List.of());
        }
    }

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

    private record Connection(
            String token,
            String guildId,
            String channelId,
            String commandChannelId
    ) {}

    private record Messages(String presence, Formats formats) {}

    private record CommandList(List<CustomCommand> commands) {}

    public static BridgeConfig load() throws IOException {
        Path folder = FMLPaths.CONFIGDIR.get().resolve("discordbridge");
        Files.createDirectories(folder);
        BridgeConfig defaults = defaults();

        Connection connection = read(folder.resolve("config.json"), Connection.class, new Connection(
                defaults.token(), defaults.guildId(), defaults.channelId(), defaults.commandChannelId()));
        Messages messages = read(folder.resolve("messages.json"), Messages.class,
                new Messages(defaults.presence(), defaults.formats()));
        CommandList commandList = read(folder.resolve("commands.json"), CommandList.class,
                new CommandList(defaults.commands()));

        BridgeConfig config = new BridgeConfig(
                connection.token(),
                connection.guildId(),
                connection.channelId(),
                connection.commandChannelId(),
                messages.presence(),
                messages.formats(),
                commandList.commands()
        );
        config.validate();
        return config;
    }

    private static <T> T read(Path path, Class<T> type, T fallback) throws IOException {
        if (Files.notExists(path)) {
            Files.writeString(path, GSON.toJson(fallback));
        }
        T value = GSON.fromJson(Files.readString(path), type);
        require(value != null, path.getFileName() + " está vazio");
        return value;
    }

    private void validate() {
        require(token != null && !token.equals("TOKEN_DO_BOT") && !token.isBlank(), "preencha o token");
        require(isId(guildId), "guildId inválido");
        require(isId(channelId), "channelId inválido");
        require(formats != null, "falta a seção formats");
        require(commands != null, "falta a lista commands");
        for (CustomCommand command : commands) {
            require(command.name() != null && command.name().matches("[a-z0-9_-]{1,32}"),
                    "nome de comando inválido: " + command.name());
            require(command.description() != null && !command.description().isBlank(),
                    "comando sem descrição: " + command.name());
            require(command.command() != null && !command.command().isBlank(),
                    "comando vazio: " + command.name());
        }
    }

    private static boolean isId(String value) {
        return value != null && value.matches("\\d{17,20}");
    }

    private static void require(boolean condition, String message) {
        if (!condition) {
            throw new IllegalStateException("Discord Bridge: " + message);
        }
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
                        List.of(new Argument("player", "Nick do jogador", true, "[A-Za-z0-9_]{3,16}", List.of())))
        );
        return new BridgeConfig("TOKEN_DO_BOT", "0", "0", "", "{online}/{max} jogadores", formats, commands);
    }
}
