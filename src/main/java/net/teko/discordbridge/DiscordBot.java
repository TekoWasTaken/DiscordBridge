package net.teko.discordbridge;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Activity;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.channel.concrete.TextChannel;
import net.dv8tion.jda.api.events.guild.GuildReadyEvent;
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.events.message.MessageReceivedEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;
import net.dv8tion.jda.api.interactions.commands.OptionMapping;
import net.dv8tion.jda.api.interactions.commands.OptionType;
import net.dv8tion.jda.api.interactions.commands.build.Commands;
import net.dv8tion.jda.api.interactions.commands.build.OptionData;
import net.dv8tion.jda.api.interactions.commands.build.SlashCommandData;
import net.dv8tion.jda.api.requests.GatewayIntent;
import net.dv8tion.jda.api.utils.MarkdownSanitizer;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;

import java.time.Duration;
import java.util.List;

public final class DiscordBot extends ListenerAdapter {
    private final MinecraftServer server;
    private final BridgeConfig config;
    private volatile JDA jda;
    private volatile String pendingAnnouncement;

    public DiscordBot(MinecraftServer server, BridgeConfig config) {
        this.server = server;
        this.config = config;
    }

    public BridgeConfig.Formats formats() {
        return config.formats();
    }

    public void start(String announcement) {
        pendingAnnouncement = announcement;
        jda = JDABuilder.createLight(config.token(), GatewayIntent.GUILD_MESSAGES, GatewayIntent.MESSAGE_CONTENT)
                .addEventListeners(this)
                .build();
    }

    @Override
    public void onReady(ReadyEvent event) {
        jda = event.getJDA();
        String announcement = pendingAnnouncement;
        if (announcement != null) {
            send(announcement);
        }
        server.execute(this::updatePresence);
    }

    public void updatePresence() {
        updatePresence(server.getPlayerList().getPlayerCount());
    }

    public void updatePresence(int online) {
        if (jda == null || config.presence() == null || config.presence().isBlank()) {
            return;
        }
        String text = config.presence()
                .replace("{online}", String.valueOf(online))
                .replace("{max}", String.valueOf(server.getPlayerList().getMaxPlayers()));
        jda.getPresence().setActivity(Activity.playing(text));
    }

    public static String escape(String text) {
        return MarkdownSanitizer.escape(text);
    }

    public void stop() throws InterruptedException {
        if (jda == null) {
            return;
        }
        jda.shutdown();
        if (!jda.awaitShutdown(Duration.ofSeconds(10))) {
            jda.shutdownNow();
        }
    }

    public void send(String message) {
        if (jda == null || message == null || message.isBlank()) {
            return;
        }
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
        command.arguments().forEach(argument -> {
            OptionData option = new OptionData(
                    OptionType.STRING, argument.name(), argument.description(), argument.required());
            argument.choices().forEach(choice -> option.addChoice(choice, choice));
            data.addOptions(option);
        });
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

        String allowedChannel = config.commandChannelId();
        if (allowedChannel != null && !allowedChannel.isBlank() && !event.getChannel().getId().equals(allowedChannel)) {
            event.reply("Use <#" + allowedChannel + "> para comandos.").setEphemeral(true).queue();
            return;
        }

        String line = command.command();
        for (BridgeConfig.Argument argument : command.arguments()) {
            String value = event.getOption(argument.name(), "", OptionMapping::getAsString);
            if (!value.isEmpty() && !value.matches(argument.pattern())) {
                event.reply("Valor inválido para " + argument.name() + ".").setEphemeral(true).queue();
                return;
            }
            line = line.replace("{" + argument.name() + "}", value);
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
                .replace("{message}", content)
                .replace("§", "");
        server.execute(() -> server.getPlayerList().broadcastSystemMessage(Component.literal(text), false));
    }
}
