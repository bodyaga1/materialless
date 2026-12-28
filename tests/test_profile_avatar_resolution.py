from pathlib import Path

PROFILE = (Path(__file__).resolve().parents[1] /
           "TMessagesProj/src/main/java/org/telegram/ui/ProfileActivity.java").read_text()


def test_expressive_chat_avatar_loads_large_photo_with_thumbnail_fallback():
    block = PROFILE.split("if (avatarBig == null && !isTopic) {", 1)[1].split(
        "if (imageLocation != null", 1)[0]
    assert 'if (expressiveProfile != null)' in block
    assert 'avatarImage.setImage(videoLocation, filter, imageLocation, "320_320", thumbLocation, "50_50", avatarDrawable, chat);' in block
    assert 'avatarImage.setImage(videoLocation, filter, thumbLocation, "50_50", avatarDrawable, chat);' in block


def test_expressive_local_upload_uses_large_photo_while_uploading():
    block = PROFILE.split("avatarBig = bigSize.location;", 1)[1].split("if (setAvatarRow", 1)[0]
    assert 'ImageLocation.getForLocal(avatarBig), "320_320"' in block
    assert 'ImageLocation.getForLocal(avatar), "50_50"' in block
