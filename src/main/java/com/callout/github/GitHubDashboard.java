package com.callout.github;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.callout.report.ReportExporter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * Publishes a finished report to the player's own GitHub dashboard repository:
 * bugs/{id}/marked.png, clean.png and report.json, plus its line in bugs/index.json.
 */
public final class GitHubDashboard
{
	static final String FORMAT = "callout-dashboard/1";
	static final String INDEX = "bugs/index.json";
	private static final int INDEX_ATTEMPTS = 4;
	private static final int SUMMARY_MAX = 140;

	private final GitHubApi api;
	private final Gson gson;

	public GitHubDashboard(GitHubApi api, Gson gson)
	{
		this.api = api;
		this.gson = gson.newBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create();
	}

	public static final class Bug
	{
		public final String id;
		public final String title;
		public final String priority;
		public final String category;
		public final String createdAt;

		public Bug(String id, String title, String priority, String category, String createdAt)
		{
			this.id = id;
			this.title = title;
			this.priority = priority;
			this.category = category;
			this.createdAt = createdAt;
		}
	}

	/**
	 * Uploads the three report files, then adds the bug to the index. Throws on the first failure.
	 */
	public void publish(String token, String repo, Bug bug, Map<String, byte[]> files) throws IOException
	{
		JsonObject base = gson.fromJson(new String(files.get(ReportExporter.JSON), StandardCharsets.UTF_8), JsonObject.class);
		JsonObject report = report(base, bug);
		String dir = "bugs/" + bug.id + "/";
		String message = "Add bug " + bug.id;
		api.putFile(token, repo, dir + "marked.png", files.get(ReportExporter.ANNOTATED), message + " (marked screenshot)", null);
		api.putFile(token, repo, dir + "clean.png", files.get(ReportExporter.CLEAN), message + " (clean screenshot)", null);
		api.putFile(token, repo, dir + "report.json", gson.toJson(report).getBytes(StandardCharsets.UTF_8), message, null);
		addToIndex(token, repo, indexEntry(report));
	}

	private void addToIndex(String token, String repo, JsonObject entry) throws IOException
	{
		for (int attempt = 1; ; attempt++)
		{
			GitHubApi.FileInfo current = api.getFile(token, repo, INDEX);
			JsonObject index = withBug(current == null ? null : parse(current.content), entry);
			try
			{
				api.putFile(token, repo, INDEX, gson.toJson(index).getBytes(StandardCharsets.UTF_8),
					"Index bug " + entry.get("id").getAsString(), current == null ? null : current.sha);
				return;
			}
			catch (GitHubApi.Failure f)
			{
				boolean changedMeanwhile = f.status == 409 || f.status == 422;
				if (!changedMeanwhile || attempt >= INDEX_ATTEMPTS)
				{
					throw f;
				}
			}
		}
	}

	private JsonElement parse(byte[] content)
	{
		try
		{
			return gson.fromJson(new String(content, StandardCharsets.UTF_8), JsonElement.class);
		}
		catch (RuntimeException e)
		{
			return null;
		}
	}

	/**
	 * The dashboard's report.json: the plugin's own report with the tracking fields in front.
	 */
	static JsonObject report(JsonObject base, Bug bug)
	{
		JsonObject out = new JsonObject();
		out.addProperty("id", bug.id);
		out.addProperty("status", "open");
		out.addProperty("createdAt", bug.createdAt);
		out.addProperty("updatedAt", bug.createdAt);
		out.addProperty("title", bug.title);
		out.addProperty("priority", bug.priority);
		out.addProperty("category", bug.category);
		out.add("notes", new JsonArray());
		out.add("claudeNotes", new JsonArray());
		for (Map.Entry<String, JsonElement> e : base.entrySet())
		{
			if (!out.has(e.getKey()) && !"files".equals(e.getKey()))
			{
				out.add(e.getKey(), e.getValue());
			}
		}
		JsonObject files = new JsonObject();
		files.addProperty("marked", "marked.png");
		files.addProperty("clean", "clean.png");
		out.add("files", files);
		return out;
	}

	static JsonObject indexEntry(JsonObject report)
	{
		JsonObject e = new JsonObject();
		for (String key : new String[]{"id", "title", "status", "priority", "category", "createdAt", "updatedAt", "reporter"})
		{
			e.add(key, report.has(key) ? report.get(key) : null);
		}
		JsonArray marks = report.has("annotations") && report.get("annotations").isJsonArray()
			? report.getAsJsonArray("annotations") : new JsonArray();
		e.addProperty("marks", marks.size());
		e.addProperty("summary", firstNote(marks));
		e.addProperty("where", where(report));
		if (report.has("tags") && report.get("tags").isJsonArray())
		{
			e.add("tags", report.get("tags"));
		}
		return e;
	}

	/**
	 * Adds the entry to the top of the index, replacing an older entry with the same id. Anything
	 * unreadable starts a fresh index rather than blocking the upload.
	 */
	static JsonObject withBug(JsonElement existing, JsonObject entry)
	{
		JsonArray old = new JsonArray();
		JsonObject index = new JsonObject();
		if (existing != null && existing.isJsonObject() && existing.getAsJsonObject().has("bugs")
			&& existing.getAsJsonObject().get("bugs").isJsonArray())
		{
			for (Map.Entry<String, JsonElement> e : existing.getAsJsonObject().entrySet())
			{
				if (!"bugs".equals(e.getKey()))
				{
					index.add(e.getKey(), e.getValue());
				}
			}
			old = existing.getAsJsonObject().getAsJsonArray("bugs");
		}
		else if (existing != null && existing.isJsonArray())
		{
			old = existing.getAsJsonArray();
		}
		if (!index.has("format"))
		{
			index.addProperty("format", FORMAT);
		}
		JsonArray bugs = new JsonArray();
		bugs.add(entry);
		String id = entry.get("id").getAsString();
		for (JsonElement b : old)
		{
			boolean same = b.isJsonObject() && b.getAsJsonObject().has("id")
				&& id.equals(b.getAsJsonObject().get("id").getAsString());
			if (!same)
			{
				bugs.add(b);
			}
		}
		index.add("bugs", bugs);
		return index;
	}

	private static String firstNote(JsonArray marks)
	{
		for (JsonElement m : marks)
		{
			if (m.isJsonObject() && m.getAsJsonObject().has("note") && !m.getAsJsonObject().get("note").isJsonNull())
			{
				String note = m.getAsJsonObject().get("note").getAsString().trim().replace('\n', ' ');
				if (!note.isEmpty())
				{
					return note.length() > SUMMARY_MAX ? note.substring(0, SUMMARY_MAX - 3) + "..." : note;
				}
			}
		}
		return "";
	}

	private static String where(JsonObject report)
	{
		if (!report.has("player") || !report.get("player").isJsonObject())
		{
			return "";
		}
		JsonObject player = report.getAsJsonObject("player");
		if (!player.has("world_point") || !player.get("world_point").isJsonArray())
		{
			return "";
		}
		StringBuilder sb = new StringBuilder();
		for (JsonElement c : player.getAsJsonArray("world_point"))
		{
			if (sb.length() > 0)
			{
				sb.append(", ");
			}
			sb.append(c.getAsString());
		}
		return sb.toString();
	}
}
