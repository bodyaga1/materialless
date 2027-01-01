# Native video-message tools
The user-provided Circlet (1.2, @zxtoichi) and Unlimited Rounds (1.1, @Vernyak6)
plugins were behavioral references. These features use the client's existing
Android media pipeline; the plugin wrappers, embedded DEX, hooks and binaries
are not bundled or loaded.

- A single suitable local gallery video can be explicitly sent as a round video
  via the send-options menu. The circular preview supports pan, pinch and trim;
  the selected interval is capped below one minute. No setting is required.
- Long round recording is opt-in under materialless → Chats and messages.
  The user chooses the recording limit and part length, and can disable the
  part counter/ring and preparation notifications. The no-user-limit mode has
  an explicit 30-minute safety ceiling. The recording is finalized and all
  parts are validated before they are queued in the same conversation.
- Unsupported contexts retain their ordinary recording/send behavior. Failed
  preparation does not silently send an unsplit source or a different media type.

The tests exercise the local geometry/partition and source entry paths; actual
camera, codec, upload and visual checks on an Android device remain necessary.

For the optional iOS-inspired recorder, see [its design reference, implementation
and compatibility notes](ios-round-recorder.md).
