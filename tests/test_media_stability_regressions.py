"""Regression contracts for the media failure and privacy paths."""
from pathlib import Path
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java"


def source(name):
    return (ROOT / name).read_text()


def test_legacy_recording_commit_only_after_join_and_trim():
    media = source("org/telegram/messenger/MediaController.java")
    join = java_block(media, "private File joinRecord(File prevFile")
    assert join.index("return null;") < join.index("currentFile.delete()") < join.index("prevFile.delete()")
    assert "newFile.length() == 0" in join
    trim = java_block(media, "public void trimCurrentRecording(")
    assert "finally {" in trim and "newFile.delete();" in trim
    assert trim.rindex("runOnUIThread(done)") > trim.index("finally {")


def test_camera_failure_bound_and_scoped():
    camera = source("app/exteraless/camera/CameraXSession.java")
    close = java_block(camera, "public void closeCamera()")
    assert close.index("closed = true;") < close.index("Looper.myLooper()")
    assert "bindingOwner == this" in close
    init = java_block(camera, "public void initCamera(")
    assert "if (closed ||" in init and "if (!isInitiated)" in init
    instant = source("org/telegram/ui/Components/InstantCameraView.java")
    fail = java_block(instant, "private void failInitialCamera()")
    assert "recording || cameraReady" in fail and "cameraOpenedFromPause" in fail
    assert "initialCameraTimeout, 8000" in instant


def test_forward_honors_schedule_and_topic_for_both_players():
    actions = source("app/exteraless/player/PlayerActions.java")
    forward = java_block(actions, "public static void forward(LaunchActivity activity, MessageObject messageObject, MessagesController.SavedMusicList")
    assert "notify, scheduleDate, scheduleRepeatPeriod" in forward
    assert "topicReplies.add(reply)" in forward and "topic.topicStartMessage == null" in forward
    assert "matchesAccountSession(session)" in forward
    legacy = source("org/telegram/ui/Components/AudioPlayerAlert.java")
    assert "PlayerActions.forward(parentActivity, messageObject, savedMusicList)" in legacy


def test_external_metadata_requires_opt_in_and_non_secret_scope():
    art = source("app/exteraless/player/PlayerArt.java")
    assert "!org.telegram.messenger.DialogObject.isEncryptedDialog" in art
    assert "!PlayerActions.noForwards(message)" in art
    assert "playerOnlineArtwork.Bool() && permitsExternalMetadata(message)" in art
    artwork = source("app/exteraless/player/PlayerArtwork.java")
    assert "if (!PlayerArt.permitsOnlineArtwork(messageObject)" in artwork
    msg = source("org/telegram/messenger/MessageObject.java")
    assert "if (!app.exteraless.player.PlayerArt.permitsOnlineArtwork(this)) return null;" in msg
    lyrics = source("app/exteraless/player/PlayerSheet.java")
    assert "!PlayerArt.permitsExternalMetadata(mo)" in lyrics


def test_cloud_audio_requests_are_bounded_and_streamed():
    helper = source("tw/nekomimi/nekogram/helpers/TranscribeHelper.java")
    assert "new ArrayBlockingQueue<>(8)" in helper
    assert "MAX_CLOUD_AUDIO_BYTES = 32L * 1024 * 1024" in helper
    assert "Base64.encodeToString" not in helper and "Files.readAllBytes" not in helper
    assert "new byte[32768]" in helper
    assert "decodeWav(path, wav, MAX_CLOUD_AUDIO_BYTES)" in helper
