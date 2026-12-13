package com.callout.unbuilt;

import com.callout.capture.SnapshotCollector;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseEvent;
import net.runelite.api.Client;
import net.runelite.client.input.MouseAdapter;
import net.runelite.client.ui.FontManager;
import net.runelite.client.ui.overlay.Overlay;
import net.runelite.client.ui.overlay.OverlayLayer;
import net.runelite.client.ui.overlay.OverlayPosition;

/**
 * The small box above the chat box that offers a one-click report after a click got "Nothing
 * interesting happens". Clicks inside the box are kept from the game.
 */
public final class UnbuiltPrompt extends Overlay
{
	public interface Listener
	{
		void report(UnbuiltClick click, String message, int messageTick);

		void never(UnbuiltClick click);
	}

	private static final long SHOW_MS = 20_000;
	private static final int FIXED_CHAT_W = 519;
	private static final int FIXED_CHAT_H = 165;
	private static final int PAD = 5;
	private static final int LINE_H = 15;
	private static final int BUTTON_H = 20;
	private static final int BUTTON_W = 96;
	private static final int BUTTON_GAP = 6;
	private static final int BOX_H = PAD + LINE_H * 2 + 3 + BUTTON_H + PAD;
	private static final Color ORANGE = new Color(255, 152, 31);
	private static final Color YELLOW = new Color(255, 255, 0);
	private static final Color BOX_BG = new Color(30, 27, 22);
	private static final Color BUTTON_BG = new Color(60, 52, 41);
	private static final Color BUTTON_BG_HOVER = new Color(85, 72, 52);

	private final Client client;
	private final Listener listener;

	private UnbuiltClick click;
	private String message;
	private int messageTick;
	private long shownAt;
	private Rectangle box;
	private Rectangle reportButton;
	private Rectangle laterButton;
	private Rectangle neverButton;
	private Point mouse;

	private final MouseAdapter mouseAdapter = new MouseAdapter()
	{
		@Override
		public MouseEvent mousePressed(MouseEvent e)
		{
			if (pressed(e.getPoint()))
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseReleased(MouseEvent e)
		{
			if (inside(e.getPoint()))
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseClicked(MouseEvent e)
		{
			if (inside(e.getPoint()))
			{
				e.consume();
			}
			return e;
		}

		@Override
		public MouseEvent mouseMoved(MouseEvent e)
		{
			moved(e.getPoint());
			return e;
		}
	};

	public UnbuiltPrompt(Client client, Listener listener)
	{
		this.client = client;
		this.listener = listener;
		setPosition(OverlayPosition.DYNAMIC);
		setLayer(OverlayLayer.ALWAYS_ON_TOP);
		setPriority(Overlay.PRIORITY_HIGH);
		setMovable(false);
		setSnappable(false);
		setResettable(false);
	}

	public MouseAdapter mouseAdapter()
	{
		return mouseAdapter;
	}

	public synchronized void show(UnbuiltClick click, String message, int messageTick)
	{
		this.click = click;
		this.message = message;
		this.messageTick = messageTick;
		this.shownAt = System.currentTimeMillis();
	}

	public synchronized void hide()
	{
		click = null;
		box = null;
	}

	private synchronized boolean visible()
	{
		if (click != null && System.currentTimeMillis() - shownAt > SHOW_MS)
		{
			hide();
		}
		return click != null && box != null;
	}

	private synchronized boolean inside(Point p)
	{
		return visible() && box.contains(p);
	}

	private synchronized void moved(Point p)
	{
		mouse = p;
	}

	private boolean pressed(Point p)
	{
		UnbuiltClick c;
		String msg;
		int tick;
		boolean report;
		synchronized (this)
		{
			if (!inside(p))
			{
				return false;
			}
			c = click;
			msg = message;
			tick = messageTick;
			report = reportButton.contains(p);
			boolean later = laterButton.contains(p);
			boolean never = neverButton.contains(p);
			if (!report && !later && !never)
			{
				return true;
			}
			hide();
			if (later)
			{
				return true;
			}
			if (!report)
			{
				listener.never(c);
				return true;
			}
		}
		listener.report(c, msg, tick);
		return true;
	}

	@Override
	public synchronized Dimension render(Graphics2D g)
	{
		if (click == null || System.currentTimeMillis() - shownAt > SHOW_MS)
		{
			hide();
			return null;
		}
		layout(SnapshotCollector.chatbox(client), client.getCanvasWidth(), client.getCanvasHeight());

		g.setColor(BOX_BG);
		g.fillRect(box.x, box.y, box.width, box.height);
		g.setStroke(new BasicStroke(1f));
		g.setColor(ORANGE);
		g.drawRect(box.x, box.y, box.width - 1, box.height - 1);

		g.setFont(FontManager.getRunescapeSmallFont());
		FontMetrics fm = g.getFontMetrics();
		int x = box.x + PAD + 2;
		int y = box.y + PAD + fm.getAscent();
		shadowed(g, fit(fm, "Callout: this looks unbuilt. Report it?", box.width - PAD * 2), x, y, ORANGE);
		shadowed(g, fit(fm, click.action() + "  (" + click.details() + ")", box.width - PAD * 2), x, y + LINE_H, Color.WHITE);

		button(g, fm, reportButton, "Report it");
		button(g, fm, laterButton, "Not now");
		button(g, fm, neverButton, "Never for this");
		return null;
	}

	private void layout(Rectangle chatbox, int canvasW, int canvasH)
	{
		int x;
		int w;
		int chatTop;
		if (chatbox != null && chatbox.width > 0 && chatbox.y > BOX_H)
		{
			x = chatbox.x;
			w = chatbox.width;
			chatTop = chatbox.y;
		}
		else
		{
			x = 0;
			w = Math.min(FIXED_CHAT_W, canvasW);
			chatTop = Math.max(BOX_H + 2, canvasH - FIXED_CHAT_H);
		}
		box = new Rectangle(x, chatTop - BOX_H - 2, w, BOX_H);
		int by = box.y + PAD + LINE_H * 2 + 3;
		int bx = box.x + PAD;
		reportButton = new Rectangle(bx, by, BUTTON_W, BUTTON_H);
		laterButton = new Rectangle(bx + BUTTON_W + BUTTON_GAP, by, BUTTON_W, BUTTON_H);
		neverButton = new Rectangle(bx + (BUTTON_W + BUTTON_GAP) * 2, by, BUTTON_W, BUTTON_H);
	}

	private void button(Graphics2D g, FontMetrics fm, Rectangle r, String text)
	{
		boolean hover = mouse != null && r.contains(mouse);
		g.setColor(hover ? BUTTON_BG_HOVER : BUTTON_BG);
		g.fillRect(r.x, r.y, r.width, r.height);
		g.setColor(Color.BLACK);
		g.drawRect(r.x, r.y, r.width, r.height);
		int tx = r.x + (r.width - fm.stringWidth(text)) / 2;
		int ty = r.y + (r.height + fm.getAscent() - fm.getDescent()) / 2;
		shadowed(g, text, tx, ty, hover ? YELLOW : ORANGE);
	}

	private static String fit(FontMetrics fm, String text, int width)
	{
		String shown = text;
		while (fm.stringWidth(shown) > width && shown.length() > 2)
		{
			shown = shown.substring(0, shown.length() - 1);
		}
		return shown;
	}

	private static void shadowed(Graphics2D g, String text, int x, int y, Color color)
	{
		g.setColor(Color.BLACK);
		g.drawString(text, x + 1, y + 1);
		g.setColor(color);
		g.drawString(text, x, y);
	}
}
