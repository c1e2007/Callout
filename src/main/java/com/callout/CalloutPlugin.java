package com.callout;

import com.google.gson.Gson;
import com.google.inject.Provides;
import com.callout.capture.CaptureSnapshot;
import com.callout.capture.EventLog;
import com.callout.capture.SnapshotCollector;
import com.callout.editor.EditorController;
import com.callout.editor.EditorInput;
import com.callout.editor.EditorOverlay;
import com.callout.github.GitHubApi;
import com.callout.github.GitHubDashboard;
import com.callout.github.GitHubSetup;
import com.callout.report.Categories;
import com.callout.report.LocalReports;
import com.callout.report.ReportExporter;
import com.callout.report.ReportRequest;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import javax.inject.Inject;
import javax.swing.JDialog;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import net.runelite.api.ChatMessageType;
import net.runelite.api.Client;
import net.runelite.api.GameState;
import net.runelite.api.events.ChatMessage;
import net.runelite.api.events.GameStateChanged;
import net.runelite.api.events.MenuOptionClicked;
import net.runelite.api.events.VarbitChanged;
import net.runelite.client.RuneLite;
import net.runelite.client.callback.ClientThread;
import net.runelite.client.config.ConfigManager;
import net.runelite.client.eventbus.Subscribe;
import net.runelite.client.events.ConfigChanged;
import net.runelite.client.input.KeyManager;
import net.runelite.client.input.MouseManager;
import net.runelite.client.plugins.Plugin;
import net.runelite.client.plugins.PluginDescriptor;
import net.runelite.client.ui.DrawManager;
import net.runelite.client.ui.overlay.OverlayManager;
import net.runelite.client.util.HotkeyListener;
import net.runelite.client.util.ImageUtil;
import net.runelite.client.util.LinkBrowser;
import okhttp3.OkHttpClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

@PluginDescriptor(
	name = "Callout",
	description = "Freeze the game view, mark NPCs, objects, tiles, items and interfaces, and publish the marked-up report to your own bug tracker on GitHub",
	tags = {"screenshot", "annotate", "markup", "callout", "report", "bug tracker", "github", "rsps", "developer"}
)
public class CalloutPlugin extends Plugin implements EditorController.Listener
{
	static final String VERSION = "1.4.1";
	private static final Logger log = LoggerFactory.getLogger(CalloutPlugin.class);
	private static final Set<ChatMessageType> PRIVATE_CHAT = EnumSet.of(
		ChatMessageType.PRIVATECHAT, ChatMessageType.PRIVATECHATOUT, ChatMessageType.MODPRIVATECHAT,
		ChatMessageType.FRIENDSCHAT, ChatMessageType.CLAN_CHAT, ChatMessageType.CLAN_GUEST_CHAT,
		ChatMessageType.CLAN_GIM_CHAT);
	private static final String LOCAL_DIR = "callout-reports";
	private static final String CHAT_PREFIX = "[Callout]";

	@Inject
	private Client client;

	@Inject
	private ClientThread clientThread;

	@Inject
	private CalloutConfig config;

	@Inject
	private ConfigManager configManager;

	@Inject
	private OverlayManager overlayManager;

	@Inject
	private DrawManager drawManager;

	@Inject
	private KeyManager keyManager;

	@Inject
	private MouseManager mouseManager;

	@Inject
	private OkHttpClient okHttpClient;

	@Inject
	private Gson gson;

	private ExecutorService executor;
	private final EventLog eventLog = new EventLog();
	private final AtomicBoolean capturing = new AtomicBoolean();
	private EditorController controller;
	private EditorOverlay overlay;
	private SnapshotCollector collector;
	private ReportExporter exporter;
	private EditorInput input;
	private LocalReports localReports;
	private GitHubApi github;
	private GitHubDashboard dashboard;
	private final AtomicBoolean settingUpGitHub = new AtomicBoolean();
	private volatile Thread gitHubSetupThread;
	private final SecureRandom random = new SecureRandom();

