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
import com.callout.unbuilt.UnbuiltClick;
import com.callout.unbuilt.UnbuiltMatcher;
import com.callout.unbuilt.UnbuiltPrompt;
import com.callout.unbuilt.UnbuiltWatcher;
import java.awt.Dimension;
import java.awt.Image;
import java.awt.Toolkit;
import java.awt.datatransfer.StringSelection;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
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
import net.runelite.api.MenuAction;
import net.runelite.api.NPC;
import net.runelite.api.WorldView;
import net.runelite.api.coords.WorldPoint;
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
public class CalloutPlugin extends Plugin implements EditorController.Listener, UnbuiltPrompt.Listener
{
	static final String VERSION = "1.5.0";
	private static final Logger log = LoggerFactory.getLogger(CalloutPlugin.class);
	private static final Set<ChatMessageType> PRIVATE_CHAT = EnumSet.of(
		ChatMessageType.PRIVATECHAT, ChatMessageType.PRIVATECHATOUT, ChatMessageType.MODPRIVATECHAT,
		ChatMessageType.FRIENDSCHAT, ChatMessageType.CLAN_CHAT, ChatMessageType.CLAN_GUEST_CHAT,
		ChatMessageType.CLAN_GIM_CHAT);
	private static final String LOCAL_DIR = "callout-reports";
	private static final String CHAT_PREFIX = "[Callout]";
	private static final Set<ChatMessageType> GAME_MESSAGES = EnumSet.of(
		ChatMessageType.GAMEMESSAGE, ChatMessageType.ENGINE, ChatMessageType.SPAM);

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
	private final UnbuiltWatcher unbuiltWatcher = new UnbuiltWatcher();
	private UnbuiltPrompt unbuiltPrompt;
	private volatile PendingUnbuilt pendingUnbuilt;

	private static final class PendingUnbuilt
	{
		final UnbuiltClick click;
		final String message;
		final int messageTick;

		PendingUnbuilt(UnbuiltClick click, String message, int messageTick)
		{
			this.click = click;
			this.message = message;
			this.messageTick = messageTick;
		}
	}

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
		unbuiltWatcher.clear();
		unbuiltPrompt = new UnbuiltPrompt(client, this);
		pendingUnbuilt = null;

