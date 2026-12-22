# Experimental Song / Video mode

> Status: experiment specification. This change does not enable video playback or add player controls yet.

## Product behavior

- Keep one catalog song as one queue item. Video candidates must never be inserted as duplicate tracks.
- Offer **Song** and **Video** choices from the currently opened player.
- Keep the current playback position when switching modes and restore the song stream at that position when switching back.
- Treat live performances as optional alternatives, never as the canonical recording for a song.
- Do not autoplay video. Respect the existing mobile-data preference and remain in Song mode when no suitable video is available.

## Current implementation constraints

Alya already has a visual video-art path in `ui/player/VideoArt.kt`. It uses a separate player muted while the main music player supplies audio. The current `YTPlayerUtils.videoStreamUrl()` resolves a video-only stream. Therefore, exposing a Song/Video toggle without changing the stream and player coordination would either produce silent video or overlapping audio.

## Required implementation before this experiment can be considered playable

1. Resolve a compatible audio+video stream (or a coordinated pair) and verify supported formats.
2. Keep the queue item and media identity unchanged while switching the active presentation.
3. Pause the inactive player and transfer the playback position and play/pause state in both directions.
4. Add a player-level selector for Song, official Video, and optional Live alternatives.
5. Verify fallback behavior, metered-network behavior, unsupported videos, and lifecycle cleanup.

## Acceptance checks

- A song appears once in search results, library, and queue.
- Switching Song → Video → Song does not add queue entries or restart at zero.
- Only one audible stream is active at a time.
- Live results are clearly identified and are never silently substituted for the official recording.
- If video resolution or playback fails, Song playback remains usable.

This document is intentionally conservative: it records the experiment boundary so a UI-only toggle is not mistaken for real YouTube Music-style audiovisual playback.
