# Changelog

What changed for members in each release of Reeltinee for Android (Google TV and phones). Each
entry starts with a **Members:** line, what someone using the app notices, then the details.

## 0.19.0 (2026-12-18)

- **Members:** films and episodes start sooner: a title page open for a moment, or a Continue Watching card you rest on (on a phone, one of the first two in sight), lets your server get the play ready first (a newer server; never on a metered connection or Data Saver, or while something plays).
- **Members:** Favorite and Mark watched change the moment you press them. A save that fails puts the button back and says so.
- **Members:** Skip intro and Skip credits say "Skip times from IntroDB" (or SkipDB) when the times come from a community database; those intros show the button but are never skipped automatically. Settings, About has Data sources.
- **Members:** with a server that has dialog search, Search also finds lines spoken in your films and episodes: each shows where it's from, the line with the ones around it, and when; select it to play from just before the line.

## 0.18.0 (2026-12-13)

- **Members:** Settings has Languages (with a server that keeps them): up to four audio and four subtitle languages in order, for your profile on every device. Videos start in the first audio language they have; subtitles are off, on, or automatic (on only when the audio isn't one of your languages). Tracks are named by language.
- **Members:** each TV or phone has a live delay (the live edge, or 10, 20 or 30 seconds behind it) and night mode, which brings quiet voices up and loud scenes down.
- **Members:** Restart stream, in the player's options, starts a channel again or reopens a film where it was.
- **Members:** when every connection to a channel is in use, the player says so and keeps trying for about a minute.
- **Members:** subtitle timing (earlier or later) is remembered for each film or episode, per person, on that device.
- **Members:** Channels keeps showing what's on, the time left and progress after hours on screen or overnight in the background. Before, they went blank until you chose Update channels.
- **Members:** pressing Home right after moving to another channel on Channels no longer leaves that channel playing behind the home screen.
- **Members:** the fullscreen channel list (Down during live TV) has every category and keeps loading channels as you scroll, even when live TV started from Home, the guide or Sports.
- **Members:** when a jump in catch-up or a recording can't be made, the show keeps playing and says why. Before, it sat paused behind a spinner.
- **Members:** with Hide scores on, no score flashes up while Sports or Home loads, or when your preferences can't be read. Quick team changes are saved as you left them.
- **Members:** stopping or canceling someone else's recording from the guide always asks first.
- **Members:** a passing glitch in the TV's secure storage no longer makes everyone sign in again.
- **Members:** Ready for you says when a dismiss didn't go through and puts the card back. Search says when a source is still searching instead of "Nothing called".
- **Members:** on a phone held upright, the title page's buttons are full size, on two lines.
- **Members:** on a phone, approving a TV's sign-in waits until you're past "Who's watching?" and your PIN. Before, a TV could be signed in as a grown-up without their PIN.
- **Members:** pairing a TV again for someone already on it works the first time, and a sign-in approved just as you switch servers is no longer kept for the new server.
- README: Live TV opens on Channels; Down opens the channel list; Channel surfing in Settings.
- Player: the profile's languages are applied on the main thread (a UI test caught the player read from a worker thread).
- Tests: screenshot comparison against approved baselines (Roborazzi); playback fixtures name the server commit they came from.

## 0.17.1 (2026-12-12)

- **Members:** "Who's watching?" asks for your PIN when you're the last person who watched and you have one. Before, choosing yourself went straight to Home.
- **Members:** a channel you pick in Live TV starts within about two seconds even when your server is slow to list recordings. Before, it could wait up to 20 seconds.
- **Members:** favorite or unfavorite a title, press Back, and the Movies or Shows Favorites row shows the change at once. Back from a title opened on the Favorites page returns to the card you opened, without reloading.
- **Members:** Settings has Help, which opens the website's help pages (on a TV, as a QR code to scan with your phone).
- **Members:** ready for household profiles when your server turns them on (with the shared avatar art). Nothing changes until then.
- Dependencies: Gradle 9.9.4, Kotlin 2.5.0, Compose BOM 2026.12.00, Coil 3.7.0.
