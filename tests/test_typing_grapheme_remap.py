"""Exercise real typing range remapping and span construction with synthetic local text."""
from pathlib import Path
import shutil
import subprocess

import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/app/exteraless/textanimation"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    chars = (JAVA / "CharAnimator.java").read_text()
    core = (JAVA / "TextAnimationCore.java").read_text()
    methods = "\n".join(java_block(chars, signature) for signature in (
        "void shiftExistingAnimations(", "void addInsertedAnimations(",
        "void updateHiddenSpans(", "void removeHiddenSpans(",
    ))
    diff_start = core.index("            int minLength = Math.min(length, state.prevLen);")
    diff_end = core.index("            boolean changed =", diff_start)
    shift_call = java_block(core, "if (changed && !state.charStartTimes.isEmpty())")
    insert_call = next(line.strip() for line in core.splitlines() if "chars.addInsertedAnimations(" in line)
    # The real renderer skips a range extending past the new text. The probe checks
    # that neither such an unrenderable mask nor a partly shaped cluster survives.
    assert "if (iIntValue < 0 || i7 > length)" in chars
    harness = (ROOT / "tests/updater/TypingGraphemeRemapTest.java").read_text()
    graphemes = (JAVA / "GraphemeClusters.java").read_text()
    graphemes = graphemes[graphemes.index("final class GraphemeClusters"):]
    data = (JAVA / "CharAnimData.java").read_text()
    data = data[data.index("public class CharAnimData"):].replace("public class", "class", 1)
    harness = (harness.replace("// PRODUCTION_METHODS", methods)
               .replace("// PRODUCTION_GRAPHEMES", graphemes)
               .replace("// PRODUCTION_DATA", data)
               .replace("// PRODUCTION_DIFF", core[diff_start:diff_end])
               .replace("// PRODUCTION_SHIFT", shift_call)
               .replace("// PRODUCTION_INSERT", insert_call))
    temp = tmp_path_factory.mktemp("typing-grapheme-remap")
    source = temp / "TypingGraphemeRemapTest.java"
    source.write_text(harness, encoding="utf-8")
    result = subprocess.run(["javac", "-encoding", "UTF-8", str(source)], capture_output=True, text=True)
    assert result.returncode == 0, result.stderr
    return temp


@pytest.mark.parametrize("case", [
    "accent-delete", "accent-delete-middle", "separator-delete", "zwj-insert",
    "variation-insert", "keycap-insert", "prepend-insert", "hangul-merge",
    "combining-insert", "regional-insert", "regional-delete", "prefix-insert",
    "suffix-insert", "middle-replace", "whole-delete", "wide-replace",
])
def test_remap_graphemes(compiled, case):
    result = subprocess.run(["java", "-cp", str(compiled), "TypingGraphemeRemapTest", case],
                            capture_output=True, text=True)
    assert result.returncode == 0, result.stdout + result.stderr
