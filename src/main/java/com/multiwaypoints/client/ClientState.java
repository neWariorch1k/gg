package com.multiwaypoints.client;

import java.util.List;

/** Client-side view of authoritative relay state. Updated only on the client thread. */
public final class ClientState {
	public static final int MAX_PARTY = 30;

	/** true = wheel sends to the party, false = to everybody in the channel. */
	public static volatile boolean toParty = false;
	/** Marker lifetimes offered in the wheel, in seconds. */
	public static final int[] TTL_SECONDS = { 10, 30, 60, 300, 1800, 7200 };
	/** Index into {@link #TTL_SECONDS} chosen in the wheel (kept until the game is closed). */
	public static volatile int ttlIndex = 2;
	public static volatile Party party;
	public static volatile List<Invite> invites = List.of();
	public static volatile List<Player> players = List.of();

	public record Player(String uuid, String name) {}
	public record Member(String uuid, String name, boolean leader) {}
	public record Invite(String partyId, String partyName, String fromName) {}
	/** membersCanPing = false: only the leader may place markers (relay enforces it). */
	public record Party(String id, String name, String leader, boolean membersCanPing, List<Member> members) {}

	public static int ttlSeconds() {
		return TTL_SECONDS[Math.max(0, Math.min(TTL_SECONDS.length - 1, ttlIndex))];
	}

	private ClientState() {}

	public static void reset() {
		party = null;
		invites = List.of();
		players = List.of();
	}
}
