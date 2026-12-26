"""Regressions for isolated upstream audio and row-buffer ownership fixes (JDK only)."""
import shutil
import subprocess
import tempfile
import unittest
from pathlib import Path


ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java/org/telegram/messenger"
FIXTURE = ROOT / "tests/upstream/UpstreamMediaLifecycleTest.java"


@unittest.skipUnless(shutil.which("javac") and shutil.which("java"), "JDK required")
class UpstreamMediaLifecycleTests(unittest.TestCase):
    def run_fixture(self, *args):
        recoder = (JAVA / "video/AudioRecoder.java").read_text(encoding="utf-8")
        decoder = (JAVA / "video/AudioDecoder.java").read_text(encoding="utf-8")
        general = (JAVA / "video/audio_input/GeneralAudioInput.java").read_text(encoding="utf-8")
        secret = (JAVA / "SecretChatHelper.java").read_text(encoding="utf-8")

        start = recoder.index("    public void release() {")
        recoder_methods = recoder[start:recoder.index("    private void mix(", start)]
        start = decoder.index("                // Did we get all output from decoder?")
        decoded_output = decoder[start:decoder.index("\n            }\n\n        }\n\n        return data;", start)]
        start = decoder.index("    // PCM16:")
        clip_methods = decoder[start:decoder.index("    /**", start)]
        start = decoder.index("    public void release() {")
        decoder_release = decoder[start:decoder.index("    public static class DecodedBufferData", start)]
        start = general.rindex("    public void release() {")
        general_release = general[start:general.index("\n    }", start) + len("\n    }")]
        start = secret.index("    private void saveAllMessagesFromEncryptedChat(long dialogId) {")
        secret_method = secret[start:secret.index("    private void performFlushEncryptedHistory", start)]

        fixture = FIXTURE.read_text(encoding="utf-8")
        for marker, production in (
            ("// RECODER_METHODS", recoder_methods),
            ("// DECODED_OUTPUT", decoded_output),
            ("// CLIP_METHODS", clip_methods),
            ("// DECODER_RELEASE", decoder_release),
            ("// GENERAL_RELEASE", general_release),
            ("// SECRET_METHOD", secret_method),
        ):
            self.assertEqual(fixture.count(marker), 1)
            fixture = fixture.replace(marker, production)
        with tempfile.TemporaryDirectory() as output:
            test = Path(output) / "UpstreamMediaLifecycleTest.java"
            test.write_text(fixture, encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", output, str(test)], check=True)
            subprocess.run(["java", "-cp", output, "UpstreamMediaLifecycleTest", *args], check=True)

    def test_audio_lifecycle(self):
        self.run_fixture()

    def test_audio_constructor_trim_and_converter_ownership(self):
        def embed(source, class_name):
            marker = "public class " + class_name
            return source[source.index(marker):].replace(marker, "static class " + class_name, 1)

        decoder = (JAVA / "video/AudioDecoder.java").read_text(encoding="utf-8")
        recoder = (JAVA / "video/AudioRecoder.java").read_text(encoding="utf-8")
        conversions = (JAVA / "video/AudioConversions.java").read_text(encoding="utf-8")
        general = (JAVA / "video/audio_input/GeneralAudioInput.java").read_text(encoding="utf-8")
        blank = (JAVA / "video/audio_input/BlankAudioInput.java").read_text(encoding="utf-8")
        converter = (JAVA / "video/MediaCodecVideoConvertor.java").read_text(encoding="utf-8")
        start = converter.index("            // The feeder borrows")
        end = converter.index("\n        }\n\n        if (error && !legacyCodecSetup", start)
        fixture = (ROOT / "tests/upstream/AudioOwnershipTest.java").read_text(encoding="utf-8")
        for marker, production in (
            ("// DECODER", embed(decoder, "AudioDecoder")),
            ("// RECODER", embed(recoder, "AudioRecoder")),
            ("// CONVERSIONS", embed(conversions, "AudioConversions")),
            ("// GENERAL_INPUT", embed(general, "GeneralAudioInput")),
            ("// BLANK_INPUT", embed(blank, "BlankAudioInput")),
            ("// OUTER_CLEANUP", converter[start:end]),
        ):
            self.assertEqual(fixture.count(marker), 1)
            fixture = fixture.replace(marker, production)
        with tempfile.TemporaryDirectory() as output:
            test = Path(output) / "AudioOwnershipTest.java"
            test.write_text(fixture, encoding="utf-8")
            subprocess.run(["javac", "-encoding", "UTF-8", "-d", output, str(test)], check=True)
            subprocess.run(["java", "-cp", output, "AudioOwnershipTest"], check=True)

    def test_row_release_normal_completion_and_exception(self):
        self.run_fixture("secret")


@unittest.skipUnless(shutil.which("java"), "JDK required")
class WebMMuxerLifecycleTests(unittest.TestCase):
    def test_platform_muxer_finalization(self):
        converter = (JAVA / "video/MediaCodecVideoConvertor.java").read_text(encoding="utf-8")
        start = converter.index("    public static class Muxer {")
        end = converter.index("    private long readAndWriteTracks(", start)
        fixture = (ROOT / "tests/upstream/WebMMuxerCleanupTest.java").read_text(encoding="utf-8")
        marker = "// PRODUCTION_MUXER"
        self.assertEqual(fixture.count(marker), 1)
        with tempfile.TemporaryDirectory() as output:
            test = Path(output) / "WebMMuxerCleanupTest.java"
            test.write_text(fixture.replace(marker, converter[start:end]), encoding="utf-8")
            subprocess.run(["java", str(test)], check=True)
