package com.callout.capture;

import java.awt.Polygon;
import java.awt.Rectangle;
import java.awt.Shape;
import java.awt.image.BufferedImage;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import net.runelite.api.Actor;
import net.runelite.api.ActorSpotAnim;
import net.runelite.api.Animation;
import net.runelite.api.Client;
import net.runelite.api.CollisionData;
import net.runelite.api.DecorativeObject;
import net.runelite.api.DynamicObject;
import net.runelite.api.GameObject;
import net.runelite.api.GroundObject;
import net.runelite.api.Item;
import net.runelite.api.ItemComposition;
import net.runelite.api.ItemContainer;
import net.runelite.api.ItemLayer;
import net.runelite.api.kit.KitType;
import net.runelite.api.MenuEntry;
import net.runelite.api.NPC;
import net.runelite.api.NPCComposition;
import net.runelite.api.ObjectComposition;
import net.runelite.api.Perspective;
import net.runelite.api.Player;
import net.runelite.api.PlayerComposition;
import net.runelite.api.Renderable;
import net.runelite.api.Scene;
import net.runelite.api.Skill;
import net.runelite.api.Tile;
import net.runelite.api.TileItem;
import net.runelite.api.TileObject;
import net.runelite.api.WallObject;
import net.runelite.api.WorldView;
import net.runelite.api.coords.LocalPoint;
import net.runelite.api.coords.WorldPoint;
import net.runelite.api.widgets.Widget;
import net.runelite.api.widgets.WidgetType;
import net.runelite.api.widgets.WidgetUtil;
import net.runelite.client.util.Text;

/**
 * Reads everything a report needs from the client. Must run on the client thread, ideally
 * inside the frame listener so the shapes line up exactly with the captured image.
 */
public final class SnapshotCollector
{
	private static final int INVENTORY = 93;
	private static final int EQUIPMENT = 94;
	private static final int MAX_WIDGET_DEPTH = 64;
	private static final int CHATBOX_GROUP = 162;
	private static final int MAX_CHATBOX_H = 260;
	private static final double MAX_WIDGET_SCREEN_SHARE = 0.5;

	private final Client client;

	public SnapshotCollector(Client client)
	{
		this.client = client;
	}

	public CaptureSnapshot collect(BufferedImage frame, int canvasWidth, int canvasHeight, EventLog log,
		boolean includeVarps, boolean includeChat)
	{
		Rectangle viewport = new Rectangle(client.getViewportXOffset(), client.getViewportYOffset(),
			client.getViewportWidth(), client.getViewportHeight());
		Player local = client.getLocalPlayer();
		WorldPoint playerWp = local != null ? local.getWorldLocation() : null;

		List<Target> widgets = new ArrayList<>();
		TreeSet<Integer> groups = new TreeSet<>();
		collectWidgets(widgets, groups, (long) canvasWidth * canvasHeight);

		List<Target> actors = new ArrayList<>();
		List<Target> groundItems = new ArrayList<>();
		List<Target> objects = new ArrayList<>();
		List<Target> tiles = new ArrayList<>();
		for (WorldView wv : worldViews())
		{
			collectActors(wv, actors, local, playerWp);
			collectScene(wv, viewport, playerWp, tiles, objects, groundItems);
		}

		Map<String, Object> context = new LinkedHashMap<>();
		context.put("client", clientInfo(frame, canvasWidth, canvasHeight, viewport));
		context.put("camera", cameraInfo());
		context.put("player", playerInfo(local));
		context.put("mouse_at_capture", point(client.getMouseCanvasPosition()));
		context.put("menu_at_capture", menuInfo());
		context.put("open_interfaces", new ArrayList<>(groups));
		context.put("inventory", containerInfo(INVENTORY));
		context.put("equipment", containerInfo(EQUIPMENT));
		context.put("skills", skillsInfo());
		context.put("recent_menu_clicks", log.menuClicks());
		if (includeChat)
		{
			context.put("recent_chat", log.chat());
		}
		context.put("recent_var_changes", log.varChanges());
		if (includeVarps)
		{
			context.put("varps_nonzero", varps());
		}

		return new CaptureSnapshot(frame, canvasWidth, canvasHeight, viewport, ZonedDateTime.now(),
			local != null ? local.getName() : null, widgets, actors, groundItems, objects, tiles, context,
			chatbox(client));
	}

