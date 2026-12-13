# Callout

A RuneLite plugin for marking up the game and sending it somewhere useful. Press a hotkey and the game
view freezes. Mark what you mean, write a note on each mark, pick a category and send. The report goes
to your own web dashboard on GitHub Pages, with both screenshots, your notes and the game data behind
everything you marked.

Use it for bug reports, content feedback, guides or anything else where "look at this" needs to be
exact. It works on any server, official or private.

## Install

1. Download `callout-<version>.jar` from the [latest release](../../releases/latest).
2. Put it in the `sideloaded-plugins` folder inside your client's folder. For RuneLite that's
   `.runelite` in your home folder (`%USERPROFILE%\.runelite\sideloaded-plugins\` on Windows,
   `~/.runelite/sideloaded-plugins/` on macOS and Linux). A private server's client often keeps its own
   folder instead, such as `.rlcustom` or one named after the server, so use that one's
   `sideloaded-plugins` folder.
3. Start RuneLite with `--developer-mode` (sideloaded plugins only load in developer mode).
4. Turn on **Callout** in the plugin list.

To update, replace the jar with the new one and restart RuneLite.

## Set up your dashboard

The dashboard is a web page that lists your reports with filters for status, priority and category, a
search bar, both screenshots, the notes, a game data inspector, and **Mark Fixed**, **Reopen** and
**Add Note** buttons.

Setting it up takes three steps and a couple of minutes:

1. On GitHub, make a new **public** repository for your reports, for example `Callout-Reports`. It can
   be empty.
2. In the plugin settings, open **GitHub dashboard** and tick **Set up GitHub for me**. GitHub's
   [new token page](https://github.com/settings/personal-access-tokens/new?name=Callout&description=Uploads+Callout+reports&expires_in=none&contents=write&pages=write)
   opens with the name, no expiry, **Contents** and **Pages** already picked. Under **Repository
   access**, choose **Only select repositories** and pick the repository from step 1, then press
   **Generate token** and copy it.
3. Fill in **Repository** (`owner/repo`, or paste the repository's link) and **Token**, then tick
   **Set up GitHub for me** again.

The plugin then adds the dashboard page to your repository, turns on GitHub Pages and posts your
dashboard's link in the chat. Files already in the repository are kept. The page takes a minute or two
to come online the first time.

Each report is uploaded in the background, so the game doesn't pause:

```
bugs/
  index.json             one line per report, newest first
  <id>/marked.png        the marked-up screenshot
  <id>/clean.png         the clean screenshot
  <id>/report.json       everything the plugin captured, plus id, status, notes and claudeNotes
```

If an upload fails, the report is saved on your computer instead and the chat says why. Turn off
**Publish to GitHub** to keep every report on your computer only, or turn on **Always keep a local
copy** to keep both. Private, friends and clan chat are never put in a report.

Good to know:

- Free GitHub Pages only works for public repositories, so anyone can see the screenshots, notes and
  player name on your dashboard.
- The token only works on the one repository you picked, and it is kept in the plugin's settings.
- If you run your own build, setting `GitHubSetup.CLIENT_ID` to a GitHub OAuth app's client id (with
  Device Flow on) adds a browser sign-in that also makes the repository. Release builds leave it off.
- To mark reports fixed or add notes on the web page, press **Settings** on the page and paste a
  fine-grained token. It stays in that browser only.
- [`CLAUDE.md`](CLAUDE.md) (also copied into every dashboard) explains the report files so Claude Code
  can pick up open reports, fix them, add to `claudeNotes` and set `status` to `fixed`.

## Using it

Press **Ctrl+Shift+B** (change it under **Capture hotkey**). You need to be logged in.

| Action | What it does |
|---|---|
| Hover | Highlights what the click would mark, with a tooltip naming it |
| Scroll | Cycles through everything under the cursor (an NPC on a tile under a tree, and so on) |
| Click | Marks the highlighted thing and opens a note for it |
| Shift-click | Marks the tile itself |
| Click on empty space | Drops a point mark |
| Drag | Draws an arrow; it records what it points at |
| Click a badge | Reopens that mark's note |
| Right-click a badge | Removes the mark |
| Ctrl+Z | Undoes the last mark |
| Enter | Opens the send panel |
| Esc twice | Throws the report away |

The send panel takes an optional title, a priority (Low, Medium, High) and a category. Arrow keys move
through the categories, Enter sends. The plugin remembers the last category you used. Without a title,
the report is named after the first note.

Categories are every skill (Sailing and Construction included), plus Combat, Bosses, Minigames, Quests,
Interfaces, Items, NPCs, World/Map and Other. Add your own under **Extra categories**, separated by
commas.

## What a report holds

Reports saved on your computer go in a `callout-reports` folder inside your client's folder (the same
folder that holds `sideloaded-plugins`). The full path shows in the game chat each time. The layout is:

```
callout-reports/
  Construction/
    2026-12-12_16-57-13_door-hotspot-wont-build/
      README.md        a summary with the marks and notes
      screenshot.png   the frame with marks, arrows, badges and notes drawn on, at 2x
      clean.png        the frame with nothing drawn on it
      report.json      everything below
```

The marked-up screenshot is drawn at twice the game's resolution so the text and lines stay sharp. The
clean screenshot is the client's own frame, pixel for pixel.

`report.json` (format `callout-report/1`) holds:

- `annotations`: one entry per badge number, with the note, its screen bounds and the game data for what
  was marked: NPC id and name, index, tile, animation, health; object id, name, impostor, loc shape and
  rotation; ground item id and quantity; widget packed id, group and child, text, sprite, item; tile
  coordinates, collision flags and instance template. Arrows carry their from and to points and what
  they point at.
- Game state at the moment of capture: client revision, world, tick, camera, player tile and region, run
  energy, inventory, equipment, skills, open interfaces, the right-click menu, the last menu clicks,
  recent public and game chat and recent varbit and varp changes.
- `surrounding_context`: every visible NPC, player, ground item and object on screen, nearest first.

## Source layout

```
src/main/java/com/callout/
  CalloutPlugin.java     wires everything together: hotkey, capture, sending, GitHub setup
  CalloutConfig.java     the settings panel
  capture/               reads the frozen frame and everything clickable on it
  editor/                the markup editor: input, layout, drawing
  report/                turns a finished markup into files and saves them locally
  github/                GitHub API, dashboard upload and the in-plugin setup
dashboard-template/      the dashboard page, README and CLAUDE.md copied into each new dashboard
docs/                    a copy of the dashboard page for this repository's own GitHub Pages
```

## Building it yourself

```
./gradlew test jar
```

The jar is written to `build/libs/`. Pushing a tag like `v1.1.0` builds it and publishes a release with
the jar attached. You can also run the **Build and release** workflow from the Actions tab and type the
tag there.
