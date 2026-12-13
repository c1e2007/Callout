package com.callout.editor;

import com.callout.capture.Target;
import java.awt.Color;
import java.awt.Point;

public final class Annotation
{
	public enum Type
	{
		TARGET,
		ARROW,
		POINT,
		NOTE
	}

	private static final Color[] PALETTE = {
		new Color(0, 230, 255),
		new Color(255, 80, 220),
		new Color(90, 255, 90),
		new Color(255, 152, 31),
		new Color(255, 70, 70),
		new Color(160, 120, 255),
	};

	public final Type type;
	public final Target target;
	public final Point from;
	public final Point to;
	public final Color color;
	public String note = "";
	Point listBadge;

	private Annotation(Type type, Target target, Point from, Point to, int colorIndex)
	{
		this.type = type;
		this.target = target;
		this.from = from;
		this.to = to;
		this.color = PALETTE[Math.floorMod(colorIndex, PALETTE.length)];
	}

	public static Annotation target(Target target, int colorIndex)
	{
		return new Annotation(Type.TARGET, target, null, null, colorIndex);
	}

	public static Annotation arrow(Point from, Point to, Target pointsAt, int colorIndex)
	{
		return new Annotation(Type.ARROW, pointsAt, from, to, colorIndex);
	}

	public static Annotation point(Point at, int colorIndex)
	{
		return new Annotation(Type.POINT, null, at, null, colorIndex);
	}

	public static Annotation note(int colorIndex)
	{
		return new Annotation(Type.NOTE, null, null, null, colorIndex);
	}

	public Point badgeCenter()
	{
		switch (type)
		{
			case NOTE:
				return listBadge != null ? listBadge : new Point(20, 40);
			case ARROW:
			case POINT:
				return from;
			default:
				Point a = target.anchor();
				return new Point(a.x, Math.max(a.y - 2, 10));
		}
	}
}
