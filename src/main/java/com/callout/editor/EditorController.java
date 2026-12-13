package com.callout.editor;

import com.callout.capture.CaptureSnapshot;
import com.callout.capture.Target;
import com.callout.report.Categories;
import com.callout.report.ReportRequest;
import java.awt.Point;
import java.awt.Toolkit;
import java.awt.datatransfer.DataFlavor;
import java.awt.event.KeyEvent;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * State of the markup editor. Input arrives on the AWT thread and rendering happens on the
 * client thread, so every access goes through this object's monitor.
 */
public final class EditorController
{
	enum State
	{
		IDLE,
		EDITING,
		NOTE,
		SEND_PANEL
	}

	public interface Listener
	{
		void send(ReportRequest request);

		void discarded();
	}

	private static final int DRAG_THRESHOLD = 6;
	private static final int MAX_NOTE = 300;
	private static final int MAX_TITLE = 80;
	private static final long DISCARD_CONFIRM_MS = 3000;
	private static final long MESSAGE_MS = 3000;

	private final Listener listener;

	private State state = State.IDLE;
	private CaptureSnapshot snapshot;
	private EditorLayout layout;
	private List<String> categories = Collections.emptyList();
	private final List<Annotation> annotations = new ArrayList<>();
	private int colorCounter;

	private Point mouse = new Point(-1, -1);
	private List<Target> hover = Collections.emptyList();
	private int hoverIndex;

	private Point pressPoint;
	private Point dragPoint;
	private boolean dragging;
	private int pressedBadge = -1;

	private int noteIndex = -1;
	private final StringBuilder noteBuffer = new StringBuilder();
	private final StringBuilder title = new StringBuilder();
	private int priority = 1;
	private int categoryIndex;

	private long discardArmedAt;
	private String message;
	private long messageAt;

	public EditorController(Listener listener)
	{
		this.listener = listener;
	}

	public synchronized void begin(CaptureSnapshot snapshot, List<String> categories, String lastCategory)
	{
		this.snapshot = snapshot;
		this.categories = new ArrayList<>(categories);
		this.layout = new EditorLayout(snapshot.canvasWidth, snapshot.canvasHeight, categories.size());
		annotations.clear();
		colorCounter = 0;
		hover = Collections.emptyList();
		hoverIndex = 0;
		pressPoint = null;
		dragPoint = null;
		dragging = false;
		pressedBadge = -1;
		noteIndex = -1;
		noteBuffer.setLength(0);
		title.setLength(0);
		priority = 1;
		int last = lastCategory == null ? -1 : this.categories.indexOf(lastCategory);
		categoryIndex = last >= 0 ? last : Math.max(0, this.categories.indexOf(Categories.FALLBACK));
		discardArmedAt = 0;
		message = null;
		state = State.EDITING;
	}

	public synchronized boolean isActive()
	{
		return state != State.IDLE;
	}

	public synchronized void cancel()
	{
		reset();
	}

	// ---- reads used by the overlay (caller holds the monitor) ----

	State state()
	{
		return state;
	}

	CaptureSnapshot snapshot()
	{
		return snapshot;
	}

	EditorLayout layout()
	{
		return layout;
	}

	List<Annotation> annotations()
	{
		return annotations;
	}

	List<String> categories()
	{
		return categories;
	}

	Point mouse()
	{
		return mouse;
	}

	Target hovered()
	{
		return hover.isEmpty() ? null : hover.get(Math.min(hoverIndex, hover.size() - 1));
	}

	int hoverIndex()
	{
		return hoverIndex;
	}

	int hoverCount()
	{
		return hover.size();
	}

	boolean isDragging()
	{
		return dragging;
	}

	Point dragFrom()
	{
		if (pressedBadge >= 0 && pressedBadge < annotations.size())
		{
			return annotations.get(pressedBadge).badgeCenter();
		}
		return pressPoint;
	}

	Point dragTo()
	{
		return dragPoint;
	}

	int noteIndex()
	{
		return noteIndex;
	}

	String noteText()
	{
		return noteBuffer.toString();
	}

	String title()
	{
		return title.toString();
	}

	int priority()
	{
		return priority;
	}

	int categoryIndex()
	{
		return categoryIndex;
	}

	String message()
	{
		if (message != null && System.currentTimeMillis() - messageAt < MESSAGE_MS)
		{
			return message;
		}
		return null;
	}

	// ---- mouse ----

	synchronized void mouseMoved(Point p)
	{
		if (state == State.IDLE)
		{
			return;
		}
		mouse = p;
		if (state == State.EDITING || state == State.NOTE)
		{
			List<Target> now = snapshot.targetsAt(p);
			if (!sameTargets(now, hover))
			{
				hover = now;
				hoverIndex = 0;
			}
		}
	}

