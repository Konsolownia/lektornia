# Lektornia

An Android app that reads game subtitles aloud in Polish while you play on the TV. The phone joins the PlayStation
through Remote Play as a second user who only watches, recognises the running game, reads its subtitles from the
picture and plays the matching recordings from a [GameReader](https://gamereader.pl/) voice pack. Camera mode does the
same by looking at the TV, with any console or computer. The interface is in Polish.

## Why a second PSN account

Remote Play with the account you are playing on takes the controller away from the console. So:

1. Add a second user with its own (free) PSN account on the console and enable Remote Play for it.
2. Sign that account in on the phone and connect.
3. Press PS on the controller and switch back to your own user. Play on the TV as usual.

The console sometimes throws out such an idle user
([chiaki-ng issue 449](https://github.com/chiaki-ng/chiaki-ng/issues/449)), so the app reconnects by itself, but never
wakes a console that was put to sleep. The phone sends no button presses and plays no game sound.

## Layout

| Path | What it is |
|---|---|
| `app/src/main/java/pl/lektornia/app/core` | Pack format, text matching, matching game titles to packs |
| `.../dub` | Reading text, choosing the voice, playing the clips |
| `.../packs` | Catalogue, downloads, import from a file |
| `.../console`, `.../psn`, `.../stream` | Finding and pairing consoles, PSN sign-in, the connection |
| `.../camera`, `.../ui` | Camera mode and the screens |
| `app/src/debug` | A pretend console for testing |
| `native/` | Patch and Docker build of the chiaki-ng library |

## Build

    ./gradlew assembleRelease testDebugUnitTest

The native libraries are already in `app/src/main/jniLibs`. To rebuild them, start Docker, build the image once
(`docker build -t chiaki-android-build native`) and run `native/build.sh`;
it copies `../chiaki-ng`, patches the copy and leaves the checkout alone.

## Try it without a console

With the debug build:

    adb shell "am start -n pl.lektornia.app/.MainActivity --es demo 'Resident Evil 2'"

A pretend PS5 then answers the app's network search with that running game and shows lines from its pack. Add
`--es demoState` with `standby`, `passcode`, `connecting`, or a `Failure` name such as `BUSY` to see those states;
`native` uses the real connection code, which the pretend console refuses.

## Licences

The app is AGPL-3.0 (see `LICENSE`) because it contains chiaki-ng (AGPL-3.0); parts of the reader come from GameReader
0.9.5 (GPL-3.0). Text recognition uses Google ML Kit, which is proprietary. Nunito is under the OFL, the icons follow
Lucide (ISC). Voice packs belong to their authors. Not affiliated with Sony or GameReader.
