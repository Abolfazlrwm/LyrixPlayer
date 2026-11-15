# Third-party notices

Lyrix Player itself is released under the [MIT License](LICENSE). It uses the open-source
components and online services listed below, which have their own licenses and terms.

## Libraries

| Component | Used for | License |
| --- | --- | --- |
| [AndroidX](https://developer.android.com/jetpack/androidx) (Activity, AppCompat, ConstraintLayout, ViewPager2, SwipeRefreshLayout, Room) | App framework, UI and playlist database | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| [AndroidX Media3](https://github.com/androidx/media) (ExoPlayer, MediaSession) | Audio playback, media session and notification | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| [Material Components for Android](https://github.com/material-components/material-components-android) | User interface components | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |
| [Glide](https://github.com/bumptech/glide) | Album artwork loading | [BSD, part MIT and Apache 2.0](https://github.com/bumptech/glide/blob/master/LICENSE) |
| [Guava](https://github.com/google/guava) (pulled in by Media3) | Utility library | [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0) |

## Icons

The vector icons in `app/src/main/res/drawable/` (play, pause, shuffle, search, ...) come from
Android Studio's Vector Asset library (Google Material Icons), licensed under the
[Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).

## Online services

Lyrix Player can fetch lyrics from these free services. They are not part of this project; their
own terms apply.

- [LRCLIB](https://lrclib.net/): time-synced and plain lyrics.
- [Lyrics.ovh](https://lyrics.ovh/): plain lyrics.

Lyrics are the property of their respective rights holders. Lyrix Player does not include or
distribute any lyrics; it only displays what these services or the user's own music files provide.

## Full license texts

- Apache License 2.0: <https://www.apache.org/licenses/LICENSE-2.0.txt>
- Glide license: <https://github.com/bumptech/glide/blob/master/LICENSE>
