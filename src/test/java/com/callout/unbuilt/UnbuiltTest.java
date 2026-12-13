package com.callout.unbuilt;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import com.callout.capture.CaptureSnapshot;
import com.callout.capture.Target;
import java.awt.Rectangle;
import java.awt.image.BufferedImage;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.Test;

public class UnbuiltTest
{
	private static final List<String> WATCHED = UnbuiltWatcher.lines(UnbuiltWatcher.DEFAULT_MESSAGES);
	private static final List<String> NEVER = Collections.emptyList();

	private static UnbuiltClick ladder(int tick)
	{
		return new UnbuiltClick(UnbuiltClick.Kind.OBJECT, "Climb-up", 1, "Ladder", 16683, -1, new int[]{3222, 3218, 0},
			"GAME_OBJECT_FIRST_OPTION", tick);
	}

	@Test
	public void asksAboutTheClickBeforeTheMessage()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		UnbuiltClick click = ladder(10);
		w.clicked(click);
		assertSame(click, w.message("Nothing interesting happens.", 14, WATCHED, NEVER));
	}

	@Test
	public void matchesWithoutCaringAboutCaseOrTheFullStop()
	{
		assertTrue(UnbuiltWatcher.matches("nothing interesting happens", WATCHED));
		assertTrue(UnbuiltWatcher.matches("  Nothing  interesting happens!  ", WATCHED));
		assertFalse(UnbuiltWatcher.matches("Nothing interesting happens here.", WATCHED));
		assertFalse(UnbuiltWatcher.matches("", WATCHED));
	}

	@Test
	public void otherMessagesAreIgnored()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		w.clicked(ladder(10));
		assertNull(w.message("You climb up the ladder.", 11, WATCHED, NEVER));
	}

	@Test
	public void customMessagesWork()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		w.clicked(ladder(10));
		List<String> watched = UnbuiltWatcher.lines("Nothing interesting happens.\n\nThis isn't available yet.\n");
		assertEquals(2, watched.size());
		assertTrue(w.message("This isn't available yet.", 11, watched, NEVER) != null);
	}

	@Test
	public void aLaterClickThatCantBeUnbuiltClearsTheEarlierOne()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		w.clicked(ladder(10));
		w.clicked(null);
		assertNull(w.message("Nothing interesting happens.", 12, WATCHED, NEVER));
	}

	@Test
	public void anOldClickIsNotBlamed()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		w.clicked(ladder(10));
		assertNull(w.message("Nothing interesting happens.", 10 + UnbuiltWatcher.MAX_TICKS + 1, WATCHED, NEVER));
	}

	@Test
	public void eachThingIsAskedAboutOnce()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		w.clicked(ladder(10));
		assertTrue(w.message("Nothing interesting happens.", 11, WATCHED, NEVER) != null);
		w.clicked(ladder(20));
		assertNull(w.message("Nothing interesting happens.", 21, WATCHED, NEVER));
		w.clicked(new UnbuiltClick(UnbuiltClick.Kind.OBJECT, "Climb-down", 2, "Ladder", 16683, -1, null, "X", 30));
		assertTrue(w.message("Nothing interesting happens.", 31, WATCHED, NEVER) != null);
	}

	@Test
	public void oneClickGetsOnePrompt()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		w.clicked(new UnbuiltClick(UnbuiltClick.Kind.NPC, "Talk-to", 1, "Bob", 2812, 5, null, "NPC_FIRST_OPTION", 1));
		assertTrue(w.message("Nothing interesting happens.", 2, WATCHED, NEVER) != null);
		assertNull(w.message("Nothing interesting happens.", 3, WATCHED, NEVER));
	}

	@Test
	public void neverAskSkipsTheThing()
	{
		UnbuiltWatcher w = new UnbuiltWatcher();
		w.clicked(ladder(10));
		assertNull(w.message("Nothing interesting happens.", 11, WATCHED, Collections.singletonList("OBJECT 16683 Climb-up")));
	}

	@Test
	public void reportWordingCarriesTheIdOptionAndTile()
	{
		UnbuiltClick c = ladder(10);
		assertEquals("OBJECT 16683 Climb-up", c.key());
		assertEquals("Climb-up Ladder: nothing happens", c.title());
		assertEquals("World/Map", c.category());
		assertEquals("Climb-up Ladder (object 16683, option 1) at 3222, 3218, 0 says \"Nothing interesting happens.\"",
			c.note("Nothing interesting happens."));
		Map<String, Object> json = c.json("Nothing interesting happens.", 14);
		assertEquals(16683, json.get("id"));
		assertEquals(1, json.get("option_number"));
		assertEquals(14, json.get("message_tick"));
		assertFalse(json.containsKey("npc_index"));
	}

	@Test
	public void findsTheNpcByIndex()
	{
		Target other = target(Target.Kind.NPC, "index", 4, "id", 2812);
		Target bob = target(Target.Kind.NPC, "index", 5, "id", 2812);
		CaptureSnapshot s = snapshot(Arrays.asList(other, bob), list(), list(), list());
		UnbuiltClick c = new UnbuiltClick(UnbuiltClick.Kind.NPC, "Talk-to", 1, "Bob", 2812, 5, null, "NPC_FIRST_OPTION", 1);
		assertSame(bob, UnbuiltMatcher.find(s, c));
	}

	@Test
	public void findsTheClosestObjectWithTheId()
	{
		Target far = target(Target.Kind.OBJECT, "id", 16683, "world_point", new int[]{3240, 3218, 0});
		Target near = target(Target.Kind.OBJECT, "id", 16683, "world_point", new int[]{3223, 3219, 0});
		Target otherId = target(Target.Kind.OBJECT, "id", 1, "world_point", new int[]{3222, 3218, 0});
		CaptureSnapshot s = snapshot(list(), list(), Arrays.asList(far, otherId, near), list());
		assertSame(near, UnbuiltMatcher.find(s, ladder(1)));
	}

	@Test
	public void anObjectOnAnotherFloorIsNotMatched()
	{
		Target upstairs = target(Target.Kind.OBJECT, "id", 16683, "world_point", new int[]{3222, 3218, 1});
		CaptureSnapshot s = snapshot(list(), list(), Collections.singletonList(upstairs), list());
		assertNull(UnbuiltMatcher.find(s, ladder(1)));
	}

	@Test
	public void findsAnInventoryItem()
	{
		Target slot = target(Target.Kind.WIDGET, "item_id", 4151);
		CaptureSnapshot s = snapshot(list(), list(), list(), Collections.singletonList(slot));
		UnbuiltClick c = new UnbuiltClick(UnbuiltClick.Kind.ITEM, "Rub", 2, "Amulet", 4151, -1, null, "CC_OP", 1);
		assertSame(slot, UnbuiltMatcher.find(s, c));
	}

	private static List<Target> list()
	{
		return new ArrayList<>();
	}

	private static Target target(Target.Kind kind, Object... kv)
	{
		Map<String, Object> d = new LinkedHashMap<>();
		for (int i = 0; i < kv.length; i += 2)
		{
			d.put((String) kv[i], kv[i + 1]);
		}
		return new Target(kind, kind.name(), new Rectangle(0, 0, 10, 10), d);
	}

	private static CaptureSnapshot snapshot(List<Target> actors, List<Target> groundItems, List<Target> objects,
		List<Target> widgets)
	{
		return new CaptureSnapshot(new BufferedImage(1, 1, BufferedImage.TYPE_INT_RGB), 100, 100,
			new Rectangle(0, 0, 100, 100), ZonedDateTime.now(), "joe", widgets, actors, groundItems, objects, list(),
			new HashMap<>(), null);
	}
}
