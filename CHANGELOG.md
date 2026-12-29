# Changelog

## [2.2.0] — 2026-12-29

Stable release of 2.2.0. One jar supports Minecraft **26.2**, **26.3** and **26.4.1**.
Custom radial buttons can now use their own fill color.

## Highlights

- One jar for Minecraft 26.2, 26.3 and 26.4.1.
- Radial menu editor, custom buttons with fill colors and circular color picker,
  icon picker and homes grid.
- Homes and worlds refresh modes, with refresh buttons in the teleport menu.

## Added

- **Homes and worlds refresh**: a new setting with three modes. `Background` fetches
  at any time. `While open` fetches only with the teleport menu open, and cancels the
  request when you close it. `Manual only` waits for the refresh buttons.
- **Teleport menu**: refresh buttons beside the `Homes` and `Worlds` titles.
- **Auto expand /ah view**: a new setting, off by default. Turn it on to click the
  auction house's Expand View button for you, so the wide list opens at once.
- **Radial menu editor**: move, spin, add, edit or remove ring buttons.
- **Custom buttons**: any command, optional cooldown, your own picture.
- **Custom button fill color**: set a hex color for a custom radial button, or leave
  it empty for an automatic color based on the button id.
- **Circular color picker**: the `Pick color…` button opens a wheel for hue and
  saturation, a brightness bar, a color preview and an `Auto` reset. The hex field
  still accepts manual values.
- **Icon picker**: your PNGs and the pack's icons, with search.
- **Homes grid**: up to 21 slots, swipe or scroll to page.
- **Gestures Compatibility**: gestures render as the player's own body.
- **Social Menu Filter**: no emoji placeholders or NPC pseudo-players.
- **Auto Completion Enhancements**: correct emoji, mention and word completion in chat.
- **Compatibility self-test**: run with `-Dopenorigins.selftest=true` to check every
  version-compatibility helper and open each affected screen. The report is written to
  `logs/openorigins_shim_selftest.txt`.

## Changed

- **Minecraft 26.2, 26.3 and 26.4.1**: the 26.4 rendering, screen and input APIs
  are supported while 26.2 and 26.3 keep working from the same jar.
- **Server connection**: keep-alive packets are answered while the client is still
  loading, so the server does not drop long joins.
- **Network fixes**: an unset common packet version is treated as version 1.
- **Settings**: Tab reaches the search box first. Category rows show a white outline
  when focused and open with Enter or Space.
- **Icon picker**: the search bar now matches the settings screen, and the grid shows
  one more row of icons. Browse and Open folder share one footer line; the left and
  right buttons shrink on a narrow window instead of running under Done.
- **Radial editor**: the catalog row content sits one pixel higher, so the command
  hint no longer touches the selection frame.
- **Ring buttons**: balloons are gone; old layouts reset to the default ring.
  Auction House, Realm, Badges and Wardrobe are added from the catalog.
- Pictureless ring icons draw as a square with the label under it.
- **Radial fill** shows ON, HIDDEN, OFF in the other values' colours.

## Fixed

- **Homes and worlds**: the held item, the hotbar and the HUD no longer go empty
  while these menus are read.
- **Social Menu Filter**: chat-log pseudo-players are filtered from the social menu
  list and player count.
- **Inventory slots**: the slot highlight and overlay coordinates are correct on 26.4.1.
- **Settings**: the selected tab no longer shows a white focus outline on top of the
  accent bar.

### Notes

- Requires **Java 25**, Fabric Loader **0.19.5+**, a matching Fabric API and one of
  Minecraft **26.2**, **26.3** or **26.4.1**.
- Client-side only: nothing changes in singleplayer or on other servers.

## [2.1.0-beta3] — 2026-12-14

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Added

- **Homes and worlds refresh**: a new setting with three modes. `Background` fetches
  at any time. `While open` fetches only with the teleport menu open, and cancels the
  request when you close it. `Manual only` waits for the refresh buttons.
- **Teleport menu**: refresh buttons beside the `Homes` and `Worlds` titles.

## Fixed

- **Homes and worlds**: the held item, the hotbar and the HUD no longer go empty
  while these menus are read.

## [2.1.0-beta2] — 2026-12-09

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Added

- **Auto expand /ah view**: a new setting, off by default. Turn it on to click the
  auction house's Expand View button for you, so the wide list opens at once.

