package com.callout.report;

import com.google.gson.Gson;
import com.callout.capture.CaptureSnapshot;
import com.callout.capture.SnapshotCollector;
import com.callout.capture.Target;
import com.callout.editor.Annotation;
import com.callout.editor.AnnotationPainter;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageOutputStream;

/**
 * Turns a finished edit into the files that make up one report folder.
 */
public final class ReportExporter
{
	public static final String FORMAT = "callout-report/1";
	private static final int MAX_SHARP_SIDE = 1600;
	public static final String ANNOTATED = "screenshot.png";
	public static final String CLEAN = "clean.png";
	public static final String JSON = "report.json";
	public static final String README = "README.md";

	private static final int MAX_CONTEXT_OBJECTS = 200;
	private static final DateTimeFormatter FOLDER_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss", Locale.ROOT);
	private static final DateTimeFormatter SHORT_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.ROOT);
	private static final DateTimeFormatter READABLE_TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss z", Locale.ROOT);

	private final Gson gson;
	private final String pluginVersion;

	public ReportExporter(Gson gson, String pluginVersion)
	{
		this.gson = gson.newBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create();
		this.pluginVersion = pluginVersion;
	}

	public static String reportId(ReportRequest r)
	{
		String id = r.snapshot.capturedAt.format(FOLDER_TIME);
		String slug = slug(r.title);
		return slug.isEmpty() ? id : id + "_" + slug;
	}

	public Map<String, byte[]> export(ReportRequest r) throws IOException
	{
		CaptureSnapshot s = r.snapshot;
		Map<String, byte[]> files = new LinkedHashMap<>();
		files.put(ANNOTATED, png(annotated(r)));
		files.put(CLEAN, png(s.frame));
		files.put(JSON, gson.toJson(json(r)).getBytes(StandardCharsets.UTF_8));
		files.put(README, readme(r).getBytes(StandardCharsets.UTF_8));
		return files;
	}

	private static BufferedImage annotated(ReportRequest r)
	{
		CaptureSnapshot s = r.snapshot;
		int scale = exportScale(s);
		int w = s.canvasWidth * scale;
		int h = s.canvasHeight * scale;
		BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
		Graphics2D g = out.createGraphics();
		try
		{
			boolean evenScale = w % s.frame.getWidth() == 0 && h % s.frame.getHeight() == 0
				&& w / s.frame.getWidth() == h / s.frame.getHeight();
			g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, evenScale
				? RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR
				: RenderingHints.VALUE_INTERPOLATION_BICUBIC);
			g.drawImage(s.frame, 0, 0, w, h, null);
			g.scale(scale, scale);
			AnnotationPainter.Style style = AnnotationPainter.Style.export();
			AnnotationPainter.prepare(g, style);
			AnnotationPainter.paint(g, r.annotations, s.canvasWidth, s.canvasHeight, -1, style);
		}
		finally
		{
			g.dispose();
		}
		return out;
	}

	/**
	 * Small clients are drawn at double size so notes stay sharp; big ones are already sharp enough and
	 * doubling them would make the upload slow.
	 */
	static int exportScale(CaptureSnapshot s)
	{
		return Math.max(s.canvasWidth, s.canvasHeight) <= MAX_SHARP_SIDE ? 2 : 1;
	}

	private static byte[] png(BufferedImage image) throws IOException
	{
		ImageWriter writer = ImageIO.getImageWritersByFormatName("png").next();
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		try (ImageOutputStream ios = ImageIO.createImageOutputStream(out))
		{
			writer.setOutput(ios);
			ImageWriteParam param = writer.getDefaultWriteParam();
			if (param.canWriteCompressed())
			{
				param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
				param.setCompressionQuality(0f);
			}
			writer.write(null, new IIOImage(image, null, null), param);
		}
		finally
		{
			writer.dispose();
		}
		return out.toByteArray();
	}

	private Map<String, Object> json(ReportRequest r)
	{
		CaptureSnapshot s = r.snapshot;
		Map<String, Object> root = new LinkedHashMap<>();
		root.put("format", FORMAT);
		root.put("report_id", reportId(r));
		root.put("title", r.title);
		root.put("category", r.category);
		root.put("priority", r.priority);
		root.put("reporter", s.playerName);
		root.put("captured_at", s.capturedAt.toInstant().toString());
		root.put("captured_at_local", s.capturedAt.toOffsetDateTime().toString());
		root.put("plugin_version", pluginVersion);
		if (!r.tags.isEmpty())
		{
			root.put("tags", new ArrayList<>(r.tags));
		}
		root.putAll(r.extra);
		root.put("coordinates_note", "screen_bounds, from and to are game canvas pixels. "
			+ "screenshot.png is drawn at " + exportScale(s) + "x canvas size; clean.png is the client's own frame.");

		List<Map<String, Object>> annotations = new ArrayList<>();
		for (int i = 0; i < r.annotations.size(); i++)
		{
			annotations.add(annotationJson(i + 1, r.annotations.get(i)));
		}
		root.put("annotations", annotations);
		root.putAll(s.context);

		Map<String, Object> around = new LinkedHashMap<>();
		around.put("visible_npcs", dataOf(s.actors, Target.Kind.NPC, Integer.MAX_VALUE));
		around.put("visible_players", dataOf(s.actors, Target.Kind.PLAYER, Integer.MAX_VALUE));
		around.put("visible_ground_items", dataOf(s.groundItems, Target.Kind.GROUND_ITEM, Integer.MAX_VALUE));
		around.put("visible_objects", dataOf(s.objects, Target.Kind.OBJECT, MAX_CONTEXT_OBJECTS));
		root.put("surrounding_context", around);

		Map<String, Object> files = new LinkedHashMap<>();
		files.put("annotated", ANNOTATED);
		files.put("clean", CLEAN);
		root.put("files", files);
		return root;
	}

	private static Map<String, Object> annotationJson(int badge, Annotation a)
	{
		Map<String, Object> m = new LinkedHashMap<>();
		m.put("badge", badge);
		switch (a.type)
		{
			case TARGET:
				m.put("type", a.target.data.get("type"));
				m.put("label", a.target.label);
				m.put("note", a.note);
				m.put("screen_bounds", SnapshotCollector.rect(a.target.bounds));
				copyData(m, a.target.data);
				break;
			case ARROW:
				m.put("type", "ARROW");
				m.put("note", a.note);
				m.put("from", new int[]{a.from.x, a.from.y});
				m.put("to", new int[]{a.to.x, a.to.y});
				if (a.target != null)
				{
					Map<String, Object> at = new LinkedHashMap<>();
					at.put("label", a.target.label);
					at.put("screen_bounds", SnapshotCollector.rect(a.target.bounds));
					at.putAll(a.target.data);
					m.put("points_at", at);
				}
				break;
			case POINT:
				m.put("type", "POINT");
				m.put("note", a.note);
				m.put("screen_point", new int[]{a.from.x, a.from.y});
				break;
			case NOTE:
				m.put("type", "NOTE");
				m.put("note", a.note);
				break;
		}
		return m;
	}

	private static void copyData(Map<String, Object> into, Map<String, Object> data)
	{
		for (Map.Entry<String, Object> e : data.entrySet())
		{
			if (!"type".equals(e.getKey()))
			{
				into.put(e.getKey(), e.getValue());
			}
		}
	}

	private static List<Map<String, Object>> dataOf(List<Target> targets, Target.Kind kind, int max)
	{
		List<Target> filtered = new ArrayList<>();
		for (Target t : targets)
		{
			if (t.kind == kind)
			{
				filtered.add(t);
			}
		}
		filtered.sort(Comparator.comparingInt(t -> distance(t.data)));
		List<Map<String, Object>> out = new ArrayList<>();
		for (Target t : filtered)
		{
			if (out.size() >= max)
			{
				break;
			}
			Map<String, Object> m = new LinkedHashMap<>(t.data);
			m.put("screen_bounds", SnapshotCollector.rect(t.bounds));
			out.add(m);
		}
		return out;
	}

	private static int distance(Map<String, Object> data)
	{
		Object d = data.get("distance");
		return d instanceof Integer ? (Integer) d : Integer.MAX_VALUE;
	}

	private static String readme(ReportRequest r)
	{
		StringBuilder md = new StringBuilder();
		md.append("# ").append(title(r)).append("\n\n");
		md.append(summary(r));
		md.append("![Marked-up screenshot](").append(ANNOTATED).append(")\n\n");
		md.append(marks(r));
		md.append("[Clean screenshot](").append(CLEAN).append(") · [report.json](").append(JSON).append(")\n");
		return md.toString();
	}

	private static String where(CaptureSnapshot s)
	{
		Object player = s.context.get("player");
		if (!(player instanceof Map))
		{
			return "";
		}
		Map<?, ?> p = (Map<?, ?>) player;
		StringBuilder sb = new StringBuilder(coords(p.get("world_point")));
		if (p.get("region_id") != null)
		{
			sb.append(" (region ").append(p.get("region_id")).append(')');
		}
		if (p.get("template_point") != null)
		{
			sb.append(", instance template ").append(coords(p.get("template_point")));
		}
		return sb.toString();
	}

	public static String reportTitle(ReportRequest r)
	{
		if (!r.title.trim().isEmpty())
		{
			return r.title.trim();
		}
		for (Annotation a : r.annotations)
		{
			if (!a.note.trim().isEmpty())
			{
				String note = a.note.trim();
				return r.category + ": " + (note.length() > 80 ? note.substring(0, 77) + "..." : note);
			}
		}
		return r.category + " report " + r.snapshot.capturedAt.format(SHORT_TIME);
	}

	private static String title(ReportRequest r)
	{
		return r.title.isEmpty() ? r.category + " report" : escape(r.title);
	}

	private static String summary(ReportRequest r)
	{
		CaptureSnapshot s = r.snapshot;
		StringBuilder md = new StringBuilder();
		md.append("**Category:** ").append(escape(r.category))
			.append(" · **Priority:** ").append(r.priority)
			.append(" · **Captured:** ").append(s.capturedAt.format(READABLE_TIME));
		if (s.playerName != null)
		{
			md.append(" · **Player:** ").append(escape(s.playerName));
		}
		md.append("\n\n");

		String where = where(s);
		if (!where.isEmpty())
		{
			md.append("**Where:** ").append(where).append("\n\n");
		}
		return md.toString();
	}

	private static String marks(ReportRequest r)
	{
		if (r.annotations.isEmpty())
		{
			return "";
		}
		StringBuilder md = new StringBuilder("| # | What | Note |\n|---|---|---|\n");
		for (int i = 0; i < r.annotations.size(); i++)
		{
			Annotation a = r.annotations.get(i);
			md.append("| ").append(i + 1).append(" | ").append(escape(describe(a))).append(" | ")
				.append(escape(a.note)).append(" |\n");
		}
		return md.append('\n').toString();
	}

	private static String describe(Annotation a)
	{
		switch (a.type)
		{
			case TARGET:
				return a.target.kind == Target.Kind.TILE ? a.target.label : a.target.label + where(a.target.data);
			case ARROW:
				return "Arrow" + (a.target != null ? " to " + a.target.label + where(a.target.data) : "");
			case NOTE:
				return "Note";
			default:
				return "Point at " + a.from.x + ", " + a.from.y;
		}
	}

	private static String where(Map<String, Object> data)
	{
		Object wp = data.get("world_point");
		return wp != null ? " at " + coords(wp) : "";
	}

	private static String coords(Object value)
	{
		if (value instanceof int[])
		{
			int[] c = (int[]) value;
			StringBuilder sb = new StringBuilder();
			for (int i = 0; i < c.length; i++)
			{
				if (i > 0)
				{
					sb.append(", ");
				}
				sb.append(c[i]);
			}
			return sb.toString();
		}
		return String.valueOf(value);
	}

	private static String escape(String s)
	{
		return s == null ? "" : s.replace("|", "\\|").replace("<", "&lt;").replace("\n", " ");
	}

	static String slug(String title)
	{
		String s = title == null ? "" : title.toLowerCase(Locale.ROOT)
			.replaceAll("[^a-z0-9]+", "-")
			.replaceAll("^-+|-+$", "");
		if (s.length() > 40)
		{
			s = s.substring(0, 40).replaceAll("-+$", "");
		}
		return s;
	}
}
