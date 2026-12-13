# Callout Dashboard

A web tracker for reports sent with the [Callout](https://github.com/c1e2007/Callout) RuneLite plugin.
Every report you send in game shows up here with its screenshots, notes and game data.

## Set it up in 3 steps

The easy way: in RuneLite, open the Callout settings, open **GitHub dashboard** and tick
**Set up GitHub for me**. The plugin does all three steps below for you.

To do it by hand:

1. **Make your copy.** Press **Use this template**, then **Create a new repository**. Name it, for example
   `Callout-Reports`, and leave it **Public** (GitHub Pages is free only for public repositories).
2. **Turn on the page.** In your new repository open **Settings > Pages**, set **Branch** to `main` and the
   folder to `/ (root)`, and press **Save**. After a minute or two your dashboard is at
   `https://<your-username>.github.io/<repository-name>/`.
3. **Connect the plugin.** Make a
   [fine-grained token](https://github.com/settings/personal-access-tokens/new) for just this repository
   with **Contents: Read and write**. In the Callout settings, under **GitHub dashboard**, fill in
   **Repository** (`username/Callout-Reports`) and **Token**.

## Good to know

- The repository is public, so anyone can see the screenshots, notes and the player name on each report.
  Don't use it for anything private.
- To mark reports fixed or add notes on the web page, press **Settings** on the page and paste a token. It
  is kept in that browser only.
- Each report lives in `bugs/<id>/` (`marked.png`, `clean.png`, `report.json`), and `bugs/index.json` lists
  them all. `CLAUDE.md` explains the format so Claude Code can work through open reports.
