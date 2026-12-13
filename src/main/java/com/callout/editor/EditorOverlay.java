package com.callout.editor;

import com.callout.capture.CaptureSnapshot;
import com.callout.capture.Target;
import com.callout.report.Categories;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.RenderingHints;
import java.util.List;
import javax.inject.Inject;
import net.runelite.client.ui.ColorScheme;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * Draws the frozen frame and the editor on top of the whole game canvas while a report is open.
 */
public final class EditorOverlay extends Overlay
{
	private static final Color ORANGE = new Color(255, 152, 31);
	private static final Color YELLOW = new Color(255, 255, 0);
	private static final Color HOVER = new Color(255, 255, 0);
	private static final Color BUTTON_BG = new Color(60, 52, 41, 235);
	private static final Color BUTTON_BG_HOVER = new Color(85, 72, 52, 235);
	private static final Color SELECTED_BG = new Color(130, 80, 10, 240);
	private static final Color FIELD_BG = new Color(10, 10, 10, 235);
	private static final Color EDGE = new Color(255, 152, 31, 200);
	private static final Color TOOLBAR_BG = new Color(30, 27, 22);

	private final EditorController controller;
	private final AnnotationPainter.Style style = AnnotationPainter.Style.inGame();

	@Inject
	public EditorOverlay(EditorController controller)
	{
		this.controller = controller;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ALWAYS_ON_TOP);
		setPriority(Overlay.PRIORITY_HIGHEST);
		setMovable(false);
		setSnappable(false);
		setResettable(false);
	}

	@Override
	public Dimension render(Graphics2D g)
	{
		synchronized (controller)
		{
			if (controller.state() == EditorController.State.IDLE)
			{
				return null;
			}
			CaptureSnapshot s = controller.snapshot();
			int w = s.canvasWidth;
			int h = s.canvasHeight;
			AnnotationPainter.prepare(g, style);

			if (s.frame.getWidth() != w || s.frame.getHeight() != h)
			{
				g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
			}
			g.drawImage(s.frame, 0, 0, w, h, null);
			g.setStroke(new BasicStroke(3f));
			g.setColor(EDGE);
			g.drawRect(1, 1, w - 3, h - 3);

			EditorController.State state = controller.state();
			if (state != EditorController.State.SEND_PANEL)
			{
				renderHover(g, state);
			}

			AnnotationPainter.paint(g, controller.annotations(), w, h,
				state == EditorController.State.NOTE ? controller.noteIndex() : -1, style);

			if (controller.isDragging() && controller.dragFrom() != null && controller.dragTo() != null)
			{
				AnnotationPainter.arrow(g, controller.dragFrom(), controller.dragTo(), HOVER);
			}

			if (state == EditorController.State.NOTE)
			{
				renderNoteEditor(g, w, h);
			}

			if (state == EditorController.State.SEND_PANEL)
			{
				renderSendPanel(g, w, h);
			}
			else
			{
				if (state == EditorController.State.EDITING && !controller.isDragging())
				{
					renderTooltip(g, w, h);
				}
				renderToolbar(g, state);
			}
			return new Dimension(w, h);
		}
	}

	private void renderHover(Graphics2D g, EditorController.State state)
	{
		if (state != EditorController.State.EDITING)
		{
			return;
		}
		Target t = controller.hovered();
		if (t != null)
		{
			Color c = t.kind == Target.Kind.WIDGET ? new Color(0, 255, 255) : HOVER;
			g.setStroke(new BasicStroke(1.5f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{5f, 3f}, 0f));
			g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 30));
			g.fill(t.shape);
			g.setColor(c);
			g.draw(t.shape);
		}
	}

	private void renderTooltip(Graphics2D g, int w, int h)
	{
		Target t = controller.hovered();
		Point m = controller.mouse();
		if (t == null || m == null || controller.layout().toolbar.contains(m))
		{
			return;
		}
		String text = t.label;
		if (controller.hoverCount() > 1 && controller.tool() != EditorController.Tool.TILE)
		{
			text += "   (" + (controller.hoverIndex() + 1) + "/" + controller.hoverCount() + ", scroll to cycle)";
		}
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		int tw = fm.stringWidth(text) + 10;
		int th = fm.getHeight() + 6;
		int x = AnnotationPainter.clamp(m.x + 14, 2, w - tw - 2);
		int y = AnnotationPainter.clamp(m.y + 18, 2, h - th - 2);
		panel(g, new Rectangle(x, y, tw, th), ColorScheme.BORDER_COLOR);
		AnnotationPainter.shadowed(g, text, x + 5, y + 3 + fm.getAscent(), YELLOW);
	}

	private void renderNoteEditor(Graphics2D g, int w, int h)
	{
		List<Annotation> list = controller.annotations();
		int idx = controller.noteIndex();
		if (idx < 0 || idx >= list.size())
		{
			return;
		}
		Annotation a = list.get(idx);
		Point badge = a.badgeCenter();
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();

		String header = (a.type == Annotation.Type.NOTE ? "Note " : "Note for mark ") + (idx + 1)
			+ "  (click anywhere when done)";
		String body = controller.noteText() + (caretOn() ? "|" : " ");
		List<String> lines = AnnotationPainter.wrap(body, fm, 260, 6);
		int bw = Math.max(fm.stringWidth(header), 120);
		for (String line : lines)
		{
			bw = Math.max(bw, fm.stringWidth(line));
		}
		bw += 12;
		int lineH = fm.getHeight();
		int bh = lineH * (lines.size() + 1) + 10;
		int x = badge.x + AnnotationPainter.BADGE_RADIUS + 6;
		if (x + bw > w - 2)
		{
			x = badge.x - AnnotationPainter.BADGE_RADIUS - 6 - bw;
		}
		x = AnnotationPainter.clamp(x, 2, w - bw - 2);
		int y = AnnotationPainter.clamp(badge.y - bh / 2, 2, h - bh - 2);

		panel(g, new Rectangle(x, y, bw, bh), a.color);
		int ty = y + 4 + fm.getAscent();
		AnnotationPainter.shadowed(g, header, x + 6, ty, ORANGE);
		for (String line : lines)
		{
			ty += lineH;
			AnnotationPainter.shadowed(g, line, x + 6, ty, Color.WHITE);
		}
	}

	/**
	 * A solid box above the chat box: one line saying what a click does now, then the tool and
	 * action buttons. Clicks inside it never reach the game frame behind it.
	 */
	private void renderToolbar(Graphics2D g, EditorController.State state)
	{
		EditorLayout l = controller.layout();
		Rectangle bar = l.toolbar;
		g.setColor(TOOLBAR_BG);
		g.fillRect(bar.x, bar.y, bar.width, bar.height);
		g.setStroke(new BasicStroke(1f));
		g.setColor(ORANGE);
		g.drawRect(bar.x, bar.y, bar.width - 1, bar.height - 1);

		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		String flash = controller.message();
		String hint;
		if (flash != null)
		{
			hint = flash;
		}
		else if (state == EditorController.State.NOTE)
		{
			hint = "Type your note, then click anywhere to save it";
		}
		else
		{
			switch (controller.tool())
			{
				case ARROW:
					hint = "Arrow: drag from one spot to another";
					break;
				case TILE:
					hint = "Tile: click a tile to mark it";
					break;
				default:
					hint = "Mark: click anything to tag it, scroll to cycle what's under the cursor";
					break;
			}
		}
		drawCentered(g, hint, bar, l.hintY + fm.getAscent(), flash != null ? YELLOW : Color.WHITE);

		Point m = controller.mouse();
		EditorController.Tool tool = controller.tool();
		for (int i = 0; i < l.toolButtons.length; i++)
		{
			button(g, l.toolButtons[i], EditorLayout.TOOL_LABELS[i], m, tool.ordinal() == i);
		}
		button(g, l.noteButton, "Note", m, false);
		button(g, l.undoButton, "Undo", m, false);
		button(g, l.discardButton, "Discard", m, false);
		button(g, l.sendButton, "Send", m, false);
	}

	private void renderSendPanel(Graphics2D g, int w, int h)
	{
		EditorLayout l = controller.layout();
		Point m = controller.mouse();
		g.setColor(new Color(0, 0, 0, 90));
		g.fillRect(0, 0, w, h);
		panel(g, l.panel, ORANGE);

		g.setFont(FontManager.getRunescapeBoldFont());
		FontMetrics bold = g.getFontMetrics();
		drawCentered(g, "Send report", l.panel, l.panel.y + 4 + bold.getAscent(), ORANGE);

		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		int labelX = l.panel.x + 10;

		AnnotationPainter.shadowed(g, "Title:", labelX, l.titleField.y + 4 + fm.getAscent(), ORANGE);
		g.setColor(FIELD_BG);
		g.fill(l.titleField);
		g.setColor(ColorScheme.MEDIUM_GRAY_COLOR);
		g.setStroke(new BasicStroke(1f));
		g.draw(l.titleField);
		String title = controller.title();
		String shown = title.isEmpty() && !caretOn() ? "Short title (optional)" : title + (caretOn() ? "|" : "");
		while (fm.stringWidth(shown) > l.titleField.width - 10 && shown.length() > 1)
		{
			shown = shown.substring(1);
		}
		AnnotationPainter.shadowed(g, shown, l.titleField.x + 5, l.titleField.y + 4 + fm.getAscent(),
			title.isEmpty() ? ColorScheme.LIGHT_GRAY_COLOR : Color.WHITE);

		AnnotationPainter.shadowed(g, "Priority:", labelX, l.priorityLabelY + 3 + fm.getAscent(), ORANGE);
		for (int i = 0; i < l.priorityButtons.length; i++)
		{
			button(g, l.priorityButtons[i], EditorLayout.PRIORITIES[i], m, controller.priority() == i);
		}

		AnnotationPainter.shadowed(g, "Category:", labelX, l.categoryLabelY + fm.getAscent(), ORANGE);
		List<String> categories = controller.categories();
		for (int i = 0; i < l.categoryButtons.length; i++)
		{
			button(g, l.categoryButtons[i], categories.get(i), m, controller.categoryIndex() == i);
		}

		int count = controller.annotations().size();
		String info = count + (count == 1 ? " mark" : " marks") + "  ->  "
			+ Categories.folderName(categories.get(controller.categoryIndex())) + "/";
		drawCentered(g, info, l.panel, l.infoY + fm.getAscent(), ColorScheme.LIGHT_GRAY_COLOR);

		button(g, l.panelSend, "Send", m, false);
		button(g, l.panelBack, "Back", m, false);
	}

	private static void panel(Graphics2D g, Rectangle r, Color border)
	{
		g.setColor(AnnotationPainter.PANEL_BG);
		g.fillRoundRect(r.x, r.y, r.width, r.height, 6, 6);
		g.setStroke(new BasicStroke(1f));
		g.setColor(border);
		g.drawRoundRect(r.x, r.y, r.width, r.height, 6, 6);
	}

	private static void button(Graphics2D g, Rectangle r, String text, Point mouse, boolean selected)
	{
		boolean hover = mouse != null && r.contains(mouse);
		g.setColor(selected ? SELECTED_BG : hover ? BUTTON_BG_HOVER : BUTTON_BG);
		g.fillRect(r.x, r.y, r.width, r.height);
		g.setStroke(new BasicStroke(1f));
		g.setColor(selected ? ORANGE : Color.BLACK);
		g.drawRect(r.x, r.y, r.width, r.height);
		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		String shown = text;
		while (fm.stringWidth(shown) > r.width - 4 && shown.length() > 2)
		{
			shown = shown.substring(0, shown.length() - 1);
		}
		int tx = r.x + (r.width - fm.stringWidth(shown)) / 2;
		int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
		AnnotationPainter.shadowed(g, shown, tx, ty, selected || hover ? YELLOW : ORANGE);
	}

	private static void drawCentered(Graphics2D g, String text, Rectangle area, int baseline, Color color)
	{
		FontMetrics fm = g.getFontMetrics();
		String shown = text;
		while (fm.stringWidth(shown) > area.width - 8 && shown.length() > 2)
		{
			shown = shown.substring(0, shown.length() - 1);
		}
		AnnotationPainter.shadowed(g, shown, area.x + (area.width - fm.stringWidth(shown)) / 2, baseline, color);
	}

	private static boolean caretOn()
	{
		return (System.currentTimeMillis() / 500) % 2 == 0;
	}
}
