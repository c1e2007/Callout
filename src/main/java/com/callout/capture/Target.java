package com.callout.capture;

import java.awt.Point;
import java.awt.Rectangle;
import java.awt.Shape;
import java.util.Map;

public final class Target
{
	public enum Kind
	{
		WIDGET,
		NPC,
		PLAYER,
		GROUND_ITEM,
		OBJECT,
		TILE
	}

	public final Kind kind;
	public final String label;
	public final Shape shape;
	public final Rectangle bounds;
	public final Map<String, Object> data;

	public Target(Kind kind, String label, Shape shape, Map<String, Object> data)
	{
		this.kind = kind;
		this.label = label;
		this.shape = shape;
		this.bounds = shape.getBounds();
		this.data = data;
	}

	public boolean contains(Point p)
	{
		return bounds.contains(p) && shape.contains(p);
	}

	public long area()
	{
		return (long) bounds.width * bounds.height;
	}

	public Point anchor()
	{
		return new Point(bounds.x + bounds.width / 2, bounds.y);
	}
}