	synchronized void mouseWheel(int rotation)
	{
		if (state == State.EDITING && hover.size() > 1 && rotation != 0)
		{
			hoverIndex = Math.floorMod(hoverIndex + (rotation > 0 ? 1 : -1), hover.size());
		}
	}

	synchronized void mousePressed(Point p, boolean rightButton)
	{
		if (state == State.IDLE)
		{
			return;
		}
		mouseMoved(p);
		if (state == State.SEND_PANEL)
		{
			if (!rightButton)
			{
				sendPanelClick(p);
			}
			return;
		}
		if (state == State.NOTE)
		{
			commitNote();
		}

		if (!rightButton)
		{
			if (layout.sendButton.contains(p))
			{
				openSendPanel();
				return;
			}
			if (layout.undoButton.contains(p))
			{
				undo();
				return;
			}
			if (layout.discardButton.contains(p))
			{
				escapeInEditor();
				return;
			}
		}

		int badge = badgeAt(p);
		if (rightButton)
		{
			if (badge >= 0)
			{
				annotations.remove(badge);
				flash("Removed mark " + (badge + 1));
			}
			return;
		}

		pressPoint = p;
		dragPoint = p;
		dragging = false;
		pressedBadge = badge;
	}

	synchronized void mouseDragged(Point p)
	{
		if (state == State.IDLE)
		{
			return;
		}
		mouseMoved(p);
		if (pressPoint == null)
		{
			return;
		}
		dragPoint = p;
		if (!dragging && pressPoint.distance(p) > DRAG_THRESHOLD)
		{
			dragging = true;
		}
	}

	synchronized void mouseReleased(Point p, boolean shift)
	{
		if (state != State.EDITING || pressPoint == null)
		{
			return;
		}
		mouseMoved(p);
		try
		{
			if (dragging)
			{
				Point from = dragFrom();
				Target end = shift ? snapshot.tileAt(p) : firstOrNull(snapshot.targetsAt(p));
				annotations.add(Annotation.arrow(new Point(from), new Point(p), end, colorCounter++));
				startNote(annotations.size() - 1);
				return;
			}

			if (pressedBadge >= 0)
			{
				startNote(pressedBadge);
				return;
			}

			Target t = shift ? snapshot.tileAt(p) : hovered();
			if (t == null)
			{
				annotations.add(Annotation.point(new Point(p), colorCounter++));
				startNote(annotations.size() - 1);
				return;
			}
			for (int i = 0; i < annotations.size(); i++)
			{
				Annotation a = annotations.get(i);
				if (a.type == Annotation.Type.TARGET && a.target == t)
				{
					startNote(i);
					return;
				}
			}
			annotations.add(Annotation.target(t, colorCounter++));
			startNote(annotations.size() - 1);
		}
		finally
		{
			pressPoint = null;
			dragPoint = null;
			dragging = false;
			pressedBadge = -1;
		}
	}

	// ---- keyboard ----

	synchronized boolean keyPressed(KeyEvent e)
	{
		if (state == State.IDLE)
		{
			return false;
		}
		int code = e.getKeyCode();
		boolean ctrl = e.isControlDown() || e.isMetaDown();

		switch (state)
		{
			case NOTE:
				if (code == KeyEvent.VK_ENTER || code == KeyEvent.VK_ESCAPE)
				{
					commitNote();
				}
				else if (code == KeyEvent.VK_BACK_SPACE)
				{
					backspace(noteBuffer);
				}
				else if (ctrl && code == KeyEvent.VK_V)
				{
					paste(noteBuffer, MAX_NOTE);
				}
				break;
			case SEND_PANEL:
				if (code == KeyEvent.VK_ENTER)
				{
					send();
				}
				else if (code == KeyEvent.VK_ESCAPE)
				{
					state = State.EDITING;
				}
				else if (code == KeyEvent.VK_BACK_SPACE)
				{
					backspace(title);
				}
				else if (ctrl && code == KeyEvent.VK_V)
				{
					paste(title, MAX_TITLE);
				}
				else if (code == KeyEvent.VK_LEFT)
				{
					moveCategory(-1);
				}
				else if (code == KeyEvent.VK_RIGHT)
				{
					moveCategory(1);
				}
				else if (code == KeyEvent.VK_UP)
				{
					moveCategory(-layout.categoryColumns);
				}
				else if (code == KeyEvent.VK_DOWN)
				{
					moveCategory(layout.categoryColumns);
				}
				break;
			case EDITING:
				if (code == KeyEvent.VK_ENTER)
				{
					openSendPanel();
				}
				else if (code == KeyEvent.VK_ESCAPE)
				{
					escapeInEditor();
				}
				else if ((ctrl && code == KeyEvent.VK_Z) || code == KeyEvent.VK_BACK_SPACE)
				{
					undo();
				}
				break;
			default:
				break;
		}
		return true;
	}

