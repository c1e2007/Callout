package com.callout.editor;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.util.ArrayList;
import java.util.List;
import net.runelite.client.ui.FontManager;

/**
 * Draws annotations. Shared by the live editor overlay and the exported PNG so both look the same.
 */
public final class AnnotationPainter
{
	static final Color SHADOW = new Color(0, 0, 0, 200);
	static final Color PANEL_BG = new Color(20, 20, 20, 225);
	static final Color TEXT = Color.WHITE;
	static final Color ORANGE = new Color(255, 152, 31);
	static final int BADGE_RADIUS = 9;
	private static final int NOTE_WIDTH = 220;
	private static final int NOTE_MAX_LINES = 4;
	private static final int EXPORT_NOTE_MAX_LINES = 8;
	private static final int LIST_X = 6;
	private static final int LIST_Y = 24;
	private static final int LIST_MAX_W = 320;
	private static final int LIST_PAD = 6;
	private static final Stroke OUTLINE = new BasicStroke(2f);
	private static final Stroke THIN = new BasicStroke(1f);
	private static final Stroke ARROW = new BasicStroke(2.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
	private static final Stroke ARROW_SHADOW = new BasicStroke(4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);

	/**
	 * In game the RuneScape pixel fonts match the client. Exported images are drawn at a higher
	 * resolution, where smooth vector fonts stay sharp.
	 */
	public static final class Style
	{
		final Font badgeFont;
		final Font noteFont;
		final boolean smoothText;
		final int noteMaxLines;

		private Style(Font badgeFont, Font noteFont, boolean smoothText, int noteMaxLines)
		{
			this.badgeFont = badgeFont;
			this.noteFont = noteFont;
			this.smoothText = smoothText;
			this.noteMaxLines = noteMaxLines;
		}

		public static Style inGame()
		{
			return new Style(FontManager.getRunescapeBoldFont(), FontManager.getRunescapeSmallFont(), false, NOTE_MAX_LINES);
		}

		public static Style export()
		{
			return new Style(new Font(Font.SANS_SERIF, Font.BOLD, 11), new Font(Font.SANS_SERIF, Font.PLAIN, 12), true,
				EXPORT_NOTE_MAX_LINES);
		}
	}

	private AnnotationPainter()
	{
	}

	public static void prepare(Graphics2D g, Style style)
	{
		g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
		g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
			style.smoothText ? RenderingHints.VALUE_TEXT_ANTIALIAS_ON : RenderingHints.VALUE_TEXT_ANTIALIAS_OFF);
		g.setRenderingHint(RenderingHints.KEY_FRACTIONALMETRICS,
			style.smoothText ? RenderingHints.VALUE_FRACTIONALMETRICS_ON : RenderingHints.VALUE_FRACTIONALMETRICS_OFF);
		g.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
		g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
	}

	public static void paint(Graphics2D g, List<Annotation> annotations, int canvasWidth, int canvasHeight, int editingIndex,
		Style style)
	{
		for (Annotation a : annotations)
		{
			paintShape(g, a);
		}
		paintNoteList(g, annotations, canvasWidth, editingIndex, style);
		for (int i = 0; i < annotations.size(); i++)
		{
			Annotation a = annotations.get(i);
			if (a.type == Annotation.Type.NOTE)
			{
				continue;
			}
			Point c = a.badgeCenter();
			paintBadge(g, c, i + 1, a.color, style);
			if (i != editingIndex && !a.note.isEmpty())
			{
				paintNote(g, c, a.note, a.color, canvasWidth, canvasHeight, style);
			}
		}
	}