	private final HotkeyListener hotkeyListener = new HotkeyListener(() -> config.hotkey())
	{
		@Override
		public void hotkeyPressed()
		{
			startCapture();
		}
	};

	@Provides
	CalloutConfig provideConfig(ConfigManager configManager)
	{
		return configManager.getConfig(CalloutConfig.class);
	}

	@Override
	protected void startUp()
	{
		executor = Executors.newSingleThreadExecutor(r ->
		{
			Thread t = new Thread(r, "callout-upload");
			t.setDaemon(true);
			return t;
		});
		controller = new EditorController(this);
		overlay = new EditorOverlay(controller);
		input = new EditorInput(controller);
		collector = new SnapshotCollector(client);
		exporter = new ReportExporter(gson, VERSION);
		localReports = new LocalReports(new File(RuneLite.RUNELITE_DIR, LOCAL_DIR));
		github = new GitHubApi(okHttpClient, gson, GitHubApi.API, GitHubApi.WEB);
		dashboard = new GitHubDashboard(github, gson);
		if (config.githubSetup())
		{
			configManager.setConfiguration(CalloutConfig.GROUP, CalloutConfig.GITHUB_SETUP_KEY, false);
		}
		eventLog.clear();

		overlayManager.add(overlay);
		keyManager.registerKeyListener(hotkeyListener);
		input.register(keyManager, mouseManager);
	}

	@Override
	protected void shutDown()
	{
		executor.shutdown();
		Thread setup = gitHubSetupThread;
		if (setup != null)
		{
			setup.interrupt();
		}
		controller.cancel();
		overlayManager.remove(overlay);
		keyManager.unregisterKeyListener(hotkeyListener);
		input.unregister(keyManager, mouseManager);
		eventLog.clear();
	}

	private void startCapture()
	{
		if (controller.isActive() || client.getGameState() != GameState.LOGGED_IN || !capturing.compareAndSet(false, true))
		{
			return;
		}
		drawManager.requestNextFrameListener(this::onFrame);
	}

	private void onFrame(Image image)
	{
		try
		{
			Dimension canvas = client.getRealDimensions();
			BufferedImage source = ImageUtil.bufferedImageFromImage(image);
			BufferedImage frame = new BufferedImage(source.getWidth(), source.getHeight(), BufferedImage.TYPE_INT_RGB);
			frame.getGraphics().drawImage(source, 0, 0, null);

			CaptureSnapshot snapshot = collector.collect(frame, canvas.width, canvas.height, eventLog,
				config.includeVarps(), config.includeChat());
			String last = configManager.getConfiguration(CalloutConfig.GROUP, CalloutConfig.LAST_CATEGORY_KEY);
			controller.begin(snapshot, Categories.all(config.extraCategories()), last);
		}
		catch (Exception e)
		{
			log.warn("Capture failed", e);
			chat("Couldn't capture the screen: " + e.getMessage());
		}
		finally
		{
			capturing.set(false);
		}
	}

	@Override
	public void send(ReportRequest request)
	{
		configManager.setConfiguration(CalloutConfig.GROUP, CalloutConfig.LAST_CATEGORY_KEY, request.category);
		chat(gitHubWanted() ? "Sending " + request.category + " report..." : "Saving report...");
		executor.execute(() -> deliver(request));
	}

	@Override
	public void discarded()
	{
		chat("Report discarded.");
	}

	private void deliver(ReportRequest request)
	{
		Map<String, byte[]> files;
		try
		{
			files = exporter.export(request);
		}
		catch (Exception e)
		{
			log.warn("Report export failed", e);
			chat("Couldn't build the report: " + e.getMessage());
			return;
		}

		boolean published = gitHubWanted() && sendToGitHub(request, files);
		if (published && !config.alwaysSaveLocal())
		{
			return;
		}
		try
		{
			File dir = localReports.save(request, files);
			chat("Report saved to " + dir.getAbsolutePath());
		}
		catch (IOException e)
		{
			log.warn("Report local save failed", e);
			chat("Couldn't save the report: " + e.getMessage());
		}
	}