## Changed

- **Settings**: Tab reaches the search box first. Category rows show a white outline
  when focused and open with Enter or Space.
- **Icon picker**: the search bar now matches the settings screen, and the grid shows
  one more row of icons.
- **Icon picker**: Browse and Open folder share one footer line. The left and right
  buttons shrink on a narrow window instead of running under Done.
- **Radial editor**: the catalog row content sits one pixel higher, so the command
  hint no longer touches the selection frame.

## [2.1.0-beta1] — 2026-12-07

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

Supports the new rank home slots, plus a transport menu you can arrange.

## Added

- **Radial menu editor**: move, spin, add, edit or remove ring buttons.
- **Custom buttons**: any command, optional cooldown, your own picture.
- **Icon picker**: your PNGs and the pack's icons, with search.
- **Homes grid**: up to 21 slots, swipe or scroll to page.
- **Gestures Compatibility**: gestures render as the player's own body.
- **Social Menu Filter**: no emoji placeholders or NPC pseudo-players.
- **Auto Completion Enhancements**: correct emoji, mention and word completion in chat.

## Changed

- **Ring buttons**: balloons are gone; old layouts reset to the default ring.
- Auction House, Realm, Badges and Wardrobe are added from the catalog.
- Pictureless ring icons draw as a square with the label under it.
- **Radial fill** shows ON, HIDDEN, OFF in the other values' colours.

## [2.0.0-beta7] — 2026-11-19

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Fixed

- **Enhanced back cosmetics** render again on 26.3: the server no longer sends
  item components numbered by a fixed 26.2 table, it numbers them the way the
  connected client does, so the mod decodes with that numbering. Packets
  numbered like 26.2 still decode, so 26.2 clients are unaffected.

## [2.0.0-beta6] — 2026-11-18

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Fixed

- **Enhanced back cosmetics** render again: the server's item serializer was
  updated to a newer build and numbers components differently, so the mod maps
  them through that numbering instead of the old 1.21 table.

## [2.0.0-beta5] — 2026-11-17

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Added

- **Command gap** in the config: the pause the mod keeps before it sends its
  next command, 250 ms by default and tuned in 10 ms steps.

## Changed

- **Streak fetch** now starts 2s after joining instead of 5s, so the task HUD is
  filled on landing.
- The server's "you are speaking too fast" line is no longer swallowed: it stays
  in chat so it is clear why a command did not go through, and the mod backs off
  for 2s instead of 5s.
- A lost fetch answer is given up after 4s instead of 8s, so the commands
  queued behind it go out sooner.

## Fixed

- Opening the settings from the pause menu plays the click sound once.
- A late fetch answer no longer opens a server window over a container the
  player is using.
- The config no longer writes defaults over the keys it has not parsed yet.

### Notes

- Requires **Java 25**, Fabric Loader **0.19.5+** and Fabric API.
- Client-side only: nothing changes in singleplayer or on other servers.

## [2.0.0-beta4] — 2026-11-11

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Added

- **Radial background** in the teleport menu: the hovered sector is painted in
  the color of location, highlight and zone hit registration can be turned off
  in the config.
- **Config search**: a search field with a clear all button.
- **Fetch status line** in the teleport menu; a clicked teleport now is placed
  in queue.

## Changed

- **Improved Streak refetch**: the task list refreshes right after a quest is
  turned in or a tier unlocks.
- **Improved World timers**: reset timers tick live in the worlds panel and
  refetch themselves once they all run out.

## Fixed

- **Task HUD icons refetch**: custom task icons now appear without reopening
  `/streaks`.
- Background fetches stay clear of an open screen, and a late answer to a silent
  fetch is closed instead of taking over the player's container.
- Chest and chat commands are paced behind server windows instead of firing in
  the same tick.
- **Allay Arms Fix** is now off by default and hidden: Origin Realms fixed the
  models on the server.

### Notes

- Requires **Java 25**, Fabric Loader **0.19.5+** and Fabric API.
- Client-side only: nothing changes in singleplayer or on other servers.

## [2.0.0-beta3] — 2026-11-06

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Fixed

- Server menus no longer leak or pile up.
- Chest commands go out one at a time.
- Repeated clicks no longer teleport twice.
- Badger task HUD is readable in chests.
- Home name field: caret on open and QWERTY typing from a Cyrillic layout.

### Notes

