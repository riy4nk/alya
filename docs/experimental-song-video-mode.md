# Experimental Song / Video mode

> Status: integrated player experiment. Keep this PR in Draft until CI and real-device checks pass.

## Product behavior

- One catalog song remains one item in search, library, and queue. A video is a playback mode, not a second track.
- The Classic player offers **Lagu**, **Video**, and an explicitly chosen **Live** alternative. The former standalone Video layout is removed.
- Video and Live use the selected video's own muxed audio/video stream. The normal song source is paused while either alternate source plays.
- Returning to Lagu restores the song at the alternate video's current position for official Video, or at the saved song position for a Live performance.
- Video is opt-in; it does not autoplay. Mobile-data playback continues to honor Alya's existing video-on-mobile preference.
- Unavailable modes are hidden: Video appears only when an official same-cut video has a playable audio/video stream; Live appears only when at least one matching live result has a playable stream.
- Normal video playback fits inside the Classic cover frame without cropping or stretching, including while stream dimensions are still loading (16:9 provisional fit). An expand control grows it to the full player area; Android Back or the expand control returns to normal.
- If resolution or playback fails, Alya returns to the working song player.

## Implemented on this branch

1. A/V stream resolver accepts only progressive MP4 formats containing both H.264 video and AAC audio. Ciphered progressive URLs get a best-effort NewPipe extraction fallback; video-only adaptive streams are rejected.
2. The selector appears only in the Classic player, centered between the Now Playing header and the cover. The standalone Video layout and its gallery preview are removed. An older saved layout ID of `video` is mapped to Classic so existing installs remain compatible.
3. Classic keeps Alya's thumbnail carousel in Song mode; selecting Video replaces only the artwork inside the same cover frame. Video playback uses the selected official video's own muxed audio/video stream, with playback handed off at the current song position and returned to Song at the video position.
4. Video and Live availability are checked when the current song changes. The Video tab is shown only after an official YouTube Music music-video candidate matches the song's title and credited artist and a muxed audio/video stream resolves. Its runtime may differ from the audio track because official videos can contain intros, outros, or alternate edits; runtime equality is not required. Lyric uploads and generic third-party matches are rejected.
5. Live-performance discovery remains separate from canonical video discovery and requires title, live-word, and credited-artist matching. The Live tab is shown only when at least one candidate also resolves to a muxed audio/video stream. Live playback does not create queue entries and starts at the beginning.

## Known limitations before merge

- The Live alternative player is not yet bridged to Android's MediaSession/notification, headset buttons, Bluetooth controls, or Cast. Cast remains on the normal song player.
- Sleep-timer and Listen Together interactions need device validation; guest playback changes are rejected by the player handoff.
- YouTube client availability, muxed progressive stream coverage, token/cipher behavior, and actual playback cannot be proven by compilation alone.
- Video and Live playback are limited to muxed MP4 with a maximum requested height of 360p on mobile data and 720p on Wi-Fi. Unsupported videos are hidden or fall back to Song mode.
- Real-device testing is still required for position continuity, lifecycle/rotation, buffering, data usage, playback errors, and queue transitions.

## Acceptance checks

- A song appears once in search results, library, and queue.
- Lagu → Video → Lagu does not add queue entries.
- Only one audible player is active at a time; Video and Live use their own soundtrack, even when the official video has a different runtime from the catalog audio track.
- In-app play/pause and seek control whichever source is active.
- Returning from an official Video resumes the song at the current video position; returning from Live resumes at the saved song position.
- Video and Live tabs are absent when no playable matching stream is available.
- The normal video frame preserves aspect ratio, and expand / Back switches between normal and full-player-area views.
- Video never starts without an explicit user action.
- Any stream or playback failure leaves ordinary song playback usable.

This experiment is intentionally separate from main. Do not merge until the remaining limitations are resolved or explicitly accepted and real-device checks pass.