	synchronized boolean keyTyped(char c, boolean ctrlOrAlt)
	{
		if (state == State.IDLE)
		{
			return false;
		}
		if (c < 32 || c == 127 || ctrlOrAlt)
		{
			return true;
		}
		if (state == State.NOTE && noteBuffer.length() < MAX_NOTE)
		{
			noteBuffer.append(c);
		}
		else if (state == State.SEND_PANEL && title.length() < MAX_TITLE)
		{
			title.append(c);
		}
		return true;
	}

	// ---- actions ----

	private void startNote(int index)
	{
		noteIndex = index;
		noteBuffer.setLength(0);
		noteBuffer.append(annotations.get(index).note);
		state = State.NOTE;
	}

	private void commitNote()
	{
		if (noteIndex >= 0 && noteIndex < annotations.size())
		{
			annotations.get(noteIndex).note = noteBuffer.toString().trim();
		}
		noteIndex = -1;
		noteBuffer.setLength(0);
		state = State.EDITING;
	}

	private void undo()
	{
		if (!annotations.isEmpty())
		{
			annotations.remove(annotations.size() - 1);
			flash("Removed the last mark");
		}
	}

	private void escapeInEditor()
	{
		long now = System.currentTimeMillis();
		if (annotations.isEmpty() || now - discardArmedAt < DISCARD_CONFIRM_MS)
		{
			reset();
			listener.discarded();
			return;
		}
		discardArmedAt = now;
		flash("Press Esc (or Discard) again to throw this report away");
	}

	private void openSendPanel()
	{
		state = State.SEND_PANEL;
	}

	private void sendPanelClick(Point p)
	{
		for (int i = 0; i < layout.priorityButtons.length; i++)
		{
			if (layout.priorityButtons[i].contains(p))
			{
				priority = i;
				return;
			}
		}
		for (int i = 0; i < layout.categoryButtons.length; i++)
		{
			if (layout.categoryButtons[i].contains(p))
			{
				categoryIndex = i;
				return;
			}
		}
		if (layout.panelSend.contains(p))
		{
			send();
		}
		else if (layout.panelBack.contains(p))
		{
			state = State.EDITING;
		}
	}

	private void moveCategory(int delta)
	{
		int next = categoryIndex + delta;
		if (next >= 0 && next < categories.size())
		{
			categoryIndex = next;
		}
	}

	private void send()
	{
		ReportRequest request = new ReportRequest(snapshot, new ArrayList<>(annotations), title.toString().trim(),
			categories.get(categoryIndex), EditorLayout.PRIORITIES[priority]);
		reset();
		listener.send(request);
	}

	private void reset()
	{
		state = State.IDLE;
		snapshot = null;
		annotations.clear();
		hover = Collections.emptyList();
		pressPoint = null;
		dragPoint = null;
		dragging = false;
		noteIndex = -1;
	}

	private void flash(String text)
	{
		message = text;
		messageAt = System.currentTimeMillis();
	}

	private int badgeAt(Point p)
	{
		int r = AnnotationPainter.BADGE_RADIUS + 2;
		for (int i = annotations.size() - 1; i >= 0; i--)
		{
			if (annotations.get(i).badgeCenter().distance(p) <= r)
			{
				return i;
			}
		}
		return -1;
	}

	private static void backspace(StringBuilder sb)
	{
		if (sb.length() > 0)
		{
			sb.setLength(sb.length() - 1);
		}
	}

	private static void paste(StringBuilder sb, int max)
	{
		try
		{
			Object data = Toolkit.getDefaultToolkit().getSystemClipboard().getData(DataFlavor.stringFlavor);
			if (data instanceof String)
			{
				String text = ((String) data).replaceAll("[\\r\\n\\t]+", " ");
				for (char c : text.toCharArray())
				{
					if (sb.length() >= max)
					{
						break;
					}
					if (c >= 32 && c != 127)
					{
						sb.append(c);
					}
				}
			}
		}
		catch (Exception ignored)
		{
		}
	}

	private static Target firstOrNull(List<Target> list)
	{
		return list.isEmpty() ? null : list.get(0);
	}

	private static boolean sameTargets(List<Target> a, List<Target> b)
	{
		if (a.size() != b.size())
		{
			return false;
		}
		for (int i = 0; i < a.size(); i++)
		{
			if (a.get(i) != b.get(i))
			{
				return false;
			}
		}
		return true;
	}
}