- **Allay Arms Fix** is no longer needed: Origin Realms fixed it on the server.
  Turn it off manually for now — in **2.0.0-beta4** it will be disabled by default
  and hidden from the settings.
- Requires **Java 25**, Fabric Loader **0.19.5+** and Fabric API.
- Client-side only: nothing changes in singleplayer or on other servers.

## [2.0.0-beta2] — 2026-11-05

Small beta with a single fix for Discord Rich Presence.

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Fixed

- **Discord Rich Presence** works again: the mod no longer stops publishing your
  activity when the Discord app id setting is empty, and falls back to the built-in
  app id instead.

### Notes

- Requires **Java 25**, Fabric Loader **0.19.5+** and Fabric API.
- Client-side only: nothing changes in singleplayer or on other servers.

## [2.0.0-beta1] — 2026-10-19

First **2.0** beta. Covers everything since **1.0.1**: a rebuilt settings menu,
support for Minecraft 26.2 and 26.3 in one jar, the Auction Price Database,
several new fixes and a large performance pass.

> Beta: features marked *Experimental* are still being worked on. Expect bugs and crashes.

## Highlights

- One jar for Minecraft 26.2 and 26.3.
- Auction Price Database: browse, search and check auction sales.
- Rebuilt settings menu with brand new look, tabs and collapsible groups
- New togglable fixes: Moa facing, model culling and block flicker.

## Added

#### Auction Price Database *(Experimental)*

- Browse and search auction sales, with item pictures and details.
- Price statistics per item, including average and volume-weighted prices.
- Rarity filter and a separate group for items without a badge.
- Sale history per item, plus delete and clear actions.
- Exclude sellers you don't want in the stats.
- A notice when the database format may still change.

#### Auction House

- Per-item price on multi-item listings, styled like the server's own row.

#### Configuration UI

- Rebuilt settings menu with tabs on the left: General, HUD & Slots, Client
  fixes, Network fixes, Experimental, Servers, Debug.
- Collapsible groups you can open with a right-click.
- Reset to default options
- Tooltips for every feature, plus a visual editor for the task HUD position.
- Servers tab with a server address list and automatic Origin server detection.

#### Client Fixes

- **Moa Facing Fix** — the Moa mount no longer walks backwards.

#### Hotkeys

- Auction house (`/ah`) and Auction Price Database hotkeys.
- Live toggle for Entity Extrapolation.

#### Experimental

- **Entity Extrapolation** — shows custom mobs slightly ahead to match their
  real hitboxes. Adjustable, with an optional hotkey to compare on the fly.

#### Debug

- Outbox Monitor: a small panel showing what the mod sends to the server
  (off by default).
- Verbose debug logging (off by default).
- Rebindable scan key for dumps.
- Clear saved data caches (keeps the auction price database).

#### Other

- Quick-join button on the title screen, plus options for the title and pause
  menu buttons.
- Default home tooltip text bundled for when no data is loaded yet.

## Changed

- One jar now works on Minecraft 26.2 and 26.3.
- **Badger Task HUD:** shows requirements and progress, the current
  stage tier and the reset timer, with an optional backdrop.
- **Homes:** reset timers, world colours and tooltips now match the server, and
  newly created homes have correct descriptions right away.
- **Teleport Menu:** Added default keybind `B`.
- **Network fixes:** Custom Item IDs and strict recipe matching gathered in one
  tab, and recipe matching now handles custom items better.
- **Performance:** less stutter in busy areas, faster menus.
- **Look and feel:** cleaner rows, a smoother selection highlight and more
  consistent sizing across menus.

## Fixed

- Culling: expanded boxes for armor stands, display models and item frames
  now actually work.
- Auction Price Database: recently sold items no longer affect prices.
- Badger tasks: fixed broken or missed scans, wrong reset timers and the stage
  tier row.
- Homes: fixed expired homes showing the wrong timer and world visits appearing
  in the list.
- Fixed leftover menu windows that could stay open or block other menus after
  leaving a server.
- Fixed duplicate registry entries and stale scoreboard packets kicking players.
- Removed leftover debug logging, unused text and temporary probes.

### Notes

- Requires **Java 25**, Fabric Loader **0.19.5+** and Fabric API.
- Client-side only: nothing changes in singleplayer or on other servers.
- This changelog starts at 2.0.0-beta1 and covers all changes since 1.0.1.
