package com.callout.github;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.callout.report.ReportExporter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import okhttp3.OkHttpClient;
import okhttp3.mockwebserver.Dispatcher;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import okhttp3.mockwebserver.RecordedRequest;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class GitHubDashboardTest
{
	private static final String REPO = "someone/Callout-Reports";
	private static final String ID = "2026-12-12_16-57-13_door-a1b2";

	private final Gson gson = new Gson();
	private MockWebServer server;
	private FakeGitHub fake;
	private GitHubApi api;

	@Before
	public void setUp() throws IOException
	{
		fake = new FakeGitHub();
		server = new MockWebServer();
		server.setDispatcher(fake);
		server.start();
		api = new GitHubApi(new OkHttpClient(), gson, server.url("/api/"), server.url("/web/"));
	}

	@After
	public void tearDown() throws IOException
	{
		server.shutdown();
	}

	@Test
	public void publishUploadsTheThreeFilesAndStartsTheIndex() throws IOException
	{
		new GitHubDashboard(api, gson).publish("tok", REPO, bug(), files());

		assertArrayEquals(new byte[]{1, 2, 3}, fake.files.get("bugs/" + ID + "/marked.png"));
		assertArrayEquals(new byte[]{4, 5}, fake.files.get("bugs/" + ID + "/clean.png"));

		JsonObject report = json(fake.files.get("bugs/" + ID + "/report.json"));
		assertEquals(ID, report.get("id").getAsString());
		assertEquals("open", report.get("status").getAsString());
		assertEquals("2026-12-12T22:57:13Z", report.get("createdAt").getAsString());
		assertEquals("Door won't build", report.get("title").getAsString());
		assertEquals("High", report.get("priority").getAsString());
		assertEquals("Construction", report.get("category").getAsString());
		assertEquals(0, report.getAsJsonArray("notes").size());
		assertEquals(0, report.getAsJsonArray("claudeNotes").size());
		assertEquals("Hotspot does nothing", report.getAsJsonArray("annotations").get(0).getAsJsonObject().get("note").getAsString());
		assertEquals("marked.png", report.getAsJsonObject("files").get("marked").getAsString());

		JsonObject index = json(fake.files.get(GitHubDashboard.INDEX));
		assertEquals(GitHubDashboard.FORMAT, index.get("format").getAsString());
		JsonObject entry = index.getAsJsonArray("bugs").get(0).getAsJsonObject();
		assertEquals(ID, entry.get("id").getAsString());
		assertEquals("Hotspot does nothing", entry.get("summary").getAsString());
		assertEquals("3222, 3218, 0", entry.get("where").getAsString());
		assertEquals(1, entry.get("marks").getAsInt());
		assertEquals("Bearer tok", fake.lastAuth);
	}

	@Test
	public void publishKeepsBugsAlreadyInTheIndex() throws IOException
	{
		fake.files.put(GitHubDashboard.INDEX, ("{\"format\":\"callout-dashboard/1\",\"bugs\":[{\"id\":\"older\",\"status\":\"fixed\"}]}")
			.getBytes(StandardCharsets.UTF_8));

		new GitHubDashboard(api, gson).publish("tok", REPO, bug(), files());

		JsonArray bugs = json(fake.files.get(GitHubDashboard.INDEX)).getAsJsonArray("bugs");
		assertEquals(2, bugs.size());
		assertEquals(ID, bugs.get(0).getAsJsonObject().get("id").getAsString());
		assertEquals("fixed", bugs.get(1).getAsJsonObject().get("status").getAsString());
	}

	@Test
	public void indexUpdateRetriesWhenSomeoneElseChangedIt() throws IOException
	{
		fake.files.put(GitHubDashboard.INDEX, "{\"bugs\":[]}".getBytes(StandardCharsets.UTF_8));
		fake.conflictsLeft = 2;

		new GitHubDashboard(api, gson).publish("tok", REPO, bug(), files());

		assertEquals(1, json(fake.files.get(GitHubDashboard.INDEX)).getAsJsonArray("bugs").size());
		assertEquals(0, fake.conflictsLeft);
	}

	@Test
	public void failedUploadThrowsSoThePluginKeepsALocalCopy()
	{
		fake.failPuts = true;
		try
		{
			new GitHubDashboard(api, gson).publish("tok", REPO, bug(), files());
			fail();
		}
		catch (IOException e)
		{
			assertTrue(e.getMessage().contains("401"));
		}
		assertTrue(fake.files.isEmpty());
	}

	@Test
	public void withBugReplacesTheSameIdAndReadsABareArray()
	{
		JsonObject entry = new JsonObject();
		entry.addProperty("id", "a");
		entry.addProperty("status", "open");
		JsonArray old = gson.fromJson("[{\"id\":\"a\",\"status\":\"fixed\"},{\"id\":\"b\"}]", JsonArray.class);

		JsonObject index = GitHubDashboard.withBug(old, entry);

		JsonArray bugs = index.getAsJsonArray("bugs");
		assertEquals(2, bugs.size());
		assertEquals("open", bugs.get(0).getAsJsonObject().get("status").getAsString());
		assertEquals("b", bugs.get(1).getAsJsonObject().get("id").getAsString());
		assertEquals(1, GitHubDashboard.withBug(null, entry).getAsJsonArray("bugs").size());
	}

	@Test
	public void repoFormatAndNames()
	{
		assertTrue(GitHubApi.validRepo("someone/Callout-Reports"));
		assertTrue(GitHubApi.validRepo(" some-one/my.repo_2 "));
		assertFalse(GitHubApi.validRepo("someone"));
		assertFalse(GitHubApi.validRepo("someone/bug/x"));
		assertFalse(GitHubApi.validRepo("https://github.com/someone/x"));
		assertEquals("someone/x", GitHubApi.normalizeRepo(" https://github.com/someone/x.git/ "));
		assertEquals("someone/x", GitHubApi.normalizeRepo("www.github.com/someone/x"));
		assertEquals("someone/x", GitHubApi.normalizeRepo("someone/x"));
		assertEquals("", GitHubApi.normalizeRepo(null));
		assertEquals("My-Bugs", GitHubSetup.repoName("someone/My-Bugs"));
		assertEquals(GitHubSetup.DEFAULT_REPO_NAME, GitHubSetup.repoName(""));
		assertEquals(GitHubSetup.DEFAULT_REPO_NAME, GitHubSetup.repoName("bad name"));
		assertEquals("https://someone.github.io/Callout-Reports/", GitHubSetup.defaultPagesUrl("Someone/Callout-Reports"));
		assertEquals("https://someone.github.io/", GitHubSetup.defaultPagesUrl("someone/someone.github.io"));
	}

	@Test
	public void setupSignsInMakesTheRepoAndTurnsOnPages() throws Exception
	{
		fake.pendingPolls = 2;
		List<String> shown = new ArrayList<>();
		List<Long> slept = new ArrayList<>();

		GitHubSetup.Result result = new GitHubSetup(api, "client-1", slept::add).run("", ui(shown));

		assertEquals("ABCD-1234", shown.get(0));
		assertEquals(3, slept.size());
		assertEquals(REPO, result.repo);
		assertEquals("gho_token", result.token);
		assertTrue(result.pagesOn);
		assertEquals("https://someone.github.io/Callout-Reports/", result.pagesUrl);
		assertTrue(fake.repoCreated);
		assertEquals("main", fake.pagesBranch);
		assertArrayEquals(GitHubSetup.template("index.html"), fake.files.get("index.html"));
		assertArrayEquals(GitHubSetup.template("bugs/index.json"), fake.files.get("bugs/index.json"));
		assertArrayEquals(GitHubSetup.template("README.md"), fake.files.get("README.md"));
		assertArrayEquals(GitHubSetup.template("CLAUDE.md"), fake.files.get("CLAUDE.md"));
		assertEquals("public_repo", fake.scope);
	}

	@Test
	public void setupKeepsAnExistingRepositorysBugsAndReadme() throws Exception
	{
		fake.repoExists = true;
		fake.files.put("bugs/index.json", "{\"bugs\":[{\"id\":\"keep\"}]}".getBytes(StandardCharsets.UTF_8));
		fake.files.put("README.md", "mine".getBytes(StandardCharsets.UTF_8));

		GitHubSetup.Result result = new GitHubSetup(api, "client-1", ms -> { }).run("someone/Callout-Reports", ui(new ArrayList<>()));

		assertEquals(REPO, result.repo);
		assertFalse(fake.repoCreated);
		assertEquals("{\"bugs\":[{\"id\":\"keep\"}]}", new String(fake.files.get("bugs/index.json"), StandardCharsets.UTF_8));
		assertEquals("mine", new String(fake.files.get("README.md"), StandardCharsets.UTF_8));
		assertArrayEquals(GitHubSetup.template("index.html"), fake.files.get("index.html"));
	}

	@Test
	public void setupStillFinishesWhenPagesCantBeTurnedOn() throws Exception
	{
		fake.pagesForbidden = true;

		GitHubSetup.Result result = new GitHubSetup(api, "client-1", ms -> { }).run("", ui(new ArrayList<>()));

		assertFalse(result.pagesOn);
		assertEquals("https://someone.github.io/Callout-Reports/", result.pagesUrl);
		assertEquals("gho_token", result.token);
	}

	@Test
	public void setupStopsWhenThePlayerCancels()
	{
		fake.denyLogin = true;
		try
		{
			new GitHubSetup(api, "client-1", ms -> { }).run("", ui(new ArrayList<>()));
			fail();
		}
		catch (Exception e)
		{
			assertTrue(e.getMessage().contains("cancelled"));
		}
		assertNull(fake.files.get("index.html"));
	}

	@Test
	public void tokenSetupFillsAnEmptyRepositoryAndTurnsOnPages() throws Exception
	{
		fake.repoExists = true;

		GitHubSetup.Result result = new GitHubSetup(api, "", ms -> { })
			.runWithToken("https://github.com/someone/Callout-Reports.git", "github_pat_x", ui(new ArrayList<>()));

		assertEquals(REPO, result.repo);
		assertEquals("github_pat_x", result.token);
		assertTrue(result.pagesOn);
		assertFalse(result.privateRepo);
		assertFalse(fake.repoCreated);
		assertEquals("main", fake.pagesBranch);
		assertEquals("Bearer github_pat_x", fake.lastAuth);
		assertArrayEquals(GitHubSetup.template("index.html"), fake.files.get("index.html"));
		assertArrayEquals(GitHubSetup.template("bugs/index.json"), fake.files.get("bugs/index.json"));
		assertArrayEquals(GitHubSetup.template("README.md"), fake.files.get("README.md"));
		assertArrayEquals(GitHubSetup.template("CLAUDE.md"), fake.files.get("CLAUDE.md"));
	}

	@Test
	public void tokenSetupKeepsWhatIsAlreadyThere() throws Exception
	{
		fake.repoExists = true;
		fake.files.put("README.md", "mine".getBytes(StandardCharsets.UTF_8));
		fake.files.put("bugs/index.json", "{\"bugs\":[{\"id\":\"keep\"}]}".getBytes(StandardCharsets.UTF_8));

		new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));

		assertEquals("mine", new String(fake.files.get("README.md"), StandardCharsets.UTF_8));
		assertEquals("{\"bugs\":[{\"id\":\"keep\"}]}", new String(fake.files.get("bugs/index.json"), StandardCharsets.UTF_8));
		assertArrayEquals(GitHubSetup.template("index.html"), fake.files.get("index.html"));
	}

	@Test
	public void setupRefusesARepositoryThatHoldsOtherFiles() throws Exception
	{
		fake.repoExists = true;
		fake.files.put("README.md", "mine".getBytes(StandardCharsets.UTF_8));
		fake.files.put("src/main/java/Plugin.java", "class Plugin {}".getBytes(StandardCharsets.UTF_8));
		for (boolean withToken : new boolean[]{true, false})
		{
			try
			{
				if (withToken)
				{
					new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));
				}
				else
				{
					new GitHubSetup(api, "client", ms -> { }).run("Callout-Reports", ui(new ArrayList<>()));
				}
				fail();
			}
			catch (IOException e)
			{
				assertTrue(e.getMessage(), e.getMessage().contains("already holds other files (for example src)"));
			}
		}
		assertNull(fake.files.get("index.html"));
		assertNull(fake.pagesBranch);
	}

	@Test
	public void setupUpdatesAnOldDashboardPageAndKeepsTheReports() throws Exception
	{
		fake.repoExists = true;
		fake.files.put("index.html", "old page".getBytes(StandardCharsets.UTF_8));
		fake.files.put("README.md", "mine".getBytes(StandardCharsets.UTF_8));
		fake.files.put("bugs/index.json", "{\"bugs\":[{\"id\":\"keep\"}]}".getBytes(StandardCharsets.UTF_8));

		new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));

		assertArrayEquals(GitHubSetup.template("index.html"), fake.files.get("index.html"));
		assertEquals("mine", new String(fake.files.get("README.md"), StandardCharsets.UTF_8));
		assertEquals("{\"bugs\":[{\"id\":\"keep\"}]}", new String(fake.files.get("bugs/index.json"), StandardCharsets.UTF_8));
	}

	@Test
	public void setupSeedsEveryDashboardFile() throws Exception
	{
		fake.repoExists = true;
		new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));
		List<String> files = GitHubSetup.templateFiles();
		assertTrue(files.contains("img/header.gif"));
		assertTrue(files.contains("fonts/runescape_bold.ttf"));
		assertFalse(files.contains("files.txt"));
		for (String file : files)
		{
			if (!"README.md".equals(file) && !"bugs/index.json".equals(file))
			{
				assertArrayEquals(file, GitHubSetup.template(file), fake.files.get(file));
			}
		}
	}

	@Test
	public void tokenSetupNamesAPrivateRepositoryWhenPagesIsRefused() throws Exception
	{
		fake.repoExists = true;
		fake.repoPrivate = true;
		fake.pagesForbidden = true;

		GitHubSetup.Result result = new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));

		assertFalse(result.pagesOn);
		assertTrue(result.privateRepo);
		assertArrayEquals(GitHubSetup.template("index.html"), fake.files.get("index.html"));
	}

	@Test
	public void tokenSetupExplainsAMissingRepositoryOrABadToken()
	{
		try
		{
			new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));
			fail();
		}
		catch (IOException e)
		{
			assertTrue(e.getMessage().contains("can't find someone/Callout-Reports"));
		}
		fake.badToken = true;
		try
		{
			new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));
			fail();
		}
		catch (IOException e)
		{
			assertTrue(e.getMessage().contains("didn't accept the token"));
		}
		try
		{
			new GitHubSetup(api, "", ms -> { }).runWithToken("not a repo", "t", ui(new ArrayList<>()));
			fail();
		}
		catch (IOException e)
		{
			assertTrue(e.getMessage().contains("owner/repo"));
		}
		assertNull(fake.files.get("index.html"));
	}

	@Test
	public void tokenSetupSaysWhenTheTokenCantWriteFiles()
	{
		fake.repoExists = true;
		fake.failPuts = true;
		fake.putStatus = 403;
		try
		{
			new GitHubSetup(api, "", ms -> { }).runWithToken("someone/Callout-Reports", "t", ui(new ArrayList<>()));
			fail();
		}
		catch (IOException e)
		{
			assertTrue(e.getMessage().contains("Contents: Read and write"));
		}
	}

	private static GitHubSetup.Ui ui(List<String> shown)
	{
		return new GitHubSetup.Ui()
		{
			@Override
			public void showCode(String code, String verificationUrl)
			{
				shown.add(code);
			}

			@Override
			public void progress(String message)
			{
			}
		};
	}

	private static GitHubDashboard.Bug bug()
	{
		return new GitHubDashboard.Bug(ID, "Door won't build", "High", "Construction", "2026-12-12T22:57:13Z");
	}

	private static Map<String, byte[]> files()
	{
		String json = "{\"format\":\"callout-report/1\",\"title\":\"\",\"category\":\"Construction\",\"priority\":\"High\","
			+ "\"reporter\":\"Zezima\",\"annotations\":[{\"badge\":1,\"type\":\"OBJECT\",\"note\":\"Hotspot does nothing\"}],"
			+ "\"player\":{\"world_point\":[3222,3218,0]},\"files\":{\"annotated\":\"screenshot.png\"}}";
		Map<String, byte[]> files = new LinkedHashMap<>();
		files.put(ReportExporter.ANNOTATED, new byte[]{1, 2, 3});
		files.put(ReportExporter.CLEAN, new byte[]{4, 5});
		files.put(ReportExporter.JSON, json.getBytes(StandardCharsets.UTF_8));
		files.put(ReportExporter.README, "readme".getBytes(StandardCharsets.UTF_8));
		return files;
	}

	private JsonObject json(byte[] bytes)
	{
		return gson.fromJson(new String(bytes, StandardCharsets.UTF_8), JsonObject.class);
	}

	/**
	 * Just enough of GitHub's API and device login to run the plugin's calls against.
	 */
	private final class FakeGitHub extends Dispatcher
	{
		final Map<String, byte[]> files = new LinkedHashMap<>();
		final Map<String, Integer> versions = new LinkedHashMap<>();
		int conflictsLeft;
		int pendingPolls;
		boolean failPuts;
		boolean repoExists;
		boolean repoCreated;
		boolean pagesForbidden;
		boolean denyLogin;
		boolean repoPrivate;
		boolean badToken;
		int putStatus = 401;
		String pagesBranch;
		String scope;
		String lastAuth;

		@Override
		public synchronized MockResponse dispatch(RecordedRequest request)
		{
			String path = request.getRequestUrl().encodedPath();
			String body = request.getBody().readUtf8();
			String method = request.getMethod();
			if (path.startsWith("/web/"))
			{
				return web(path, body);
			}
			lastAuth = request.getHeader("Authorization");
			if (badToken)
			{
				return code(401, "Bad credentials");
			}
			String contents = "/api/repos/someone/Callout-Reports/contents/";
			if (path.equals("/api/user"))
			{
				return ok("{\"login\":\"someone\"}");
			}
			if (path.equals("/api/repos/someone/Callout-Reports") && method.equals("GET"))
			{
				return repoExists || repoCreated ? ok("{\"full_name\":\"" + REPO + "\",\"default_branch\":\"main\",\"private\":" + repoPrivate + "}") : code(404, "Not Found");
			}
			if (path.equals("/api/user/repos") && method.equals("POST"))
			{
				repoCreated = true;
				files.put("README.md", "# Callout-Reports".getBytes(StandardCharsets.UTF_8));
				return new MockResponse().setResponseCode(201).setBody("{\"full_name\":\"" + REPO + "\",\"default_branch\":\"main\"}");
			}
			if (path.equals("/api/repos/someone/Callout-Reports/pages"))
			{
				if (pagesForbidden)
				{
					return code(403, "Resource not accessible by integration");
				}
				if (method.equals("POST"))
				{
					pagesBranch = gson.fromJson(body, JsonObject.class).getAsJsonObject("source").get("branch").getAsString();
					return new MockResponse().setResponseCode(201).setBody("{}");
				}
				return ok("{\"html_url\":\"https://someone.github.io/Callout-Reports/\"}");
			}
			if (path.equals("/api/repos/someone/Callout-Reports/contents"))
			{
				Set<String> names = new LinkedHashSet<>();
				for (String file : files.keySet())
				{
					names.add(file.contains("/") ? file.substring(0, file.indexOf('/')) : file);
				}
				if (names.isEmpty())
				{
					return code(404, "This repository is empty.");
				}
				StringBuilder list = new StringBuilder("[");
				for (String name : names)
				{
					list.append(list.length() > 1 ? "," : "").append("{\"name\":\"").append(name).append("\"}");
				}
				return ok(list.append("]").toString());
			}
			if (path.startsWith(contents))
			{
				String file = path.substring(contents.length());
				return method.equals("PUT") ? put(file, body) : get(file);
			}
			return code(404, "Not Found");
		}

		private MockResponse web(String path, String body)
		{
			if (path.endsWith("/login/device/code"))
			{
				for (String part : body.split("&"))
				{
					if (part.startsWith("scope="))
					{
						scope = part.substring(6);
					}
				}
				return ok("{\"device_code\":\"dev\",\"user_code\":\"ABCD-1234\",\"verification_uri\":\"https://github.com/login/device\","
					+ "\"expires_in\":900,\"interval\":5}");
			}
			if (denyLogin)
			{
				return ok("{\"error\":\"access_denied\"}");
			}
			if (pendingPolls-- > 0)
			{
				return ok("{\"error\":\"authorization_pending\"}");
			}
			return ok("{\"access_token\":\"gho_token\",\"token_type\":\"bearer\",\"scope\":\"public_repo\"}");
		}

		private MockResponse get(String file)
		{
			byte[] content = files.get(file);
			if (content == null)
			{
				return code(404, "Not Found");
			}
			JsonObject meta = new JsonObject();
			meta.addProperty("sha", sha(file));
			meta.addProperty("content", Base64.getMimeEncoder().encodeToString(content));
			meta.addProperty("encoding", "base64");
			return ok(gson.toJson(meta));
		}

		private MockResponse put(String file, String body)
		{
			if (failPuts)
			{
				return code(putStatus, putStatus == 401 ? "Bad credentials" : "Resource not accessible by personal access token");
			}
			JsonObject req = gson.fromJson(body, JsonObject.class);
			String sha = req.has("sha") ? req.get("sha").getAsString() : null;
			boolean exists = files.containsKey(file);
			if (exists && conflictsLeft > 0)
			{
				conflictsLeft--;
				versions.merge(file, 1, Integer::sum);
				return code(409, "is at a different sha");
			}
			if (exists ? !sha(file).equals(sha) : sha != null)
			{
				return code(422, "sha mismatch");
			}
			files.put(file, Base64.getDecoder().decode(req.get("content").getAsString()));
			versions.merge(file, 1, Integer::sum);
			return new MockResponse().setResponseCode(exists ? 200 : 201).setBody("{}");
		}

		private String sha(String file)
		{
			return file + "@" + versions.getOrDefault(file, 0);
		}

		private MockResponse ok(String body)
		{
			return new MockResponse().setResponseCode(200).setBody(body);
		}

		private MockResponse code(int status, String message)
		{
			return new MockResponse().setResponseCode(status).setBody("{\"message\":\"" + message + "\"}");
		}
	}
}