	private boolean gitHubWanted()
	{
		return config.enableGitHub() && !GitHubApi.normalizeRepo(config.githubRepo()).isEmpty()
			&& !config.githubToken().trim().isEmpty();
	}

	private boolean sendToGitHub(ReportRequest request, Map<String, byte[]> files)
	{
		String repo = GitHubApi.normalizeRepo(config.githubRepo());
		if (!GitHubApi.validRepo(repo))
		{
			chat("The GitHub repository should look like owner/repo, so the report wasn't added to your dashboard.");
			return false;
		}
		String id = ReportExporter.reportId(request) + "-" + String.format("%04x", random.nextInt(0x10000));
		GitHubDashboard.Bug bug = new GitHubDashboard.Bug(id, ReportExporter.reportTitle(request), request.priority,
			request.category, request.snapshot.capturedAt.toInstant().toString());
		try
		{
			dashboard.publish(config.githubToken().trim(), repo, bug, files);
			chat("Added to your GitHub dashboard.");
			return true;
		}
		catch (Exception e)
		{
			log.warn("GitHub upload failed: {}", e.getMessage());
			chat("Couldn't add the report to your GitHub dashboard (" + e.getMessage() + "), so it's saved on this computer.");
			return false;
		}
	}

	private void startGitHubSetup()
	{
		configManager.setConfiguration(CalloutConfig.GROUP, CalloutConfig.GITHUB_SETUP_KEY, false);
		String repo = config.githubRepo().trim();
		String token = config.githubToken().trim();
		boolean useToken = GitHubSetup.CLIENT_ID.isEmpty() && !repo.isEmpty() && !token.isEmpty();
		if (!useToken && GitHubSetup.CLIENT_ID.isEmpty())
		{
			LinkBrowser.browse(GitHubSetup.TOKEN_URL);
			setupMessage("Three steps set up your dashboard:\n"
				+ "1. Make a new public repository on GitHub. It can be empty.\n"
				+ "2. On the GitHub token page that just opened, everything is picked except the repository. Under "
				+ "Repository access, choose Only select repositories and pick yours, then press Generate token and copy it.\n"
				+ "3. Fill in Repository (owner/repo) and Token below, then tick Set up GitHub for me again.\n"
				+ "If no page opened, go to " + GitHubSetup.TOKEN_URL);
			return;
		}
		if (!settingUpGitHub.compareAndSet(false, true))
		{
			setupMessage("GitHub setup is already running.");
			return;
		}
		Thread t = new Thread(useToken ? () -> runGitHubSetup(repo, token) : () -> runGitHubSetup(null, null),
			"callout-github-setup");
		t.setDaemon(true);
		gitHubSetupThread = t;
		t.start();
	}

