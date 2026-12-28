"""The OTA build must not have a second Telegram delivery path."""
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]


def test_ota_only_uses_the_new_optional_post_publication_delivery():
    release = (ROOT / '.github/workflows/release.yml').read_text(encoding='utf-8')
    assert release.count('Tools/release_poster/publish_release.py') == 1
    assert 'send_apk.py' not in release
    assert '[skip telegram]' in release
    assert "steps.publish_release.outputs.published == 'true'" in release
    assert not (ROOT / '.github/scripts/send_apk.py').exists()
