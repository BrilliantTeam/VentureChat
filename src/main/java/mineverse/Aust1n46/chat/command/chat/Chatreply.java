package mineverse.Aust1n46.chat.command.chat;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.AbstractMap.SimpleEntry;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.configuration.file.FileConfiguration;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;

import io.papermc.paper.dialog.Dialog;
import io.papermc.paper.registry.data.dialog.ActionButton;
import io.papermc.paper.registry.data.dialog.DialogBase;
import io.papermc.paper.registry.data.dialog.action.DialogAction;
import io.papermc.paper.registry.data.dialog.body.DialogBody;
import io.papermc.paper.registry.data.dialog.input.DialogInput;
import io.papermc.paper.registry.data.dialog.type.DialogType;
import me.clip.placeholderapi.PlaceholderAPI;
import mineverse.Aust1n46.chat.MineverseChat;
import mineverse.Aust1n46.chat.channel.ChatChannel;
import mineverse.Aust1n46.chat.localization.LocalizedMessage;
import mineverse.Aust1n46.chat.utilities.Format;
import mineverse.Aust1n46.chat.utilities.ScheduleUtil;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickCallback;
import net.kyori.adventure.text.serializer.legacy.LegacyComponentSerializer;

public class Chatreply extends Command {
	private static final int CACHE_SIZE = 500;
	private static final long PENDING_MILLIS = 3000;
	private static final Pattern TAG_PATTERN = Pattern.compile("<[a-zA-Z]+=[0-9a-fA-F-]{36}:(.*?):>");
	private static final Pattern COLOR_PATTERN = Pattern.compile(Format.BUKKIT_COLOR_CODE_PREFIX + "x(?:" + Format.BUKKIT_COLOR_CODE_PREFIX + "[0-9a-fA-F]){6}|" + Format.BUKKIT_COLOR_CODE_PREFIX + "[0-9a-fk-orA-FK-OR]");
	private static final Pattern LINK_PATTERN = Pattern.compile("https?://\\S+|[a-zA-Z0-9\\-:/]+\\.[a-zA-Z0-9/\\-:_#]+(?:\\.[a-zA-Z0-9/.\\-:;,#?+=_]+)?");
	private static final Pattern PLACEHOLDER_PATTERN = Pattern.compile(TAG_PATTERN.pattern() + "|:[A-Za-z0-9_~]+:|\\[[^\\[\\]\\s]{1,32}]|\\{[^{}\\s]{1,64}}|%[^%\\s]{1,64}%");
	private static final Pattern STICKER_PATTERN = Pattern.compile("\\s*(?:\\R｜)+(.)");
	private static volatile Map<String, String> stickerLabels;
	private static final Map<Integer, String[]> messages = Collections.synchronizedMap(new LinkedHashMap<Integer, String[]>() {
		private static final long serialVersionUID = 1L;

		@Override
		protected boolean removeEldestEntry(Map.Entry<Integer, String[]> eldest) {
			return size() > CACHE_SIZE;
		}
	});
	private static final Map<UUID, SimpleEntry<String[], Long>> pending = new ConcurrentHashMap<>();
	private static final LegacyComponentSerializer LEGACY = LegacyComponentSerializer.builder().hexColors().useUnusualXRepeatedCharacterHexFormat().build();

	public Chatreply() {
		super("chatreply");
	}

	private static FileConfiguration config() {
		return MineverseChat.getInstance().getConfig();
	}

	public static boolean isEnabled() {
		return config().getBoolean("reply.enabled", false);
	}

	public static void remember(int hash, String sender, String chat, String name) {
		if (isEnabled()) {
			messages.put(hash, new String[] { sender, chat, name });
		}
	}

	public static void remember(int hash, String sender, String chat, String name, ChatChannel channel, String thread) {
		if (!channel.hasDiscordThread()) {
			remember(hash, sender, chat, name);
		} else if (isEnabled()) {
			messages.put(hash, new String[] { sender, chat, name, channel.getName(), String.valueOf(hash), thread });
		}
	}

	public static ChatChannel threadChannel(String[] reply) {
		return reply == null || reply.length < 6 ? null : ChatChannel.getChannel(reply[3]);
	}

