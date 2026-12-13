package com.callout.github;

import com.google.gson.JsonObject;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * Sets up a player's own bug dashboard: the dashboard page goes into their repository and GitHub Pages
 * is turned on. The repository and token come either from a token the player made with
 * {@link #TOKEN_URL}, or from signing in through their browser when {@link #CLIENT_ID} is set.
 */
public final class GitHubSetup
{
	/**
	 * The public client id of Callout's GitHub OAuth app (Device Flow on). Empty turns the
	 * browser sign-in off and leaves the manual token fields.
	 */
	public static final String CLIENT_ID = "Ov23lixYGuuuJOYUArvn";
	static final String SCOPE = "public_repo";
	/**
	 * GitHub's new fine-grained token page with Callout's name and permissions already picked. Only
	 * the repository is left for the player to choose.
	 */
	public static final String TOKEN_URL = "https://github.com/settings/personal-access-tokens/new"
		+ "?name=Callout&description=Uploads+Callout+reports&expires_in=none&contents=write&pages=write";
	static final String DEFAULT_REPO_NAME = "Callout-Reports";
	private static final String TEMPLATE = "/com/callout/dashboard/";
	private static final String[][] SEED = {
		{"index.html", "index.html"},
		{"bugs/index.json", "bugs/index.json"},
		{"README.md", "README.md"},
		{"CLAUDE.md", "CLAUDE.md"},
		{"fonts/runescape.ttf", "fonts/runescape.ttf"},
		{"fonts/runescape_bold.ttf", "fonts/runescape_bold.ttf"},
		{"fonts/runescape_small.ttf", "fonts/runescape_small.ttf"},
		{"fonts/LICENSE-RuneLite.txt", "fonts/LICENSE-RuneLite.txt"},
	};
	private static final Set<String> DASHBOARD_NAMES = new HashSet<>(Arrays.asList(
		"index.html", "bugs", "fonts", "claude.md", ".gitignore", ".gitattributes", ".nojekyll"));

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
		public final boolean privateRepo;

		Result(String repo, String token, String pagesUrl, boolean pagesOn, boolean privateRepo)
		{
			this.repo = repo;
			this.token = token;
			this.pagesUrl = pagesUrl;
			this.pagesOn = pagesOn;
			this.privateRepo = privateRepo;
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

		return finish(token, repo, branch, fresh, isPrivate(fresh ? null : existing), ui);
	}

	/**
	 * Sets up the dashboard in a repository the player already made, with a token they made for it.
	 * Files already there, the README included, are kept.
	 */
	public Result runWithToken(String repoField, String token, Ui ui) throws IOException
	{
		String repo = GitHubApi.normalizeRepo(repoField);
		if (!GitHubApi.validRepo(repo))
		{
			throw new IOException("The Repository box should hold owner/repo, for example someone/Callout-Reports.");
		}
		JsonObject existing;
		try
		{
			existing = api.repo(token, repo);
		}
		catch (GitHubApi.Failure f)
		{
			throw new IOException(f.status == 401
				? "GitHub didn't accept the token. Copy it again, or make a new one."
				: f.getMessage());
		}
		if (existing == null)
		{
			throw new IOException("GitHub can't find " + repo + " with that token. Check the name, and that the "
				+ "token's Repository access includes that repository.");
		}
		repo = existing.has("full_name") ? existing.get("full_name").getAsString() : repo;
		String branch = existing.has("default_branch") && !existing.get("default_branch").isJsonNull()
			? existing.get("default_branch").getAsString() : "main";
		ui.progress("Using your " + repo + " repository...");
		return finish(token, repo, branch, false, isPrivate(existing), ui);
	}

	private Result finish(String token, String repo, String branch, boolean fresh, boolean privateRepo, Ui ui)
		throws IOException
	{
		if (!fresh)
		{
			String other = otherFile(token, repo);
			if (other != null)
			{
				throw new IOException(repo + " already holds other files (for example " + other + "), so Callout won't "
					+ "put reports there. Pick an empty repository, or leave Repository blank and Callout makes "
					+ DEFAULT_REPO_NAME + " for you.");
			}
		}
		ui.progress("Adding the dashboard page...");
		try
		{
			seed(token, repo, fresh);
		}
		catch (GitHubApi.Failure f)
		{
			if (f.status == 403 || f.status == 404)
			{
				throw new IOException("The token can't add files to " + repo + ". Make it with Contents: Read and write "
					+ "for that repository.");
			}
			throw f;
		}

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
		return new Result(repo, token, pagesUrl, pagesOn, privateRepo);
	}

	private String otherFile(String token, String repo) throws IOException
	{
		for (String name : api.rootNames(token, repo))
		{
			String lower = name.toLowerCase(Locale.ROOT);
			if (!DASHBOARD_NAMES.contains(lower) && !lower.startsWith("readme") && !lower.startsWith("license"))
			{
				return name;
			}
		}
		return null;
	}

	private static boolean isPrivate(JsonObject repo)
	{
		return repo != null && repo.has("private") && !repo.get("private").isJsonNull() && repo.get("private").getAsBoolean();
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
			byte[] wanted = template(file[0]);
			boolean players = "README.md".equals(path) || "bugs/index.json".equals(path);
			boolean keep = current != null && (players ? !(fresh && "README.md".equals(path)) : Arrays.equals(current.content, wanted));
			if (keep)
			{
				continue;
			}
			api.putFile(token, repo, path, wanted, current == null ? "Set up the bug dashboard" : "Update the bug dashboard",
				current == null ? null : current.sha);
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
