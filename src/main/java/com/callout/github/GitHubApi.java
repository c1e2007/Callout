package com.callout.github;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import okhttp3.FormBody;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import okhttp3.ResponseBody;

/**
 * The few GitHub calls the dashboard needs: the Contents API for files, repository and Pages setup,
 * and the device login that lets a player sign in through their browser.
 */
public final class GitHubApi
{
	public static final HttpUrl API = HttpUrl.get("https://api.github.com/");
	public static final HttpUrl WEB = HttpUrl.get("https://github.com/");
	static final Pattern REPO = Pattern.compile("[A-Za-z0-9-]{1,39}/[A-Za-z0-9._-]{1,100}");
	private static final MediaType JSON = MediaType.get("application/json; charset=utf-8");
	private static final String USER_AGENT = "Callout-RuneLite-Plugin";

	private final OkHttpClient http;
	private final Gson gson;
	private final HttpUrl api;
	private final HttpUrl web;

	public GitHubApi(OkHttpClient http, Gson gson, HttpUrl api, HttpUrl web)
	{
		this.http = http;
		this.gson = gson;
		this.api = api;
		this.web = web;
	}

	static final class Failure extends IOException
	{
		final int status;

		Failure(int status, String message)
		{
			super(message);
			this.status = status;
		}
	}

	static final class FileInfo
	{
		final String sha;
		final byte[] content;

		FileInfo(String sha, byte[] content)
		{
			this.sha = sha;
			this.content = content;
		}
	}

	/**
	 * Accepts owner/repo as well as a pasted repository link, with or without https, www or .git.
	 */
	public static String normalizeRepo(String field)
	{
		if (field == null)
		{
			return "";
		}
		String repo = field.trim();
		repo = repo.replaceFirst("(?i)^https?://", "").replaceFirst("(?i)^(www\\.)?github\\.com/", "");
		while (repo.endsWith("/"))
		{
			repo = repo.substring(0, repo.length() - 1);
		}
		if (repo.toLowerCase(Locale.ROOT).endsWith(".git"))
		{
			repo = repo.substring(0, repo.length() - 4);
		}
		return repo;
	}

	public static boolean validRepo(String repo)
	{
		return repo != null && REPO.matcher(repo.trim()).matches();
	}

	/**
	 * Reads a file from the default branch, or null when it isn't there.
	 */
	FileInfo getFile(String token, String repo, String path) throws IOException
	{
		HttpUrl url = contentsUrl(repo, path);
		JsonObject meta = call(token, new Request.Builder().url(url).get(), true);
		if (meta == null)
		{
			return null;
		}
		String sha = meta.get("sha").getAsString();
		String content = meta.has("content") && !meta.get("content").isJsonNull() ? meta.get("content").getAsString() : "";
		if (!content.isEmpty())
		{
			return new FileInfo(sha, Base64.getMimeDecoder().decode(content));
		}
		Request raw = authed(token, new Request.Builder().url(url).get())
			.header("Accept", "application/vnd.github.raw")
			.build();
		try (Response response = http.newCall(raw).execute())
		{
			if (!response.isSuccessful())
			{
				throw failure(response);
			}
			ResponseBody body = response.body();
			return new FileInfo(sha, body == null ? new byte[0] : body.bytes());
		}
	}

	/**
	 * Creates or replaces a file. sha must be the current file's sha when replacing it, or null when
	 * creating it; GitHub answers 409 or 422 if someone else changed the file in between.
	 */
	void putFile(String token, String repo, String path, byte[] content, String message, String sha) throws IOException
	{
		JsonObject body = new JsonObject();
		body.addProperty("message", message);
		body.addProperty("content", Base64.getEncoder().encodeToString(content));
		if (sha != null)
		{
			body.addProperty("sha", sha);
		}
		call(token, new Request.Builder().url(contentsUrl(repo, path)).put(RequestBody.create(JSON, gson.toJson(body))), false);
	}

	/**
	 * Names of the files and folders at the top of the default branch; empty for an empty repository.
	 */
	List<String> rootNames(String token, String repo) throws IOException
	{
		Request request = authed(token, new Request.Builder().url(repoUrl(repo).addPathSegment("contents").build()).get())
			.header("Accept", "application/vnd.github+json")
			.build();
		try (Response response = http.newCall(request).execute())
		{
			if (response.code() == 404)
			{
				return new ArrayList<>();
			}
			if (!response.isSuccessful())
			{
				throw failure(response);
			}
			ResponseBody body = response.body();
			JsonElement element = gson.fromJson(body == null ? "" : body.string(), JsonElement.class);
			List<String> names = new ArrayList<>();
			if (element != null && element.isJsonArray())
			{
				for (JsonElement entry : element.getAsJsonArray())
				{
					if (entry.isJsonObject() && entry.getAsJsonObject().has("name"))
					{
						names.add(entry.getAsJsonObject().get("name").getAsString());
					}
				}
			}
			return names;
		}
	}

