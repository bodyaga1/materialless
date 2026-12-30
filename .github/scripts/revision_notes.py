"""Build per-revision notes from the same first-parent history used for APK revisions."""
import argparse
import re
import subprocess
from collections import defaultdict
from pathlib import Path


ROOT = Path(__file__).resolve().parents[2]
BUILD = 'TMessagesProj/build.gradle'
VERSION = re.compile(r"^def appVersionName = '([\d.]+)'$", re.M)
CURATED_DIR = ROOT / ".github/changelog"
HEADING = re.compile(r'##\s+(\d+\.\d+\.\d+)\s*')


def curated_notes(version_label, lang):
    path = CURATED_DIR / f"{lang}.md"
    if not path.is_file():
        return ""
    marker = f"## {version_label}"
    lines = []
    active = False
    for line in path.read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            if active:
                break
            active = line == marker
        elif active:
            lines.append(line)
    return "\n".join(lines).strip()


def git(*args):
    result = subprocess.run(['git', *args], cwd=ROOT, capture_output=True, text=True, encoding='utf-8', errors='replace')
    return result.stdout if result.returncode == 0 else ''


def section(markdown, version):
    active = False
    lines = []
    for line in markdown.splitlines():
        heading = HEADING.fullmatch(line.strip())
        if heading:
            if active:
                break
            active = heading[1] == version
        elif active:
            lines.append(line)
    return '\n'.join(lines).strip()


def entries(notes):
    heading = ''
    result = []
    for line in notes.splitlines():
        line = line.strip()
        if not line:
            continue
        if line.startswith('**') and line.endswith('**') or line.startswith('### '):
            heading = line
        elif line.startswith(('- ', '* ', '• ')) or not result:
            result.append((heading, line))
        else:
            title, text = result[-1]
            result[-1] = (title, text + '\n' + line)
    return result


def changes(previous, current, historical_notes=()):
    old = set(entries(previous))
    added = [(heading, note) for heading, note in entries(current)
             if (heading, note) not in old and note not in historical_notes]
    result, last = [], None
    for heading, note in added:
        if heading != last:
            result.extend(['', heading] if heading else [''])
            last = heading
        result.append(note)
    return '\n'.join(result).strip()


def fallback_notes(subject, sha, lang):
    """Do not show untranslated or mixed-language subjects in Russian notes."""
    heading = 'Изменения в сборке' if lang == 'ru' else 'Build changes'
    if lang == 'ru':
        letters = [char for char in subject if char.isalpha()]
        if not letters or not all(re.fullmatch(r'[А-Яа-яЁё]', char) for char in letters):
            commit_hint = f' (коммит {sha[:7]})' if sha else ''
            subject = f'Описание изменений пока не переведено{commit_hint}.'
    return f'**{heading}**\n- {subject}'


def collect_revision_history():
    """Collect first-parent revision notes and deltas for each contributing commit.

    Keep per-commit deltas separate from the final curated revision overrides so
    consumers can select only commits included in a release.
    """
    revisions = {lang: {} for lang in ('en', 'ru')}
    commit_index = {}
    head_label = None
    transitions = git('log', '--first-parent', '--reverse', '--format=%H', '-G', '^def appVersionName', '--', BUILD).splitlines()
    if not transitions:
        return revisions, commit_index, head_label
    initial = transitions[0]
    transition_set = set(transitions)
    reused = set(git('log', '--first-parent', '--format=%H', '--grep=^Release-Revision: reuse$').splitlines())
    paths = {lang: f'TMessagesProj/src/main/assets/changelog/{lang}.md' for lang in ('en', 'ru')}
    changed = {lang: set(git('log', '--first-parent', '--format=%H', f'{initial}..HEAD', '--', path).splitlines())
               for lang, path in paths.items()}
    snapshots = {lang: git('show', f'{initial}:{path}') for lang, path in paths.items()}
    counts = defaultdict(int)
    previous = {lang: {} for lang in revisions}
    authored_cache = {}
    backfill_cache = {}
    current = None
    # Sections beyond the first explicit appVersionName have no recoverable revision numbering.
    history = git('show', '-s', '--format=%H%x09%s', initial) + git('log', '--first-parent', '--reverse', '--format=%H%x09%s', f'{initial}..HEAD')
    for line in history.splitlines():
        sha, _, subject = line.partition('\t')
        if sha in transition_set:
            match = VERSION.search(git('show', f'{sha}:{BUILD}'))
            current = match[1] if match else None
        if current is None:
            head_label = None
            continue
        starts_revision = sha in transition_set or sha not in reused
        if starts_revision:
            counts[current] += 1
        label = f"{current} v{counts[current]}"
        deltas = {}
        for lang in previous:
            if sha in changed[lang]:
                snapshots[lang] = git('show', f'{sha}:{paths[lang]}')
            notes = section(snapshots[lang], current)
            historical_notes = ()
            if not starts_revision:
                # A maintenance commit may backfill the aggregate changelog for
                # revisions which already occurred. Do not claim those exact
                # authored entries again for the current revision. Match note
                # text irrespective of its aggregate/curated heading.
                cache_key = (label, lang)
                if cache_key not in backfill_cache:
                    prior_notes = set()
                    for earlier_label in revisions[lang]:
                        if earlier_label == label or not earlier_label.startswith(f'{current} v'):
                            continue
                        earlier_key = (earlier_label, lang)
                        if earlier_key not in authored_cache:
                            authored_cache[earlier_key] = {
                                note for _, note in entries(curated_notes(earlier_label, lang))
                            }
                        prior_notes.update(authored_cache[earlier_key])
                    backfill_cache[cache_key] = prior_notes
                historical_notes = backfill_cache[cache_key]
            delta = changes(previous[lang].get(current, ''), notes, historical_notes)
            previous[lang][current] = notes
            if not delta:
                delta = fallback_notes(subject, sha, lang)
            existing = revisions[lang].get(label)
            revisions[lang][label] = f'{existing}\n\n{delta}' if existing else delta
            deltas[lang] = delta
        commit_index[sha] = {'label': label, 'starts_revision': starts_revision, 'delta': deltas}
        head_label = label
    return revisions, commit_index, head_label