	private void runGitHubSetup(String repo, String token)
	{
		GitHubSetup setup = new GitHubSetup(github, GitHubSetup.CLIENT_ID, Thread::sleep);
		GitHubSetup.Ui ui = new GitHubSetup.Ui()
		{
			@Override
			public void showCode(String code, String verificationUrl)
			{
				try
				{
					Toolkit.getDefaultToolkit().getSystemClipboard().setContents(new StringSelection(code), null);
				}
				catch (Exception e)
				{
					log.debug("Couldn't copy the GitHub code: {}", e.getMessage());
				}
				LinkBrowser.browse(verificationUrl);
				setupMessage("Your GitHub code is " + code + " (copied for you). A GitHub page has opened in your "
					+ "browser: sign in, paste the code and press Authorize. If no page opened, go to " + verificationUrl);
			}

			@Override
			public void progress(String message)
			{
				chat(message);
			}
		};
		try
		{
			GitHubSetup.Result result = token != null
				? setup.runWithToken(repo, token, ui)
				: setup.run(config.githubRepo(), ui);
			configManager.setConfiguration(CalloutConfig.GROUP, CalloutConfig.GITHUB_REPO_KEY, result.repo);
			configManager.setConfiguration(CalloutConfig.GROUP, CalloutConfig.GITHUB_TOKEN_KEY, result.token);
			configManager.setConfiguration(CalloutConfig.GROUP, CalloutConfig.GITHUB_ENABLE_KEY, true);
			if (result.pagesOn)
			{
				setupMessage("Your bug dashboard is ready at " + result.pagesUrl + " . GitHub takes a minute or two to "
					+ "put it online the first time. Every report you send now goes there.");
			}
			else
			{
				String settings = "https://github.com/" + result.repo + "/settings/pages";
				LinkBrowser.browse(settings);
				setupMessage("Your dashboard repository " + result.repo + " is ready and reports will go there. One step "
					+ "is left: on the GitHub Pages settings page that just opened, set Branch to main and press Save. "
					+ (result.privateRepo ? "The repository is private, and a free GitHub account only has Pages for "
						+ "public ones, so make it public first in its settings. " : "")
					+ "Your dashboard will then be at " + result.pagesUrl);
			}
		}
		catch (InterruptedException e)
		{
			Thread.currentThread().interrupt();
		}
		catch (Exception e)
		{
			log.warn("GitHub setup failed: {}", e.getMessage());
			setupMessage("GitHub setup stopped. " + e.getMessage());
		}
		finally
		{
			settingUpGitHub.set(false);
			gitHubSetupThread = null;
		}
	}

	private void setupMessage(String message)
	{
		chat(message.replace('\n', ' '));
		SwingUtilities.invokeLater(() ->
		{
			JOptionPane pane = new JOptionPane(message, JOptionPane.INFORMATION_MESSAGE);
			JDialog dialog = pane.createDialog(null, "Callout: GitHub setup");
			dialog.setModal(false);
			dialog.setAlwaysOnTop(true);
			dialog.setVisible(true);
		});
	}

	private void chat(String message)
	{
		clientThread.invokeLater(() ->
		{
			if (client.getGameState() == GameState.LOGGED_IN)
			{
				client.addChatMessage(ChatMessageType.GAMEMESSAGE, "", "<col=ff981f>" + CHAT_PREFIX + "</col> " + message, null);
			}
		});
	}

	@Subscribe
	public void onConfigChanged(ConfigChanged event)
	{
		if (CalloutConfig.GROUP.equals(event.getGroup()) && CalloutConfig.GITHUB_SETUP_KEY.equals(event.getKey())
			&& "true".equals(event.getNewValue()))
		{
			startGitHubSetup();
		}
	}

	@Subscribe
	public void onGameStateChanged(GameStateChanged event)
	{
		if (event.getGameState() == GameState.LOGIN_SCREEN || event.getGameState() == GameState.HOPPING)
		{
			if (controller.isActive())
			{
				controller.cancel();
			}
			eventLog.clear();
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		eventLog.menuClick(client.getTickCount(), SnapshotCollector.clean(e.getMenuOption()),
			SnapshotCollector.clean(e.getMenuTarget()), String.valueOf(e.getMenuAction()), e.getId(),
			e.getParam0(), e.getParam1(), e.getItemId());
	}

	@Subscribe
	public void onChatMessage(ChatMessage e)
	{
		if (PRIVATE_CHAT.contains(e.getType()) || (e.getMessage() != null && e.getMessage().contains(CHAT_PREFIX)))
		{
			return;
		}
		eventLog.chat(client.getTickCount(), String.valueOf(e.getType()), SnapshotCollector.clean(e.getName()),
			SnapshotCollector.clean(e.getMessage()));
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		eventLog.varChange(client.getTickCount(), e.getVarpId(), e.getVarbitId(), e.getLongValue());
	}
}
