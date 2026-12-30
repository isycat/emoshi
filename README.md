# emoshi

A native emoji picker for `:shortcodes:`. Type `:` and two letters in any app; emoji are offered at the caret, which
keeps the focus. Enter or Tab puts one in, the arrows choose another, Escape closes the list until more is typed, and
Backspace right after brings back what was typed. `:tada:` written out becomes its emoji at once.

- **Ctrl + Shift + ;** opens the full picker, for looking around or searching. The keys can be changed.
- A right-click on the list turns emoshi off in that app or on that site; "Always in", in the preferences, turns it on.
- `:ignore:` does the same from the keyboard, and `:preferences:` or `:settings:` opens the preferences.
- The icon by the clock pauses it, opens the preferences or quits. A double-click opens the preferences.

## What makes it different

Two rules come before any feature: **emoshi is never in the way, and it never slows down the app you are in or the
system.**

- **The names you already type.** `:shortcodes:` as GitHub, Slack and Discord spell them, in the apps that never had them.
  You can add your own.
- **It knows when to stay out.** Where an app or a site has an emoji picker, that one is left to work. emoshi also stays off
  in AI chats, terminals, code editors, remote desktops, games and password managers, and in anything full screen. The
  [lists](#where-it-stays-off) of thousands of apps and sites come with it, and yours come before them.
- **Your typing goes on.** The list never takes the focus, and Backspace undoes an emoji you did not mean.
- **Light enough to forget.** A native program, with no browser inside. Speed, memory and idle work have
  [limits](#what-it-keeps), and emoshi times itself against them as you use it.
- **Every emoji, flags too.** Country flags and the newest emoji can be found, seen and put in even
  where Windows has no picture of them. The app you put them in may still show letters or a box.
- **Your clipboard is never touched.** Notepad and other programs with Windows' own text fields are handed the emoji whole; the rest
  have it typed.
- **Private.** Nothing you type is sent anywhere, and of it only the emoji used last are kept.
- **At home on your system, or in ours.** It is made to look like Windows 11, light or dark, or like the ditto apps.
- **For other apps too.** The same names, search and pickers are Kotlin Multiplatform [libraries](#in-another-app).

Windows comes first, and is the only system where emoshi types into other apps so far. On Linux and macOS it has its tray,
preferences and updates, and its picker to look at. The code is multiplatform by default.

## Modules

| Module | What it is | Targets |
| --- | --- | --- |
| `emoshi-core` | The names, their search, what follows typing, and the settings | JVM, Windows, Linux, macOS |
| `emoshi-picker` | The pickers in Compose, for any app | JVM, Windows, Linux, macOS |
| `emoshi-app` | The program | Windows, Linux, macOS |

## Build

    ./gradlew :emoshi-app:windowsProgram  # emoshi-app/build/distributions/emoshi.exe
    ./gradlew :emoshi-app:linuxProgram    # emoshi-linux-x64; only on Linux
    ./gradlew :emoshi-app:macosZip        # emoshi-macos-arm64.zip; only on a Mac
    ./gradlew :emoshi-core:jvmTest :emoshi-picker:jvmTest

The Windows program builds on Linux too. On Windows and Linux emoshi is one file, which unpacks itself into
`~/.emoshi/apps`; started with `setup`, `general`, `typing` or another of its parts, the one for Linux or macOS shows that alone.

Each system's own tests run on that system: `linuxX64Test`, `mingwX64Test` or `macosArm64Test`. A Linux machine checks the
most at once, before a push; it runs the JVM's and Linux's tests, and compiles the code and tests for Windows and macOS:

    sudo apt-get install libx11-dev libx11-xcb-dev libxcb1-dev libxcb-present-dev libgl-dev libfontconfig-dev
    ./gradlew --continue jvmTest linuxX64Test linkDebugTestMingwX64 compileTestKotlinMacosArm64 :emoshi-app:compileKotlinMingwX64 :emoshi-app:compileKotlinLinuxX64 :emoshi-app:compileKotlinMacosArm64

`.github/workflows/build.yml` builds and tests on all three systems at every push to `dev`, while the repository is public.

## Release

Push a tag `release-<version>` of a commit on `dev`:

    git tag release-0.1.0 origin/dev && git push origin release-0.1.0

`.github/workflows/release.yml` builds and tests it on all three systems, and publishes a GitHub Release with emoshi for
each. If one system fails, nothing is published.

## Updates

With "Update automatically" on, emoshi looks at its GitHub releases as it starts and every six hours, and at nothing
otherwise. It puts a newer version in its own place, for which the tray's menu then offers Restart; one that does not get
going is taken back. This is `toolkit-updates` of
[ditto-editor-module-host](https://github.com/isycat/ditto-editor-module-host). A release is signed with `RELEASE_KEY`, a
secret of the GitHub environment `release`, whose public half `release.yml` builds into the program.

`.github/scripts/updates.py` starts a packed emoshi for the first time and takes it through an update, as CI does on each
system. It says what it needs.

## In another app

    implementation("com.isycat:emoshi-picker:<version>")

`EmojiPicker` is the full picker, `SuggestionList` the list while typing. `EmojiTyping` joins the list to a text field:

```kotlin
val typing = remember { EmojiTyping(Session(EmojiIndex.standard)) }
BasicTextField(
    field,
    { field = typing.onChange(field, it) },
    Modifier.onPreviewKeyEvent { event -> typing.onKey(event, field)?.let { field = it } != null },
)
typing.suggestions?.let { SuggestionList(it, typing::select, onPick = { item -> typing.select(item); field = typing.accept(field) }) }
```

To publish `emoshi-core` and `emoshi-picker` to repo.isycat.com, or with `IsycatPrivate` to its private part:

    ISYCAT_REPO_MASTER_TOKEN=… ./gradlew -Pversion=0.1.0 publishAllPublicationsToIsycatRepository

## What it keeps

`~/.emoshi` holds `settings.txt`, `recent.txt` (the emoji used last) and `timings.txt`, written as emoshi quits: how it did
against the limits below; `updates.txt`, what the updater last said; and `apps`, emoshi itself unpacked. No other text is kept.
Nothing is sent anywhere: looking for updates only reads from GitHub.

| Limit | |
| --- | --- |
| Handling a key | 99.9% under 1 ms, none over 10 ms |
| From the key that opens the list to the list on the screen | under 50 ms |
| Processor while idle | 0% |
| Private memory | under 80 MB |

## Where it stays off

`emoshi-core/data/off` says where, and why, one entry a line, in a file for sites and one for each system's programs. To
add one, add its line; the build refuses an entry that is there twice. Each program carries the sites and its own system's
programs only, as sorted text that is searched where it lies: a lookup takes no memory.

| File | Entries | From |
| --- | --- | --- |
| `sites.tsv` | 5,772 | by hand; joinmastodon.org; ArchiveTeam's list of Discourse forums |
| `windows.tsv` | 10,281 | by hand; Discord's list of games |
| `mac.tsv` | 783 | by hand; Homebrew |
| `linux.tsv` | 2,068 | by hand; Flathub; Ubuntu; Discord's list of games |

An entry marked `hand` was not checked against the program or site itself. In Firefox only the sites whose titles are
listed are recognised.

## Data

The names are GitHub's, from [github/gemoji](https://github.com/github/gemoji); Slack's, from
[iamcal/emoji-data](https://github.com/iamcal/emoji-data); Discord's, from discord-emoji-converter; and Unicode's, from
[emojibase](https://github.com/milesj/emojibase). All are MIT, with their licences in `emoshi-core/data`. Roboto and what
of Noto Color Emoji comes with emoshi, the flags of places and the emoji newer than Emoji 15.0, are under the Open Font License (`emoshi-app/fonts`). The icons are Material Symbols (Apache 2.0) and
Fluent System Icons (MIT), with their licences in `emoshi-picker/licenses`.