	public static boolean isThreadReply(Player player) {
		SimpleEntry<String[], Long> entry = pending.get(player.getUniqueId());
		return entry != null && System.currentTimeMillis() - entry.getValue() <= PENDING_MILLIS && threadChannel(entry.getKey()) != null;
	}

	public static void threadSent(Player player, ChatChannel channel, String[] reply, String chat) {
		Format.sendLegacy(player, Format.FormatStringAll(config().getString("reply.thread-sent", "&7｜{channel_color}{channel_name}&7｜&b群組討論串&7｜#f6c236我&7 -> &7{player}&7：\n&8｜&f{message}"))
				.replace("{channel_color}", channel.getColor())
				.replace("{channel_name}", channel.getName())
				.replace("{player}", Format.stripColor(reply[2]))
				.replace("{message}", untag(chat).trim()));
	}

	public static void threadFailed(Player player) {
		player.sendMessage(Format.FormatStringAll(config().getString("reply.thread-failed", "&7｜&6系統&7｜&f飯娘：&7這則訊息沒有可用的討論串，回覆未送出。")));
	}

	public static String sender(Player player) {
		if (!isEnabled()) {
			return "";
		}
		return Format.FormatStringAll(PlaceholderAPI.setBracketPlaceholders(player, config().getString("reply.sender", "{player_name}：")));
	}

	public static String discordSender(String name) {
		return Format.FormatStringAll(config().getString("reply.discord-sender", "&9{name}&7：")).replace("{name}", name);
	}

	public static String discord(String json, int hash, String name, String chat) {
		remember(hash, discordSender(name), chat, name);
		return Format.replyJson(json, hash);
	}

	public static String discord(String json, int hash, String name, String chat, ChatChannel channel, String thread) {
		remember(hash, discordSender(name), chat, name, channel, thread);
		return Format.replyJson(json, hash);
	}

	public static String preview(String chat) {
		return shorten(oneLine(untag(Format.stripColor(chat))), config().getInt("reply.max-length", 30));
	}

	static String oneLine(String text) {
		return text.trim().replaceAll("\\s*\\R\\s*", " ");
	}

	public static void write(DataOutputStream out, String[] values) throws IOException {
		out.writeByte(values == null ? 0 : values.length);
		if (values != null) {
			for (String value : values) {
				out.writeUTF(value);
			}
		}
	}

	public static String[] read(DataInputStream in) throws IOException {
		int size = in.available() > 0 ? in.readUnsignedByte() : 0;
		if (size == 0) {
			return null;
		}
		String[] values = new String[size];
		for (int i = 0; i < size; i++) {
			values[i] = in.readUTF();
		}
		return values;
	}

	public static String[] take(Player player) {
		SimpleEntry<String[], Long> entry = pending.remove(player.getUniqueId());
		return entry == null || System.currentTimeMillis() - entry.getValue() > PENDING_MILLIS ? null : entry.getKey();
	}

	public static String quote(Player player, String[] reply) {
		return Format.FormatStringAll(PlaceholderAPI.setBracketPlaceholders(player, config().getString("reply.format", "&8┌── {reply_sender}&8| &7{reply_message}")))
				.replace("{reply_sender}", reply[0])
				.replace("{reply_message}", shorten(oneLine(stickers(Format.stripColor(reply[1]), stickerLabels())), config().getInt("reply.max-length", 30))) + "\n";
	}

	static String stickers(String message, Map<String, String> labels) {
		return STICKER_PATTERN.matcher(message).replaceAll(match -> {
			String label = labels.get(match.group(1));
			return Matcher.quoteReplacement(label == null ? match.group() : " [" + label + "]");
		});
	}

