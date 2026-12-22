# Experimental Song / Video mode

> Status: integrated player experiment. Keep this PR in Draft until CI and real-device checks pass.

## Product behavior

- One catalog song remains one item in search, library, and queue. A video is a playback mode, not a second track.
- The player offers **Lagu**, **Video**, and an explicitly chosen **Live** alternative.
- The official video starts from the current song position. Returning to Lagu restores the service song at the video position.
- A Live alternative is a separate performance: it starts at the beginning and returning to Lagu restores the original song position.
- Video is opt-in; it does not autoplay. Mobile-data playback continues to honor Alya's existing video-on-mobile preference.
- If resolution or playback fails, Alya returns to the working song player.

## Implemented on this branch

1. A/V stream resolver accepts only progressive MP4 formats containing both H.264 video and AAC audio. Ciphered progressive URLs get a best-effort NewPipe extraction fallback; video-only adaptive streams are rejected.
2. The selector is visible in the default Classic player as well as the dedicated Video layout. Classic keeps Alya's thumbnail carousel as the Song-mode content; selecting Video uses that same player area for the audiovisual stream. The Live picker remains in the same player area.
3. Video discovery is lazy: Alya searches for the official video only after Video is tapped. Song mode does not play a silent video preview or resolve a video stream in the background.
3. The A/V player is separate from the service queue player. PlayerConnection pauses the song player before handing playback to A/V, routes in-app play/pause and seek to the active source, stops the video before queue transitions, and restores the song on return or failure.
4. Live-performance discovery remains separate from canonical video discovery and requires title, live-word, and credited-artist matching. Live choices are only loaded after the listener opens the Live picker.
5. Live playback does not create queue entries and returns to the original song position when closed.

## Known limitations before merge

- The alternate video player is not yet bridged to Android's MediaSession/notification, headset buttons, Bluetooth controls, or Cast. Cast is rejected safely and remains on the song player.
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
