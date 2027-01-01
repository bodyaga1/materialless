"""Exercise the post-publication gate without GitHub or Telegram requests."""
from pathlib import Path
import os
import subprocess
import textwrap

import yaml

ROOT = Path(__file__).resolve().parents[1]
WORKFLOW = (ROOT / '.github/workflows/release.yml').read_text(encoding='utf-8')


def steps():
    return yaml.safe_load(WORKFLOW)['jobs']['publish']['steps']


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
        (bin_dir / 'gh').write_text('#!/bin/sh\n'
            'if [ "$1 $2" = "api repos/owner/repo/releases/42" ]; then cat "$FAKE_RESPONSE"; '
            'elif [ "$1 $2 $3" = "api --paginate repos/owner/repo/releases/42/assets?per_page=100" ]; then echo "[]"; '
            'elif [ "$1 $2 $3" = "api --paginate repos/owner/repo/releases?per_page=100" ]; then '
            'cat "$FAKE_HISTORY"; if [ "${HISTORY_FAIL:-0}" = 1 ]; then exit 7; fi; '
            'else exit 99; fi\n')
        (bin_dir / 'rm').write_text('#!/bin/sh\nif [ "${CLEANUP_FAIL:-0}" = 1 ]; then exit 7; fi\nexec /bin/rm "$@"\n')
        for f in bin_dir.iterdir():
            f.chmod(0o755)
        release_url = 'https://github.com/owner/repo/releases/tag/' + tag
        response = folder / 'response.json'
        payload = dict(id=42, draft=False, tag_name=tag, html_url=release_url,
                       prerelease=channel == 'beta', body='## ' + version + '\n- Exact notes',
                       published_at='2027-12-29T00:00:00Z')
        response.write_text(json.dumps(payload))
        history = folder / 'history-pages.json'
        anchor = dict(id=504401088,draft=False,prerelease=False,published_at='2026-12-30T19:13:36Z',
                      body='PRIVATE_BODY_MUST_NOT_BE_COPIED')
        history.write_text(json.dumps([anchor])+'\n'+json.dumps([payload])+'\n')
        calls = folder / 'calls.log'
        apk = 'output/materialless-v1.9.4' + suffix + '-abcdef0-1348.apk'
        digest = 'a' * 64
        env = dict(os.environ, PATH=str(bin_dir) + os.pathsep + os.environ['PATH'],
                   CALLS=str(calls), FAKE_RESPONSE=str(response), FAKE_HISTORY=str(history),
                   TG_BOT_TOKEN='dummy', TG_API_ID='1',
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
                     '--release-url '+release_url, '--revisions notes/revisions-ru.md',
                     '--published-at '+payload['published_at'],
                     '--release-history '+str(folder / 'telegram-release-history.json')):
            assert pair in logged[3]
        assert (folder / 'telegram-published-notes.md').read_text() == payload['body']+'\n'
        history_path = folder / 'telegram-release-history.json'
        projected = json.loads(history_path.read_text())
        fields = ('id','published_at','draft','prerelease')
        assert projected == [{key: row[key] for key in fields} for row in (anchor,payload)]
        assert 'PRIVATE_BODY_MUST_NOT_BE_COPIED' not in history_path.read_text()
        # Failure after a partial history page must not skip or duplicate the post.
        calls.unlink()
        failed_history = subprocess.run(['bash','-c',telegram_step()['run']], cwd=folder,
                                        env=dict(env,HISTORY_FAIL='1'), text=True,capture_output=True)
        assert failed_history.returncode == 0, failed_history.stderr
        assert not history_path.exists()
        assert 'Release history unavailable' in failed_history.stdout
        assert 'PRIVATE_BODY_MUST_NOT_BE_COPIED' not in failed_history.stdout + failed_history.stderr
        published_calls = [line for line in calls.read_text().splitlines() if line.startswith('Tools/release_poster/publish_release.py ')]
        assert len(published_calls) == 1
        assert '--release-history' not in published_calls[0]
        # Even if the workspace cannot delete a partial file, never pass it to the publisher.
        calls.unlink()
        cleanup_failed = subprocess.run(['bash','-c',telegram_step()['run']], cwd=folder,
            env=dict(env,HISTORY_FAIL='1',CLEANUP_FAIL='1'), text=True,capture_output=True)
        assert cleanup_failed.returncode == 0, cleanup_failed.stderr
        assert history_path.exists()
        assert 'Release history unavailable' in cleanup_failed.stdout
        published_calls = [line for line in calls.read_text().splitlines() if line.startswith('Tools/release_poster/publish_release.py ')]
        assert len(published_calls) == 1
        assert '--release-history' not in published_calls[0]
        # If the pinned release is a draft or has changed channels, no send is attempted.
        for bad in (dict(payload, draft=True), dict(payload, prerelease=not payload['prerelease']),
                    dict(payload, published_at=None), dict(payload, published_at=""),
                    dict(payload, published_at="2027-12-29T00:00:00")):
            response.write_text(json.dumps(bad))
            calls.unlink()
            result = subprocess.run(['bash','-c',telegram_step()['run']], cwd=folder, env=env,
                                    text=True, capture_output=True)
            assert result.returncode != 0
            assert 'publish_release.py' not in calls.read_text()



