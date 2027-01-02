# Optional Telegram iOS-style recorder: Zentiba prototype

This is a native Android implementation based on the open HTML/JS
`CircleRecorder` prototype supplied by the user, attributed to **Zentiba** (as
specified in the file). Its first comment explicitly invites taking/changing
the code. The reference for this iteration is that attachment, **not** older
Telegram-iOS 13.5 Swift sources or exteraGram's implementation.

The port uses the prototype's four arrays of polar harmonics, 180 outline
samples, analytical damped spring with velocity continuity on a retarget,
selector expand/collapse, 440-point control geometry, staggered pause/resume
timing, lower-contour progress rule, logarithmic zoom, and 0.6-second
send-to-bubble spring flight.

No HTML/JS, browser camera APIs, base64 media, wallpaper, sample recordings or
face-detection models from the attachment are included or executed. The Android
implementation uses the client's actual TextureViews and camera/MP4 writers.
The former bitmap genie opening caused a late restart and GPU readback stalls on
physical devices. Entry and cancel instead animate the real preview from/to the
actual recording button using native transforms; no repeated texture readback or
late first-frame animation restart. The camera controls remain live native views.
On reduced motion or unsupported compact geometry, existing native safe
controls/transitions remain available.

The opt-in preference is the existing Settings → materialless → Chats and
messages → Video message recorder style → Telegram iOS. M3 Expressive and the
classic recorder are intentionally unchanged. The new shape selector only
changes the current recorder's live and paused playback mask. Shapes retain
their proportions but are fitted into the actual ordinary circular video
texture: this avoids black edges when the producer clips to the original
circle. They do not alter the user's unrelated incoming-message playback
shape preference. The outgoing round-video file and Telegram TL/API layer 237
are unchanged; the native flight morphs to the destination bubble's own
display shape. Time-varying mask logs, synchronized masks in sent messages,
dual-camera PiP/throw/swap, and face filters in the HTML demonstration are
not claimed or emulated; they require separate support in native media and
protocol workflow.

The preview editor uses the real Android trim, view-once, resume and send
paths, preserving selected trim ranges, audio, reply/topic and send options.
Long-round support remains native. Controls are theme-aware and use the
existing client's glass factory rather than force an incompatible blur.

Device verification (especially Android OEM camera availability, actual
first frame, shape/zoom drag, capture/preview, crop and send) is still required.
Tests cover the native geometry, lifecycle and code routes; they do not
establish visual parity with iOS hardware.
