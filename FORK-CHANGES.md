# Nuvio Arc+ — changes on top of Nuvio Arc

Nuvio Arc+ is a personal build of [Nuvio Arc](https://github.com/ysosrs123/NuvioTV-Fork) by ysosrs123
(itself built on Nuvio by Tapframe and friends). It follows each Arc release and replays the changes below
on top. They live on three branches, each building on the one before:

| Branch | What it holds |
|---|---|
| `my-main` | Features that are ready, plus this build's own identity (name, app id, install script) |
| `my-extras` | Player and details-page changes (OSD, badges, focus, menus) |
| `try-perf` | Performance changes, aimed at weak boxes |

Everything was tested on three TVs: a Box R 4K Plus (armv7, 3 GB, the weak one), a 2017 Shield and a Shield
tube. Unit tests are included where the logic is testable; the commit messages explain each change.

---

## Home and Continue Watching

- **Continue Watching split into Series and Movies rows** (Modern layout), so a film doesn't push the next
  episode of a show out of view.
- **Sort Continue Watching by last aired date**: shows whose newest episode aired most recently come first.
  Each show's date is read once before sorting; a date arriving mid-sort while the row loaded could close the app.
- **One card per show**: a series saved under both its IMDb and its TMDB id made two cards, the TMDB one often
  from stray older episodes (S14 E6 beside the right S15 E8). The card furthest along stays.
- **A saved next-up is only reused when it was worked out from the episode you're on**: an older series could
  keep a stale card (a season 3 episode for a show being watched in season 1) until the cache was cleared.
- **Recently Watched row**: the titles you watched recently, newest first, with a window setting (days).
  It follows the Watch Progress source: Nuvio Sync, Trakt (`sync/history`), Simkl, MDBList or WeTrakr.
  Cards get poster, backdrop and logo (so the hero shows), saved between launches.
- **Upcoming row opens the details page** instead of starting playback.
- **Episodes left counts an episode from the day after it airs** when the add-on gives only a date (a plain
  date, or a stamp at midnight UTC, noon UTC as Xperience sends, or local midnight). Read as a time, it counted
  tonight's episode from the evening before or from that morning. A real air time still counts from that moment.
- **Pill style for Continue Watching** (Home & pages > Continue watching style): a round picture with the watched part
  as a ring around it, the title, a line with the episode and time left, and the episodes left in the top right.
  Each pill is as wide as its text between a minimum and a maximum; longer text scrolls on focus. Glass in the V2
  look (the ring area keeps its colour when the pill lights up), the card colour otherwise. Modern, Classic and
  Grid layouts. The top line shows a Resume or New chip, and a shuffled show shows a shuffle icon where the
  count goes.
- **Coming up hands over to Continue Watching**: once an episode of a show you follow airs, it moves into
  Continue Watching (S1 E1 for a show you haven't started) with its episodes-left count.
- **Move to Continue Watching** (Home & pages > Home content): when that happens. Next day (the default), or 1, 2, 4, 8, 12,
  24, 36 or 48 hours after it airs. An episode with no air time waits until the next day, and one day more for 36 or
  48 hours. Films stay in Coming up through their day.
- **Shuffled shows show a new episode first**: when a new episode airs past the furthest one you watched, the
  card is a plain Next card with its count; once you're caught up it goes back to shuffle.
- **Resetting progress keeps the show in Continue Watching** as a Next card with its count, for older shows too.
- **Show names lose a stray episode code**: a saved name like "Show S02E05" (from a player or file title)
  gives way to the show's own name.
- **Drop show** in the Continue Watching long-press menu (shows only): marks the show Dropped on every
  connected tracker — Simkl (moves to Dropped), WeTrakr (Dropped list), Trakt (`POST users/hidden/dropped`)
  and MDBList (`POST /sync/dropped`) — then clears the card as Remove does. History, ratings and the Nuvio
  library are left alone. A note says which trackers took it. Since Arc 1.2.0-arc.6.1 (Trakt on the new sync
  engine) the Trakt drop asks the Trakt sync to refresh, so the dropped show leaves at once.

- **Ambient mode uses the same catalogs as Home**: built-in lists (your Library source's lists, such as
  WeTrakr, Trakt or Simkl) and media servers can be picked, not only add-ons. If the chosen catalogs give no
  pictures (a stale hero pick, a list that needs a sign-in), it shows your Home rows instead of a black screen.

- **The profile picker's logo follows the profile in focus**: the Arc+ logo takes the theme colours of the
  highlighted profile instead of staying in the colours of the profile used last.

## Details page

- **TMDB reviews** as an alternative to Trakt reviews (setting), with the TMDB logo in the review popup.
- **Icons centred in the round buttons**: they sat 6 to 7 pixels too high on the details page, and the label under a
  button started at its left edge instead of its middle.
- **Resume button shows progress**: a thin bar inside the button in the theme colour; the track goes dark
  while the V2 button is focused so it stays readable.
- **Episode card progress bar** matches the Continue Watching card and sits clear of the focus border, so it
  stays visible on the focused episode.
- **Reset progress** in the long-press menus of the Resume button and of an episode: removes the saved
  position without marking anything watched or unwatched. The player's episode panel shares the menu but
  doesn't opt in.
- **Missing episode images filled in**: an episode with no image (or Cinemeta's, which often 404s) gets TVmaze's
  still, then one of the show's textless TMDB backdrops, spread across the episodes. TMDB's own image always wins,
  so a real one shows once it's added. TVmaze is always tried; Settings > Home & pages > Detail page > "Show a scene for
  missing episode images" (on) can leave the rest blank. The player's episode panel and Next up card use them too.

## Player

- **TorBox asked again when it loses a torrent it just added**: TorBox can answer "not found" for a moment
  right after accepting a torrent, which sent Play next to the sources screen. Up to two more tries, 1.2 s apart.
- **Seek thumbnails on 3 GB boxes running the 32-bit app** (Box R): the swap check goes by the box's RAM, so a
  nearly full swap no longer stops thumbnails while plenty of memory is free. Free memory still stops them.
- **Seek thumbnails keep a TorBox connection**: Auto speed-up could ask for all 8 of TorBox's connections on a big
  4K file, and thumbnails, finding none free, gave up for the whole film. While thumbnails are being made playback
  leaves one connection for them (for a minute after each request), and a thumbnail request gets one when playback
  asked for all 8 but fewer are really open. Before playback opens its requests, its whole setting stays reserved.
- **A film opened again keeps its buffer on the 32-bit app** (Box R): the buffer a closed player gave back keeps its
  address range, and the next film fills it again, but each player counted that range as used, so a film opened
  again in the same session got a 50 MB buffer (about 4 s of a 4K remux) and stalled. What the buffer gave back is
  now remembered for the whole process.
- **Seek thumbnails from a lighter copy keep going during playback** (small boxes, 4K): a copy whose keyframes line
  up with the film's (hundreds on the same frame in every third) counts as confirmed and is remembered, so its
  pictures no longer wait for a check that needs 4K pictures, which a small box makes only while paused. A film
  opened again carries on with the copy instead of waiting, and the copy search waits for every add-on before it
  decides no copy fits (resumed from Continue watching, the list is read when the first add-on answers).
- **Thumbnail copies only from the auto-play add-ons**: a copy comes only from the add-ons on the auto-play list
  (never other add-ons or plugins; any source when the list is empty). Plain torrents (Torrentio without a debrid key)
  that the cache check found on TorBox can be copies: added to the TorBox list for the copy and removed again. The log
  says why each left-out source was left out.
- **Copy thumbnails fit beside a playing 4K film on 32-bit boxes**: while a copy decodes the buffer stays 100 MB
  under its address-space ceiling and gives back 150 MB of memory (the copy then uses the funded memory floors), and
  the copy's small decoder (up to 1080p) may open above the buffer's ceiling, short of the 300 MB hard spare. The
  buffer grows back a minute after the copy stops asking.
- **Copy thumbnails start on a 4K film's first open on 32-bit boxes** (Box R): the film's index is read while it
  plays when a copy may run (it was read only once 4K could decode, i.e. paused, so nothing started), the 150 MB
  comes off the buffer cap already in effect (memory pressure had capped it below budget minus 150, freeing
  nothing), and a picture swap holds back just before its decode is tried again with the same floors as the gate
  before it (against the stricter floor every fetched picture was dropped, unlogged). The stats screen's
  Thumbnails line shows the copy's progress on one line (`1m 100% · 10s 32% · copy 42%? · running`, "?" until
  the picture check confirms it).
- **Thumbnail copies remember what fitted**: per title, the copies (by file size) that fitted or were another cut
  are kept (200 entries at most), so a film opened again tries the one that fitted first. A copy starts whenever
  a 10 s slot is missing, not only the minute grid. Copies turned down for their length (known in a second) don't
  count toward the 4 opens (up to 4 of them). Once a title's 3 TorBox adds are spent, the rest are skipped without
  counting against the source; an add TorBox gave no link to doesn't count (5 at most). A source's penalty is
  capped at 2 (one pass had put 46.6 on Torrentio's TorBox copies, ranking them last for a month).
- **Auto-play waits for the full list when the early one has no pick**: the details page's early search is cut at
  4 s; on a busy box it could hold only PenguPlay (not on the auto-play list), and playing then opened the source
  list a second before Torrentio, Nuvio and Instant arrived. Auto-play now waits for them.
- **Thumbnails for files with their index at the end, and copies on a resumed title**: an MKV whose first SeekHead
  does not name its Cues is followed to a second SeekHead, and the file's last 2 MB are searched for Cues (a UK
  episode had no thumbnails and no stats line). Resumed from Continue watching, the player's source list never read
  as complete (plugins stay paused during playback); a list that has had streams for 20 s is now used, where the copy
  gave up after 5 minutes. Both copy records share one preferences store.
- **Continue Watching keeps series past the first 32**: the badge check marks every series it validates for a week,
  while next-up answers live in memory, so after a restart a series past the first 32 lookups with episodes left
  (The Rainmaker S2 E1, Elsbeth, Georgie & Mandy) was skipped with no answer and left the row. Only a fully watched
  series is skipped now. A season not started reads "New season" however long ago it began (the 60 days still decide
  the sort and a plain "New").
- **The "new episode" hand-over follows where the viewer is**: a viewer behind gets the episode after the last one
  watched ("Next", or "New season" for a premiere, read from the show's own episode list when the Calendar no longer
  has it) instead of the newest (The Rainmaker S2 E9 with season 2 not started). A show name saved with its episode
  code ("The Rainmaker S01E10") is shown without it. The drop-show message uses Arc's notice.
- **Thumbnails for Blu-ray .m2ts files, from a copy**: an MPEG-TS file (a disc's `00000.m2ts`) has no index, so its
  session used to end at once ("container not supported") with no thumbnails and no stats line. Its slots now stand
  on a 10 s grid of the player's length and picture, nothing is read from it, and a lighter copy of the same length
  (or PAL timing) makes every thumbnail, taken as the same film since the file has no pictures to check against.
  The stats line reads `m2ts copy 36%`. Paused with its loading held, a film's read-ahead parked in swap no longer
  holds a copy's light (up to 1080p) decode while MemAvailable keeps 250 MB after it. Since Arc 1.2.0-arc.9 this
  is Arc's own version; the stats line stays ours.
- **Dropped frames are judged against the film's own rate**: some films drop frames by themselves (a 94 Mbit/s 4K
  Blu-ray on the Box R: 15 to 90 a minute with no decodes), and 10 near decodes stopped them for the rest of the
  viewing. Drops near decodes now count only above 1.5x the rate measured away from them, and a stop is lifted (at
  the slowest pace, up to 3 times) once the film keeps dropping at least half as much with no decodes. Since Arc
  1.2.0-arc.9 this is Arc's own version.
- **Release notes after an update**: the first start after any update (installed by the user, not only by the idle
  job) shows the "updated" banner once, with the installed version's notes read from its GitHub release (the idle
  job's notice used to show none). Settings > About > What's new opens those notes at any time.
- **Thumbnails on the stats screen** (Video): "every min 98 % · every 10 s 14 % · running" - the minute grid the
  pass fills first, then every slot, and whether pictures are being made now (running, idle, done, stopped).
- **Frame rate matching for movies only** (Picture > Movies only, under the frame rate row): with
  Frame Rate Matching on, movies switch the TV's frame rate and resolution as before, while episodes play at the
  TV's current mode with no wait for the switch. Pairs best with On start/stop.
- **OSD media line**: a pill at the top left with resolution, HDR and audio (codec, Atmos, channels and the
  route: Passthrough / PCM), using the user's Fusion badge pack. Ready the moment the OSD opens. Arc's own
  player badge row is hidden in favour of it. Setting toggle under Playback → Player interface.
- **Badges from the stream itself, never the release name**: HDR10+ from the decoder's HDR10+ metadata;
  TrueHD Atmos from the major sync; DTS-HD / MA / DTS:X from the DTS extension syncs (Matroska labels all
  DTS "DTS"). Release names list several tracks, so they gave wrong badges.
- **Atmos badge before the codec badge**; mono audio looks up the pack's 1.0 / Mono badge.
- **Badge artwork no longer clipped** to rounded corners (it cut the S off Dolby Digital Plus).
- **Clock pills**: the time (and "ends at") on Home, the details page and the OSD, with setting toggles.
- **Play/Pause focus**: the controls always come back on Play/Pause, also on custom layouts where it
  alternated with More.
- **Hybrid player button style** for custom control layouts, next to Icons and Labels: the left and centre
  groups show labelled buttons, the right group icons. The layout editor's style button cycles through all
  three; saved as style id `hybrid`.

- **Up-next card**: comes up at the set time and counts down to the end of the episode (paused with the
  video), then plays the next one; **Play now** plays it straight away, **Cancel** lets the episode finish.
  Thumbnail, episode, title and countdown over the two buttons; a glass panel with V2 buttons in the V2 look.
  Left/right move between the buttons while it is up. In the last three seconds Arc's warm-up connects to the next
  episode (Arc itself uses a 3 second countdown).
- **Are you still watching? in the V2 look**: the up-next card's glass panel with V2 Continue and Exit buttons.
- **Next-episode time before the end in 5 second steps** (0 to 3.5 min) instead of half minutes.

## Settings

- **Settings search finds this build's settings**: Recently Watched (and its window), the clock, the OSD
  line, TMDB reviews and the row-end jump.
- **Hold Back to jump to the end of the row** (Sidebar & Navigation): holding Back on a Home row jumps to its last
  card instead of opening the sidebar.

## Trackers and data

- **Your Year in Review** (Settings > Tracking & ratings): your year as a short slideshow - films, episodes and time watched, top
  shows and genres, the longest day, the busiest months, the first and last thing you watched. It reads the tracker you
  use (Trakt, Simkl, MDBList or WeTrakr), or Nuvio's own list without one. Episodes marked watched in one go are left
  out, as they were not watched then. Only Trakt keeps every play; the others keep the latest date per title. If the
  tracker can't be reached it says so instead of showing part of a year. Last year's review stays until the end of June.
- **Trakt sign-in with a client id alone**: PKCE apps get no client secret, so the secret is optional.
- **MDBList ratings cached for 7 days** (titles with no ratings for 2) instead of 12 hours, which kept a
  free-tier key under its 1,000 requests a day across three TVs. Failed requests (a hit limit) are never
  cached.

- **Tracker disconnected alert**: when Trakt, Simkl, MDBList or WeTrakr is signed out by its service (not
  by you), Home shows one dialog after the start animation, with when it happened, **Reconnect** (opens the
  tracker settings) and **Leave off**. Either answer clears it until a new sign-out.
  It shows what the service answered, in small text.
- **Trakt signs out only when Trakt itself rejects the sign-in**: a 403 or a web page on token refresh
  (Cloudflare's block page, an outage page) is retried later instead of clearing the sign-in, and a newer
  sign-in saved meanwhile is kept.
  Arc has its own version since 1.2.0-arc.9.2 and it replaces ours; the alert and keeping a newer sign-in stay.

## Performance (`try-perf`)

- **Display-size artwork copies**: card art from non-TMDB sources, and TMDB `original` backdrops, are
  decoded once at the size they are shown and kept (JPEG for opaque art). Big decodes on the Box R went from
  450–930 ms to 140–360 ms.
- **Scrapers take turns while a video plays**: a source search keeps going after a stream is picked, and
  slow scrapers ground for minutes during playback on the Box R. While playing, at most 2 run at once; the
  rest wait. Opening the sources panel or leaving the player lets them all go.
- **One next-episode lookahead, 4 minutes out**: the binge lookahead fired at 6 minutes, so its 5-minute
  cache entry expired near the end and it scraped twice. At 4 minutes it scrapes once and is still fresh on
  the next-episode card. It also skips the playback scraper queue above, and the pause that holds scrapers back
  during playback, so its sources are ready before the next-episode card.
- **Next-episode countdown starts at once**: the debrid link (TorBox, 1-2 s) is fetched during the 3 second
  countdown instead of before it, so the card skips "Finding sources" and the episode starts sooner.

- **Badge matching about 10 times faster for big packs**: each badge rule knows the words it can't match
  without and is skipped for sources that lack them. Same badges; the 241-rule Neon pack went from 44 s to
  under 4 s over 3,800 sources.
- **Badges follow the sources on screen**: worked out in small slices across the processor cores, sources
  on screen first, so the next add-on's sources no longer wait for the previous add-on's whole list.
- **File size badge for Torrentio** and other add-ons that put the size in the text ("💾 6.91 GB").

## Fixed here first, since taken over by Arc

These were dropped from this build when Arc shipped its own fix: the Calendar's followed-titles read off the
main thread (it froze the remote on the Box R), TBA episodes counting as "episodes left", and the Shuffle
button style.

## This build only (not meant for Arc)

- App name **Nuvio Arc+**, a **+** on the launcher icons, TV banners, in-app wordmark and intro lettering (both intros).
- App id `com.nuvio.tv.test.jack` (so it installs next to Arc).
- `scripts/install-tvs.ps1`: builds, installs on the TVs over adb and compiles the app fully.
- **Its own updates, no issue reports**: Arc+ checks this repository's releases, never Arc's (each release
  body carries `<!-- nuvio-fork-version-code: N -->`, N = Arc's code × 10 + the Arc+ release number). The
  report endpoint is left blank, so report buttons and prompts stay off.
