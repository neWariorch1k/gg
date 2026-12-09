package com.multiwaypoints.client;

import com.multiwaypoints.PingType;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * Counter-Strike style radial wheel: point the mouse at a sector (it lights up) and click to place the marker.
 * Click the centre to switch "to everyone / to party", click a time chip to choose how long the marker lives.
 *
 * Everything is drawn by hand and a single invisible full-screen button catches the click; the position of
 * the mouse comes from the last rendered frame. So this screen only uses calls the mod already used before.
 */
public class PingWheelScreen extends Screen {
	private static final PingType[] TYPES = PingType.values();
	private static final int N = TYPES.length;
	private static final double STEP = 2 * Math.PI / N;
	/** Sector k covers angles (k - 0.5) * STEP .. (k + 0.5) * STEP, clockwise from "up". */
	private static final double[] SIN_B = new double[N];
	private static final double[] COS_B = new double[N];
	private static final int[] FILL_NORMAL = new int[N];
	private static final int[] FILL_HOVER = new int[N];

	private static final int NONE = -1;
	private static final int CENTER = -2;
	private static final int CHIP_W = 42;
	private static final int CHIP_H = 16;
	private static final int CHIP_GAP = 4;

	static {
		for (int k = 0; k < N; k++) {
			double b = (k - 0.5) * STEP;
			SIN_B[k] = Math.sin(b);
			COS_B[k] = Math.cos(b);
			FILL_NORMAL[k] = 0xB0000000 | mix(TYPES[k].color(), 0x101014, 0.80f);
			FILL_HOVER[k] = 0xE6000000 | mix(TYPES[k].color(), 0x101014, 0.45f);
		}
	}

	private final Vec3 target;
	private final double[] cuts = new double[N + 2];
	private Component[] chipText;
	private int lastX;
	private int lastY;

	public PingWheelScreen(Vec3 target) {
		super(Component.translatable("multiwaypoints.wheel.title"));
		this.target = target;
		if (ClientState.party == null) {
			ClientState.toParty = false; // nobody to send to otherwise
		}
	}

	@Override
	protected void init() {
		// invisible click catcher over the whole screen; what was clicked is decided in onClick()
		this.addRenderableWidget(Button.builder(Component.empty(), b -> onClick())
				.bounds(0, 0, this.width, this.height).build());
	}

	// ---------------------------------------------------------------- geometry

	private int cx() {
		return this.width / 2;
	}

	private int cy() {
		return this.height / 2 - 8;
	}

	private int ro() {
		return Math.max(84, Math.min(112, (int) (Math.min(this.width, this.height) * 0.32)));
	}

	private int ri() {
		return ro() * 38 / 100;
	}

	private int chipsLeft() {
		int total = ClientState.TTL_SECONDS.length * CHIP_W + (ClientState.TTL_SECONDS.length - 1) * CHIP_GAP;
		return cx() - total / 2;
	}

	private int chipsTop() {
		return cy() + ro() + 24;
	}

	private static int sectorOf(double x, double dy) {
		double b = Math.atan2(x, -dy);
		if (b < 0) {
			b += 2 * Math.PI;
		}
		return ((int) Math.floor((b + STEP / 2) / STEP)) % N;
	}

	private int hoverAt(int mx, int my) {
		double dx = mx - cx();
		double dy = my - cy();
		double d = Math.sqrt(dx * dx + dy * dy);
		if (d <= ri() - 3) {
			return CENTER;
		}
		if (d > ro() + 4) {
			return NONE;
		}
		return sectorOf(dx, dy);
	}

	private int chipAt(int mx, int my) {
		int top = chipsTop();
		if (my < top || my >= top + CHIP_H) {
			return -1;
		}
		for (int i = 0; i < ClientState.TTL_SECONDS.length; i++) {
			int x = chipsLeft() + i * (CHIP_W + CHIP_GAP);
			if (mx >= x && mx < x + CHIP_W) {
				return i;
			}
		}
		return -1;
	}

	// ---------------------------------------------------------------- actions

