package com.multiwaypoints.client;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * Party manager with its own flat dark look (not the vanilla button style): Party, Players (invite),
 * Waypoints (delete) and Status tabs.
 *
 * It is an immediate-mode UI: every frame draws the whole screen from {@link ClientState} and records the
 * clickable rectangles; one invisible full-screen button catches the click and runs the action of the
 * rectangle under the mouse (position of the last frame). So there is nothing to rebuild when data changes.
 */
public final class PartyScreen extends Screen {
	private enum Tab { PARTY, PLAYERS, WAYPOINTS, SETTINGS }

	private enum Style { NORMAL, PRIMARY, DANGER }

	private record Hit(int x, int y, int w, int h, Runnable action) {}

	private static final int DIM = 0x99000000;
	private static final int PANEL_EDGE = 0xFF313850;
	private static final int PANEL = 0xF2121620;
	private static final int CARD = 0xFF1C2232;
	private static final int ROW_HOVER = 0xFF232A3E;
	private static final int TEXT = 0xFFE8EBF2;
	private static final int TEXT_DIM = 0xFF9AA3B8;
	private static final int TEXT_MUTED = 0xFF687089;
	private static final int ACCENT = 0xFF5AA0FF;
	private static final int GREEN = 0xFF4ADE80;
	private static final int RED = 0xFFF87171;
	private static final int AMBER = 0xFFFBBF24;
	private static final int[] BTN = { 0xFF2A3146, 0xFF37405C }; // normal, hover
	private static final int[] BTN_PRIMARY = { 0xFF2D5FCB, 0xFF3C74EE };
	private static final int[] BTN_DANGER = { 0xFF4B2530, 0xFF6C3040 };

	private final List<Hit> hits = new ArrayList<>();
	private Config cfg = Config.load();
	private Tab tab = Tab.PARTY;
	private int page;
	private boolean confirmClear;
	private int lastX;
	private int lastY;
	private int px;
	private int py;
	private int pw;
	private int ph;

	public PartyScreen() {
		super(Component.literal("MultiWaypoints+"));
	}

	/** Called when new data arrives from the relay. Nothing to do: every frame is drawn from the current state. */
	public void refresh() {
	}

	@Override
	protected void init() {
		this.addRenderableWidget(Button.builder(Component.empty(), b -> onClick())
				.bounds(0, 0, this.width, this.height).build());
	}

	private void onClick() {
		for (int i = hits.size() - 1; i >= 0; i--) {
			Hit h = hits.get(i);
			if (lastX >= h.x() && lastX < h.x() + h.w() && lastY >= h.y() && lastY < h.y() + h.h()) {
				h.action().run();
				return;
			}
		}
		if (lastX < px || lastX >= px + pw || lastY < py || lastY >= py + ph) {
			this.onClose(); // click outside the panel closes it
		}
	}

	private void switchTab(Tab next) {
		tab = next;
		page = 0;
		confirmClear = false;
		if (next == Tab.SETTINGS) {
			cfg = Config.load();
		}
		RelayClient.requestPartyState();
	}

	// ---------------------------------------------------------------- state helpers

	private static String tr(String key, Object... args) {
		return Component.translatable("multiwaypoints.gui." + key, args).getString();
	}

	private String myUuid() {
		return this.minecraft != null && this.minecraft.player != null
				? this.minecraft.player.getUUID().toString() : "";
	}

	private boolean isLeader() {
		return ClientState.party != null && ClientState.party.leader().equals(myUuid());
	}

	// ---------------------------------------------------------------- drawing helpers

	private boolean over(int x, int y, int w, int h) {
		return lastX >= x && lastX < x + w && lastY >= y && lastY < y + h;
	}

	/** Rectangle with slightly rounded corners. */
	private static void round(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		if (h < 6 || w < 6) {
			g.fill(x, y, x + w, y + h, color);
			return;
		}
		g.fill(x + 2, y, x + w - 2, y + 1, color);
		g.fill(x + 1, y + 1, x + w - 1, y + 2, color);
		g.fill(x, y + 2, x + w, y + h - 2, color);
		g.fill(x + 1, y + h - 2, x + w - 1, y + h - 1, color);
		g.fill(x + 2, y + h - 1, x + w - 2, y + h, color);
	}

	private void text(GuiGraphicsExtractor g, String s, int x, int y, int color) {
		g.text(this.font, s, x, y, color, false);
	}

