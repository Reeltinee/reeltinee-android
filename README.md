# Reeltinee for Android TV, Google TV and Android phones

The Reeltinee app for TVs running Google TV or Android TV, and for Android
phones and tablets: live TV with a full
guide, your films and shows, and playback, all from your own
[Reeltinee server](https://github.com/reeltinee/reeltinee). It is the TV
companion of [Reeltinee for iPhone and Apple TV](https://github.com/reeltinee/reeltinee-ios),
with the same server and sign-in, and screens designed for a remote (or, on a
phone, for touch).

*Every day's a matinee.*

> **Early build (0.19.0).** It has been tested on the Google TV and phone
> emulators and against a real Reeltinee server, but not yet on real TV hardware: a box's own
> decoders, HDR, Dolby Vision, surround sound and performance are untested.
> There is no store listing yet: install the signed APK from
> [the latest release](https://github.com/reeltinee/reeltinee-android/releases/latest)
> (see [Installing](#installing)), or build it yourself.

## What it does

- **A top bar** with Home, Live TV, Movies and Shows, then Search, who's
  watching (their first name; select it to switch person) and the Settings gear.
  A tab opens on OK, so moving along the bar loads nothing.
- **Home** in Google TV's own style: the focused title's art and story filling
  the screen, rows of cards beneath: Continue Watching (titles to resume, next
  episodes, then up to three channels live now), Favorites (about eight, then
  **See all**, a page of every favorite film and show), Games on now, Recent
  and Favorite channels, New films, New episodes, Because you watched, the
  library's featured lists (each its own row, such as a holiday list), Trending
  movies and shows, Unfinished series (then series to start), Your channels,
  Collections (each opens its own page), Top rated you haven't seen, and
  Today's pick (server 1.17.0 or newer).
  Settings → Home rows reorders or hides them (server 1.11.0 or newer); the
  server keeps the order for your account, and a row hidden on the web, or one
  this app doesn't know yet, stays hidden when you change them here.
- **Ready for you**, under Continue Watching, shows what you waited for: a title
  you asked for is in the library, your recording finished, or a series you
  favorited has a new episode. The Home tab shows how many are new. Dismiss a
  card with its close button on a phone, or by holding OK on the remote.
- **A welcome for new members**: the first time someone new opens Home, a
  short setup picks their favorite channels (every channel reachable with the
  D-pad) and a subtitle language, or Skip setup. Done or skipped on any
  device, it doesn't come back. Someone whose media server account isn't
  linked yet sees a note on Home that live TV works now and films and series
  follow once the server's admin links it.
- **Live TV** opens on **Channels**: categories on the left (Favorites and
  Recently watched first), the chosen one's channels with what's on and the
  time left, and a live preview of the channel focus rests on. Select goes
  fullscreen on the same picture, and Back comes back to it still playing.
  The **Guide** sits beside Channels: a full-screen grid made for the D-pad,
  where up and down move between channels, left and right move through
  programs and through time, and channel categories sit in a row of chips.
  A program on now plays live; a past one in the channel's archive plays from
  its start, and Start over takes a program on now back to its beginning.
  Settings, Live TV chooses whether the tab opens on Channels or the Guide.
- **Recordings** (with a server that records): Record a program or the whole
  series from the guide; Recordings and Series Rules sit beside the guide, and a
  finished recording plays like any title.
- **Sports**, part of Live TV beside the guide (with a server that has the
  sports view, 1.17.0 or newer): the games on your own channels, live now,
  later today and finished (a final plays from its start where a channel kept
  it), with team logos, filtered by sport or
  by the teams you follow. Each game shows its score and clock when your
  server has a scores source, and the channels that carry it; the focused
  game's quick stats and channels sit beside the grid, and Select plays one.
  **Hide scores** keeps every score and result out of sight on every device
  (hold a game to reveal just that one), and Home gains a **Games on now** row.
- **Movies and Shows**: every favorite of that kind first, then rows by recently
  added, top rated, Stream now (titles a library streams, marked STREAM) and
  genre; detail
  pages with Resume, Favorite and Mark watched; seasons and episodes; More like
  this; search with the TV's keyboard or voice. With a server that has dialog search, Search
  also lists **Lines**: spoken lines with the words you typed, each playing from just before it.
- **Player**: AndroidX Media3 (ExoPlayer) with HLS. With the controls hidden,
  left and right skip. On live TV, Up shows the controls and Down opens the
  channel list over the picture (Left there shows the categories); the
  remote's channel buttons change channel. **Channel surfing** (Settings, Live
  TV) makes Up and Down change channel instead. Skip intro and recap where the server marks them;
  times from a community database (IntroDB, SkipDB) say so by the button and are never skipped
  automatically (Settings, About, Data sources).
  A title page open for a moment, or a Continue Watching card rested on, asks the server to get
  that play ready, so it starts sooner (not on a metered connection or Data Saver, nor while
  something plays).
  If the server restarts mid-play, the picture holds with "Reconnecting…" and
  playback carries on where it was (a channel at its live edge) once the server
  is back, for up to five minutes; a play the server ended on purpose says why.
- **Subtitles** follow the device's Caption preferences (size, colors, edge and
  font), or the app's own look. White text can glare over an HDR picture, so
  **Subtitle brightness in HDR** (Settings: 100%, 85%, 70% or 55%; 70% by
  default) dims the subtitle text, not its background, while HDR10 or HLG video
  plays on a screen that shows HDR. Each TV or phone keeps its own choice.
  Subtitle timing (earlier or later, in the Subtitles menu) is remembered for
  each film or episode, per person, on that device.
- **Languages** (Settings, with a server that keeps them): up to four audio and
  four subtitle languages in order, for the profile on every device. Videos
  start in the first audio language they have; subtitles are off, on, or
  automatic (on only when the audio isn't one of your languages). Tracks are
  named by language.
- **Playback choices on each device**: live delay (the live edge, or 10, 20 or
  30 seconds behind it) and night mode (a compressor that brings quiet voices up
  and loud scenes down). Restart stream, in the player's options, starts a
  channel again or reopens a film where it was. When every connection to a
  channel is in use, the player says so and keeps trying for about a minute.
- **Continue watching on the home screen**: what you stopped part-way through
  appears in Google TV's own Continue watching row, and opens where you left it.
- **Sign-in without typing a password**: type your server's address once, then
  approve the TV from your phone by scanning the code it shows.
- **Who's watching?** Several people can share one TV, each signed in to their
  own account: Switch person, next to Settings, lists them, and Add person pairs
  another account the same way as sign-in, approved on that person's own phone or
  computer. The app opens as the last person. A person can set a four-digit PIN
  (Settings, People on this TV); switching to them asks for it, and so does opening
  the app when they were the last one watching. Kids profiles are never asked for a
  PIN (PINs need a server new enough to have them). "Ask who's watching when the app opens" (off by default) shows the picker at
  every launch, and "Ask who's watching after 4 hours idle" (off by default) asks
  again when nothing was pressed for about four hours. Sign out signs everyone out
  of the TV; Remove from this TV signs out one person.
- **Kids lock**: on a Kids profile, Settings, Add person and switching to anyone
  else ask for a grown-up's PIN. Any grown-up on the TV picks themself and types
  their own PIN, and switching to a grown-up takes that grown-up's own PIN. If no
  grown-up on the TV has a PIN yet, the first one to open the lock chooses a PIN
  then, and "Who's watching?" says so. The last grown-up PIN can't be turned off
  while the TV has a Kids profile. Kids see the same screens, without Record,
  stopping or deleting recordings, or Report a problem.
- **Household profiles** (on a server that lists the `profiles` capability; the
  server's `server/docs/profiles.md`): the TV or phone holds one sign-in for the
  household, and "Who's watching?" and Switch profile list the household's
  profiles with their avatars. The server switches profiles and checks every
  PIN: a grown-up with a PIN takes their own, and leaving a Kids profile takes any
  grown-up's PIN on one keypad, as do Settings, Add profile and Sign out there. A
  TV paired for kids only sees and switches between the kids profiles. Switching
  needs the server, so never offline. Profiles are added on the web. On a server
  without the capability, the app keeps the one-sign-in-per-person model above;
  a TV on that model pairs once more (Settings) when the server turns profiles on.
- Two themes, Mid-Century Modern and Sunset Matinee (Settings).

The app asks the server for streams in a profile built from the device's own
decoders and screen: HEVC, AV1, HDR10, HLG, AC-3 and E-AC-3 only where the box
has them, so the server converts only what the box can't play.

## On a phone

The same app installs on Android phones and tablets and opens with its touch
layout: Home, Live TV, Movies and Shows along the bottom, search, who's
watching and the gear at the top, the same Home, guide, library and player, in portrait or landscape. Tap a card to open it, a program on now to
watch it, the guide's ‹ and › to move through time, and the picture to show or
hide the player's controls; drag along the bar to seek. Sports is the part of
Live TV after Guide: tap a game for its score, stats and channels, or a channel
name to watch it. To sign in, choose
**Approve in browser**: your server's Pair page opens, you sign in there if it
asks and approve, and the app signs in by itself (or approve the code from any
other device signed in to Reeltinee).

To sign a Google TV or Apple TV in, scan the QR code on its sign-in screen with
the phone's camera: with the app installed (and signed in to the same server),
it opens and asks you to approve that TV. Check that the code it shows matches
the TV's. Without the app, the link opens your server's Pair page in the browser.

A member portal's **Open in the app** link (`https://reeltinee.app/connect#s=<server>`)
fills in the server address on the first screen: check it and choose Continue. The
link carries only the server's address (never a path or a password), and once a
server is chosen the app ignores it.

## Installing

Each release has a signed `reeltinee-<version>.apk` and its SHA-256 checksum
([latest release](https://github.com/reeltinee/reeltinee-android/releases/latest)).
Every release is signed with the same key, so a newer one installs over the
last and keeps your sign-in.

- **On a phone or tablet:** download the APK, open it, allow your browser or
  file manager to install unknown apps when Android asks (Settings, Apps,
  Special app access, Install unknown apps), and install.
- **On a Google TV or Android TV box:** turn on Developer options (Settings,
  System, About, select Android TV OS build seven times), then either
  - install a downloader app from the Play Store, allow it to install unknown
    apps, and open the APK's address from the latest release in it; or
  - from a computer on the same network, with Network debugging (or USB
    debugging) turned on under Developer options:
    `adb connect <tv address>` then `adb install reeltinee-<version>.apk`.

The app appears in the TV's Apps row; it asks for your server's address the
first time it opens.

## Requirements

- A TV or streaming box with Android TV or Google TV, or an Android phone or
  tablet, Android 8.0 or newer.
- A Reeltinee server, version 0.21.0 or newer (the app says so plainly if
  yours is older). The app has no built-in server.

## Building

You need JDK 17 or newer and the Android SDK (`ANDROID_HOME`, or
`sdk.dir` in `local.properties`). The Android Gradle plugin installs the SDK
platform and build tools it needs.

```sh
./gradlew :app:assembleDebug      # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:assembleRelease    # unsigned; sign it with your own key
```

Debug builds are `io.github.reeltinee.app.debug`, so they install next to a
release build (`io.github.reeltinee.app`).

## Testing

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug
```

The unit tests' line coverage is a report, not a gate: CI prints it per package and posts it on
the commit as `coverage / android`, with no minimum. Locally:
`./gradlew :app:createDebugUnitTestCoverageReport && tools/coverage-summary.py` (the full report is in
`app/build/reports/coverage/test/debug`).

The UI tests drive the app with the D-pad on a connected Android TV device or
emulator (any one `adb` sees), and by touch in the phone layout (`PhoneFlowTest`:
on a phone or phone emulator, or on a TV with the debug extra `phone`), against a demo catalog built into debug builds,
and uninstall the debug app and its tests afterwards (a debug build already on
the device goes too):

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
tools/emulator-tests.sh
```

`PlaybackMatrixTest` plays every stream the server can hand the app, one fixture per delivery
mode, through the app's own player on the device: each must show a picture and play sound within
a few seconds. The fixtures in `app/src/androidTest/assets/playback-fixtures` come from the
server's `server/internal/playback/testdata/fixtures` (its README says how they are made); after
the server's fixtures change, copy them in again with its `sync.sh <this checkout>
app/src/androidTest/assets/playback-fixtures`. A mode the server adds fails the test until it is
played here or listed as one the app is never handed.

### Screenshots

`ScreenshotTest` (`app/src/test`, Roborazzi on Robolectric: no emulator) takes pictures of the
app's screens on a 1080p Google TV with the demo catalog at a fixed time: Home, the Live TV guide
at the top, middle and bottom of a long channel list with a short and a long category list, the
player's controls over the picture, "Who's watching?" and the profile switcher. CI compares them
with the approved baselines in `app/src/test/screenshots` and fails when more than 1% of a
picture's pixels changed. A failed run keeps each changed screen's baseline, new picture and
difference side by side as its `screenshot-diffs` artifact (the job's log names them).

```sh
./gradlew :app:verifyRoborazziDebug    # compare (what CI runs)
./gradlew :app:recordRoborazziDebug    # approve: record new baselines, then commit app/src/test/screenshots
```

A changed screen that is meant: record and commit the new baselines in the pull request, or run
the `screenshots` workflow on the pull request's branch (Actions, screenshots, Run workflow), which
records them, pushes them to the branch as one commit and starts CI on it. A reviewer sees the
change in the pull request's image diff.

To look around the demo catalog yourself, or take screenshots
(`tools/shots.sh <dir>`):

```sh
adb shell am start -n io.github.reeltinee.app.debug/io.github.reeltinee.app.MainActivity --ez demo true
```

Every title, channel and picture in the demo is made up, and its pictures are
drawn on the device, so screenshots never show anyone else's artwork or logos.
Add `--ez phone true` for the phone layout on a TV, `--ez signedOut true` for the sign-in screen, `--ez noServer true` for first
run, `--ez sunset true` for the other theme, and `--es kids pin` (or `nopin`) for the kids
lock: Morgan, a grown-up with PIN 1234 (or none), and Sam, a Kids profile, watching.
`--ez longRows true` and `--ez longCategories true` make the channel list and the guide's
categories long.
`--es profiles household` (or `mia`, `kids`, `off`) shows household profiles: Sam (PIN 1234),
Alex, and the kids Mia and Leo, with Sam or Mia watching, a kids-only TV, or a server that
turned profiles off again.

## How it's put together

- `api/`: the server's client API (the server's `docs/client-api.md`): pairing,
  tokens that refresh and rotate, and the calls the screens use. The API,
  artwork and the player share one OkHttp setup, which sends the token to the
  chosen server only and never follows a redirect with a request body.
- `ui/`: Compose for TV and Material 3 for TV. `App.kt` holds the tabs, the
  screen stack and Back; `screens/` one file per screen.
- `playback/`: the Media3 player and the server's playback tickets (progress,
  server-side seeks, stop where it got to), the device profile, and Watch Next.
- `app/src/debug`: the demo catalog. Release builds don't contain it.

## How it's made

Reeltinee for Android is written by AI coding agents (Anthropic's Claude) under its
maintainer's direction. The maintainer decides what it does and how it looks
and behaves, and uses it at home every day; the agents write the code and
review each other's changes, and nothing merges until the tests pass in CI
(unit tests, Android lint, and UI tests driven by the D-pad and by touch on Google TV and phone emulators). Bug reports and pull requests are read and answered the same way.

## Privacy

The app talks to the server you type in, and fetches artwork from wherever that
server's answers point (an image host the server uses); it sends your sign-in to
your server only. It keeps the server's address, your theme, the names of the
people on this TV, and each person's sign-in token sealed with a key in the
Android Keystore. None of it goes into a backup or moves to a new device: a
new device is signed in again. It writes no sign-in to the device log, and has
no analytics or tracking of any kind. A server address you type as `http://`
(a server on your home network) is used as typed, unencrypted; use `https://`
for a server reached over the internet. Signing out, or choosing another
server, also clears what this TV put in Google TV's Continue watching row.

## License

Reeltinee for Android TV is licensed under the Apache License 2.0
([LICENSE](LICENSE)). It uses AndroidX (Compose, Compose for TV, Media3, TV
provider), OkHttp, kotlinx.serialization, kotlinx.coroutines and Coil, all
Apache-2.0, and ZXing (Apache-2.0) for the sign-in code. Barlow Condensed and DM
Sans are under the SIL Open Font License 1.1 (`app/src/main/assets/licenses`).
The brand files (the wordmark, icon and banner) are the project's own, shared
with the iPhone and Apple TV app, and are licensed with the rest of the
repository. The name "Reeltinee" and its logo identify this project: forks
should use their own.
