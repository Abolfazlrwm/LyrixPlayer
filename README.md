<div align="center">

# Lyrix Player

**Play local music, jump to a word, and loop a line until you get it right.**

![Platform](https://img.shields.io/badge/platform-Android-3DDC84?logo=android&logoColor=white)
![Minimum SDK](https://img.shields.io/badge/minimum%20Android-7.0%20(API%2024)-brightgreen)
![Language](https://img.shields.io/badge/language-Java-orange?logo=openjdk&logoColor=white)
![License](https://img.shields.io/badge/license-MIT-blue)

*Your music. Your lyrics. One simple player.*

</div>

---

## About

Lyrix Player is an Android music player focused on your local music library and a simple listening experience. Browse your music, play tracks in the background, and follow synchronized lyrics while listening.

## Screenshots

<div align="center">
  <table>
    <tr>
      <td align="center">
        <img src="screenshots/library.png" alt="Music library" width="230" />
        <br />
        <b>Music Library</b>
      </td>
      <td align="center">
        <img src="screenshots/player.png" alt="Music player" width="230" />
        <br />
        <b>Player</b>
      </td>
      <td align="center">
        <img src="screenshots/settings.png" alt="Lyrix Player settings" width="230" />
        <br />
        <b>Settings</b>
      </td>
      <td align="center">
        <img src="screenshots/lyric-practice.gif" alt="A phrase playing twice in the Android player" width="230" />
        <br />
        <b>Line practice</b>
      </td>
    </tr>
  </table>
</div>

## Features

- **Local music playback** — play audio files stored on your device.
- **Music library** — browse all tracks, or explore your music by folders, artists and albums.
- **Playlists** — create, rename and delete playlists, and add songs from the player or from a multi-selection.
- **Multi-select** — long-press songs to play them, add them to the queue or a playlist, or delete them.
- **Song details** — view tags, file path, size, format and bitrate for any track.
- **Search** — find tracks by title, artist, album, album artist, composer, genre, year, file name, or folder.
- **Sorting** — organize tracks and folders by name, artist, album, duration, date added, year, or track number, in ascending or descending order.
- **Lyrics support** — load lyrics embedded in audio files, retrieve lyrics online, or import `.lrc` files.
- **Synchronized lyrics** — tap a line or an individually timed word to seek, even while paused.
- **[Line practice](#practice-a-line)** — repeat a phrase and count passes without changing queue repeat.
- **Multiple lyrics sources** — use embedded lyrics, [LRCLIB](https://lrclib.net/), and [Lyrics.ovh](https://lyrics.ovh/), with a customizable source priority.
- **Background playback** — keep music playing while using other apps, with playback controls in the notification.
- **Playback controls** — play, pause, skip, shuffle, and repeat tracks or the full queue.
- **Sleep timer** — stop playback after a selected number of minutes or when the current song ends.
- **Home screen widget** — control playback and access the currently playing track from your home screen.
- **Playback restoration** — restore the saved playback state when you return to the app.
- **Delete songs** — remove files from the device, using the system confirmation Android requires.
- **Folder options** — choose whether playback and shuffle include music in subfolders.

## Lyrics

Lyrix Player checks lyrics sources according to the order configured in Settings. It supports:

| Source | Lyrics type | Internet required |
| --- | --- | --- |
| Embedded lyrics | Plain or time-synced, depending on the audio file | No |
| LRCLIB | Time-synced or plain | Yes |
| Lyrics.ovh | Plain text | Yes |
| Imported `.lrc` file | Time-synced when timestamps are included | No |

Lyrics lookup is optional. Local music playback and lyrics stored in your music files are available without an internet connection.

### Practice a line

![Persian and English word targets in the Android player](screenshots/word-sync.png)

| Action | Result |
| --- | --- |
| Tap a highlighted or inactive timed word | Seek to that word in this occurrence of the line. |
| Tap a timed row outside a word | Seek to the start of the line. |
| Hold a line or choose **Loop line** | Return to its start. Press play if paused. Each repeat increments the pass counter. |
| Tap **Done**, scrub, or seek outside the phrase | Leave practice without changing the queue or repeat mode. |

The loop ends at the next line or an earlier explicit end tag. Blank lines, phrases shorter
than half a second and lines without a safe end are not looped. Closing the lyrics, changing
tracks or leaving the player also ends practice.

**[Download the 12-second practice track](app/src/androidTest/assets/lyrix-demo.flac)** (choose
**Download raw file**). Save it in Music, play *Light Up the Sky* and open **Lyrics**. The original
instrumental has English and Persian timing cues embedded in the audio, so it works offline
without replacing the lyrics on your own tracks. It is bundled only with the test APK.

To try manual import instead, save the [standalone LRC](app/src/test/resources/karaoke.lrc) and
choose **Lyrics → Change lyrics source → Import .lrc file** on that demo track.

```text
[00:04.00][00:08.00]Light <00:04.50>up <00:05.00>the <00:05.50>sky<00:06.00>
```

Tap **sky** on the first occurrence to jump to 5.50 seconds, or on the second to jump to
9.50 seconds. Ordinary LRC still follows lines. Plain lyrics need no timing information.

## Built With

- **Java** — Android application development
- **XML** — layouts and interface resources
- **AndroidX Media3 / ExoPlayer** — audio playback and media sessions
- **Material Components** — user interface components
- **Glide** — album artwork loading
- **Room** — playlist storage

## Requirements

- Android 7.0 (API 24) or later
- Audio files stored on your device
- Internet connection only for online lyrics lookup

## Permissions

| Permission | Why it is needed |
| --- | --- |
| `READ_MEDIA_AUDIO` (Android 13+) / `READ_EXTERNAL_STORAGE` (Android 12 and older) | Read your music library |
| `INTERNET` | Online lyrics lookup |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_MEDIA_PLAYBACK` | Keep music playing in the background |
| `POST_NOTIFICATIONS` (Android 13+) | Show the playback notification |
| `WAKE_LOCK` | Keep playing with the screen off |
| `WRITE_EXTERNAL_STORAGE` (Android 9 and older only) | Delete songs from the device |

## Build from source

Use [Android Studio](https://developer.android.com/studio), JDK 21 and Android SDK Platform 36.1.

```bash
git clone https://github.com/ahmadrezagh671/lyrixplayer.git
cd lyrixplayer
./gradlew :app:testDebugUnitTest :app:assembleDebug
```

The debug APK is created in `app/build/outputs/apk/debug/`. You can also open the project in
Android Studio and press **Run**.

Use `./gradlew :app:connectedDebugAndroidTest` for the Android text-layout tests. The end-to-end
player test is opt-in because it replaces the playback queue. With only a **disposable emulator**
attached, run:

```bash
./gradlew :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.lyrixPlayback=true
```

GitHub Actions runs the full suite on separate Android 14 emulators in light and dark mode.
The workflow also keeps a debug APK for review for seven days.

## Known limitations

- Playlists and the lyrics cache are linked to Android's media library IDs. If Android rebuilds its
  media database, a playlist may point to the wrong songs.
- Lyrics found online depend on the availability and coverage of LRCLIB and Lyrics.ovh.

## Contributing

Bug reports and pull requests are welcome. Please open an issue first for larger changes.

## AI assistance

Parts of this project were written with the help of AI tools. All code was reviewed and tested by the author.

## License

Lyrix Player is released under the [MIT License](LICENSE). Libraries, icons and online services it
uses are listed in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

---

<div align="center">

**Lyrix Player**  
*Listen. Follow. Feel the music.*

</div>
