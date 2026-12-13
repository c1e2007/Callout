# Callout Dashboard

A web tracker for reports sent with the [Callout](https://github.com/c1e2007/Callout) RuneLite plugin.
Every report you send in game shows up here with its screenshots, notes and game data.

## How this was set up

The Callout plugin put this page here: in RuneLite, under the Callout settings, **GitHub dashboard** and
**Set up GitHub for me** add the dashboard files to a public repository and turn on GitHub Pages. The
dashboard is at `https://<your-username>.github.io/<repository-name>/` and takes a minute or two to
come online the first time.

If GitHub Pages isn't on, open **Settings > Pages** in this repository, set **Branch** to `main` and the
folder to `/ (root)`, and press **Save**.

## Good to know

- The repository is public, so anyone can see the screenshots, notes and the player name on each report.
  Don't use it for anything private.
- To mark reports fixed or add notes on the web page, press **Settings** on the page and paste a token. It
  is kept in that browser only.
- Each report lives in `bugs/<id>/` (`marked.png`, `clean.png`, `report.json`), and `bugs/index.json` lists
  them all. `CLAUDE.md` explains the format so Claude Code can work through open reports.
- The page uses the game's fonts from `fonts/` (RuneLite's copies, BSD 2-Clause, see
  `fonts/LICENSE-RuneLite.txt`). The header art in `img/` comes from the classic RuneScape website, and skill and category icons load from the Old School RuneScape Wiki. RuneScape
  images and fonts belong to Jagex.