	private void onClick() {
		if (this.minecraft == null) {
			return;
		}
		int chip = chipAt(lastX, lastY);
		if (chip >= 0) {
			ClientState.ttlIndex = chip;
			return;
		}
		int hover = hoverAt(lastX, lastY);
		if (hover == CENTER) {
			ClientState.toParty = !ClientState.toParty;
		} else if (hover >= 0) {
			choose(TYPES[hover]);
		}
	}

	private static Component modeLabel() {
		return Component.translatable(ClientState.toParty
				? "multiwaypoints.wheel.mode_party"
				: "multiwaypoints.wheel.mode_all");
	}

	private boolean membersLocked() {
		ClientState.Party p = ClientState.party;
		return p != null && !p.membersCanPing() && this.minecraft != null && this.minecraft.player != null
				&& !p.leader().equals(this.minecraft.player.getUUID().toString());
	}

	private void choose(PingType type) {
		String errorKey = null;
		if (!RelayClient.isConnected()) {
			errorKey = "multiwaypoints.relay_offline";
		} else if (membersLocked()) {
			errorKey = "multiwaypoints.pings_disabled";
		} else if (ClientState.toParty && ClientState.party == null) {
			errorKey = "multiwaypoints.no_party";
		} else if (!RelayClient.sendPing(type, target, ClientCompat.dimensionId(this.minecraft), ClientState.toParty,
				ClientState.ttlSeconds())) {
			errorKey = "multiwaypoints.relay_offline";
		}
		if (errorKey != null && this.minecraft.player != null) {
			this.minecraft.player.sendOverlayMessage(Component.translatable(errorKey));
		}
		this.onClose();
	}

	// ---------------------------------------------------------------- drawing

