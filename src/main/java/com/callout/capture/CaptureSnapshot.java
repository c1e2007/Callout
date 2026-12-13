package com.callout.capture;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

public final class CaptureSnapshot
{
	public final BufferedImage frame;
	public final int canvasWidth;
	public final int canvasHeight;
	public final Rectangle viewport;
	public final ZonedDateTime capturedAt;
	public final String playerName;
	public final List<Target> widgets;
	public final List<Target> actors;
	public final List<Target> groundItems;
	public final List<Target> objects;
	public final List<Target> tiles;
	public final Map<String, Object> context;
	public final Rectangle chatbox;

	public CaptureSnapshot(BufferedImage frame, int canvasWidth, int canvasHeight, Rectangle viewport,
		ZonedDateTime capturedAt, String playerName, List<Target> widgets, List<Target> actors,
		List<Target> groundItems, List<Target> objects, List<Target> tiles, Map<String, Object> context, Rectangle chatbox)
	{
		this.frame = frame;
		this.canvasWidth = canvasWidth;
		this.canvasHeight = canvasHeight;
		this.viewport = viewport;
		this.capturedAt = capturedAt;
		this.playerName = playerName;
		this.widgets = widgets;
		this.actors = actors;
		this.groundItems = groundItems;
		this.objects = objects;
		this.tiles = tiles;
		this.context = context;
		this.chatbox = chatbox;
	}

	/**
	 * Everything under the point, most specific first: interface components (smallest first),
	 * then actors, ground items, scenery and finally the tile itself. World entries are only
	 * offered inside the 3D viewport.
	 */
	public List<Target> targetsAt(Point p)
	{
		List<Target> out = new ArrayList<>();
		addContaining(out, widgets, p);

		if (viewport.contains(p))
		{
			addContaining(out, actors, p);
			addContaining(out, groundItems, p);
			addContaining(out, objects, p);
			Target tile = tileAt(p);
			if (tile != null)
			{
				out.add(tile);
			}
		}
		return out;
	}

	public Target tileAt(Point p)
	{
		if (!viewport.contains(p))
		{
			return null;
		}
		for (Target t : tiles)
		{
			if (t.contains(p))
			{
				return t;
			}
		}
		return null;
	}

	private static void addContaining(List<Target> out, List<Target> source, Point p)
	{
		List<Target> hits = new ArrayList<>();
		for (Target t : source)
		{
			if (t.contains(p))
			{
				hits.add(t);
			}
		}
		hits.sort(Comparator.comparingLong(Target::area));
		out.addAll(hits);
	}
}
