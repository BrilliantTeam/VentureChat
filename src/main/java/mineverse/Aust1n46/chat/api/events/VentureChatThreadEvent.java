package mineverse.Aust1n46.chat.api.events;

import org.bukkit.entity.Player;
import org.bukkit.event.Event;
import org.bukkit.event.HandlerList;

import mineverse.Aust1n46.chat.MineverseChat;
import mineverse.Aust1n46.chat.channel.ChatChannel;
import mineverse.Aust1n46.chat.command.chat.Chatreply;

public class VentureChatThreadEvent extends Event {
	private static final HandlerList handlers = new HandlerList();
	private final Player player;
	private final ChatChannel channel;
	private final String chat;
	private final String[] reply;

	public VentureChatThreadEvent(Player player, ChatChannel channel, String chat, String[] reply) {
		super(MineverseChat.ASYNC);
		this.player = player;
		this.channel = channel;
		this.chat = chat;
		this.reply = reply;
	}

	public Player getPlayer() {
		return player;
	}

	public ChatChannel getChannel() {
		return channel;
	}

	public String getChat() {
		return chat;
	}

	public String[] getReply() {
		return reply;
	}

	public int getHash() {
		return Integer.parseInt(reply[4]);
	}

	public String getThreadId() {
		return reply[5];
	}

	public void sent() {
		Chatreply.threadSent(player, channel, reply, chat);
	}

	public void failed() {
		Chatreply.threadFailed(player);
	}

	@Override
	public HandlerList getHandlers() {
		return handlers;
	}

	public static HandlerList getHandlerList() {
		return handlers;
	}
}