	/**
	 * The chat box's position on the canvas, or null when it is closed.
	 */
	public static Rectangle chatbox(Client client)
	{
		Widget chat = client.getWidget(CHATBOX_GROUP, 0);
		if (chat == null || chat.isHidden())
		{
			return null;
		}
		Rectangle b = chat.getBounds();
		return b == null || b.width <= 0 || b.height <= 0 || b.height > MAX_CHATBOX_H ? null : b;
	}

	private List<WorldView> worldViews()
	{
		List<WorldView> out = new ArrayList<>();
		WorldView top = client.getTopLevelWorldView();
		if (top == null)
		{
			return out;
		}
		out.add(top);
		for (WorldView sub : top.worldViews())
		{
			if (sub != null)
			{
				out.add(sub);
			}
		}
		return out;
	}

	private void collectWidgets(List<Target> out, TreeSet<Integer> groups, long canvasArea)
	{
		Widget[] roots = client.getWidgetRoots();
		if (roots == null)
		{
			return;
		}
		for (Widget root : roots)
		{
			walkWidget(root, out, groups, canvasArea, 0);
		}
	}

	private void walkWidget(Widget w, List<Target> out, TreeSet<Integer> groups, long canvasArea, int depth)
	{
		if (w == null || depth > MAX_WIDGET_DEPTH || w.isHidden())
		{
			return;
		}
		groups.add(WidgetUtil.componentToInterface(w.getId()));

		Rectangle b = w.getBounds();
		if (b != null && b.width > 0 && b.height > 0 && isPickable(w, b, canvasArea))
		{
			out.add(widgetTarget(w, b));
		}

		walkChildren(w.getStaticChildren(), out, groups, canvasArea, depth);
		walkChildren(w.getDynamicChildren(), out, groups, canvasArea, depth);
		walkChildren(w.getNestedChildren(), out, groups, canvasArea, depth);
	}

	private void walkChildren(Widget[] children, List<Target> out, TreeSet<Integer> groups, long canvasArea, int depth)
	{
		if (children == null)
		{
			return;
		}
		for (Widget child : children)
		{
			walkWidget(child, out, groups, canvasArea, depth + 1);
		}
	}

	private static boolean isPickable(Widget w, Rectangle b, long canvasArea)
	{
		if ((long) b.width * b.height > canvasArea * MAX_WIDGET_SCREEN_SHARE)
		{
			return false;
		}
		boolean hasActions = hasActions(w);
		switch (w.getType())
		{
			case WidgetType.LAYER:
				return hasActions;
			case WidgetType.RECTANGLE:
				return hasActions || w.getOpacity() < 255;
			case WidgetType.TEXT:
				return hasActions || !isBlank(w.getText());
			case WidgetType.GRAPHIC:
				return hasActions || w.getSpriteId() >= 0 || w.getItemId() > 0;
			default:
				return true;
		}
	}

	private static boolean hasActions(Widget w)
	{
		String[] actions = w.getActions();
		if (actions != null)
		{
			for (String a : actions)
			{
				if (!isBlank(a))
				{
					return true;
				}
			}
		}
		return w.getOnOpListener() != null;
	}

