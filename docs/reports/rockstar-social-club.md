# Rockstar Games Social Club link: findings (2026-12-15)

## Decision
Not implemented. No safe method exists that avoids sharing the account password or session cookies. Manual tracking (below) covers the gap.

## What exists
- Rockstar publishes no public API for Social Club stats or progress. Only an unofficial community "cheat sheet" describes scraping public profile stats ([rockstar-api.readthedocs.io](https://rockstar-api.readthedocs.io/)). It warns that scraping may violate Rockstar's Terms of Service, and notes the site is JavaScript/AJAX-heavy, so scripted access is fragile.
- Social Club statistics trackers are documented for GTA Online and older titles. Nothing found shows a GTA VI stats or progress page there. A search on 2026-12-15 returned no source for GTA VI stats on Social Club. Treat as unconfirmed, and check the logged-in Social Club page yourself.
- Social Club branding was largely removed from the website in November 2023 ([GTA wiki](https://gta.fandom.com/wiki/Rockstar_Social_Club)); the account system remains.

## How login would work (and why it is rejected)
- Social Club has no OAuth for third parties. Any automated read needs the account password or a logged-in session cookie.
- Storing either in the browser, the repo, or Vercel would hand over account control (Rockstar account is also tied to GTA Online and purchases). This violates the rule: never ask for the password, never store credentials.

## Risk
- Rockstar enforces its Terms of Service with suspensions and permanent bans ([Rockstar ban policy](https://support.rockstargames.com/articles/6TQUYFNHlH6HQVqgPtHqmt/rockstar-games-%EC%98%A8%EB%9D%BC%EC%9D%B8-%EC%9D%B4%EC%9A%A9-%EC%A0%95%EC%A7%80-%EB%B0%8F-%EC%B6%94%EB%B0%A9-%EC%A0%95%EC%B1%85)) and has acted against third-party tooling before ([PCGamesN, FiveM](https://www.pcgamesn.com/grand-theft-auto-v/rockstar-bans-users-of-fivem-multiplayer-mod-claims-it-can-facilitate-piracy)). No source found documents a ban for read-only stat viewing. Risk exists but is unquantified.
- Not verified: Rockstar ToS text on scraping (rockstargames.com/legal was not retrieved).

## Steps for the user (optional, manual)
1. Log in to Social Club in a browser and check whether a GTA VI stats or progress page exists.
2. If it does, send a screenshot. The numbers can be entered as baseline progress (evidence `user_screenshot`), with no automation.
3. Optional: ask Rockstar support whether an official data export or API exists for GTA VI.

## What replaces it
- PSN trophies: automatic (server-side token).
- Secrets, collectibles, hidden events with no trophy: manual checkbox + note per item, saved in the database (`objective_progress`, evidence `user_manual`), with per-kind counters on the overview.
