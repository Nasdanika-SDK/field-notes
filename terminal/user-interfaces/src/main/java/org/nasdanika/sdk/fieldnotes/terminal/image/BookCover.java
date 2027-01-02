package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.awt.Color;
import java.awt.Font;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Random;

/**
 * A cover for Walden: a pond in the evening. It is drawn here, so nobody has to be asked for the rights.
 * Its colors go over into each other, as in a photo.
 */
public class BookCover implements Picture {

	private static final int WIDTH = 600;
	private static final int HEIGHT = 900;
	private static final int SHORE = 560;

	@Override
	public BufferedImage draw(int width, int height) {
		BufferedImage ret = new BufferedImage(WIDTH, HEIGHT, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = ret.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);

			g.setPaint(new GradientPaint(0, 0, new Color(0x27375E), 0, SHORE, new Color(0xF4B183)));
			g.fillRect(0, 0, WIDTH, SHORE);
			g.setColor(new Color(0xFFE9B8));
			g.fill(new Ellipse2D.Double(355, 385, 110, 110));
			g.setPaint(new GradientPaint(0, SHORE, new Color(0xD99A78), 0, HEIGHT, new Color(0x16263F)));
			g.fillRect(0, SHORE, WIDTH, HEIGHT - SHORE);

			Random random = new Random(1854); // The same trees each time
			for (int x = -20; x < WIDTH + 20; x += 24) {
				double tree = 70 + random.nextInt(90) + Math.abs(x - WIDTH / 2) / 4.0;
				g.setColor(new Color(0x1C3B34));
				g.fill(fir(x, SHORE, tree));
				g.setColor(new Color(28, 59, 52, 110)); // In the water
				g.fill(fir(x, SHORE, -tree * 0.8));
			}
			g.setColor(new Color(255, 233, 184, 120)); // The sun in the water
			for (int y = SHORE + 20; y < HEIGHT - 120; y += 18) {
				double half = 46 - (y - SHORE) / 7.0 + random.nextInt(14);
				g.fill(new Ellipse2D.Double(410 - half, y, 2 * half, 5));
			}

			g.setColor(new Color(0xFFF6E5));
			centered(g, "WALDEN", new Font(Font.SERIF, Font.BOLD, 104), 170);
			centered(g, "or, Life in the Woods", new Font(Font.SERIF, Font.ITALIC, 40), 230);
			centered(g, "Henry David Thoreau", new Font(Font.SERIF, Font.PLAIN, 42), HEIGHT - 50);
		} finally {
			g.dispose();
		}
		return ret;
	}

	private static Path2D fir(double x, double ground, double height) {
		Path2D ret = new Path2D.Double();
		ret.moveTo(x - 22, ground);
		ret.lineTo(x, ground - height);
		ret.lineTo(x + 22, ground);
		ret.closePath();
		return ret;
	}

	private static void centered(Graphics2D g, String text, Font font, int y) {
		g.setFont(font);
		g.drawString(text, (WIDTH - g.getFontMetrics().stringWidth(text)) / 2, y);
	}

}