	private Target widgetTarget(Widget w, Rectangle b)
	{
		int packed = w.getId();
		int group = WidgetUtil.componentToInterface(packed);
		int child = WidgetUtil.componentToId(packed);
		int index = w.getIndex();

		Map<String, Object> d = new LinkedHashMap<>();
		d.put("type", "WIDGET");
		d.put("packed_id", packed);
		d.put("group_id", group);
		d.put("child_id", child);
		if (index >= 0)
		{
			d.put("dynamic_index", index);
		}
		d.put("widget_type", widgetTypeName(w.getType()));
		if (w.getContentType() != 0)
		{
			d.put("content_type", w.getContentType());
		}
		String text = clean(w.getText());
		if (!text.isEmpty())
		{
			d.put("text", text);
		}
		String name = clean(w.getName());
		if (!name.isEmpty())
		{
			d.put("name", name);
		}
		List<String> actions = actions(w.getActions());
		if (!actions.isEmpty())
		{
			d.put("actions", actions);
		}
		String itemName = null;
		if (w.getItemId() > 0)
		{
			d.put("item_id", w.getItemId());
			itemName = itemName(w.getItemId());
			d.put("item_name", itemName);
			d.put("item_quantity", w.getItemQuantity());
		}
		if (w.getSpriteId() >= 0)
		{
			d.put("sprite_id", w.getSpriteId());
		}
		if (w.getModelId() >= 0 && w.getType() == WidgetType.MODEL)
		{
			d.put("model_id", w.getModelId());
		}
		if (w.getAnimationId() >= 0)
		{
			d.put("animation_id", w.getAnimationId());
		}
		d.put("has_op_listener", w.getOnOpListener() != null);
		d.put("parent_id", w.getParentId());
		d.put("bounds", rect(b));

		StringBuilder label = new StringBuilder("Widget ").append(group).append('.').append(child);
		if (index >= 0)
		{
			label.append('[').append(index).append(']');
		}
		String what = itemName != null ? itemName : !name.isEmpty() ? name : text;
		if (!what.isEmpty())
		{
			label.append("  ").append(truncate(what, 40));
		}
		return new Target(Target.Kind.WIDGET, label.toString(), b, d);
	}

	private void collectActors(WorldView wv, List<Target> out, Player local, WorldPoint playerWp)
	{
		for (NPC npc : wv.npcs())
		{
			if (npc == null)
			{
				continue;
			}
			Shape shape = actorShape(npc);
			if (shape == null)
			{
				continue;
			}
			Map<String, Object> d = new LinkedHashMap<>();
			d.put("type", "NPC");
			d.put("index", npc.getIndex());
			d.put("id", npc.getId());
			d.put("name", clean(npc.getName()));
			d.put("combat_level", npc.getCombatLevel());
			NPCComposition comp = npc.getComposition();
			NPCComposition transformed = npc.getTransformedComposition();
			if (comp != null && transformed != null && comp.getId() != transformed.getId())
			{
				d.put("base_id", comp.getId());
				d.put("base_name", clean(comp.getName()));
			}
			if (transformed != null)
			{
				d.put("size", transformed.getSize());
				List<String> actions = actions(transformed.getActions());
				if (!actions.isEmpty())
				{
					d.put("actions", actions);
				}
			}
			putActorCommon(d, npc, wv, playerWp);
			String label = "NPC " + clean(npc.getName()) + " (" + npc.getId() + ")";
			out.add(new Target(Target.Kind.NPC, label, shape, d));
		}

		for (Player p : wv.players())
		{
			if (p == null)
			{
				continue;
			}
			Shape shape = actorShape(p);
			if (shape == null)
			{
				continue;
			}
			Map<String, Object> d = new LinkedHashMap<>();
			d.put("type", "PLAYER");
			d.put("name", clean(p.getName()));
			d.put("is_local", p == local);
			d.put("combat_level", p.getCombatLevel());
			PlayerComposition comp = p.getPlayerComposition();
			if (comp != null)
			{
				Map<String, Object> worn = new LinkedHashMap<>();
				for (KitType kit : KitType.values())
				{
					int itemId = comp.getEquipmentId(kit);
					if (itemId > 0)
					{
						worn.put(kit.name().toLowerCase(), itemId);
					}
				}
				d.put("worn_item_ids", worn);
			}
			putActorCommon(d, p, wv, playerWp);
			String label = (p == local ? "You: " : "Player ") + clean(p.getName());
			out.add(new Target(Target.Kind.PLAYER, label, shape, d));
		}
	}

	private Shape actorShape(Actor actor)
	{
		Shape hull = actor.getConvexHull();
		if (hull != null)
		{
			return hull;
		}
		return actor.getCanvasTilePoly();
	}