	/**
	 * Plain notes belong to nothing on screen, so they are listed together in the top-left corner.
	 * Each note's badge position is kept on the annotation so clicks can find it.
	 */
	static void paintNoteList(Graphics2D g, List<Annotation> annotations, int canvasWidth, int editingIndex, Style style)
	{
		List<Integer> notes = new ArrayList<>();
		for (int i = 0; i < annotations.size(); i++)
		{
			if (annotations.get(i).type == Annotation.Type.NOTE)
			{
				notes.add(i);
			}
		}
		if (notes.isEmpty())
		{
			return;
		}
		int w = Math.min(LIST_MAX_W, canvasWidth - LIST_X * 2);
		int textX = LIST_X + LIST_PAD + BADGE_RADIUS * 2 + 6;
		int textW = w - (textX - LIST_X) - LIST_PAD;
		g.setFont(style.noteFont);
		FontMetrics fm = g.getFontMetrics();
		int lineH = fm.getHeight();
		int rowMin = BADGE_RADIUS * 2 + 2;

		List<List<String>> wrapped = new ArrayList<>();
		int h = LIST_PAD + lineH + 2;
		for (int i : notes)
		{
			Annotation a = annotations.get(i);
			String text = i == editingIndex ? "(typing...)" : a.note;
			List<String> lines = wrap(text, fm, textW, style.noteMaxLines);
			wrapped.add(lines);
			h += Math.max(rowMin, lines.size() * lineH) + 4;
		}
		h += LIST_PAD - 4;

		g.setColor(PANEL_BG);
		g.fillRoundRect(LIST_X, LIST_Y, w, h, 6, 6);
		g.setStroke(THIN);
		g.setColor(ORANGE);
		g.drawRoundRect(LIST_X, LIST_Y, w, h, 6, 6);
		int y = LIST_Y + LIST_PAD;
		shadowed(g, "Notes", LIST_X + LIST_PAD, y + fm.getAscent(), ORANGE);
		y += lineH + 2;

		for (int n = 0; n < notes.size(); n++)
		{
			Annotation a = annotations.get(notes.get(n));
			List<String> lines = wrapped.get(n);
			int rowH = Math.max(rowMin, lines.size() * lineH);
			a.listBadge = new Point(LIST_X + LIST_PAD + BADGE_RADIUS, y + BADGE_RADIUS + 1);
			paintBadge(g, a.listBadge, notes.get(n) + 1, a.color, style);
			g.setFont(style.noteFont);
			int ty = y + Math.max(0, (rowMin - lines.size() * lineH) / 2) + fm.getAscent();
			for (String line : lines)
			{
				shadowed(g, line, textX, ty, TEXT);
				ty += lineH;
			}
			y += rowH + 4;
		}
	}

	static void paintShape(Graphics2D g, Annotation a)
	{
		switch (a.type)
		{
			case TARGET:
				outline(g, a.target.shape, a.color, OUTLINE, 40);
				break;
			case ARROW:
				if (a.target != null)
				{
					outline(g, a.target.shape, a.color, THIN, 25);
				}
				arrow(g, a.from, a.to, a.color);
				break;
			case POINT:
				g.setStroke(OUTLINE);
				g.setColor(SHADOW);
				g.drawOval(a.from.x - 13, a.from.y - 13, 27, 27);
				g.setColor(a.color);
				g.drawOval(a.from.x - 14, a.from.y - 14, 28, 28);
				break;
			default:
				break;
		}
	}

	static void outline(Graphics2D g, Shape shape, Color color, Stroke stroke, int fillAlpha)
	{
		g.setColor(new Color(color.getRed(), color.getGreen(), color.getBlue(), fillAlpha));
		g.fill(shape);
		g.setStroke(stroke);
		g.setColor(color);
		g.draw(shape);
	}

	static void arrow(Graphics2D g, Point from, Point to, Color color)
	{
		double angle = Math.atan2(to.y - from.y, to.x - from.x);
		Polygon head = arrowHead(to, angle);

		g.setStroke(ARROW_SHADOW);
		g.setColor(SHADOW);
		g.drawLine(from.x + 1, from.y + 1, to.x + 1, to.y + 1);
		Polygon shadowHead = new Polygon(head.xpoints.clone(), head.ypoints.clone(), head.npoints);
		shadowHead.translate(1, 1);
		g.fill(shadowHead);

		g.setStroke(ARROW);
		g.setColor(color);
		int backX = (int) Math.round(to.x - Math.cos(angle) * 8);
		int backY = (int) Math.round(to.y - Math.sin(angle) * 8);
		g.drawLine(from.x, from.y, backX, backY);
		g.fill(head);
	}