	JsonObject user(String token) throws IOException
	{
		return call(token, new Request.Builder().url(api.newBuilder().addPathSegment("user").build()).get(), false);
	}

	JsonObject repo(String token, String repo) throws IOException
	{
		return call(token, new Request.Builder().url(repoUrl(repo).build()).get(), true);
	}

	JsonObject createRepo(String token, String name, String description) throws IOException
	{
		JsonObject body = new JsonObject();
		body.addProperty("name", name);
		body.addProperty("description", description);
		body.addProperty("private", false);
		body.addProperty("auto_init", true);
		HttpUrl url = api.newBuilder().addPathSegment("user").addPathSegment("repos").build();
		return call(token, new Request.Builder().url(url).post(RequestBody.create(JSON, gson.toJson(body))), false);
	}

	/**
	 * Turns on GitHub Pages for the root of a branch. Already being on counts as success.
	 */
	void enablePages(String token, String repo, String branch) throws IOException
	{
		JsonObject source = new JsonObject();
		source.addProperty("branch", branch);
		source.addProperty("path", "/");
		JsonObject body = new JsonObject();
		body.addProperty("build_type", "legacy");
		body.add("source", source);
		HttpUrl url = repoUrl(repo).addPathSegment("pages").build();
		try
		{
			call(token, new Request.Builder().url(url).post(RequestBody.create(JSON, gson.toJson(body))), false);
		}
		catch (Failure f)
		{
			if (f.status != 409)
			{
				throw f;
			}
		}
	}

	String pagesUrl(String token, String repo) throws IOException
	{
		JsonObject pages = call(token, new Request.Builder().url(repoUrl(repo).addPathSegment("pages").build()).get(), true);
		return pages != null && pages.has("html_url") && !pages.get("html_url").isJsonNull()
			? pages.get("html_url").getAsString() : null;
	}

	JsonObject startDeviceLogin(String clientId, String scope) throws IOException
	{
		RequestBody form = new FormBody.Builder().add("client_id", clientId).add("scope", scope).build();
		HttpUrl url = web.newBuilder().addPathSegment("login").addPathSegment("device").addPathSegment("code").build();
		return form(url, form);
	}

	JsonObject pollDeviceLogin(String clientId, String deviceCode) throws IOException
	{
		RequestBody form = new FormBody.Builder()
			.add("client_id", clientId)
			.add("device_code", deviceCode)
			.add("grant_type", "urn:ietf:params:oauth:grant-type:device_code")
			.build();
		HttpUrl url = web.newBuilder().addPathSegment("login").addPathSegment("oauth").addPathSegment("access_token").build();
		return form(url, form);
	}

	private JsonObject form(HttpUrl url, RequestBody form) throws IOException
	{
		Request request = new Request.Builder().url(url).post(form)
			.header("Accept", "application/json")
			.header("User-Agent", USER_AGENT)
			.build();
		try (Response response = http.newCall(request).execute())
		{
			if (!response.isSuccessful())
			{
				throw failure(response);
			}
			return parse(response);
		}
	}

	private JsonObject call(String token, Request.Builder builder, boolean missingIsNull) throws IOException
	{
		try (Response response = http.newCall(authed(token, builder).header("Accept", "application/vnd.github+json").build()).execute())
		{
			if (missingIsNull && response.code() == 404)
			{
				return null;
			}
			if (!response.isSuccessful())
			{
				throw failure(response);
			}
			return parse(response);
		}
	}

	private Request.Builder authed(String token, Request.Builder builder)
	{
		return builder
			.header("Authorization", "Bearer " + token)
			.header("X-GitHub-Api-Version", "2022-11-28")
			.header("User-Agent", USER_AGENT);
	}

	private JsonObject parse(Response response) throws IOException
	{
		ResponseBody body = response.body();
		String text = body == null ? "" : body.string();
		if (text.isEmpty())
		{
			return new JsonObject();
		}
		JsonElement element = gson.fromJson(text, JsonElement.class);
		return element != null && element.isJsonObject() ? element.getAsJsonObject() : new JsonObject();
	}

	private static Failure failure(Response response)
	{
		String detail = "";
		try
		{
			ResponseBody body = response.body();
			JsonElement json = body == null ? null : new JsonParser().parse(body.string());
			if (json != null && json.isJsonObject() && json.getAsJsonObject().has("message"))
			{
				detail = ": " + json.getAsJsonObject().get("message").getAsString();
			}
		}
		catch (IOException | RuntimeException ignored)
		{
		}
		return new Failure(response.code(), "GitHub answered " + response.code() + detail);
	}

	private HttpUrl.Builder repoUrl(String repo)
	{
		String[] parts = repo.trim().split("/");
		return api.newBuilder().addPathSegment("repos").addPathSegment(parts[0]).addPathSegment(parts[1]);
	}

	private HttpUrl contentsUrl(String repo, String path)
	{
		HttpUrl.Builder b = repoUrl(repo).addPathSegment("contents");
		for (String segment : path.split("/"))
		{
			b.addPathSegment(segment);
		}
		return b.build();
	}
}
