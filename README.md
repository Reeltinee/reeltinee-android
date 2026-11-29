# Reeltinee for Android TV and Google TV

The Reeltinee app for TVs running Google TV or Android TV: live TV with a full
guide, your films and shows, and playback, all from your own
[Reeltinee server](https://github.com/reeltinee/reeltinee). It is the TV
companion of [Reeltinee for iPhone and Apple TV](https://github.com/reeltinee/reeltinee-ios),
with the same server and sign-in, and screens designed for a remote.

*Every day's a matinee.*

> **Early build (0.1.0).** It has been tested on the Google TV emulator and
> against a real Reeltinee server, but not yet on real hardware: a box's own
> decoders, HDR, Dolby Vision, surround sound and performance are untested.
> There is no store listing yet; build it yourself (below) or sideload a build.

## What it does

- **Home** in Google TV's own style: tabs across the top, the focused title's
  art and story filling the screen, rows of cards beneath (Continue watching,
  On now, Recently added, and whatever else your server offers).
- **Live TV**: a full-screen guide made for the D-pad. Up and down change
  channel, left and right move through programmes and through time, and
  channel categories sit in a row of chips. A programme on now plays live; a
  past one in the channel's archive plays from its start.
- **Films and shows**: rows by recently added, top rated and genre; detail
  pages with Resume, My list and Mark watched; seasons and episodes; More like
  this; search with the TV's keyboard or voice.
- **Player**: AndroidX Media3 (ExoPlayer) with HLS. With the controls hidden,
  left and right skip, and on live TV up and down (or the remote's channel
  buttons) change channel. Skip intro and recap where the server marks them.
- **Continue watching on the home screen**: what you stopped part-way through
  appears in Google TV's own Continue watching row, and opens where you left it.
- **Sign-in without typing a password**: type your server's address once, then
  approve the TV from your phone by scanning the code it shows.
- Two themes, Mid-Century Modern and Sunset Matinee (Settings).

The app asks the server for streams in a profile built from the device's own
decoders and screen: HEVC, AV1, HDR10, HLG, AC-3 and E-AC-3 only where the box
has them, so the server converts only what the box can't play.

## Requirements

- A TV or streaming box with Android TV or Google TV, Android 8.0 or newer.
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

The UI tests drive the app with the D-pad on a connected Android TV device or
emulator (any one `adb` sees), against a demo catalogue built into debug builds,
and uninstall the debug app and its tests afterwards (a debug build already on
the device goes too):

```sh
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
tools/emulator-tests.sh
```

To look around the demo catalogue yourself, or take screenshots
(`tools/shots.sh <dir>`):

```sh
adb shell am start -n io.github.reeltinee.app.debug/io.github.reeltinee.app.MainActivity --ez demo true
```

Every title, channel and picture in the demo is made up, and its pictures are
drawn on the device, so screenshots never show anyone else's artwork or logos.
Add `--ez signedOut true` for the sign-in screen, `--ez noServer true` for first
run, and `--ez sunset true` for the other theme.

## How it's put together

- `api/`: the server's client API (the server's `docs/client-api.md`): pairing,
  tokens that refresh and rotate, and the calls the screens use. The API,
  artwork and the player share one OkHttp setup, which sends the token to the
  chosen server only and never follows a redirect with a request body.
- `ui/`: Compose for TV and Material 3 for TV. `App.kt` holds the tabs, the
  screen stack and Back; `screens/` one file per screen.
- `playback/`: the Media3 player and the server's playback tickets (progress,
  server-side seeks, stop where it got to), the device profile, and Watch Next.
- `app/src/debug`: the demo catalogue. Release builds don't contain it.

## Privacy

The app talks to the server you type in, and fetches artwork from wherever that
server's answers point (an image host the server uses); it sends your sign-in to
your server only. It keeps the server's address, your theme, and a sign-in token
sealed with a key in the Android Keystore, and has no analytics or tracking of
any kind. Signing out, or choosing another server, also clears what this TV
put in Google TV's Continue watching row.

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
