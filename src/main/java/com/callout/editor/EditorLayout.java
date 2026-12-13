package com.callout.editor;

import java.awt.Rectangle;

/**
 * Screen positions of the editor's own controls, derived from the canvas size so the overlay and
 * the input handler always agree on what is where.
 */
public final class EditorLayout
{
	static final String[] PRIORITIES = {"Low", "Medium", "High"};

	static final String[] TOOL_LABELS = {"Mark", "Arrow", "Tile"};

	private static final int FIXED_CHAT_W = 519;
	private static final int FIXED_CHAT_H = 165;
	private static final int BAR_PAD = 5;
	private static final int HINT_H = 15;
	private static final int BUTTON_H = 20;
	private static final int BUTTON_GAP = 4;
	private static final int GROUP_GAP = 10;
	private static final int BAR_H = BAR_PAD + HINT_H + 3 + BUTTON_H + BAR_PAD;
	private static final int BAR_MARGIN = 2;

	private static final int PANEL_PAD = 10;
	private static final int HEADER_H = 22;
	private static final int FIELD_H = 20;
	private static final int ROW_GAP = 8;
	private static final int LABEL_H = 14;
	private static final int PRIORITY_W = 70;
	private static final int INFO_H = 16;

	final Rectangle toolbar;
	final int hintY;
	final Rectangle[] toolButtons;
	final Rectangle noteButton;
	final Rectangle undoButton;
	final Rectangle discardButton;
	final Rectangle sendButton;

	final Rectangle panel;
	final Rectangle titleField;
	final int priorityLabelY;
	final Rectangle[] priorityButtons;
	final int categoryLabelY;
	final Rectangle[] categoryButtons;
	final int categoryColumns;
	final int infoY;
	final Rectangle panelSend;
	final Rectangle panelBack;

	/**
	 * The toolbar sits in a solid box directly above the chat box, at the chat box's width, so it
	 * never covers the game view's middle and the chat line that explains a bug stays readable.
	 */
	EditorLayout(int canvasWidth, int canvasHeight, int categoryCount, Rectangle chatbox)
	{
		int barX;
		int barW;
		int chatTop;
		if (chatbox != null && chatbox.width > 0 && chatbox.y > BAR_H)
		{
			barX = chatbox.x;
			barW = chatbox.width;
			chatTop = chatbox.y;
		}
		else
		{
			barX = 0;
			barW = Math.min(FIXED_CHAT_W, canvasWidth);
			chatTop = Math.max(BAR_H + BAR_MARGIN, canvasHeight - FIXED_CHAT_H);
		}
		toolbar = new Rectangle(barX, chatTop - BAR_H - BAR_MARGIN, barW, BAR_H);
		hintY = toolbar.y + BAR_PAD;

		int buttons = TOOL_LABELS.length + 4;
		int buttonW = (barW - BAR_PAD * 2 - BUTTON_GAP * (buttons - 3) - GROUP_GAP * 2) / buttons;
		int by = toolbar.y + BAR_PAD + HINT_H + 3;
		int x = barX + BAR_PAD;
		toolButtons = new Rectangle[TOOL_LABELS.length];
		for (int i = 0; i < TOOL_LABELS.length; i++)
		{
			toolButtons[i] = new Rectangle(x, by, buttonW, BUTTON_H);
			x += buttonW + BUTTON_GAP;
		}
		x += GROUP_GAP - BUTTON_GAP;
		noteButton = new Rectangle(x, by, buttonW, BUTTON_H);
		x += buttonW + BUTTON_GAP;
		undoButton = new Rectangle(x, by, buttonW, BUTTON_H);
		x += buttonW + GROUP_GAP;
		discardButton = new Rectangle(x, by, buttonW, BUTTON_H);
		x += buttonW + BUTTON_GAP;
		sendButton = new Rectangle(x, by, barX + barW - BAR_PAD - x, BUTTON_H);

		int panelW = Math.min(canvasWidth - 40, 500);
		int innerW = panelW - PANEL_PAD * 2;

		int columns = 4;
		int cellH = 18;
		int cellGap = 4;
		int height = panelHeight(categoryCount, columns, cellH, cellGap);
		while (height > canvasHeight - 20 && columns < 8)
		{
			columns++;
			height = panelHeight(categoryCount, columns, cellH, cellGap);
		}
		if (height > canvasHeight - 20)
		{
			cellH = 14;
			cellGap = 2;
			height = panelHeight(categoryCount, columns, cellH, cellGap);
		}
		categoryColumns = columns;

		int px = (canvasWidth - panelW) / 2;
		int py = Math.max(10, (canvasHeight - height) / 2);
		panel = new Rectangle(px, py, panelW, height);

		int y = py + HEADER_H + 6;
		titleField = new Rectangle(px + PANEL_PAD + 44, y, innerW - 44, FIELD_H);
		y += FIELD_H + ROW_GAP;

		priorityLabelY = y;
		priorityButtons = new Rectangle[PRIORITIES.length];
		for (int i = 0; i < PRIORITIES.length; i++)
		{
			priorityButtons[i] = new Rectangle(px + PANEL_PAD + 56 + i * (PRIORITY_W + 4), y, PRIORITY_W, 18);
		}
		y += 18 + ROW_GAP;

		categoryLabelY = y;
		y += LABEL_H + 2;
		int cellW = (innerW - (columns - 1) * cellGap) / columns;
		categoryButtons = new Rectangle[categoryCount];
		for (int i = 0; i < categoryCount; i++)
		{
			int col = i % columns;
			int row = i / columns;
			categoryButtons[i] = new Rectangle(px + PANEL_PAD + col * (cellW + cellGap), y + row * (cellH + cellGap), cellW, cellH);
		}
		int rows = (categoryCount + columns - 1) / columns;
		y += rows * (cellH + cellGap) + 4;

		infoY = y;
		y += INFO_H + 4;

		int pbW = 100;
		panelSend = new Rectangle(px + panelW / 2 - pbW - 4, y, pbW, BUTTON_H);
		panelBack = new Rectangle(px + panelW / 2 + 4, y, pbW, BUTTON_H);
	}

	private static int panelHeight(int count, int columns, int cellH, int cellGap)
	{
		int rows = (count + columns - 1) / columns;
		return HEADER_H + 6 + FIELD_H + ROW_GAP + 18 + ROW_GAP + LABEL_H + 2
			+ rows * (cellH + cellGap) + 4 + INFO_H + 4 + BUTTON_H + PANEL_PAD;
	}
}