	private static Map<String, String> stickerLabels() {
		Map<String, String> labels = stickerLabels;
		if (labels != null) {
			return labels;
		}
		labels = new HashMap<>();
		Plugin emojis = Bukkit.getPluginManager().getPlugin("BrilliantEmojis");
		if (emojis != null) {
			try (InputStream in = emojis.getResource("stickers.yml")) {
				if (in != null) {
					for (String entry : YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8)).getStringList("stickers")) {
						String[] parts = entry.split("\\|", 5);
						if (parts.length >= 3) {
							labels.put(parts[0], parts[2].replace('_', ' '));
						}
					}
				}
			} catch (IOException e) {
				MineverseChat.getInstance().getLogger().warning("無法讀取貼圖清單：" + e.getMessage());
			}
		}
		stickerLabels = labels;
		return labels;
	}

	public static String untag(String message) {
		return TAG_PATTERN.matcher(message).replaceAll("$1");
	}

	private static Component text(String path, String def) {
		return LEGACY.deserialize(Format.FormatStringAll(config().getString(path, def)));
	}

	private static void openDialog(Player player, String[] reply) {
		Dialog dialog = Dialog.create(factory -> factory.empty()
				.base(DialogBase.builder(text("reply.dialog.title", "&f回覆訊息"))
						.body(List.of(DialogBody.plainMessage(LEGACY.deserialize(reply[0] + untag(reply[1])), 300)))
						.inputs(List.of(DialogInput.text("message", text("reply.dialog.label", "&7訊息內容"))
								.width(300)
								.maxLength(256)
								.build()))
						.build())
				.type(DialogType.confirmation(
						ActionButton.builder(text("reply.dialog.send", "&a送出"))
								.action(DialogAction.customClick((response, audience) -> {
									String message = response.getText("message");
									if (message != null && !message.isBlank()) {
										ScheduleUtil.runEntityTask(MineverseChat.getInstance(), player, () -> send(player, reply, message.trim()));
									}
								}, ClickCallback.Options.builder().uses(1).build()))
								.build(),
						ActionButton.builder(text("reply.dialog.cancel", "&c取消")).build())));
		player.showDialog(dialog);
	}

	private static void send(Player player, String[] reply, String message) {
		pending.put(player.getUniqueId(), new SimpleEntry<>(reply, System.currentTimeMillis()));
		player.chat(message);
	}

	static String shorten(String message, int max) {
		if (max <= 0) {
			return message;
		}
		return shorten(message, max, Format.discordSyntax());
	}

	static String shorten(String message, int max, Pattern discordSyntax) {
		if (max <= 0) {
			return message;
		}
		Matcher color = COLOR_PATTERN.matcher(message);
		Matcher placeholder = PLACEHOLDER_PATTERN.matcher(message);
		Matcher link = LINK_PATTERN.matcher(message);
		Matcher discord = discordSyntax == null ? null : discordSyntax.matcher(message);
		boolean afterLink = false;
		int index = 0;
		while (index < message.length()) {
			color.region(index, message.length());
			if (color.lookingAt()) {
				index = color.end();
				continue;
			}
			if (max-- == 0) {
				return message.substring(0, index) + (afterLink ? " …" : "…");
			}
			placeholder.region(index, message.length());
			link.region(index, message.length());
			if (discord != null) {
				discord.region(index, message.length());
			}
			afterLink = false;
			if (discord != null && discord.lookingAt()) {
				index = discord.end();
			} else if (placeholder.lookingAt()) {
				index = placeholder.end();
			} else if (link.lookingAt()) {
				index = link.end();
				afterLink = true;
			} else {
				index = message.offsetByCodePoints(index, 1);
			}
		}
		return message;
	}

	public static String compress(String chat) {
		String shortened = shorten(chat, config().getInt("chatmaxlength", 30));
		return shortened.equals(chat) ? null : shortened;
	}

	@Override
	public boolean execute(CommandSender sender, String command, String[] args) {
		if (!(sender instanceof Player)) {
			sender.sendMessage(LocalizedMessage.COMMAND_MUST_BE_RUN_BY_PLAYER.toString());
			return true;
		}
		if (args.length < 1) {
			sender.sendMessage(LocalizedMessage.COMMAND_INVALID_ARGUMENTS.toString().replace("{command}", "/chatreply").replace("{args}", "[id] {message}"));
			return true;
		}
		String[] reply = null;
		try {
			reply = messages.get(Integer.parseInt(args[0]));
		} catch (NumberFormatException ignored) {
		}
		if (reply == null || !isEnabled()) {
			sender.sendMessage(Format.FormatStringAll(config().getString("reply.expired", "&c此訊息已無法回覆。")));
			return true;
		}
		Player player = (Player) sender;
		if (args.length == 1) {
			openDialog(player, reply);
		} else {
			send(player, reply, String.join(" ", Arrays.copyOfRange(args, 1, args.length)));
		}
		return true;
	}
}
