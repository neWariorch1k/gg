package com.multiwaypoints.client;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * Round colour dots made of a few merged rectangles (rows with the same width are one fill call),
 * so a marker costs about 2 x d/2 fills and needs no texture files.
 */
public final class Dots {
	private Dots() {
	}

	/** Dot of diameter d centred on (cx, cy) with a black outline and a small shine. */
	public static void draw(GuiGraphicsExtractor g, int cx, int cy, int d, int color) {
		disc(g, cx, cy, d + 2, 0xFF000000);
		disc(g, cx, cy, d, color);
		if (d >= 9) {
			int s = Math.max(2, d / 4);
			int x = cx - d / 2 + d / 4;
			int y = cy - d / 2 + d / 4;
			g.fill(x, y, x + s, y + s, 0x66FFFFFF);
		}
	}

	/** Filled circle without outline. */
	public static void disc(GuiGraphicsExtractor g, int cx, int cy, int d, int color) {
		double r = d / 2.0;
		int left = cx - d / 2;
		int top = cy - d / 2;
		int runStart = 0;
		int px1 = 0;
		int px2 = 0;
		for (int i = 0; i <= d; i++) {
			int x1 = 0;
			int x2 = 0;
			if (i < d) {
				double dy = i + 0.5 - r;
				double hw = Math.sqrt(Math.max(0.0, r * r - dy * dy));
				x1 = (int) Math.round(left + r - hw);
				x2 = (int) Math.round(left + r + hw);
			}
			if (i == 0) {
				px1 = x1;
				px2 = x2;
				continue;
			}
			if (i == d || x1 != px1 || x2 != px2) {
				if (px2 > px1) {
					g.fill(px1, top + runStart, px2, top + i, color);
				}
				runStart = i;
				px1 = x1;
				px2 = x2;
			}
		}
	}
}
