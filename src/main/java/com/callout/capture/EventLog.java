package com.callout.capture;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Short rolling history of what happened just before a capture. Only touched on the client thread.
 */
public final class EventLog
{
	private static final int MAX_MENU = 25;
	private static final int MAX_CHAT = 40;
	private static final int MAX_VARS = 60;

	private final Deque<Map<String, Object>> menuClicks = new ArrayDeque<>();
	private final Deque<Map<String, Object>> chat = new ArrayDeque<>();
	private final Deque<Map<String, Object>> varChanges = new ArrayDeque<>();

	public void menuClick(int tick, String option, String target, String action, int id, int param0, int param1, int itemId)
	{
		Map<String, Object> e = entry(tick);
		e.put("option", option);
		e.put("target", target);
		e.put("action", action);
		e.put("id", id);
		e.put("param0", param0);
		e.put("param1", param1);
		if (itemId > 0)
		{
			e.put("item_id", itemId);
		}
		push(menuClicks, e, MAX_MENU);
	}

	public void chat(int tick, String type, String name, String message)
	{
		Map<String, Object> e = entry(tick);
		e.put("type", type);
		if (name != null && !name.isEmpty())
		{
			e.put("name", name);
		}
		e.put("message", message);
		push(chat, e, MAX_CHAT);
	}

	public void varChange(int tick, int varpId, int varbitId, long value)
	{
		Map<String, Object> e = entry(tick);
		if (varbitId >= 0)
		{
			e.put("varbit", varbitId);
		}
		e.put("varp", varpId);
		e.put("value", value);
		push(varChanges, e, MAX_VARS);
	}

	public List<Map<String, Object>> menuClicks()
	{
		return new ArrayList<>(menuClicks);
	}

	public List<Map<String, Object>> chat()
	{
		return new ArrayList<>(chat);
	}

	public List<Map<String, Object>> varChanges()
	{
		return new ArrayList<>(varChanges);
	}

	public void clear()
	{
		menuClicks.clear();
		chat.clear();
		varChanges.clear();
	}

	private static Map<String, Object> entry(int tick)
	{
		Map<String, Object> e = new LinkedHashMap<>();
		e.put("tick", tick);
		e.put("time", Instant.now().toString());
		return e;
	}

	private static void push(Deque<Map<String, Object>> deque, Map<String, Object> e, int max)
	{
		deque.addLast(e);
		while (deque.size() > max)
		{
			deque.removeFirst();
		}
	}
}