def beta_history(revisions, index, beta_version):
    """Use published Beta tags, plus the exact candidate, not source-revision numbers."""
    match = re.fullmatch(r"(\d+\.\d+\.\d+)-beta\.(\d+)", beta_version)
    if not match:
        raise ValueError(f"Invalid Beta version: {beta_version}")
    base, number = match[1], int(match[2])
    if number == 0:  # pull-request build, not a public release
        return None
    tags = {}
    for tag in git('tag', '--merged', 'HEAD', '--list', f'{base}-beta.*', f'v{base}-beta.*').splitlines():
        tagged = re.fullmatch(rf'v?{re.escape(base)}-beta\.(\d+)', tag)
        if tagged and 0 < int(tagged[1]) < number:
            tags[int(tagged[1])] = tag
    tags[number] = 'HEAD'
    previous = None
    for lang in revisions:
        revisions[lang] = {label: body for label, body in revisions[lang].items()
                           if not label.startswith(f'{base} v')}
    for n, ref in sorted(tags.items()):
        label = f'{base} v{n}'
        # If a release has no editorial notes, derive only its own commit range.
        records = (git('log', '--first-parent', '--reverse', '--format=%H%x09%s', f'{previous}..{ref}')
                   if previous else git('log', '-1', '--format=%H%x09%s', ref))
        for lang in revisions:
            body = curated_notes(f'{base}-beta.{n}', lang)
            if not body:
                notes = []
                for line in records.splitlines():
                    sha, _, subject = line.partition('\t')
                    delta = index.get(sha, {}).get('delta', {}).get(lang)
                    notes.append(delta or fallback_notes(subject, sha, lang))
                body = '\n\n'.join(notes) or fallback_notes('', None, lang)
            revisions[lang][label] = body
        previous = ref
    return f'{base} v{number}'


def generate(output, beta_version=None):
    revisions, index, head_label = collect_revision_history()
    beta_head = beta_history(revisions, index, beta_version) if beta_version else None
    if beta_head:
        head_label = beta_head
    output.mkdir(parents=True, exist_ok=True)
    beta_prefix = beta_head.split(' v')[0] + ' v' if beta_head else None
    for lang, notes in revisions.items():
        sections = []
        for label in reversed(notes):
            body = notes[label] if beta_prefix and label.startswith(beta_prefix) else curated_notes(label, lang) or notes[label]
            sections.append(f'## {label}\n{body}')
        if head_label is not None:
            sections.insert(0, f'<!-- materialless-revision-head: {head_label} -->')
        if beta_head:
            sections.insert(1, f'<!-- materialless-beta-head: {beta_version} -->')
        text = '\n\n'.join(sections)
        (output / f'revisions-{lang}.md').write_text(text + '\n' if text else '', encoding='utf-8')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('output', type=Path)
    parser.add_argument('--beta-version')
    args = parser.parse_args()
    generate(args.output, args.beta_version)
