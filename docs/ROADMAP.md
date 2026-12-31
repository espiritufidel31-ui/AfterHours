# Remaining v2 device checks and follow-up work

The 0.2.4 source/build adds the LAN jam, Smart Autoplay, lyrics and artwork features. The remaining work is physical-device verification and measured optimization.

- Test two phones on the same Wi-Fi and on a hotspot with mobile data disabled, including mDNS failure, QR/manual fallback, bidirectional file ownership, byte-range seek, background playback, reconnect and room close.
- Measure player-position difference, actual output delay, Bluetooth calibration, underruns and drift corrections over multi-minute sessions. Do not treat player position as audible-output timing.
- Test the app update on the Infinix and a Samsung phone for Room/settings preservation, notification/lock-screen controls, audio focus, headset removal and OEM background policies.
- Profile CPU, heap, frame timing, startup, network use and battery on a mid-range phone before making further performance claims.
- Verify LRCLIB matches and local/imported lyrics on-device, including multilingual LRC, pause/seek and per-device Party lyrics.
- Existing provider/access limits remain: Smart Autoplay uses saved/cache candidates only; YouTube/Audius retained rights are not broadened; no unsupported enhancement is represented as a working feature.
