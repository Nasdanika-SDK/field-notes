package org.nasdanika.sdk.fieldnotes.terminal.image;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * The loans of a year, as a chart and as a table in Markdown. The numbers are made up.
 */
public class LoansChart implements Picture {

	/** A kind of book, with the loans of each month. */
	record Kind(String name, Color color, int... loans) {

		int total() {
			return Arrays.stream(loans).sum();
		}

	}

	private static final String MONTHS = "JFMAMJJASOND";

	/** The parts of the colors are multiples of 51, which Sixel shows as they are (see {@link Sixels}). */
	static final List<Kind> KINDS = List.of(
			new Kind("Novels", new Color(0x3399FF), 42, 38, 45, 51, 48, 60, 82, 88, 57, 49, 52, 66),
			new Kind("Children", new Color(0xFF6633), 30, 33, 36, 40, 44, 58, 71, 64, 38, 36, 41, 47),
			new Kind("Science", new Color(0x009999), 21, 24, 30, 28, 33, 26, 18, 16, 35, 41, 34, 27));

	static final Color BACKGROUND = Color.BLACK;
	private static final Color GRID = new Color(0x333333);
	private static final Color QUIET = new Color(0x999999);
	private static final int TOP = 100;

	/** The same numbers for the text next to the chart. */
	static String table() {
		return KINDS.stream()
				.map(kind -> "| " + kind.name() + " | " + kind.total() + " | " + Arrays.stream(kind.loans()).max().getAsInt() + " |")
				.collect(Collectors.joining("\n", "| Books | Loans | Best month |\n|---|--:|--:|\n", ""));
	}

	@Override
	public BufferedImage draw(int width, int height) {
		BufferedImage ret = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = ret.createGraphics();
		try {
			g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
			g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
			g.setColor(BACKGROUND);
			g.fillRect(0, 0, width, height);

			float size = Math.clamp(height / 24f, 11f, 16f);
			Font title = new Font(Font.SANS_SERIF, Font.BOLD, 1).deriveFont(size * 1.25f);
			Font text = new Font(Font.SANS_SERIF, Font.PLAIN, 1).deriveFont(size);
			g.setFont(text);
			FontMetrics metrics = g.getFontMetrics();
			int line = metrics.getHeight();
			double left = metrics.stringWidth("100") + size;
			double right = width - metrics.stringWidth("Children") - 1.5 * size;
			double top = 3.2 * line;
			double bottom = height - 1.6 * line;

			g.setFont(title);
			g.setColor(Color.WHITE);
			g.drawString("Loans in each month of 2026", size / 2, 1.2f * line);
			g.setFont(text);
			g.setColor(QUIET);
			g.drawString("Made-up numbers", size / 2, 2.2f * line);

			for (int loans = 0; loans <= TOP; loans += 25) {
				double y = Math.round(y(loans, top, bottom)) + 0.5; // On a pixel and not between two
				g.setColor(GRID);
				g.setStroke(new BasicStroke(1));
				g.draw(new Line2D.Double(left, y, right, y));
				g.setColor(QUIET);
				String label = String.valueOf(loans);
				g.drawString(label, (float) (left - size / 2 - metrics.stringWidth(label)), (float) (y + size * 0.35));
			}
			for (int month = 0; month < 12; month++) {
				String label = MONTHS.substring(month, month + 1);
				g.drawString(label, (float) (x(month, left, right) - metrics.stringWidth(label) / 2.0), (float) (bottom + 1.2 * line));
			}
			for (Kind kind : KINDS) {
				draw(g, kind, left, right, top, bottom, size);
			}
		} finally {
			g.dispose();
		}
		return ret;
	}

	private static void draw(Graphics2D g, Kind kind, double left, double right, double top, double bottom, float size) {
		Path2D line = new Path2D.Double();
		for (int month = 0; month < 12; month++) {
			double x = x(month, left, right);
			double y = y(kind.loans()[month], top, bottom);
			if (month == 0) {
				line.moveTo(x, y);
			} else { // A curve that is level in every month, so it never goes above or below the numbers
				double middle = (x(month - 1, left, right) + x) / 2;
				line.curveTo(middle, y(kind.loans()[month - 1], top, bottom), middle, y, x, y);
			}
		}
		g.setColor(kind.color());
		g.setStroke(new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
		g.draw(line);

		double end = y(kind.loans()[11], top, bottom);
		g.setColor(BACKGROUND);
		g.fill(new Ellipse2D.Double(right - 6, end - 6, 12, 12));
		g.setColor(kind.color());
		g.fill(new Ellipse2D.Double(right - 4, end - 4, 8, 8));
		g.setColor(Color.WHITE);
		g.drawString(kind.name(), (float) (right + size * 0.8), (float) (end + size * 0.35));
	}

	private static double x(int month, double left, double right) {
		return left + (right - left) * month / 11;
	}

	private static double y(int loans, double top, double bottom) {
		return bottom - (bottom - top) * loans / TOP;
	}

}
