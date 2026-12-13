package com.callout.editor;

import java.awt.Rectangle;

/**
 * Screen positions of the editor's own controls, derived from the canvas size so the overlay and
 * the input handler always agree on what is where.
 */
public final class EditorLayout
{
	static final String[] PRIORITIES = {"Low", "Medium", "High"};

	private static final int TOP = 6;
	private static final int HELP_H = 32;
	private static final int BUTTON_W = 96;
	private static final int BUTTON_H = 20;
	private static final int BUTTON_GAP = 6;

	private static final int PANEL_PAD = 10;
	private static final int HEADER_H = 22;
	private static final int FIELD_H = 20;
	private static final int ROW_GAP = 8;
	private static final int LABEL_H = 14;
	private static final int PRIORITY_W = 70;
	private static final int INFO_H = 16;

	final Rectangle helpBar;
	final Rectangle sendButton;
	final Rectangle undoButton;
	final Rectangle discardButton;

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

	EditorLayout(int canvasWidth, int canvasHeight, int categoryCount)
	{
		int helpW = Math.min(canvasWidth - 20, 620);
		helpBar = new Rectangle((canvasWidth - helpW) / 2, TOP, helpW, HELP_H);
		int buttonsW = BUTTON_W * 3 + BUTTON_GAP * 2;
		int bx = (canvasWidth - buttonsW) / 2;
		int by = helpBar.y + helpBar.height + 4;
		sendButton = new Rectangle(bx, by, BUTTON_W, BUTTON_H);
		undoButton = new Rectangle(bx + BUTTON_W + BUTTON_GAP, by, BUTTON_W, BUTTON_H);
		discardButton = new Rectangle(bx + (BUTTON_W + BUTTON_GAP) * 2, by, BUTTON_W, BUTTON_H);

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
