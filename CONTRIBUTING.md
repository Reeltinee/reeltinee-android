# Contributing

Bug reports and pull requests are welcome. Reeltinee is maintained by one person
in their spare time, so answers can take a while, and a change that widens what
the app does is best discussed in an issue before you write it.

## Reporting a bug

Say which app version, device and Android version, and which server version you
use, and what you did. Take out server addresses and account names. Report a
security problem privately; see [SECURITY.md](SECURITY.md).

## Building and testing

See [README.md](README.md). The tests run against a demo catalogue inside debug
builds, so you need no Reeltinee server, account or signing.

## Pull requests

- Keep one change to a pull request, with tests for what it changes.
- Match the code around it: its naming, its comments, its wording.
- Everything works with a remote's D-pad: check focus moves where a viewer
  expects, and that Back does what Google TV's own apps do.
- Say which devices or emulators you checked it on, and what you couldn't check
  (HDR, Dolby Vision and surround sound need a real box and TV).
- The app stays a neutral client: no built-in servers, and no names of sources,
  services or content in the app or its listing.
- If the app starts using a server endpoint or field that older servers lack,
  raise `ServerCompat.MINIMUM_VERSION` and say so.
- By contributing you agree that your contribution is licensed under the
  Apache License 2.0, like the rest of the app (section 5 of the license).