	private void putActorCommon(Map<String, Object> d, Actor a, WorldView wv, WorldPoint playerWp)
	{
		WorldPoint wp = a.getWorldLocation();
		LocalPoint lp = a.getLocalLocation();
		d.put("world_point", point(wp));
		if (lp != null)
		{
			d.put("scene", new int[]{lp.getSceneX(), lp.getSceneY()});
			putTemplate(d, wv, lp, wp != null ? wp.getPlane() : wv.getPlane());
		}
		d.put("worldview", wv.getId());
		d.put("animation", a.getAnimation());
		d.put("pose_animation", a.getPoseAnimation());
		List<Integer> spotAnims = new ArrayList<>();
		if (a.getSpotAnims() != null)
		{
			for (ActorSpotAnim s : a.getSpotAnims())
			{
				spotAnims.add(s.getId());
			}
		}
		if (!spotAnims.isEmpty())
		{
			d.put("spot_anims", spotAnims);
		}
		d.put("orientation", a.getCurrentOrientation());
		Actor interacting = a.getInteracting();
		if (interacting != null)
		{
			d.put("interacting", clean(interacting.getName()));
		}
		if (a.getHealthScale() > 0)
		{
			d.put("health", new int[]{a.getHealthRatio(), a.getHealthScale()});
		}
		String overhead = a.getOverheadText();
		if (!isBlank(overhead))
		{
			d.put("overhead_text", clean(overhead));
		}
		putDistance(d, playerWp, wp);
	}

	private void collectScene(WorldView wv, Rectangle viewport, WorldPoint playerWp, List<Target> tilesOut,
		List<Target> objectsOut, List<Target> itemsOut)
	{
		Scene scene = wv.getScene();
		if (scene == null)
		{
			return;
		}
		Tile[][][] all = scene.getTiles();
		int plane = wv.getPlane();
		if (all == null || plane < 0 || plane >= all.length)
		{
			return;
		}
		Tile[][] level = all[plane];
		CollisionData[] collision = wv.getCollisionMaps();
		int[][] flags = collision != null && plane < collision.length && collision[plane] != null
			? collision[plane].getFlags() : null;

		for (int x = 0; x < level.length; x++)
		{
			for (int y = 0; y < level[x].length; y++)
			{
				Tile tile = level[x][y];
				if (tile == null)
				{
					continue;
				}
				LocalPoint lp = tile.getLocalLocation();
				Polygon poly = lp != null ? Perspective.getCanvasTilePoly(client, lp) : null;
				if (poly == null || !poly.getBounds().intersects(viewport))
				{
					continue;
				}

				tilesOut.add(tileTarget(wv, tile, lp, poly, flags, x, y, playerWp));

				for (GameObject go : safe(tile.getGameObjects()))
				{
					if (go == null || go.getRenderable() instanceof Actor)
					{
						continue;
					}
					net.runelite.api.Point min = go.getSceneMinLocation();
					if (min != null && (min.getX() != x || min.getY() != y))
					{
						continue;
					}
					addObject(objectsOut, wv, go, "GAME_OBJECT", viewport, playerWp);
				}
				addObject(objectsOut, wv, tile.getWallObject(), "WALL", viewport, playerWp);
				addObject(objectsOut, wv, tile.getDecorativeObject(), "DECORATIVE", viewport, playerWp);
				addObject(objectsOut, wv, tile.getGroundObject(), "GROUND", viewport, playerWp);

				List<TileItem> items = tile.getGroundItems();
				if (items != null && !items.isEmpty())
				{
					ItemLayer layer = tile.getItemLayer();
					Shape shape = layer != null ? layer.getClickbox() : null;
					if (shape == null)
					{
						shape = poly;
					}
					for (TileItem item : items)
					{
						if (item != null)
						{
							itemsOut.add(groundItemTarget(wv, tile, item, shape, playerWp));
						}
					}
				}
			}
		}
	}

