package com.callout;

import java.awt.event.InputEvent;
import java.awt.event.KeyEvent;
import net.runelite.client.config.Config;
import net.runelite.client.config.ConfigGroup;
import net.runelite.client.config.ConfigItem;
import net.runelite.client.config.ConfigSection;
import net.runelite.client.config.Keybind;

@ConfigGroup(CalloutConfig.GROUP)
public interface CalloutConfig extends Config
{
	String GROUP = "callout";
	String LAST_CATEGORY_KEY = "lastCategory";
	String GITHUB_ENABLE_KEY = "enableGitHub";
	String GITHUB_REPO_KEY = "githubRepo";
	String GITHUB_TOKEN_KEY = "githubToken";
	String GITHUB_SETUP_KEY = "githubSetup";

	@ConfigSection(
		name = "Capture",
		description = "How a report is started and what goes into it",
		position = 0
	)
	String captureSection = "capture";

	@ConfigSection(
		name = "GitHub dashboard",
		description = "Where finished reports go: your own web bug tracker on GitHub Pages, or this computer",
		position = 1
	)
	String githubSection = "github";

	@ConfigItem(
		keyName = "hotkey",
		name = "Capture hotkey",
		description = "Freezes the game view and opens the markup editor",
		position = 0,
		section = captureSection
	)
	default Keybind hotkey()
	{
		return new Keybind(KeyEvent.VK_B, InputEvent.CTRL_DOWN_MASK | InputEvent.SHIFT_DOWN_MASK);
	}

	@ConfigItem(
		keyName = "extraCategories",
		name = "Extra categories",
		description = "Your own categories for the picker, separated by commas",
		position = 1,
		section = captureSection
	)
	default String extraCategories()
	{
		return "";
	}

	@ConfigItem(
		keyName = "includeVarps",
		name = "Include varps",
		description = "Adds every non-zero varp to report.json",
		position = 2,
		section = captureSection
	)
	default boolean includeVarps()
	{
		return true;
	}

	@ConfigItem(
		keyName = "includeChat",
		name = "Include recent chat",
		description = "Adds the last game and public chat messages to report.json (private, friends and clan chat are never included)",
		position = 3,
		section = captureSection
	)
	default boolean includeChat()
	{
		return true;
	}

	@ConfigItem(
		keyName = GITHUB_SETUP_KEY,
		name = "Set up GitHub for me",
		description = "Tick to set up your dashboard. With Repository and Token empty, it opens GitHub's token page with "
			+ "everything picked and tells you the steps. With both filled in, it adds the dashboard page to your "
			+ "repository and turns on GitHub Pages",
		position = 0,
		section = githubSection
	)
	default boolean githubSetup()
	{
		return false;
	}

	@ConfigItem(
		keyName = GITHUB_ENABLE_KEY,
		name = "Publish to GitHub",
		description = "Uploads every report to the repository below. Turn off to keep reports on this computer only",
		position = 1,
		section = githubSection
	)
	default boolean enableGitHub()
	{
		return true;
	}

	@ConfigItem(
		keyName = GITHUB_REPO_KEY,
		name = "Repository",
		description = "Your dashboard repository as owner/repo, for example username/Callout-Reports. A pasted "
			+ "repository link works too",
		position = 2,
		section = githubSection
	)
	default String githubRepo()
	{
		return "";
	}

	@ConfigItem(
		keyName = GITHUB_TOKEN_KEY,
		name = "Token",
		description = "A fine-grained token for just your dashboard repository, with Contents and Pages read and write. "
			+ "Set up GitHub for me opens the page that makes one. Anyone with it can change that repository, so keep it private",
		position = 3,
		section = githubSection,
		secret = true
	)
	default String githubToken()
	{
		return "";
	}

	@ConfigItem(
		keyName = "alwaysSaveLocal",
		name = "Always keep a local copy",
		description = "Also saves every report to the callout-reports folder inside your client's folder (.runelite, or your "
			+ "server client's own folder). Reports that can't be uploaded are always saved there",
		position = 4,
		section = githubSection
	)
	default boolean alwaysSaveLocal()
	{
		return false;
	}
}
