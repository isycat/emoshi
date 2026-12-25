# emoshi

A native emoji picker for `:shortcodes:`. Type `:` and two letters in any app; emoji are offered at the caret, which
keeps the focus. Enter or Tab puts one in, the arrows choose another, Escape closes the list until more is typed, and
Backspace right after brings back what was typed. `:tada:` written out becomes its emoji at once.

- **Ctrl + Shift + ;** opens the full picker, for looking around or searching. The keys can be changed.
- It stays off in apps and on sites with a picker of their own, and in terminals, code editors, remote desktops, games and
  password managers. A right-click on the list turns it off anywhere else; "Always in", in the preferences, turns it on.
- Looks like Windows 11, light or dark, or like the ditto apps.
- The icon by the clock pauses it, opens the preferences or quits.

- It stays off in full screen: games, films, a browser after F11.

Notepad and other programs with Windows' own text fields are handed the emoji whole; the rest have it typed. The clipboard is
never touched.

| Module | What it is | Targets |
| --- | --- | --- |
| `emoshi-core` | The names, their search, what follows typing, and the settings | JVM, Windows, Linux, macOS |
| `emoshi-picker` | The pickers in Compose, for any app | JVM, Windows, Linux, macOS |
| `emoshi-app` | The program | Windows; a preview of its parts on Linux |

## Build

    ./gradlew :emoshi-app:windowsZip      # emoshi-app/build/distributions/emoshi-windows-x64.zip
    ./gradlew :emoshi-core:jvmTest :emoshi-picker:jvmTest

The Windows program builds on Linux too, which needs `mingw-w64`.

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
against the limits below. No other text is kept, and nothing is sent anywhere.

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
| `sites.tsv` | 5,540 | by hand; joinmastodon.org; ArchiveTeam's list of Discourse forums |
| `windows.tsv` | 10,243 | by hand; Discord's list of games |
| `mac.tsv` | 741 | by hand; Homebrew |
| `linux.tsv` | 2,037 | by hand; Flathub; Ubuntu; Discord's list of games |

An entry marked `hand` was not checked against the program or site itself. In Firefox only the sites whose titles are
listed are recognised.

## Data

The names are GitHub's, from [github/gemoji](https://github.com/github/gemoji); Slack's, from
[iamcal/emoji-data](https://github.com/iamcal/emoji-data); Discord's, from discord-emoji-converter; and Unicode's, from
[emojibase](https://github.com/milesj/emojibase). All are MIT, with their licences in `emoshi-core/data`. Roboto and what
of Noto Color Emoji comes with emoshi, the flags of places and the emoji newer than Emoji 15.0, are under the Open Font License (`emoshi-app/fonts`). The icons are Material Symbols (Apache 2.0) and
Fluent System Icons (MIT), with their licences in `emoshi-picker/licenses`.