def test_receipt_uploaded_only_for_fresh_stable_and_summary_remains_visible():
    all_steps = steps()
    delivery = telegram_step()
    assert delivery['id'] == 'telegram_delivery'
    assert '--receipt "$RUNNER_TEMP/telegram-delivery/receipt.json"' in delivery['run']
    assert '--release-id "$RELEASE_ID"' in delivery['run']
    receipt = next(s for s in all_steps if s.get('id') == 'telegram_receipt')
    assert all_steps.index(receipt) > all_steps.index(delivery)
    assert 'always()' in receipt['if']
    assert "steps.telegram_delivery.outputs.disposition == 'attempting'" in receipt['if']
    assert receipt['with']['path'] == '${{ runner.temp }}/telegram-delivery/receipt.json'
    assert 'steps.publish_release.outputs.release_id' in receipt['with']['name']
    assert 'github.run_attempt' in receipt['with']['name']
    summary = next(s for s in all_steps if s['name'] == 'Report Telegram delivery')
    assert all_steps.index(summary) > all_steps.index(receipt)
    assert 'always()' in summary['if']
    assert "steps.release.outputs.channel == 'stable'" in summary['if']
    assert "steps.publish_release.outputs.published == 'true'" in summary['if']
    assert 'GITHUB_STEP_SUMMARY' in summary['run']
    assert 'UNKNOWN' in summary['run']
    assert '::error' in summary['run']


def test_summary_distinguishes_confirmed_partial_and_unknown_from_exact_run(tmp_path):
    import json
    summary = next(s for s in steps() if s['name'] == 'Report Telegram delivery')['run']
    receipt_dir = tmp_path / 'telegram-delivery'
    receipt_dir.mkdir()
    receipt = receipt_dir / 'receipt.json'
    output = tmp_path / 'summary.md'
    release = 'https://github.com/bodyaga1/materialless/releases/tag/v1.9.4'
    env = dict(os.environ, RUNNER_TEMP=str(tmp_path), GITHUB_STEP_SUMMARY=str(output),
               DISPOSITION='attempting', DELIVERY_OUTCOME='success', RECEIPT_OUTCOME='success',
               RELEASE_ID='42', APK_SHA256='a'*64, RELEASE_URL=release,
               GITHUB_RUN_ID='123', GITHUB_RUN_ATTEMPT='1')
    identity = dict(schema=1,release_id=42,sha256='a'*64,release_url=release,run_id=123,run_attempt=1)

    for stage, banner_id, apk_id, label, error in (
        ('not_sent',None,None,'NOT SENT',True),
        ('banner_pending',None,None,'UNKNOWN BANNER',True),
        ('banner_confirmed',41,None,'PARTIAL',True),
        ('apk_pending',41,None,'UNKNOWN APK',True),
        ('complete',41,42,'CONFIRMED',False),
    ):
        receipt.write_text(json.dumps(dict(identity, stage=stage, banner_id=banner_id, apk_id=apk_id,
                                           secret='NEVER PRINT THIS')))
        output.unlink(missing_ok=True)
        result = subprocess.run(['bash','-c',summary],env=env,text=True,capture_output=True)
        assert result.returncode == 0, result.stderr
        text = output.read_text()
        assert label in text
        assert ('::error' in result.stdout) == error
        assert 'NEVER PRINT THIS' not in text + result.stdout + result.stderr
        if banner_id:
            assert 'https://t.me/hackrealese/41' in text
        if apk_id:
            assert 'https://t.me/hackrealese/42' in text

    receipt.write_text(json.dumps(dict(identity,release_id=99,stage='complete',banner_id=41,apk_id=42)))
    for missing in (False,True):
        if missing:
            receipt.unlink()
        output.unlink(missing_ok=True)
        result = subprocess.run(['bash','-c',summary],env=env,text=True,capture_output=True)
        assert result.returncode == 0
        assert 'UNKNOWN' in output.read_text()
        assert 'https://t.me' not in output.read_text()
        assert '::error' in result.stdout


def test_summary_rejects_duplicate_confirmed_message_ids(tmp_path):
    import json
    summary = next(s for s in steps() if s['name'] == 'Report Telegram delivery')['run']
    receipt_dir = tmp_path / 'telegram-delivery'
    receipt_dir.mkdir()
    receipt = receipt_dir / 'receipt.json'
    output = tmp_path / 'summary.md'
    release = 'https://github.com/bodyaga1/materialless/releases/tag/v1.9.4'
    env = dict(os.environ, RUNNER_TEMP=str(tmp_path), GITHUB_STEP_SUMMARY=str(output),
               DISPOSITION='attempting', DELIVERY_OUTCOME='success', RECEIPT_OUTCOME='success',
               RELEASE_ID='42', APK_SHA256='a'*64, RELEASE_URL=release,
               GITHUB_RUN_ID='123', GITHUB_RUN_ATTEMPT='1')
    receipt.write_text(json.dumps(dict(schema=1,release_id=42,sha256='a'*64,release_url=release,
                                      run_id=123,run_attempt=1,stage='complete',banner_id=41,apk_id=41)))
    result=subprocess.run(['bash','-c',summary],env=env,text=True,capture_output=True)
    assert result.returncode==0
    assert 'UNKNOWN' in output.read_text()
    assert 'https://t.me' not in output.read_text()
    assert '::error' in result.stdout
