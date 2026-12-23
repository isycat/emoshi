# emoshi

A native emoji picker for `:shortcodes:`. Type `:` and two letters in any app; the picker opens at the caret without
taking the focus. Enter or Tab puts the emoji in, the arrows choose another, Escape closes it until more is typed.

This is a first slice, for Windows, made to find out whether Kotlin/Native is fast enough. It has not been run on
Windows yet, so everything under `emoshi-app/src/mingwX64Main` is untested.

| Module | What it is | Targets |
| --- | --- | --- |
| `emoshi-core` | The shortcodes, their search, and what follows typing | JVM, Windows, Linux, macOS |
| `emoshi-picker` | The picker in Compose, for any app | JVM, Windows, Linux, macOS |
| `emoshi-app` | The program | Windows; a preview of the picker on Linux |

## Build

    ./gradlew :emoshi-app:windowsZip      # emoshi-app/build/distributions/emoshi-windows-x64.zip
    ./gradlew :emoshi-core:jvmTest

The Windows program builds on Linux too, which needs `mingw-w64`.

## Limits it has to keep

| | |
| --- | --- |
| Handling a key | 99.9% under 1 ms, none over 10 ms |
| From the key that opens the picker to the picker on the screen | under 50 ms |
| Processor while idle | 0% |
| Private memory | under 80 MB |

**Timings** in the tray menu writes how it does to `~/.emoshi/timings.txt`. It holds times, never text.

## Data

The shortcodes are GitHub's, from [github/gemoji](https://github.com/github/gemoji), and Slack's, from
[iamcal/emoji-data](https://github.com/iamcal/emoji-data). Both are MIT, with their licences in `emoshi-core/data`. Roboto
and the flags of Noto Color Emoji are under the Open Font License (`emoshi-app/fonts`).
