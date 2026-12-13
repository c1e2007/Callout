package com.callout.report;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public final class Categories
{
	public static final List<String> DEFAULTS = Collections.unmodifiableList(Arrays.asList(
		"Attack", "Strength", "Defence", "Ranged", "Prayer", "Magic",
		"Runecraft", "Hitpoints", "Crafting", "Mining", "Smithing", "Fishing",
		"Cooking", "Firemaking", "Woodcutting", "Agility", "Herblore", "Thieving",
		"Fletching", "Slayer", "Farming", "Construction", "Hunter", "Sailing",
		"Combat", "Bosses", "Minigames", "Quests", "Interfaces", "Items",
		"NPCs", "World/Map", "Other"
	));

	public static final String FALLBACK = "Other";

	private Categories()
	{
	}

	public static List<String> all(String extraCsv)
	{
		Set<String> out = new LinkedHashSet<>(DEFAULTS);
		if (extraCsv != null)
		{
			for (String raw : extraCsv.split(","))
			{
				String name = raw.trim();
				if (!name.isEmpty() && name.length() <= 40)
				{
					out.add(name);
				}
			}
		}
		return new ArrayList<>(out);
	}

	public static String folderName(String category)
	{
		String cleaned = category.trim()
			.replaceAll("[^A-Za-z0-9 _-]+", "-")
			.replaceAll("\\s+", "-")
			.replaceAll("-{2,}", "-")
			.replaceAll("^-|-$", "");
		return cleaned.isEmpty() ? FALLBACK : cleaned;
	}
}