	private void textRight(GuiGraphicsExtractor g, String s, int right, int y, int color) {
		g.text(this.font, s, right - this.font.width(s), y, color, false);
	}

	private void textCenter(GuiGraphicsExtractor g, String s, int cx, int y, int color) {
		g.text(this.font, s, cx - this.font.width(s) / 2, y, color, false);
	}

	private String fit(String s, int maxWidth) {
		if (this.font.width(s) <= maxWidth) {
			return s;
		}
		String cut = s;
		while (cut.length() > 1 && this.font.width(cut + "...") > maxWidth) {
			cut = cut.substring(0, cut.length() - 1);
		}
		return cut + "...";
	}

	private void button(GuiGraphicsExtractor g, String label, int x, int y, int w, int h, Style style, Runnable action) {
		boolean hover = over(x, y, w, h);
		int[] colors = style == Style.PRIMARY ? BTN_PRIMARY : style == Style.DANGER ? BTN_DANGER : BTN;
		round(g, x, y, w, h, colors[hover ? 1 : 0]);
		textCenter(g, fit(label, w - 8), x + w / 2, y + (h - 8) / 2 + 1, TEXT);
		hits.add(new Hit(x, y, w, h, action));
	}

	private void rowBackground(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		round(g, x, y, w, h, over(x, y, w, h) ? ROW_HOVER : CARD);
	}

	/** "< 1 / 3 >" row; returns {firstIndex, endIndexExclusive} of the current page. */
	private int[] pager(GuiGraphicsExtractor g, int total, int perPage, int y) {
		int pages = Math.max(1, (total + perPage - 1) / perPage);
		page = Math.max(0, Math.min(page, pages - 1));
		if (pages > 1) {
			int cl = px + 12;
			int cw = pw - 24;
			button(g, "<", cl + cw / 2 - 52, y, 24, 16, Style.NORMAL, () -> page = Math.max(0, page - 1));
			button(g, ">", cl + cw / 2 + 28, y, 24, 16, Style.NORMAL, () -> page = page + 1);
			textCenter(g, tr("page", page + 1, pages), cl + cw / 2, y + 4, TEXT_DIM);
		}
		return new int[] { page * perPage, Math.min(total, page * perPage + perPage) };
	}

	private static String timeLeft(long expiresAt) {
		if (expiresAt == Long.MAX_VALUE) {
			return "--";
		}
		long s = Math.max(0, (expiresAt - System.currentTimeMillis()) / 1000);
		if (s >= 3600) {
			return (s / 3600) + ":" + String.format("%02d", (s % 3600) / 60) + "h";
		}
		return (s / 60) + ":" + String.format("%02d", s % 60);
	}

	// ---------------------------------------------------------------- frame

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		// no super call on purpose: it would draw the invisible click button as a grey slab
		lastX = mouseX;
		lastY = mouseY;
		hits.clear();
		pw = Math.min(360, this.width - 16);
		ph = Math.min(300, this.height - 16);
		px = (this.width - pw) / 2;
		py = (this.height - ph) / 2;

		g.fill(0, 0, this.width, this.height, DIM);
		round(g, px, py, pw, ph, PANEL_EDGE);
		round(g, px + 1, py + 1, pw - 2, ph - 2, PANEL);