	private static Polygon arrowHead(Point tip, double angle)
	{
		int len = 13;
		double spread = Math.toRadians(26);
		Polygon p = new Polygon();
		p.addPoint(tip.x, tip.y);
		p.addPoint((int) Math.round(tip.x - len * Math.cos(angle - spread)), (int) Math.round(tip.y - len * Math.sin(angle - spread)));
		p.addPoint((int) Math.round(tip.x - len * Math.cos(angle + spread)), (int) Math.round(tip.y - len * Math.sin(angle + spread)));
		return p;
	}

	static void paintBadge(Graphics2D g, Point c, int number, Color color, Style style)
	{
		int r = BADGE_RADIUS;
		g.setColor(SHADOW);
		g.fillOval(c.x - r + 1, c.y - r + 1, r * 2, r * 2);
		g.setColor(color);
		g.fillOval(c.x - r, c.y - r, r * 2, r * 2);
		g.setStroke(new BasicStroke(1.5f));
		g.setColor(Color.BLACK);
		g.drawOval(c.x - r, c.y - r, r * 2, r * 2);

		g.setFont(style.badgeFont);
		FontMetrics fm = g.getFontMetrics();
		String s = Integer.toString(number);
		float tx = c.x - fm.stringWidth(s) / 2f;
		float ty = c.y + (fm.getAscent() - fm.getDescent()) / 2f;
		g.setColor(Color.BLACK);
		g.drawString(s, tx, ty);
	}

	static void paintNote(Graphics2D g, Point badge, String note, Color color, int canvasWidth, int canvasHeight,
		Style style)
	{
		g.setFont(style.noteFont);
		FontMetrics fm = g.getFontMetrics();
		List<String> lines = wrap(note, fm, NOTE_WIDTH, style.noteMaxLines);
		int lineH = fm.getHeight();
		int w = 0;
		for (String line : lines)
		{
			w = Math.max(w, fm.stringWidth(line));
		}
		w += 10;
		int h = lines.size() * lineH + 6;

		int x = badge.x + BADGE_RADIUS + 4;
		int y = badge.y - h / 2;
		if (x + w > canvasWidth - 2)
		{
			x = badge.x - BADGE_RADIUS - 4 - w;
		}
		x = clamp(x, 2, canvasWidth - w - 2);
		y = clamp(y, 2, canvasHeight - h - 2);

		Composite old = g.getComposite();
		g.setComposite(AlphaComposite.SrcOver);
		g.setColor(PANEL_BG);
		g.fillRoundRect(x, y, w, h, 6, 6);
		g.setStroke(THIN);
		g.setColor(color);
		g.drawRoundRect(x, y, w, h, 6, 6);
		g.setComposite(old);

		int ty = y + 3 + fm.getAscent();
		for (String line : lines)
		{
			shadowed(g, line, x + 5, ty, TEXT);
			ty += lineH;
		}
	}

	static void shadowed(Graphics2D g, String text, int x, int y, Color color)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, y + 1);
		g.setColor(color);
		g.drawString(text, x, y);
	}

	static List<String> wrap(String text, FontMetrics fm, int maxWidth, int maxLines)
	{
		List<String> lines = new ArrayList<>();
		StringBuilder line = new StringBuilder();
		for (String word : text.split(" "))
		{
			String candidate = line.length() == 0 ? word : line + " " + word;
			if (fm.stringWidth(candidate) <= maxWidth || line.length() == 0)
			{
				line.setLength(0);
				line.append(candidate);
				while (fm.stringWidth(line.toString()) > maxWidth && line.length() > 1)
				{
					int cut = line.length() - 1;
					while (cut > 1 && fm.stringWidth(line.substring(0, cut)) > maxWidth)
					{
						cut--;
					}
					lines.add(line.substring(0, cut));
					line.delete(0, cut);
				}
			}
			else
			{
				lines.add(line.toString());
				line.setLength(0);
				line.append(word);
			}
		}
		if (line.length() > 0)
		{
			lines.add(line.toString());
		}
		if (lines.size() > maxLines)
		{
			List<String> cut = new ArrayList<>(lines.subList(0, maxLines));
			String last = cut.get(maxLines - 1);
			cut.set(maxLines - 1, (last.length() > 3 ? last.substring(0, last.length() - 3) : last) + "...");
			return cut;
		}
		return lines;
	}

	static int clamp(int v, int min, int max)
	{
		return Math.max(min, Math.min(max, v));
	}
}
