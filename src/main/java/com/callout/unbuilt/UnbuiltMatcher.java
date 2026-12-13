package com.callout.unbuilt;

import com.callout.capture.CaptureSnapshot;
import com.callout.capture.Target;
import java.util.List;

/**
 * Finds the thing a click was on inside a capture, so the report can mark it.
 */
public final class UnbuiltMatcher
{
	static final int MAX_OBJECT_DISTANCE = 3;

	private UnbuiltMatcher()
	{
	}

	public static Target find(CaptureSnapshot s, UnbuiltClick c)
	{
		switch (c.kind)
		{
			case NPC:
				for (Target t : s.actors)
				{
					if (t.kind == Target.Kind.NPC && intOf(t, "index") == c.npcIndex)
					{
						return t;
					}
				}
				return null;
			case OBJECT:
				return nearest(s.objects, Target.Kind.OBJECT, c);
			case GROUND_ITEM:
				return nearest(s.groundItems, Target.Kind.GROUND_ITEM, c);
			case ITEM:
				for (Target t : s.widgets)
				{
					if (intOf(t, "item_id") == c.id)
					{
						return t;
					}
				}
				return null;
			default:
				return null;
		}
	}

	/**
	 * Multi-tile objects report their centre while the click names their corner, so the closest
	 * object with that id within a few tiles wins.
	 */
	private static Target nearest(List<Target> targets, Target.Kind kind, UnbuiltClick c)
	{
		Target best = null;
		int bestDistance = Integer.MAX_VALUE;
		int sameId = 0;
		Target only = null;
		for (Target t : targets)
		{
			if (t.kind != kind || intOf(t, "id") != c.id)
			{
				continue;
			}
			sameId++;
			only = t;
			int d = distance(t.data.get("world_point"), c.worldPoint);
			if (d <= MAX_OBJECT_DISTANCE && d < bestDistance)
			{
				best = t;
				bestDistance = d;
			}
		}
		if (best == null && c.worldPoint == null && sameId == 1)
		{
			return only;
		}
		return best;
	}

	private static int distance(Object point, int[] other)
	{
		if (!(point instanceof int[]) || other == null)
		{
			return Integer.MAX_VALUE;
		}
		int[] p = (int[]) point;
		if (p.length < 3 || other.length < 3 || p[2] != other[2])
		{
			return Integer.MAX_VALUE;
		}
		return Math.max(Math.abs(p[0] - other[0]), Math.abs(p[1] - other[1]));
	}

	private static int intOf(Target t, String key)
	{
		Object v = t.data.get(key);
		return v instanceof Integer ? (Integer) v : Integer.MIN_VALUE;
	}
}