	private Target tileTarget(WorldView wv, Tile tile, LocalPoint lp, Polygon poly, int[][] flags, int x, int y,
		WorldPoint playerWp)
	{
		WorldPoint wp = tile.getWorldLocation();
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("type", "TILE");
		d.put("world_point", point(wp));
		d.put("scene", new int[]{x, y});
		d.put("worldview", wv.getId());
		if (wp != null)
		{
			d.put("region_id", wp.getRegionID());
			d.put("region_local", new int[]{wp.getRegionX(), wp.getRegionY(), wp.getPlane()});
		}
		putTemplate(d, wv, lp, tile.getPlane());
		if (flags != null && x < flags.length && y < flags[x].length)
		{
			d.put("collision_flags", String.format("0x%08X", flags[x][y]));
		}
		try
		{
			d.put("height", Perspective.getTileHeight(client, lp, tile.getPlane()));
		}
		catch (RuntimeException ignored)
		{
		}
		putDistance(d, playerWp, wp);
		String label = "Tile " + (wp != null ? wp.getX() + ", " + wp.getY() + ", " + wp.getPlane() : x + ", " + y);
		return new Target(Target.Kind.TILE, label, poly, d);
	}

	private void addObject(List<Target> out, WorldView wv, TileObject obj, String kind, Rectangle viewport,
		WorldPoint playerWp)
	{
		if (obj == null)
		{
			return;
		}
		Shape shape = obj.getClickbox();
		if (shape == null && obj instanceof GameObject)
		{
			shape = ((GameObject) obj).getConvexHull();
		}
		if (shape == null)
		{
			shape = obj.getCanvasTilePoly();
		}
		if (shape == null || !shape.getBounds().intersects(viewport))
		{
			return;
		}

		int id = obj.getId();
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("type", "OBJECT");
		d.put("object_kind", kind);
		d.put("id", id);
		String name = "";
		ObjectComposition comp = client.getObjectDefinition(id);
		if (comp != null)
		{
			name = clean(comp.getName());
			d.put("name", name);
			List<String> actions = actions(comp.getActions());
			if (comp.getImpostorIds() != null)
			{
				ObjectComposition impostor = comp.getImpostor();
				if (impostor != null)
				{
					d.put("impostor_id", impostor.getId());
					d.put("impostor_name", clean(impostor.getName()));
					actions = actions(impostor.getActions());
					if (name.isEmpty() || "null".equals(name))
					{
						name = clean(impostor.getName());
					}
				}
				if (comp.getVarbitId() >= 0)
				{
					d.put("multiloc_varbit", comp.getVarbitId());
				}
				if (comp.getVarPlayerId() >= 0)
				{
					d.put("multiloc_varp", comp.getVarPlayerId());
				}
			}
			if (!actions.isEmpty())
			{
				d.put("actions", actions);
			}
		}
		WorldPoint wp = obj.getWorldLocation();
		LocalPoint lp = obj.getLocalLocation();
		d.put("world_point", point(wp));
		if (lp != null)
		{
			d.put("scene", new int[]{lp.getSceneX(), lp.getSceneY()});
			putTemplate(d, wv, lp, obj.getPlane());
		}
		d.put("worldview", wv.getId());

		int config = -1;
		Renderable renderable = null;
		if (obj instanceof GameObject)
		{
			GameObject go = (GameObject) obj;
			d.put("size", new int[]{go.sizeX(), go.sizeY()});
			d.put("orientation", go.getOrientation());
			config = go.getConfig();
			renderable = go.getRenderable();
		}
		else if (obj instanceof WallObject)
		{
			config = ((WallObject) obj).getConfig();
			renderable = ((WallObject) obj).getRenderable1();
		}
		else if (obj instanceof DecorativeObject)
		{
			config = ((DecorativeObject) obj).getConfig();
			renderable = ((DecorativeObject) obj).getRenderable();
		}
		else if (obj instanceof GroundObject)
		{
			config = ((GroundObject) obj).getConfig();
			renderable = ((GroundObject) obj).getRenderable();
		}
		if (config >= 0)
		{
			d.put("loc_shape", config & 0x1F);
			d.put("loc_rotation", (config >>> 6) & 3);
		}
		if (renderable instanceof DynamicObject)
		{
			Animation anim = ((DynamicObject) renderable).getAnimation();
			if (anim != null)
			{
				d.put("animation", anim.getId());
			}
		}
		putDistance(d, playerWp, wp);

		String label = "Object " + (name.isEmpty() ? "?" : name) + " (" + id + ")";
		out.add(new Target(Target.Kind.OBJECT, label, shape, d));
	}

