package net.teko.discordbridge;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.time.Duration;
import java.util.List;

public final class DiscordBot extends ListenerAdapter {
    private final MinecraftServer server;
    private final BridgeConfig config;
    private JDA jda;

    public DiscordBot(MinecraftServer server, BridgeConfig config) {
        this.server = server;
        this.config = config;
    }

    public BridgeConfig.Formats formats() {
        return config.formats();
    }

    public void start() throws InterruptedException {
        jda = JDABuilder.createLight(config.token(), GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT)
                .addEventListeners(this)
                .build()
                .awaitReady();
    }

    public void stop() throws InterruptedException {
        jda.shutdown();
        if (!jda.awaitShutdown(Duration.ofSeconds(10))) {
            jda.shutdownNow();
        }
    }

    public void send(String message) {
        TextChannel channel = jda.getTextChannelById(config.channelId());
        if (channel != null) {
            String content = message.length() > 2000 ? message.substring(0, 2000) : message;
            channel.sendMessage(content).setAllowedMentions(List.of()).queue();
        }
    }

    @Override
    public void onGuildReady(GuildReadyEvent event) {
        if (!event.getGuild().getId().equals(config.guildId())) {
            return;
        }
        List<SlashCommandData> commands = config.commands().stream().map(this::toSlashCommand).toList();
        event.getGuild().updateCommands().addCommands(commands).queue();
    }

    private SlashCommandData toSlashCommand(BridgeConfig.CustomCommand command) {
        SlashCommandData data = Commands.slash(command.name(), command.description());
        command.arguments().forEach(argument -> data.addOption(
                OptionType.STRING, argument.name(), argument.description(), argument.required()));
        return data;
    }

    @Override
    public void onSlashCommandInteraction(SlashCommandInteractionEvent event) {
        BridgeConfig.CustomCommand command = config.commands().stream()
                .filter(candidate -> candidate.name().equals(event.getName()))
                .findFirst()
                .orElse(null);

        if (command == null || !isAllowed(event.getMember(), command)) {
            event.reply("Sem permissão ou comando inexistente.").setEphemeral(true).queue();
            return;
        }

        String line = command.command();
        for (BridgeConfig.Argument argument : command.arguments()) {
            String value = event.getOption(argument.name(), "", OptionMapping::getAsString);
            line = line.replace("{" + argument.name() + "}", value.replaceAll("[\\r\\n]", " "));
        }
        String finalLine = line.strip();

        event.deferReply(command.ephemeral()).queue(hook ->
                CommandRunner.run(server, finalLine, command.outputDelayMs()).whenComplete((output, error) -> {
                    String text = error != null ? "Erro: " + error.getMessage() : output;
                    String body = text.isBlank() ? "Comando executado." : text;
                    String limited = body.length() > 1900 ? body.substring(0, 1900) : body;
                    hook.sendMessage("```\n" + limited + "\n```").setAllowedMentions(List.of()).queue();
                }));
    }

    private boolean isAllowed(Member member, BridgeConfig.CustomCommand command) {
        if (member == null || !member.getGuild().getId().equals(config.guildId())) {
            return false;
        }
        return command.everyone()
                || member.hasPermission(Permission.ADMINISTRATOR)
                || member.getRoles().stream().anyMatch(role -> command.roles().contains(role.getId()));
    }

    @Override
    public void onMessageReceived(MessageReceivedEvent event) {
        boolean ignored = event.getAuthor().isBot()
                || event.isWebhookMessage()
                || !event.getChannel().getId().equals(config.channelId());
        String content = event.getMessage().getContentDisplay();
        if (ignored || content.isBlank()) {
            return;
        }
        Member member = event.getMember();
        String user = member != null ? member.getEffectiveName() : event.getAuthor().getName();
        String text = config.formats().toMinecraft()
                .replace("{user}", user)
                .replace("{message}", content);
        server.execute(() -> server.getPlayerList().broadcastSystemMessage(Component.literal(text), false));
    }
}
