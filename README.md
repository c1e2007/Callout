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

**One click.** In the plugin settings, open **GitHub dashboard** and tick **Set up GitHub for me**. A
GitHub page opens in your browser and the game chat shows a short code (it's also copied for you). Sign
in, paste the code and press **Authorize**. The plugin then makes a public `Callout-Reports` repository
on your account, adds the dashboard page, turns on GitHub Pages, fills in the settings and posts your
dashboard's link in the chat. The page takes a minute or two to come online the first time. To use
another name or a repository you already have, type it in **Repository** before you tick the box.

**By hand.** Make a public repository, then a
[fine-grained token](https://github.com/settings/personal-access-tokens/new?name=Callout&description=Uploads+Callout+reports&expires_in=none&contents=write&pages=write)
for just that repository (the link picks everything but the repository). Fill in **Repository** and
**Token**. The first report adds `bugs/`; copy the files in [`dashboard-template/`](dashboard-template)
into the repository and turn on **Settings > Pages** for the `main` branch to get the web page.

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
- The sign-in lets the plugin create and change your public repositories, and it is kept in the
  plugin's settings. A fine-grained token made by hand can be limited to the one repository.
- If you fork Callout, register your own GitHub OAuth app (Device Flow on) and put its client id in
  `GitHubSetup.CLIENT_ID`. Leaving it empty switches the plugin to the token setup.
- To mark reports fixed or add notes on the web page, press **Settings** on the page and paste a
  fine-grained token. It stays in that browser only.
- Setup only uses an empty repository, or one that already holds a Callout dashboard. It won't put
  reports in a repository with other files in it, such as a plugin's source code.
- The dashboard uses the game's fonts, from RuneLite's copies (BSD 2-Clause, see
  `dashboard-template/fonts/LICENSE-RuneLite.txt`). Its header art comes from the classic RuneScape
  website, in `dashboard-template/img/`. Skill and category icons are loaded from the [Old School RuneScape Wiki](https://oldschool.runescape.wiki).
  RuneScape images and fonts belong to Jagex. `dashboard-template/files.txt` lists every file setup
  copies; keep it in step when adding or removing one (CI checks it).
- [`CLAUDE.md`](CLAUDE.md) (also copied into every dashboard) explains the report files so Claude Code
  can pick up open reports, fix them, add to `claudeNotes` and set `status` to `fixed`.

## Using it

Press **Ctrl+Shift+B** (change it under **Capture hotkey**). You need to be logged in.

The editor's toolbar sits in a solid box just above the chat box, so it stays out of the game view
and clicks on it never land on the game behind it. Everything is a button:

| Button | What it does |
|---|---|
| Mark | Click anything to tag it and write a note. Clicking empty space drops a point mark |
| Arrow | Drag from one spot to another; the arrow records what it points at |
| Tile | Click a tile to tag the tile itself |
| Note | Adds a plain note that isn't tied to anything. Notes are listed together in the top-left corner |
| Undo | Removes the last mark |
| Discard | Throws the report away (click it twice) |
| Send | Opens the send panel |

Hovering highlights what a click would tag, and the scroll wheel cycles through everything under the
cursor (an NPC on a tile under a tree, and so on). Dragging draws an arrow with any tool. Click a
badge to reopen its note, and right-click a badge to remove it. Type a note, then click anywhere to
save it.

The send panel takes an optional title, a priority (Low, Medium, High) and a category, with **Send**
and **Back** buttons. The plugin remembers the last category you used. Without a title, the report is
named after the first note.

### Unbuilt content

When you click an NPC, object or item option and the game answers **Nothing interesting happens.**, a
box above the chat asks whether to report it:

- **Report it** opens the editor with the thing already tagged and a note naming it, its ID, the option
  number and the tile, for example `Climb-up Ladder (object 16683, option 1) at 3222, 3218, 0`. The
  report is tagged **Not built yet** and its `report.json` has an `unimplemented` section with the
  same data, so a developer can go straight to the right ID and option.
- **Not now** hides the box. It goes away by itself after 20 seconds too.
- **Never for this** stops asking about that thing and option. The list is under **Never ask about**
  in the plugin settings, where you can delete a line to be asked again.

Each thing and option is only offered once per session. Add other messages your server uses under
**Messages to watch for**, one per line, or turn the box off with **Offer to report unbuilt content**.
On the dashboard, the **Tags** filter shows just the Not built yet reports.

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

The jar is written to `build/libs/`. Pushing a tag like `v1.5.0` builds it and publishes a release with
the jar attached. You can also run the **Build and release** workflow from the Actions tab and type the
tag there.
