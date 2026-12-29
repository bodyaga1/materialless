"""Exercise the post-publication gate without GitHub or Telegram requests."""
from pathlib import Path
import os
import subprocess
import textwrap

import yaml

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = (ROOT / '.github/workflows/release.yml').read_text(encoding='utf-8')


def steps():
    return yaml.safe_load(WORKFLOW)['jobs']['build']['steps']


def telegram_step():
    return next(s for s in steps() if s['name'] == 'Publish release to Telegram')


def test_telegram_only_after_fresh_verified_publication():
    step = telegram_step()
    all_steps = steps()
    assert all_steps.index(step) > next(i for i, s in enumerate(all_steps)
                                        if s.get('id') == 'publish_release')
    assert "steps.release.outputs.publish == 'true'" in step['if']
    assert "steps.publish_release.outcome == 'success'" in step['if']
    assert "steps.publish_release.outputs.published == 'true'" in step['if']
    assert 'success()' in step['if']
    assert "steps.release.outputs.channel == 'stable'" in step['if']
    assert 'send_apk.py' not in WORKFLOW
    for variable, output in {'RELEASE_VERSION': 'version', 'RELEASE_URL': 'release_url',
                             'VERIFIED_APK': 'apk_path', 'APK_SHA256': 'apk_sha256',
                             'REVISIONS_RU': 'revisions_path', 'RELEASE_ID': 'release_id'}.items():
        assert step['env'][variable] == '${{ steps.publish_release.outputs.' + output + ' }}'
    assert step['env']['TG_BOT_TOKEN'] == '${{ secrets.TG_BOT_TOKEN || secrets.UPDATER_BOT }}'
    assert step['env']['TG_CHAT_ID'] == '@hackrealese'
    assert step['env']['TG_TOPIC_ID'] == ''
    for key in ('TG_API_ID', 'TG_API_HASH'):
        assert step['env'][key] == '${{ secrets.' + key + ' }}'
    for key in ('TG_BETA_CHAT_ID', 'TG_BETA_TOPIC_ID'):
        assert key not in step['env']
    assert step['continue-on-error'] is True
    assert 'verify_release_assets.py local' in step['run']
    assert 'verify_release_assets.py check' in step['run']


def test_missing_credentials_and_skip_marker_never_open_network(tmp_path):
    script = telegram_step()['run']
    bin_dir = tmp_path / 'bin'
    bin_dir.mkdir()
    for tool in ('python3', 'gh'):
        target = bin_dir / tool
        target.write_text('#!/bin/sh\necho unexpected-network >&2\nexit 99\n')
        target.chmod(0o755)
    git = bin_dir / 'git'
    git.write_text('#!/bin/sh\nprintf "skip message [SKIP TELEGRAM]\\n"\n')
    git.chmod(0o755)
    env = dict(os.environ, PATH=str(bin_dir) + os.pathsep + os.environ['PATH'], CHANNEL='stable')
    keys = ('TG_BOT_TOKEN', 'TG_API_ID', 'TG_API_HASH', 'TG_CHAT_ID')
    for key in keys:
        env.pop(key, None)
    for run_env in (env, dict(env, **dict.fromkeys(keys, 'test-value'))):
        result = subprocess.run(['bash','-c',textwrap.dedent(script)], cwd=tmp_path,
                                env=run_env, text=True, capture_output=True)
        assert result.returncode == 0, result.stderr
        assert 'unexpected-network' not in result.stderr


def test_telegram_step_passes_only_pinned_inputs(tmp_path):
    import json

    for channel, tag, version, suffix in (('stable', 'v1.9.4', '1.9.4 v2', ''),
                                          ('beta', '1.9.4-beta.2', '1.9.4-beta.2', '-beta.2')):
        folder = tmp_path / channel
        folder.mkdir()
        bin_dir = folder / 'bin'
        bin_dir.mkdir()
        (bin_dir / 'git').write_text('#!/bin/sh\nif [ "$1" = log ]; then echo ordinary; else echo abcdef012345; fi\n')
        (bin_dir / 'python3').write_text('#!/bin/sh\nprintf "%s\\n" "$*" >> "$CALLS"\nif [ "$2" = check ]; then cat >/dev/null; fi\n')
        (bin_dir / 'gh').write_text('#!/bin/sh\nif [ "$1 $2" = "api repos/owner/repo/releases/42" ]; then cat "$FAKE_RESPONSE"; elif [ "$1 $2 $3" = "api --paginate repos/owner/repo/releases/42/assets?per_page=100" ]; then echo "[]"; else exit 99; fi\n')
        for f in bin_dir.iterdir():
            f.chmod(0o755)
        release_url = 'https://github.com/owner/repo/releases/tag/' + tag
        response = folder / 'response.json'
        payload = dict(id=42, draft=False, tag_name=tag, html_url=release_url,
                       prerelease=channel == 'beta', body='## ' + version + '\n- Exact notes')
        response.write_text(json.dumps(payload))
        calls = folder / 'calls.log'
        apk = 'output/materialless-v1.9.4' + suffix + '-abcdef0-1348.apk'
        digest = 'a' * 64
        env = dict(os.environ, PATH=str(bin_dir) + os.pathsep + os.environ['PATH'],
                   CALLS=str(calls), FAKE_RESPONSE=str(response), TG_BOT_TOKEN='dummy', TG_API_ID='1',
                   TG_API_HASH='dummy', TG_CHAT_ID='-1001', GITHUB_REPOSITORY='owner/repo',
                   RELEASE_TAG=tag, RELEASE_ID='42', RUNNER_TEMP=str(folder), RELEASE_VERSION=version,
                   RELEASE_URL=release_url, CHANNEL=channel, VERSION_BASE='1.9.4', VERSION_SUFFIX=suffix,
                   VERSION_CODE='1348', VERIFIED_APK=apk, APK_SHA256=digest, REVISIONS_RU='notes/revisions-ru.md')
        result = subprocess.run(['bash','-c',telegram_step()['run']], cwd=folder, env=env,
                                text=True, capture_output=True)
        assert result.returncode == 0, result.stderr
        if channel == 'beta':
            assert not calls.exists(), 'Beta must not invoke even the pinned input checks'
            assert 'only for Stable releases' in result.stdout
            continue
        logged = calls.read_text().splitlines()
        assert len(logged) == 4
        assert logged[0].startswith('.github/scripts/verify_release_assets.py local ')
        assert logged[1].startswith('.github/scripts/verify_release_assets.py check ')
        assert logged[2] == '-m pip install --quiet -r Tools/release_poster/requirements.txt'
        assert logged[3].startswith('Tools/release_poster/publish_release.py ')
        for pair in ('--apk '+apk, '--sha256 '+digest, '--version '+version, '--channel '+channel,
                     '--release-url '+release_url, '--revisions notes/revisions-ru.md'):
            assert pair in logged[3]
        assert (folder / 'telegram-published-notes.md').read_text() == payload['body']+'\n'
        # If the pinned release is a draft or has changed channels, no send is attempted.
        for bad in (dict(payload, draft=True), dict(payload, prerelease=not payload['prerelease'])):
            response.write_text(json.dumps(bad))
            calls.unlink()
            result = subprocess.run(['bash','-c',telegram_step()['run']], cwd=folder, env=env,
                                    text=True, capture_output=True)
            assert result.returncode != 0
            assert 'publish_release.py' not in calls.read_text()

