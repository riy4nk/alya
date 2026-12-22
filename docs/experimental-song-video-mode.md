# Experimental Song / Video mode

> Status: integrated player experiment. Keep this PR in Draft until CI and real-device checks pass.

## Product behavior

- One catalog song remains one item in search, library, and queue. A video is a playback mode, not a second track.
- The Classic player offers **Lagu**, **Video**, and an explicitly chosen **Live** alternative. The former standalone Video layout is removed.
- The official video starts from the current song position. Returning to Lagu restores the service song at the video position.
- A Live alternative is a separate performance: it starts at the beginning and returning to Lagu restores the original song position.
- Video is opt-in; it does not autoplay. Mobile-data playback continues to honor Alya's existing video-on-mobile preference.
- If resolution or playback fails, Alya returns to the working song player.

## Implemented on this branch

1. A/V stream resolver accepts only progressive MP4 formats containing both H.264 video and AAC audio. Ciphered progressive URLs get a best-effort NewPipe extraction fallback; video-only adaptive streams are rejected.
2. The selector appears only in the Classic player, centered between the Now Playing header and the cover. The standalone Video layout and its gallery preview are removed. An older saved layout ID of `video` is mapped to Classic so existing installs remain compatible.
3. Classic keeps Alya's thumbnail carousel in Song mode; selecting Video replaces only the artwork inside the same cover frame. The song player remains the audio master, while the muted video-only player follows its position, pause/play state and seeks with periodic drift correction.
4. Video discovery is lazy: Alya searches for the official video only after Video is tapped. Song mode does not play a silent preview or resolve video streams in the background. Only official YouTube Music music-video candidates whose duration matches the song within 3 seconds are accepted; lyric uploads, third-party matches and differently cut videos are rejected rather than shown out of sync.
5. Live-performance discovery remains separate from canonical video discovery and requires title, live-word, and credited-artist matching. Live choices are only loaded after the listener opens the Live picker. Live playback does not create queue entries.

## Known limitations before merge

- The Live alternative player is not yet bridged to Android's MediaSession/notification, headset buttons, Bluetooth controls, or Cast. Cast remains on the normal song player.
- Sleep-timer and Listen Together interactions need device validation; guest playback changes are rejected by the player handoff.
- YouTube client availability, muxed progressive stream coverage, token/cipher behavior, and actual playback cannot be proven by compilation alone.
- Video mode is limited to muxed MP4 with a maximum requested height of 360p on mobile data and 480p on Wi-Fi. Unsupported videos fall back to Song mode.
- Real-device testing is still required for position continuity, lifecycle/rotation, buffering, data usage, playback errors, and queue transitions.

## Acceptance checks

- A song appears once in search results, library, and queue.
- Lagu → Video → Lagu does not add queue entries.
- Only one audible player is active at a time.
- In-app play/pause and seek control whichever source is active.
- Returning from a Live alternative resumes the original song at its saved position.
- Video never starts without an explicit user action.
- Any stream or playback failure leaves ordinary song playback usable.

This experiment is intentionally separate from main. Do not merge until the remaining limitations are resolved or explicitly accepted and real-device checks pass.