	private static int mix(int a, int b, float t) {
		int r = (int) (((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
		int g = (int) (((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
		int bl = (int) ((a & 255) * (1 - t) + (b & 255) * t);
		return (r << 16) | (g << 8) | bl;
	}

	/** One horizontal slice of the ring, cut into runs by the sector borders (1 px gap between sectors). */
	private void drawSegment(GuiGraphicsExtractor g, int cx, int y, double dy, double xa, double xb, int hovered) {
		int count = 0;
		cuts[count++] = xa;
		for (int k = 0; k < N; k++) {
			double c = COS_B[k];
			if (Math.abs(c) < 1e-9) {
				continue;
			}
			double t = -dy / c;
			if (t <= 0) {
				continue;
			}
			double x = t * SIN_B[k];
			if (x > xa + 0.5 && x < xb - 0.5) {
				cuts[count++] = x;
			}
		}
		for (int i = 2; i < count; i++) { // insertion sort of the cut positions (cuts[0] stays first)
			double v = cuts[i];
			int j = i - 1;
			while (j >= 1 && cuts[j] > v) {
				cuts[j + 1] = cuts[j];
				j--;
			}
			cuts[j + 1] = v;
		}
		cuts[count++] = xb;
		for (int i = 0; i < count - 1; i++) {
			double a = cuts[i];
			double b = cuts[i + 1];
			int sector = sectorOf((a + b) / 2, dy);
			int x1 = cx + (int) Math.round(a) + (i > 0 ? 1 : 0);
			int x2 = cx + (int) Math.round(b);
			if (x2 > x1) {
				g.fill(x1, y, x2, y + 1, sector == hovered ? FILL_HOVER[sector] : FILL_NORMAL[sector]);
			}
		}
	}

	private void drawRing(GuiGraphicsExtractor g, int cx, int cy, int hovered) {
		int ro = ro();
		int ri = ri();
		for (int row = -ro; row < ro; row++) {
			double dy = row + 0.5;
			double outer2 = (double) ro * ro - dy * dy;
			if (outer2 <= 0) {
				continue;
			}
			double wo = Math.sqrt(outer2);
			if (Math.abs(dy) < ri) {
				double wi = Math.sqrt((double) ri * ri - dy * dy);
				drawSegment(g, cx, cy + row, dy, -wo, -wi, hovered);
				drawSegment(g, cx, cy + row, dy, wi, wo, hovered);
			} else {
				drawSegment(g, cx, cy + row, dy, -wo, wo, hovered);
			}
		}
	}

	private void drawCenter(GuiGraphicsExtractor g, int cx, int cy, boolean hovered) {
		int rr = ri() - 3;
		int color = hovered ? 0xE0404050 : 0xB0202028;
		for (int row = -rr; row < rr; row++) {
			double dy = row + 0.5;
			double w = Math.sqrt((double) rr * rr - dy * dy);
			g.fill(cx + (int) Math.round(-w), cy + row, cx + (int) Math.round(w), cy + row + 1, color);
		}
		Component label = modeLabel();
		g.text(this.font, label, cx - this.font.width(label) / 2, cy - 4, 0xFFFFFFFF, true);
	}

	private Component[] chipLabels() {
		if (chipText == null) {
			chipText = new Component[ClientState.TTL_SECONDS.length];
			for (int i = 0; i < chipText.length; i++) {
				int s = ClientState.TTL_SECONDS[i];
				chipText[i] = s < 60 ? Component.translatable("multiwaypoints.ttl.s", s)
						: s < 3600 ? Component.translatable("multiwaypoints.ttl.m", s / 60)
						: Component.translatable("multiwaypoints.ttl.h", s / 3600);
			}
		}
		return chipText;
	}

	private void drawChips(GuiGraphicsExtractor g, int mx, int my) {
		Component[] labels = chipLabels();
		int top = chipsTop();
		Component caption = Component.translatable("multiwaypoints.wheel.ttl");
		g.text(this.font, caption, cx() - this.font.width(caption) / 2, top - 11, 0xFFBBBBBB, true);
		int hoveredChip = chipAt(mx, my);
		for (int i = 0; i < labels.length; i++) {
			int x = chipsLeft() + i * (CHIP_W + CHIP_GAP);
			boolean selected = i == ClientState.ttlIndex;
			int border = selected ? 0xFF50E060 : 0x70FFFFFF;
			int bg = selected ? 0xE0204020 : (i == hoveredChip ? 0xD0404050 : 0xB0202028);
			g.fill(x, top, x + CHIP_W, top + CHIP_H, border);
			g.fill(x + 1, top + 1, x + CHIP_W - 1, top + CHIP_H - 1, bg);
			g.text(this.font, labels[i], x + (CHIP_W - this.font.width(labels[i])) / 2, top + 4,
					selected ? 0xFFFFFFFF : 0xFFD0D0D0, true);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float delta) {
		// no super call on purpose: it would draw the invisible click button as a grey slab
		lastX = mouseX;
		lastY = mouseY;
		int cx = cx();
		int cy = cy();
		int hover = chipAt(mouseX, mouseY) >= 0 ? NONE : hoverAt(mouseX, mouseY);

		graphics.fill(0, 0, this.width, this.height, 0x60000000);
		drawRing(graphics, cx, cy, hover);
		drawCenter(graphics, cx, cy, hover == CENTER);

		double rm = (ri() + ro()) / 2.0;
		for (int k = 0; k < N; k++) {
			double mid = k * STEP;
			int px = cx + (int) Math.round(Math.sin(mid) * rm);
			int py = cy - (int) Math.round(Math.cos(mid) * rm);
			Dots.draw(graphics, px, py - 6, 14, TYPES[k].color());
			Component name = Component.translatable(TYPES[k].translationKey());
			graphics.text(this.font, name, px - this.font.width(name) / 2, py + 7,
					k == hover ? 0xFFFFFFFF : 0xFFE0E0E0, true);
		}

		drawChips(graphics, mouseX, mouseY);

		int titleWidth = this.font.width(this.title);
		graphics.text(this.font, this.title, cx - titleWidth / 2, cy - ro() - 26, 0xFFFFFFFF, true);
		Component hint = Component.translatable("multiwaypoints.wheel.hint");
		graphics.text(this.font, hint, cx - this.font.width(hint) / 2, cy - ro() - 14, 0xFFBBBBBB, true);
		String coords = Math.round(target.x) + "  " + Math.round(target.y) + "  " + Math.round(target.z);
		graphics.text(this.font, coords, cx - this.font.width(coords) / 2, chipsTop() + CHIP_H + 8, 0xFFBBBBBB, true);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}
}