	private Target groundItemTarget(WorldView wv, Tile tile, TileItem item, Shape shape, WorldPoint playerWp)
	{
		String name = itemName(item.getId());
		WorldPoint wp = tile.getWorldLocation();
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("type", "GROUND_ITEM");
		d.put("id", item.getId());
		d.put("name", name);
		d.put("quantity", item.getQuantity());
		d.put("ownership", item.getOwnership());
		d.put("private", item.isPrivate());
		d.put("visible_time", item.getVisibleTime());
		d.put("despawn_time", item.getDespawnTime());
		d.put("world_point", point(wp));
		putTemplate(d, wv, tile.getLocalLocation(), tile.getPlane());
		d.put("worldview", wv.getId());
		putDistance(d, playerWp, wp);
		String label = "Ground item " + name + " (" + item.getId() + ")" + (item.getQuantity() > 1 ? " x" + item.getQuantity() : "");
		return new Target(Target.Kind.GROUND_ITEM, label, shape, d);
	}

	private void putTemplate(Map<String, Object> d, WorldView wv, LocalPoint lp, int plane)
	{
		if (lp == null || !wv.isTopLevel() || !wv.isInstance())
		{
			return;
		}
		try
		{
			WorldPoint template = WorldPoint.fromLocalInstance(client, lp, plane);
			if (template != null)
			{
				d.put("template_point", point(template));
				d.put("template_region_id", template.getRegionID());
			}
		}
		catch (RuntimeException ignored)
		{
		}
	}

	private static void putDistance(Map<String, Object> d, WorldPoint from, WorldPoint to)
	{
		if (from != null && to != null && from.getPlane() == to.getPlane())
		{
			d.put("distance", from.distanceTo(to));
		}
	}

	private Map<String, Object> clientInfo(BufferedImage frame, int canvasWidth, int canvasHeight, Rectangle viewport)
	{
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("revision", client.getRevision());
		d.put("world", client.getWorld());
		d.put("game_state", String.valueOf(client.getGameState()));
		d.put("tick", client.getTickCount());
		d.put("gpu", client.isGpu());
		d.put("fps", client.getFPS());
		d.put("canvas", new int[]{canvasWidth, canvasHeight});
		d.put("image", new int[]{frame.getWidth(), frame.getHeight()});
		d.put("stretched", client.isStretchedEnabled());
		d.put("viewport", rect(viewport));
		return d;
	}

	private Map<String, Object> cameraInfo()
	{
		Map<String, Object> d = new LinkedHashMap<>();
		d.put("yaw", client.getCameraYaw());
		d.put("pitch", client.getCameraPitch());
		d.put("scale", client.getScale());
		d.put("x", client.getCameraX());
		d.put("y", client.getCameraY());
		d.put("z", client.getCameraZ());
		return d;
	}

	private Map<String, Object> playerInfo(Player local)
	{
		Map<String, Object> d = new LinkedHashMap<>();
		if (local == null)
		{
			return d;
		}
		WorldView wv = local.getWorldView();
		WorldPoint wp = local.getWorldLocation();
		LocalPoint lp = local.getLocalLocation();
		d.put("name", clean(local.getName()));
		d.put("combat_level", local.getCombatLevel());
		d.put("world_point", point(wp));
		if (wp != null)
		{
			d.put("region_id", wp.getRegionID());
			d.put("region_local", new int[]{wp.getRegionX(), wp.getRegionY(), wp.getPlane()});
		}
		if (lp != null)
		{
			d.put("scene", new int[]{lp.getSceneX(), lp.getSceneY()});
			if (wv != null)
			{
				putTemplate(d, wv, lp, wp != null ? wp.getPlane() : wv.getPlane());
			}
		}
		if (wv != null)
		{
			d.put("worldview", wv.getId());
			d.put("instanced", wv.isInstance());
		}
		if (wv != null)
		{
			d.put("map_regions", wv.getMapRegions());
		}
		d.put("animation", local.getAnimation());
		d.put("pose_animation", local.getPoseAnimation());
		d.put("orientation", local.getCurrentOrientation());
		Actor interacting = local.getInteracting();
		if (interacting != null)
		{
			d.put("interacting", clean(interacting.getName()));
		}
		d.put("run_energy", client.getEnergy() / 100);
		LocalPoint dest = client.getLocalDestinationLocation();
		if (dest != null && wv != null)
		{
			d.put("destination", point(WorldPoint.fromLocal(client, dest)));
		}
		return d;
	}