		drawHeader(g);
		drawTabs(g);
		switch (tab) {
			case PARTY -> drawParty(g);
			case PLAYERS -> drawPlayers(g);
			case WAYPOINTS -> drawWaypoints(g);
			case SETTINGS -> drawSettings(g);
		}
	}

	private void drawHeader(GuiGraphicsExtractor g) {
		Dots.draw(g, px + 17, py + 15, 6, ACCENT);
		text(g, "MultiWaypoints+", px + 28, py + 11, TEXT);

		// close "x"
		int cx = px + pw - 24;
		int cy = py + 6;
		boolean closeHover = over(cx, cy, 18, 18);
		round(g, cx, cy, 18, 18, closeHover ? BTN_DANGER[1] : BTN[0]);
		for (int i = 0; i < 8; i++) {
			g.fill(cx + 5 + i, cy + 5 + i, cx + 6 + i, cy + 6 + i, TEXT);
			g.fill(cx + 12 - i, cy + 5 + i, cx + 13 - i, cy + 6 + i, TEXT);
		}
		hits.add(new Hit(cx, cy, 18, 18, this::onClose));

		String refresh = tr("refresh");
		int rw = this.font.width(refresh) + 16;
		int rx = cx - 6 - rw;
		button(g, refresh, rx, py + 7, rw, 16, Style.NORMAL, RelayClient::requestPartyState);

		boolean online = RelayClient.isConnected();
		String status = tr(online ? "online" : "offline");
		int sx = rx - 12 - this.font.width(status);
		Dots.draw(g, sx - 8, py + 15, 6, online ? GREEN : RED);
		text(g, status, sx, py + 11, online ? GREEN : RED);

		g.fill(px + 10, py + 30, px + pw - 10, py + 31, PANEL_EDGE);
	}

	private void drawTabs(GuiGraphicsExtractor g) {
		Tab[] tabs = Tab.values();
		int gap = 4;
		int w = (pw - 24 - gap * (tabs.length - 1)) / tabs.length;
		for (int i = 0; i < tabs.length; i++) {
			Tab t = tabs[i];
			int x = px + 12 + i * (w + gap);
			int y = py + 36;
			boolean active = t == tab;
			boolean hover = over(x, y, w, 20);
			if (active || hover) {
				round(g, x, y, w, 20, active ? CARD : ROW_HOVER);
			}
			String label = tr("tab." + t.name().toLowerCase(java.util.Locale.ROOT));
			textCenter(g, label, x + w / 2, y + 6, active ? TEXT : TEXT_DIM);
			if (active) {
				g.fill(x + 8, y + 18, x + w - 8, y + 20, ACCENT);
			}
			hits.add(new Hit(x, y, w, 20, () -> switchTab(t)));
		}
	}

	private int ct() {
		return py + 64;
	}

	private int cb() {
		return py + ph - 12;
	}

	// ---------------------------------------------------------------- tab: party

	private void drawParty(GuiGraphicsExtractor g) {
		ClientState.Party p = ClientState.party;
		boolean leader = isLeader();
		int cl = px + 12;
		int cw = pw - 24;
		int top = ct();
		int bottom = cb();

		List<ClientState.Invite> invites = ClientState.invites;
		if (!invites.isEmpty()) {
			bottom -= 50;
		}

		if (p == null) {
			textCenter(g, tr("no_party"), cl + cw / 2, top + 20, TEXT_DIM);
			String name = this.minecraft != null && this.minecraft.player != null
					? this.minecraft.player.getName().getString() + "'s party" : "My party";
			button(g, tr("create"), cl + (cw - 200) / 2, top + 44, 200, 26, Style.PRIMARY, () -> {
				RelayClient.sendPartyCreate(name);
				RelayClient.requestPartyState();
			});
		} else {
			String leaderName = "?";
			for (ClientState.Member m : p.members()) {
				if (m.leader()) {
					leaderName = m.name();
				}
			}
			round(g, cl, top, cw, 38, CARD);
			String count = p.members().size() + "/" + ClientState.MAX_PARTY;
			text(g, fit(p.name(), cw - 60), cl + 10, top + 7, TEXT);
			textRight(g, count, cl + cw - 10, top + 7, TEXT_DIM);
			Dots.draw(g, cl + 13, top + 28, 5, AMBER);
			text(g, fit(tr("leader", leaderName), cw - 40), cl + 24, top + 25, TEXT_DIM);

			int by = top + 44;
			if (leader) {
				int half = (cw - 6) / 2;
				button(g, tr("leave"), cl, by, half, 20, Style.DANGER, this::leaveParty);
				button(g, tr("disband"), cl + half + 6, by, half, 20, Style.DANGER, () -> {
					RelayClient.sendPartyDisband();
					ClientState.party = null;
					ClientMarkers.clearShared();
				});
			} else {
				button(g, tr("leave"), cl, by, cw, 20, Style.DANGER, this::leaveParty);
			}

			// who may place markers: switch for the leader, read-only for members
			int ry = top + 70;
			round(g, cl, ry, cw, 24, CARD);
			text(g, tr("pings_label"), cl + 10, ry + 8, TEXT);
			boolean allowed = p.membersCanPing();
			int sw = 96;
			int sx = cl + cw - sw - 6;
			boolean hover = leader && over(sx, ry + 4, sw, 16);
			int base = allowed ? 0xFF1F6B3A : 0xFF6B2A2A;
			int lit = allowed ? 0xFF2A8A4B : 0xFF8C3636;
			round(g, sx, ry + 4, sw, 16, hover ? lit : base);
			textCenter(g, tr(allowed ? "pings_on" : "pings_off"), sx + sw / 2, ry + 8, TEXT);
			if (leader) {
				hits.add(new Hit(sx, ry + 4, sw, 16, () -> RelayClient.sendPartyPerm(!allowed)));
			}

			int listTop = top + 100;
			int perPage = (bottom - 20 - listTop) / 22;
			int[] range = perPage < 1 ? new int[] { 0, 0 } // too little room (small window + invite): list hidden
					: pager(g, p.members().size(), perPage, bottom - 16);
			for (int i = range[0]; i < range[1]; i++) {
				ClientState.Member m = p.members().get(i);
				int y = listTop + (i - range[0]) * 22;
				rowBackground(g, cl, y, cw, 20);
				Dots.draw(g, cl + 10, y + 10, 6, m.leader() ? AMBER : TEXT_MUTED);
				int actions = leader && !m.leader() ? 152 : 0;
				text(g, fit(m.name(), cw - 28 - actions), cl + 22, y + 6, m.leader() ? AMBER : TEXT);
				if (leader && !m.leader()) {
					button(g, tr("promote"), cl + cw - 150, y + 2, 92, 16, Style.NORMAL, () -> {
						RelayClient.sendPartyTargetAction("transfer", m.uuid());
						RelayClient.requestPartyState();
					});
					button(g, tr("kick"), cl + cw - 54, y + 2, 50, 16, Style.DANGER, () -> {
						RelayClient.sendPartyTargetAction("kick", m.uuid());
						RelayClient.requestPartyState();
					});
				}
			}
		}

		if (!invites.isEmpty()) {
			ClientState.Invite inv = invites.get(0);
			int y = cb() - 46;
			round(g, cl, y, cw, 46, CARD);
			g.fill(cl, y + 4, cl + 2, y + 42, AMBER);
			text(g, fit(tr("invite_line", inv.partyName(), inv.fromName(), invites.size() - 1), cw - 20), cl + 10, y + 6,
					AMBER);
			int half = (cw - 20 - 6) / 2;
			button(g, tr("accept"), cl + 10, y + 22, half, 18, Style.PRIMARY, () -> {
				RelayClient.sendPartyRespond(inv.partyId(), true);
				RelayClient.requestPartyState();
			});
			button(g, tr("reject"), cl + 16 + half, y + 22, half, 18, Style.NORMAL, () -> {
				RelayClient.sendPartyRespond(inv.partyId(), false);
				RelayClient.requestPartyState();
			});
		}
	}

	private void leaveParty() {
		RelayClient.sendPartyLeave();
		ClientState.party = null;
		ClientMarkers.clearShared();
	}

	// ---------------------------------------------------------------- tab: players

	private void drawPlayers(GuiGraphicsExtractor g) {
		ClientState.Party p = ClientState.party;
		int cl = px + 12;
		int cw = pw - 24;
		int top = ct();
		if (p == null) {
			textCenter(g, tr("need_party"), cl + cw / 2, top + 20, TEXT_DIM);
			return;
		}
		if (!isLeader()) {
			textCenter(g, tr("leader_only"), cl + cw / 2, top + 20, TEXT_DIM);
			return;
		}
		text(g, fit(tr("players_hint"), cw), cl, top, TEXT_DIM);

		String me = myUuid();
		List<ClientState.Player> list = new ArrayList<>();
		for (ClientState.Player pl : ClientState.players) {
			if (pl.uuid().equals(me)) {
				continue;
			}
			boolean member = false;
			for (ClientState.Member m : p.members()) {
				if (m.uuid().equals(pl.uuid())) {
					member = true;
				}
			}
			if (!member) {
				list.add(pl);
			}
		}
		if (list.isEmpty()) {
			textCenter(g, tr("no_players"), cl + cw / 2, top + 30, TEXT_MUTED);
			return;
		}
		int listTop = top + 16;
		int perPage = Math.max(1, (cb() - 22 - listTop) / 24);
		int[] range = pager(g, list.size(), perPage, cb() - 18);
		for (int i = range[0]; i < range[1]; i++) {
			ClientState.Player pl = list.get(i);
			int y = listTop + (i - range[0]) * 24;
			rowBackground(g, cl, y, cw, 22);
			Dots.draw(g, cl + 10, y + 11, 6, GREEN);
			text(g, fit(pl.name(), cw - 120), cl + 22, y + 7, TEXT);
			button(g, tr("invite_short"), cl + cw - 90, y + 3, 86, 16, Style.PRIMARY, () -> {
				RelayClient.sendPartyInvite(pl.uuid());
				RelayClient.requestPartyState();
			});
		}
	}

	// ---------------------------------------------------------------- tab: waypoints

	private void drawWaypoints(GuiGraphicsExtractor g) {
		ClientState.Party p = ClientState.party;
		int cl = px + 12;
		int cw = pw - 24;
		int top = ct();
		if (p == null) {
			textCenter(g, tr("need_party"), cl + cw / 2, top + 20, TEXT_DIM);
			return;
		}
		List<ClientMarkers.Marker> list = ClientMarkers.sharedMarkers();
		boolean leader = isLeader();
		text(g, tr("markers_hint", list.size()), cl, top, TEXT_DIM);
		int listTop = top + 14;
		if (leader) {
			button(g, confirmClear ? tr("delete_all_confirm") : tr("delete_all"), cl, listTop, cw, 20, Style.DANGER, () -> {
				if (!confirmClear) {
					confirmClear = true;
					return;
				}
				confirmClear = false;
				RelayClient.clearMarkers();
				ClientMarkers.clearShared();
			});
			listTop += 26;
		}
		if (list.isEmpty()) {
			textCenter(g, tr("no_markers"), cl + cw / 2, listTop + 12, TEXT_MUTED);
			return;
		}
		String me = myUuid();
		Vec3 here = this.minecraft != null && this.minecraft.player != null ? this.minecraft.player.position() : null;
		int perPage = Math.max(1, (cb() - 22 - listTop) / 24);
		int[] range = pager(g, list.size(), perPage, cb() - 18);
		for (int i = range[0]; i < range[1]; i++) {
			ClientMarkers.Marker m = list.get(i);
			int y = listTop + (i - range[0]) * 24;
			rowBackground(g, cl, y, cw, 22);
			Dots.draw(g, cl + 11, y + 11, 8, m.type().color());
			boolean canRemove = leader || m.ownerUuid().equals(me);
			String name = Component.translatable(m.type().translationKey()).getString();
			text(g, name, cl + 24, y + 7, m.type().color());
			String dist = here == null ? "" : Math.round(m.pos().distanceTo(here)) + "m  ";
			int infoX = cl + 24 + this.font.width(name) + 8;
			int avail = cw - (infoX - cl) - (canRemove ? 70 : 6);
			text(g, fit(m.owner() + "  " + dist + timeLeft(m.expiresAt()), avail), infoX, y + 7, TEXT_DIM);
			if (canRemove) {
				button(g, tr("remove"), cl + cw - 66, y + 3, 62, 16, Style.DANGER, () -> {
					if (RelayClient.removeMarker(m.id())) {
						ClientMarkers.removeShared(m.id());
					}
				});
			}
		}
	}

	// ---------------------------------------------------------------- tab: status

	private void drawSettings(GuiGraphicsExtractor g) {
		int cl = px + 12;
		int cw = pw - 24;
		int top = ct();
		boolean connected = RelayClient.isConnected();
		round(g, cl, top, cw, 54, CARD);
		Dots.draw(g, cl + 12, top + 12, 7, connected ? GREEN : RED);
		text(g, tr(connected ? "status_connected" : "status_offline"), cl + 24, top + 8, connected ? GREEN : RED);
		text(g, fit(tr("relay", cfg.relayUrl), cw - 20), cl + 10, top + 24, TEXT);
		text(g, fit(tr("channel", cfg.channel), cw - 20), cl + 10, top + 37, TEXT);

		int y = top + 62;
		for (String key : new String[] { "config_hint", "keys_hint", "keys_hint2", "cmd_hint" }) {
			text(g, fit(tr(key), cw), cl, y, TEXT_MUTED);
			y += 12;
		}
		button(g, tr("reconnect"), cl, cb() - 22, cw, 22, Style.PRIMARY, () -> {
			cfg = Config.load();
			RelayClient.reconnect();
		});
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
