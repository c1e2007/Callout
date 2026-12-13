package com.callout.unbuilt;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * One menu click on something in the game that the server could answer with "Nothing interesting
 * happens": an NPC, object, ground item or inventory item option.
 */
public final class UnbuiltClick
{
	public static final String TAG = "Not built yet";

	public enum Kind
	{
		NPC("NPC", "NPCs"),
		OBJECT("object", "World/Map"),
		GROUND_ITEM("ground item", "Items"),
		ITEM("item", "Items");

		final String word;
		final String category;

		Kind(String word, String category)
		{
			this.word = word;
			this.category = category;
		}
	}

	public final Kind kind;
	public final String option;
	public final int optionNumber;
	public final String name;
	public final int id;
	public final int npcIndex;
	public final int[] worldPoint;
	public final String menuAction;
	public final int tick;

	public UnbuiltClick(Kind kind, String option, int optionNumber, String name, int id, int npcIndex, int[] worldPoint,
		String menuAction, int tick)
	{
		this.kind = kind;
		this.option = option == null ? "" : option.trim();
		this.optionNumber = optionNumber;
		this.name = name == null ? "" : name.trim();
		this.id = id;
		this.npcIndex = npcIndex;
		this.worldPoint = worldPoint;
		this.menuAction = menuAction;
		this.tick = tick;
	}

	/**
	 * Identifies the thing and option, so the same missing option is only asked about once.
	 */
	public String key()
	{
		return kind.name() + " " + id + " " + option;
	}

	public String thing()
	{
		return name.isEmpty() ? kind.word + " " + id : name;
	}

	public String action()
	{
		return option.isEmpty() ? thing() : option + " " + thing();
	}

	public String details()
	{
		return kind.word + " " + id + ", option " + optionNumber;
	}

	public String title()
	{
		return action() + ": nothing happens";
	}

	public String category()
	{
		return kind.category;
	}

	public String note(String message)
	{
		StringBuilder sb = new StringBuilder(action()).append(" (").append(details()).append(')');
		if (worldPoint != null)
		{
			sb.append(" at ").append(join(worldPoint));
		}
		return sb.append(" says \"").append(message).append('"').toString();
	}

	public Map<String, Object> json(String message, int messageTick)
	{
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("message", message);
		m.put("kind", kind.name());
		m.put("name", name);
		m.put("id", id);
		if (npcIndex >= 0)
		{
			m.put("npc_index", npcIndex);
		}
		m.put("option", option);
		m.put("option_number", optionNumber);
		if (worldPoint != null)
		{
			m.put("world_point", worldPoint);
		}
		m.put("menu_action", menuAction);
		m.put("clicked_tick", tick);
		m.put("message_tick", messageTick);
		return m;
	}

	private static String join(int[] values)
	{
		StringBuilder sb = new StringBuilder();
		for (int i = 0; i < values.length; i++)
		{
			if (i > 0)
			{
				sb.append(", ");
			}
			sb.append(values[i]);
		}
		return sb.toString();
	}
}
