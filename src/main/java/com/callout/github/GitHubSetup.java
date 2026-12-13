package com.callout.github;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.util.Locale;

/**
 * Walks a player through making their own bug dashboard: they sign in to GitHub in their browser
 * with a short code, then the dashboard repository, its page and GitHub Pages are set up for them.
 */
public final class GitHubSetup
{
	/**
	 * The public client id of Callout's GitHub OAuth app (Device Flow on). Empty turns the
	 * browser sign-in off and leaves the manual token fields.
	 */
	public static final String CLIENT_ID = "";
	static final String SCOPE = "public_repo";
	static final String DEFAULT_REPO_NAME = "Callout-Reports";
	private static final String TEMPLATE = "/com/callout/dashboard/";
	private static final String[][] SEED = {
		{"index.html", "index.html"},
		{"bugs/index.json", "bugs/index.json"},
		{"README.md", "README.md"},
		{"CLAUDE.md", "CLAUDE.md"},
	};

	public interface Ui
	{
		void showCode(String code, String verificationUrl);

		void progress(String message);
	}

	public interface Clock
	{
		void sleep(long millis) throws InterruptedException;
	}

	public static final class Result
	{
		public final String repo;
		public final String token;
		public final String pagesUrl;
		public final boolean pagesOn;

		Result(String repo, String token, String pagesUrl, boolean pagesOn)
		{
			this.repo = repo;
			this.token = token;
			this.pagesUrl = pagesUrl;
			this.pagesOn = pagesOn;
		}
	}

	private final GitHubApi api;
	private final String clientId;
	private final Clock clock;

	public GitHubSetup(GitHubApi api, String clientId, Clock clock)
	{
		this.api = api;
		this.clientId = clientId;
		this.clock = clock;
	}

	/**
	 * @param wantedRepo what the player typed in the repository field, used for the repository's name
	 */
	public Result run(String wantedRepo, Ui ui) throws IOException, InterruptedException
	{
		String token = signIn(ui);
		String login = api.user(token).get("login").getAsString();
		String repo = login + "/" + repoName(wantedRepo);

		JsonObject existing = api.repo(token, repo);
		String branch;
		boolean fresh = existing == null;
		if (fresh)
		{
			ui.progress("Making the " + repo + " repository...");
			JsonObject created = api.createRepo(token, repoName(wantedRepo), "Reports from the Callout RuneLite plugin");
			repo = created.get("full_name").getAsString();
			branch = created.has("default_branch") ? created.get("default_branch").getAsString() : "main";
		}
		else
		{
			ui.progress("Using your existing " + repo + " repository...");
			branch = existing.get("default_branch").getAsString();
		}

		ui.progress("Adding the dashboard page...");
		seed(token, repo, fresh);

		boolean pagesOn;
		try
		{
			api.enablePages(token, repo, branch);
			pagesOn = true;
		}
		catch (GitHubApi.Failure f)
		{
			pagesOn = false;
		}
		String pagesUrl = pagesOn ? api.pagesUrl(token, repo) : null;
		if (pagesUrl == null)
		{
			pagesUrl = defaultPagesUrl(repo);
		}
		return new Result(repo, token, pagesUrl, pagesOn);
	}

	private String signIn(Ui ui) throws IOException, InterruptedException
	{
		JsonObject start = api.startDeviceLogin(clientId, SCOPE);
		if (start.has("error"))
		{
			throw new IOException("GitHub wouldn't start the sign-in: " + start.get("error").getAsString());
		}
		String deviceCode = start.get("device_code").getAsString();
		long interval = start.has("interval") ? start.get("interval").getAsLong() : 5;
		long expiresAt = System.currentTimeMillis() + (start.has("expires_in") ? start.get("expires_in").getAsLong() : 900) * 1000;
		ui.showCode(start.get("user_code").getAsString(), start.get("verification_uri").getAsString());

		while (System.currentTimeMillis() < expiresAt)
		{
			clock.sleep(interval * 1000);
			JsonObject poll = api.pollDeviceLogin(clientId, deviceCode);
			if (poll.has("access_token"))
			{
				return poll.get("access_token").getAsString();
			}
			String error = poll.has("error") ? poll.get("error").getAsString() : "";
			switch (error)
			{
				case "authorization_pending":
					break;
				case "slow_down":
					interval = poll.has("interval") ? poll.get("interval").getAsLong() : interval + 5;
					break;
				case "access_denied":
					throw new IOException("The GitHub sign-in was cancelled.");
				case "expired_token":
					throw new IOException("The GitHub code ran out. Tick the setup box to get a new one.");
				default:
					throw new IOException("GitHub sign-in failed: " + (error.isEmpty() ? "no answer" : error));
			}
		}
		throw new IOException("The GitHub code ran out. Tick the setup box to get a new one.");
	}

	private void seed(String token, String repo, boolean fresh) throws IOException
	{
		for (String[] file : SEED)
		{
			String path = file[1];
			GitHubApi.FileInfo current = api.getFile(token, repo, path);
			boolean keep = current != null && !(fresh && "README.md".equals(path));
			if (keep)
			{
				continue;
			}
			api.putFile(token, repo, path, template(file[0]), "Set up the bug dashboard", current == null ? null : current.sha);
		}
	}

	static byte[] template(String name) throws IOException
	{
		try (InputStream in = GitHubSetup.class.getResourceAsStream(TEMPLATE + name))
		{
			if (in == null)
			{
				throw new IOException("The plugin is missing its dashboard template (" + name + ")");
			}
			return in.readAllBytes();
		}
	}

	static String repoName(String wanted)
	{
		if (wanted != null)
		{
			String w = wanted.trim();
			int slash = w.lastIndexOf('/');
			String name = slash >= 0 ? w.substring(slash + 1) : w;
			if (name.matches("[A-Za-z0-9._-]{1,100}"))
			{
				return name;
			}
		}
		return DEFAULT_REPO_NAME;
	}

	static String defaultPagesUrl(String repo)
	{
		String[] parts = repo.split("/");
		String owner = parts[0].toLowerCase(Locale.ROOT);
		if (parts[1].equalsIgnoreCase(owner + ".github.io"))
		{
			return "https://" + owner + ".github.io/";
		}
		return "https://" + owner + ".github.io/" + parts[1] + "/";
	}
}
