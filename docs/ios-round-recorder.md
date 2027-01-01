# Optional Telegram iOS-inspired video-message recorder

Independent Android implementation based on the public Telegram-iOS source at
[4334a025cfdfcbf10ed5d98d5f07914797e7c19f](https://github.com/TelegramMessenger/Telegram-iOS/tree/4334a025cfdfcbf10ed5d98d5f07914797e7c19f)
(version 13.5 in its checked-in versions.json). This is a behavioral and visual
adaptation, not a byte-for-byte port of iOS 13.6 or Apple UIKit/AVFoundation.

Public reference components (Telegram Messenger Inc.):
- [VideoMessageCameraScreen.swift](https://github.com/TelegramMessenger/Telegram-iOS/blob/4334a025cfdfcbf10ed5d98d5f07914797e7c19f/submodules/TelegramUI/Components/VideoMessageCameraScreen/Sources/VideoMessageCameraScreen.swift)
- [RecordingProgressView.swift](https://github.com/TelegramMessenger/Telegram-iOS/blob/4334a025cfdfcbf10ed5d98d5f07914797e7c19f/submodules/TelegramUI/Components/VideoMessageCameraScreen/Sources/RecordingProgressView.swift)
- [ChatTextInputMediaRecordingButton.swift](https://github.com/TelegramMessenger/Telegram-iOS/blob/4334a025cfdfcbf10ed5d98d5f07914797e7c19f/submodules/TelegramUI/Components/ChatTextInputMediaRecordingButton/Sources/ChatTextInputMediaRecordingButton.swift)
- [ChatControllerMediaRecording.swift](https://github.com/TelegramMessenger/Telegram-iOS/blob/4334a025cfdfcbf10ed5d98d5f07914797e7c19f/submodules/TelegramUI/Sources/Chat/ChatControllerMediaRecording.swift)

The source reference is credited here; no Apple renderer, Swift implementation,
proprietary asset or iOS binary is included.

## Use

Settings → materialless → Chats and messages → Video message recorder style →
Telegram iOS. Selecting a style enables the opt-in redesigned panel. Existing
users who leave the prior panel switch disabled retain their original
recorder. The choice is fixed for the duration of a recording and portable
through the existing typed settings backups.

Both Android camera implementations keep their existing hardware, encoding,
permissions, camera selection, flash, lock, cancel, trim, message-send and
long-recording logic. iOS style fixes the recorder's mask to the circle (the
stored local round-video shape remains unchanged), hides the zoom-stop strip
in the floating panel, uses a white progress arc and relative pinch, and
debounces camera flips for one second. A fast successful pinch retains the
new zoom; a long or cancelled pinch returns to 1×. On cramped displays the
normal safe native controls remain available.

Pause preview uses the existing real Android timeline and trim delegates, an
iOS-inspired rounded strip and trailing view-once/record-more circles; it
does not replace Telegram's media engine. Muting that preview does not
remove audio from the final message in iOS mode. Resume shows a small blurred
snapshot until the live camera's first frame. The V2 session can recover a
valid retained recording after a resumed segment fails to start (or times
out); a remux failure itself is not a transactional restore guarantee.
Long rounds retain their configured limit and splitting; the ordinary
view-once/long-round compatibility restriction remains.

The existing Android glass factory honors the system client glass preference
and fallback; this is not native Apple Liquid Glass. The send-to-bubble
transition uses the real native message cell and preserves the preview
bounds across recorder-panel/trim handoff.

Exact visual parity, Android vendor camera/zoom behavior, preview frame
delivery, hardware encode/audio sync and end-to-end send are device-test
items; host/JVM probes cannot verify them.

**New iteration:** the current optional recorder takes its new geometry and
motion from the user's open Zentiba prototype rather than the older Swift
reference described above. See [Zentiba recorder notes](zentiba-round-recorder.md)
for the current implementation and its boundaries.