	private List<Map<String, Object>> menuInfo()
	{
		List<Map<String, Object>> out = new ArrayList<>();
		MenuEntry[] entries = client.getMenu().getMenuEntries();
		if (entries == null)
		{
			return out;
		}
		for (int i = entries.length - 1; i >= 0 && out.size() < 12; i--)
		{
			MenuEntry e = entries[i];
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("option", clean(e.getOption()));
			m.put("target", clean(e.getTarget()));
			m.put("action", String.valueOf(e.getType()));
			m.put("id", e.getIdentifier());
			out.add(m);
		}
		return out;
	}

	private List<Map<String, Object>> containerInfo(int containerId)
	{
		List<Map<String, Object>> out = new ArrayList<>();
		ItemContainer container = client.getItemContainer(containerId);
		if (container == null)
		{
			return out;
		}
		Item[] items = container.getItems();
		for (int slot = 0; slot < items.length; slot++)
		{
			Item item = items[slot];
			if (item == null || item.getId() < 0)
			{
				continue;
			}
			Map<String, Object> m = new LinkedHashMap<>();
			m.put("slot", slot);
			m.put("id", item.getId());
			m.put("name", itemName(item.getId()));
			m.put("quantity", item.getQuantity());
			out.add(m);
		}
		return out;
	}

	private Map<String, Object> skillsInfo()
	{
		Map<String, Object> out = new LinkedHashMap<>();
		for (Skill skill : Skill.values())
		{
			out.put(skill.getName(), new int[]{client.getBoostedSkillLevel(skill), client.getRealSkillLevel(skill)});
		}
		return out;
	}

	private Map<String, Integer> varps()
	{
		Map<String, Integer> out = new LinkedHashMap<>();
		int[] varps = client.getVarps();
		if (varps == null)
		{
			return out;
		}
		for (int i = 0; i < varps.length; i++)
		{
			if (varps[i] != 0)
			{
				out.put(Integer.toString(i), varps[i]);
			}
		}
		return out;
	}

	private String itemName(int id)
	{
		try
		{
			ItemComposition comp = client.getItemDefinition(id);
			return comp != null ? clean(comp.getName()) : "?";
		}
		catch (RuntimeException e)
		{
			return "?";
		}
	}

	private static <T> Collection<T> safe(T[] array)
	{
		return array == null ? new ArrayList<>() : Arrays.asList(array);
	}

	private static List<String> actions(String[] raw)
	{
		List<String> out = new ArrayList<>();
		if (raw != null)
		{
			for (String a : raw)
			{
				if (!isBlank(a))
				{
					out.add(clean(a));
				}
			}
		}
		return out;
	}

	public static int[] point(WorldPoint wp)
	{
		return wp == null ? null : new int[]{wp.getX(), wp.getY(), wp.getPlane()};
	}

	private static int[] point(net.runelite.api.Point p)
	{
		return p == null ? null : new int[]{p.getX(), p.getY()};
	}

	public static int[] rect(Rectangle r)
	{
		return new int[]{r.x, r.y, r.width, r.height};
	}

	private static String widgetTypeName(int type)
	{
		switch (type)
		{
			case WidgetType.LAYER:
				return "LAYER";
			case WidgetType.RECTANGLE:
				return "RECTANGLE";
			case WidgetType.TEXT:
				return "TEXT";
			case WidgetType.GRAPHIC:
				return "GRAPHIC";
			case WidgetType.MODEL:
				return "MODEL";
			case WidgetType.TEXT_INVENTORY:
				return "TEXT_INVENTORY";
			case WidgetType.LINE:
				return "LINE";
			default:
				return "TYPE_" + type;
		}
	}

	private static boolean isBlank(String s)
	{
		return s == null || s.trim().isEmpty();
	}

	public static String clean(String s)
	{
		if (s == null)
		{
			return "";
		}
		return Text.removeTags(s).replace(' ', ' ').trim();
	}

	public static String truncate(String s, int max)
	{
		return s.length() <= max ? s : s.substring(0, max - 1) + "…";
	}
}
