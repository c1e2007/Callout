package com.callout.unbuilt;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Pairs a game message such as "Nothing interesting happens." with the click that caused it.
 * Only the latest click counts, so walking away or using an item on something clears it.
 */
public final class UnbuiltWatcher
{
	public static final String DEFAULT_MESSAGES = "Nothing interesting happens.";
	static final int MAX_TICKS = 100;

	private UnbuiltClick last;
	private final Set<String> asked = new HashSet<>();

	/**
	 * Records a menu click. Pass null for any click that can't be unbuilt content.
	 */
	public void clicked(UnbuiltClick click)
	{
		last = click;
	}

	/**
	 * Returns the click to ask about, or null. Each thing is asked about at most once.
	 */
	public UnbuiltClick message(String message, int tick, Collection<String> watched, Collection<String> never)
	{
		UnbuiltClick click = last;
		if (click == null || !matches(message, watched))
		{
			return null;
		}
		if (tick < click.tick || tick - click.tick > MAX_TICKS)
		{
			return null;
		}
		last = null;
		String key = click.key();
		if (never.contains(key) || !asked.add(key))
		{
			return null;
		}
		return click;
	}

	public void clear()
	{
		last = null;
	}

	static boolean matches(String message, Collection<String> watched)
	{
		String m = normalize(message);
		if (m.isEmpty())
		{
			return false;
		}
		for (String w : watched)
		{
			if (m.equals(normalize(w)))
			{
				return true;
			}
		}
		return false;
	}

	static String normalize(String s)
	{
		if (s == null)
		{
			return "";
		}
		return s.toLowerCase(Locale.ROOT).replaceAll("\\s+", " ").trim().replaceAll("[.!]+$", "").trim();
	}

	public static List<String> lines(String text)
	{
		Set<String> out = new LinkedHashSet<>();
		if (text != null)
		{
			for (String line : text.split("\\r?\\n"))
			{
				if (!line.trim().isEmpty())
				{
					out.add(line.trim());
				}
			}
		}
		return new ArrayList<>(out);
	}
}