		overlayManager.add(overlay);
		overlayManager.add(unbuiltPrompt);
		keyManager.registerKeyListener(hotkeyListener);
		input.register(keyManager, mouseManager);
		mouseManager.registerMouseListener(unbuiltPrompt.mouseAdapter());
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
		overlayManager.remove(unbuiltPrompt);
		keyManager.unregisterKeyListener(hotkeyListener);
		input.unregister(keyManager, mouseManager);
		mouseManager.unregisterMouseListener(unbuiltPrompt.mouseAdapter());
		unbuiltPrompt.hide();
		unbuiltWatcher.clear();
		pendingUnbuilt = null;
		eventLog.clear();
	}

	private boolean startCapture()
	{
		if (controller.isActive() || client.getGameState() != GameState.LOGGED_IN || !capturing.compareAndSet(false, true))
		{
			return false;
		}
		unbuiltPrompt.hide();
		drawManager.requestNextFrameListener(this::onFrame);
		return true;
	}

	@Override
	public void report(UnbuiltClick click, String message, int messageTick)
	{
		pendingUnbuilt = new PendingUnbuilt(click, message, messageTick);
		if (!startCapture())
		{
			pendingUnbuilt = null;
		}
	}

	@Override
	public void never(UnbuiltClick click)
	{
		List<String> keys = new ArrayList<>(UnbuiltWatcher.lines(config.unbuiltNever()));
		if (!keys.contains(click.key()))
		{
			keys.add(click.key());
		}
		configManager.setConfiguration(CalloutConfig.GROUP, CalloutConfig.UNBUILT_NEVER_KEY, String.join("\n", keys));
		chat("Callout won't ask about " + click.action() + " again. Delete it under Never ask about in the plugin "
			+ "settings to change that.");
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
			PendingUnbuilt p = pendingUnbuilt;
			pendingUnbuilt = null;
			if (p != null)
			{
				Map<String, Object> extra = new LinkedHashMap<>();
				extra.put("unimplemented", p.click.json(p.message, p.messageTick));
				controller.prefill(UnbuiltMatcher.find(snapshot, p.click), p.click.note(p.message), p.click.title(),
					p.click.category(), extra, Collections.singletonList(UnbuiltClick.TAG));
			}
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
			unbuiltPrompt.hide();
			unbuiltWatcher.clear();
			eventLog.clear();
		}
	}

	@Subscribe
	public void onMenuOptionClicked(MenuOptionClicked e)
	{
		eventLog.menuClick(client.getTickCount(), SnapshotCollector.clean(e.getMenuOption()),
			SnapshotCollector.clean(e.getMenuTarget()), String.valueOf(e.getMenuAction()), e.getId(),
			e.getParam0(), e.getParam1(), e.getItemId());
		if (config.unbuiltPrompt())
		{
			try
			{
				unbuiltWatcher.clicked(unbuiltClick(e));
			}
			catch (RuntimeException ex)
			{
				log.debug("Couldn't read the clicked option: {}", ex.getMessage());
				unbuiltWatcher.clicked(null);
			}
		}
	}

	/**
	 * Turns a menu click into what the server would need to answer, or null for clicks that can't
	 * be unbuilt content (walking, examining, using an item on something).
	 */
	private UnbuiltClick unbuiltClick(MenuOptionClicked e)
	{
		MenuAction action = e.getMenuAction();
		String option = SnapshotCollector.clean(e.getMenuOption());
		String target = SnapshotCollector.clean(e.getMenuTarget());
		int tick = client.getTickCount();
		WorldView wv = client.getTopLevelWorldView();
		switch (action)
		{
			case GAME_OBJECT_FIRST_OPTION:
			case GAME_OBJECT_SECOND_OPTION:
			case GAME_OBJECT_THIRD_OPTION:
			case GAME_OBJECT_FOURTH_OPTION:
			case GAME_OBJECT_FIFTH_OPTION:
				return new UnbuiltClick(UnbuiltClick.Kind.OBJECT, option, optionNumber(action, MenuAction.GAME_OBJECT_FIRST_OPTION),
					target, e.getId(), -1, scenePoint(wv, e.getParam0(), e.getParam1()), action.name(), tick);
			case NPC_FIRST_OPTION:
			case NPC_SECOND_OPTION:
			case NPC_THIRD_OPTION:
			case NPC_FOURTH_OPTION:
			case NPC_FIFTH_OPTION:
			{
				NPC npc = e.getMenuEntry().getNpc();
				String name = npc != null && npc.getName() != null ? SnapshotCollector.clean(npc.getName()) : target;
				int id = npc != null ? npc.getId() : -1;
				int index = npc != null ? npc.getIndex() : e.getId();
				WorldPoint wp = npc != null ? npc.getWorldLocation() : null;
				return new UnbuiltClick(UnbuiltClick.Kind.NPC, option, optionNumber(action, MenuAction.NPC_FIRST_OPTION), name,
					id, index, wp == null ? null : new int[]{wp.getX(), wp.getY(), wp.getPlane()}, action.name(), tick);
			}
			case GROUND_ITEM_FIRST_OPTION:
			case GROUND_ITEM_SECOND_OPTION:
			case GROUND_ITEM_THIRD_OPTION:
			case GROUND_ITEM_FOURTH_OPTION:
			case GROUND_ITEM_FIFTH_OPTION:
				return new UnbuiltClick(UnbuiltClick.Kind.GROUND_ITEM, option,
					optionNumber(action, MenuAction.GROUND_ITEM_FIRST_OPTION), target, e.getId(), -1,
					scenePoint(wv, e.getParam0(), e.getParam1()), action.name(), tick);
			case CC_OP:
			case CC_OP_LOW_PRIORITY:
				if (e.getItemId() > 0 && !"Use".equalsIgnoreCase(option) && !"Examine".equalsIgnoreCase(option))
				{
					return new UnbuiltClick(UnbuiltClick.Kind.ITEM, option, e.getId(), target, e.getItemId(), -1, null,
						action.name(), tick);
				}
				return null;
			default:
				return null;
		}
	}

	private static int optionNumber(MenuAction action, MenuAction first)
	{
		return action.ordinal() - first.ordinal() + 1;
	}

	private static int[] scenePoint(WorldView wv, int sceneX, int sceneY)
	{
		if (wv == null)
		{
			return null;
		}
		WorldPoint wp = WorldPoint.fromScene(wv, sceneX, sceneY, wv.getPlane());
		return new int[]{wp.getX(), wp.getY(), wp.getPlane()};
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
		if (config.unbuiltPrompt() && GAME_MESSAGES.contains(e.getType()) && !controller.isActive())
		{
			String message = SnapshotCollector.clean(e.getMessage());
			int tick = client.getTickCount();
			UnbuiltClick click = unbuiltWatcher.message(message, tick, UnbuiltWatcher.lines(config.unbuiltMessages()),
				UnbuiltWatcher.lines(config.unbuiltNever()));
			if (click != null)
			{
				unbuiltPrompt.show(click, message, tick);
			}
		}
	}

	@Subscribe
	public void onVarbitChanged(VarbitChanged e)
	{
		eventLog.varChange(client.getTickCount(), e.getVarpId(), e.getVarbitId(), e.getLongValue());
	}
}
