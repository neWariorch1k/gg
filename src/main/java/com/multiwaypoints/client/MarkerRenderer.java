package com.multiwaypoints.client;

import com.multiwaypoints.PingType;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.phys.Vec3;

/**
 * Draws markers on the HUD by projecting their world position to the screen
 * (no world-renderer hooks, so it survives rendering refactors much better).
 * Markers are visible through walls, like pings in a shooter.
 *
 * A marker is a colour dot (the colour tells the type). The dot is big when the marker is close and
 * shrinks smoothly with distance. Cheap per frame: a dot is a few merged rectangles, texts are cached,
 * nothing is allocated per marker unless its rounded distance changed.
 */
public final class MarkerRenderer {
	private static final int EDGE_MARGIN = 14;
	/** The type name above the dot is only shown closer than this. */
	private static final double NAME_RANGE = 60.0;

	private static final PingType[] TYPES = PingType.values();
	private static final Component[] NAMES = new Component[TYPES.length];
	private static final int[] NAME_WIDTH = new int[TYPES.length];
	private static long namesStamp;

	private static final class Info {
		int distance = -1;
		String text = "";
		int width;
	}

	private static final Map<ClientMarkers.Marker, Info> INFO = new IdentityHashMap<>();

	private MarkerRenderer() {
	}

	/** Dot diameter in gui pixels: 14 right next to you, about 10 at 20 blocks, 7 at 100, never below 5. */
	private static int diameterFor(double distance) {
		return (int) Math.round(5.0 + 9.0 * 20.0 / (distance + 20.0));
	}

	private static void refreshNames(Minecraft mc) {
		long now = System.currentTimeMillis();
		if (NAMES[0] != null && now - namesStamp < 3000) {
			return; // re-resolved every few seconds so a language change still applies
		}
		namesStamp = now;
		for (int i = 0; i < TYPES.length; i++) {
			NAMES[i] = Component.translatable(TYPES[i].translationKey());
			NAME_WIDTH[i] = mc.font.width(NAMES[i]);
		}
	}

	public static void extract(GuiGraphicsExtractor g, DeltaTracker deltaTracker) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (player == null) {
			return;
		}
		List<ClientMarkers.Marker> markers = ClientMarkers.active();
		if (markers.isEmpty()) {
			return;
		}
		refreshNames(mc);
		if (INFO.size() > markers.size() + 32) {
			INFO.clear(); // forget texts of removed markers
		}

		float pt = deltaTracker.getGameTimeDeltaPartialTick(false);
		Vec3 eye = player.getEyePosition(pt);
		double yaw = Math.toRadians(player.getViewYRot(pt));
		double pitch = Math.toRadians(player.getViewXRot(pt));
		double cosP = Math.cos(pitch);
		Vec3 forward = new Vec3(-Math.sin(yaw) * cosP, -Math.sin(pitch), Math.cos(yaw) * cosP);
		Vec3 right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
		Vec3 up = right.cross(forward);

		int w = mc.getWindow().getGuiScaledWidth();
		int h = mc.getWindow().getGuiScaledHeight();
		double fov = mc.options.fov().get();
		double scale = (h / 2.0) / Math.tan(Math.toRadians(fov) / 2.0);
		String dim = ClientCompat.dimensionId(mc);

		for (ClientMarkers.Marker m : markers) {
			if (!m.dim().equals(dim)) {
				continue;
			}
			Vec3 d = m.pos().subtract(eye);
			double cx = d.dot(right);
			double cy = d.dot(up);
			double cz = d.dot(forward);

			double dx;
			double dy;
			if (cz > 0.1) {
				dx = cx / cz * scale;
				dy = -cy / cz * scale;
			} else {
				// behind us: point to the side where it is
				double len = Math.hypot(cx, cy);
				if (len < 1e-6) {
					dx = 0;
					dy = h;
				} else {
					dx = cx / len * 100000.0;
					dy = -cy / len * 100000.0;
				}
			}

			double halfW = w / 2.0 - EDGE_MARGIN;
			double halfH = h / 2.0 - EDGE_MARGIN;
			boolean clamped = false;
			if (Math.abs(dx) > halfW || Math.abs(dy) > halfH) {
				double kx = Math.abs(dx) < 1e-6 ? Double.MAX_VALUE : halfW / Math.abs(dx);
				double ky = Math.abs(dy) < 1e-6 ? Double.MAX_VALUE : halfH / Math.abs(dy);
				double k = Math.min(kx, ky);
				dx *= k;
				dy *= k;
				clamped = true;
			}

			int sx = (int) Math.round(w / 2.0 + dx);
			int sy = (int) Math.round(h / 2.0 + dy);
			drawMarker(g, mc, m, sx, sy, d.length(), clamped);
		}
	}

	private static void drawMarker(GuiGraphicsExtractor g, Minecraft mc, ClientMarkers.Marker m,
			int x, int y, double distance, boolean clamped) {
		int diameter = clamped ? 9 : diameterFor(distance);
		int radius = diameter / 2 + 1; // + the outline
		Dots.draw(g, x, y, diameter, m.type().color());

		if (!clamped && distance < NAME_RANGE) {
			int i = m.type().ordinal();
			g.text(mc.font, NAMES[i], x - NAME_WIDTH[i] / 2, y - radius - 11, m.type().color(), true);
		}

		Info info = INFO.computeIfAbsent(m, k -> new Info());
		int rounded = (int) Math.round(distance);
		if (info.distance != rounded) {
			info.distance = rounded;
			info.text = m.owner() + "  " + rounded + "m";
			info.width = mc.font.width(info.text);
		}
		g.text(mc.font, info.text, x - info.width / 2, y + radius + 3, 0xFFDDDDDD, true);
	}
}
