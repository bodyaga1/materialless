package app.exteraless.backup;

import android.content.ContentResolver;
import android.net.Uri;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.Arrays;
import java.util.Random;

public final class EtgBackupReaderFixture {
    static final int CAP = 32 * 1024 * 1024;
    static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    static final Uri URI = new Uri();
    static final String PREFIX = "\u2001\u2002";
    static final String SEP = "\u2000";
    static final String ALPHABET = "\u200a\u200b\u200c\u200f\u202f\u206a\u206b\u206c\u206d\u206e\u206f";

    static void require(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    /** Legacy exact token and UTF-8 conversion, retained as independent reference. */
    static String legacyDecode(String text) {
        String[] parts = text.replaceFirst("^" + PREFIX, "").split(SEP);
        byte[] bytes = new byte[parts.length];
        for (int j = 0; j < parts.length; j++) {
            String token = parts[j];
            int value = 0;
            for (int i = 0; i < token.length(); i++) {
                int position = token.length() - i;
                int digit = ALPHABET.indexOf(token.substring(position - 1, position));
                value += (int) (digit * Math.pow(11, i));
            }
            bytes[j] = (byte) value;
        }
        return new String(bytes, StandardCharsets.UTF_8);
    }

    static JsonObject legacyParse(byte[] bytes) throws IOException {
        StringBuilder builder = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new ByteArrayInputStream(bytes), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) builder.append(line);
        }
        String content = builder.toString();
        if (InvisibleEncryptor.isEncrypted(content)) content = legacyDecode(content);
        if (content.isEmpty()) return null;
        JsonElement element = GSON.fromJson(content, JsonElement.class);
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    /** Lazy synthetic provider, with configurable read/close failure; no real URI. */
    static final class Bytes extends InputStream {
        final byte[] prefix;
        final byte[] repeat;
        final byte[] suffix;
        final long repeats;
        final long total;
        long pos;
        int closes, eof, reads;
        final int chunk;
        boolean readFailure, closeFailure;
        Bytes(byte[] data, int chunk) {
            this(data, new byte[0], 0, new byte[0], chunk);
        }
        Bytes(byte[] prefix, byte[] repeat, long repeats, byte[] suffix, int chunk) {
            this.prefix = prefix;
            this.repeat = repeat;
            this.repeats = repeats;
            this.suffix = suffix;
            this.total = prefix.length + repeats * repeat.length + suffix.length;
            this.chunk = chunk;
        }
        byte at(long index) {
            if (index < prefix.length) return prefix[(int) index];
            index -= prefix.length;
            if (index < repeats * repeat.length) return repeat[(int) (index % repeat.length)];
            return suffix[(int) (index - repeats * repeat.length)];
        }
        @Override public int read(byte[] buffer, int off, int len) throws IOException {
            reads++;
            if (readFailure && pos > 0) throw new IOException("synthetic read failure");
            if (pos == total) { eof++; return -1; }
            int n = (int) Math.min(Math.min(len, chunk), total - pos);
            for (int j = 0; j < n; j++) buffer[off + j] = at(pos + j);
            pos += n;
            return n;
        }
        @Override public int read() throws IOException {
            byte[] one = new byte[1];
            return read(one, 0, 1) == -1 ? -1 : one[0] & 255;
        }
        @Override public int available() { throw new AssertionError("provider estimate must not be used"); }
        @Override public void close() throws IOException {
            closes++;
            if (closeFailure) throw new IOException("synthetic close failure");
        }
    }

    static final class Provider extends ContentResolver {
        final Bytes bytes;
        int opens;
        boolean deny, missing;
        Provider(Bytes bytes) { this.bytes = bytes; }
        @Override public InputStream openInputStream(Uri uri) throws FileNotFoundException {
            opens++;
            if (deny) throw new SecurityException("synthetic permission denial");
            if (missing) throw new FileNotFoundException("synthetic missing document");
            return bytes;
        }
    }

    static JsonObject uri(Bytes bytes) throws Exception {
        Provider resolver = new Provider(bytes);
        JsonObject result = EtgBackup.readBackupForImport(resolver, URI);
        require(resolver.opens == 1 && bytes.closes == 1, "one physical open and close");
        return result;
    }

    static byte[] utf8(String value) { return value.getBytes(StandardCharsets.UTF_8); }

    static void parity(File file, byte[] bytes) throws Exception {
        JsonObject expected = legacyParse(bytes);
        Files.write(file.toPath(), bytes);
        JsonObject legacy = EtgBackup.readBackup(file);
        JsonObject direct = EtgBackup.readBackupForImport(file);
        JsonObject selected = uri(new Bytes(bytes, 7));
        require(java.util.Objects.equals(expected, legacy), "legacy File wrapper parity");
        require(java.util.Objects.equals(expected, direct), "typed File parity");
        require(java.util.Objects.equals(expected, selected), "provider stream parity");
    }

    static void plain(File file) throws Exception {
        parity(file, utf8("\ufeff{\r\n\"exteraconfig\":{\"name\":\"Те\r\nма 😀\",\"flag\":true},\r\"mainconfig2\":{\"fontSize\":16}}\n"));
        parity(file, utf8("{\"label\":\"a\\nb\\rc\",\"x\":1.0,\"double\":2e0}"));
        // Android's old FileReader and explicit UTF-8 decoder replace malformed bytes alike.
        parity(file, new byte[]{'{','"','x','"',':','"',(byte)0xc3,'(','"','}'});
    }

    static void encrypted(File file) throws Exception {
        String json = "{\r\n\"exteraconfig\":{\"name\":\"Тема 😀\",\"flag\":true},\"x\":\"\\u0000\"}";
        String encoded = InvisibleEncryptor.encode(json);
        require(InvisibleEncryptor.isEncrypted(encoded), "writer output recognized");
        require(legacyDecode(encoded).equals(json), "writer format unchanged");
        StringBuilder lines = new StringBuilder();
        for (int i = 0; i < encoded.length(); i++) {
            lines.append(encoded.charAt(i));
            if (i % 7 == 0) lines.append("\r\n");
        }
        parity(file, utf8(lines.toString()));
    }

    static void codec() {
        for (String token : new String[]{"", PREFIX, SEP, PREFIX + SEP, PREFIX + SEP + SEP,
                PREFIX + ALPHABET.charAt(5) + SEP, PREFIX + SEP + ALPHABET.charAt(5),
                PREFIX + ALPHABET.charAt(4) + SEP + SEP + ALPHABET.charAt(7),
                PREFIX + " \t" + SEP + ALPHABET.charAt(0),
                PREFIX + ALPHABET.repeat(30), PREFIX + " ".repeat(600),
                PREFIX + String.valueOf(ALPHABET.charAt(0)).repeat(600)}) {
            require(legacyDecode(token).equals(InvisibleEncryptor.decode(token)), "token/empty/overflow legacy parity");
        }
        Random random = new Random(135);
        String alphabet = ALPHABET + SEP + " \t";
        for (int n = 0; n < 2000; n++) {
            StringBuilder sample = new StringBuilder(n % 2 == 0 ? PREFIX : "");
            int length = random.nextInt(90);
            for (int i = 0; i < length; i++) sample.append(alphabet.charAt(random.nextInt(alphabet.length())));
            require(legacyDecode(sample.toString()).equals(InvisibleEncryptor.decode(sample.toString())),
                    "deterministic codec compatibility " + n);
        }
    }

    static void encryptedLarge() throws Exception {
        // A valid repeated ASCII field, encoded using the production writer on
        // small fragments. Raw provider length just below the legacy cap.
        byte[] prefix = utf8(InvisibleEncryptor.encode("{\"x\":\"") + SEP);
        byte[] token = utf8(InvisibleEncryptor.encode("x").substring(PREFIX.length()) + SEP);
        byte[] suffix = utf8(InvisibleEncryptor.encode("\"}").substring(PREFIX.length()));
        long count = (CAP - prefix.length - suffix.length) / token.length;
        Bytes data = new Bytes(prefix, token, count, suffix, 8192);
        JsonObject parsed = uri(data);
        require(parsed.get("x").getAsString().length() == count, "large encoded backup full decode");
        require(data.pos == data.total && data.eof > 0 && data.total <= CAP, "complete raw read");
    }

    static void exactCap() throws Exception {
        Bytes bytes = new Bytes(utf8("{}"), new byte[]{' '}, CAP - 2, new byte[0], 8192);
        require(uri(bytes).size() == 0, "exact raw cap accepted");
        require(bytes.pos == CAP && bytes.eof > 0, "exact cap requires EOF");
    }

    static void oversized() throws Exception {
        for (byte padding : new byte[]{' ', '\n'}) {
            Bytes bytes = new Bytes(utf8("{}"), new byte[]{padding}, (long) CAP * 2, new byte[0], 8192);
            Provider resolver = new Provider(bytes);
            try {
                EtgBackup.readBackupForImport(resolver, URI);
                throw new AssertionError("actual raw cap exceeded");
            } catch (IOException expected) {
                require("Settings backup too large".equals(expected.getMessage()), "sanitized limit failure");
            }
            require(bytes.pos == CAP + 1L && bytes.closes == 1 && resolver.opens == 1,
                    "reject at first raw byte over cap, including discarded newlines");
        }
    }

    static void lyingFile(File file) throws Exception {
        byte[] spaces = new byte[8192];
        Arrays.fill(spaces, (byte) ' ');
        try (OutputStream out = new FileOutputStream(file)) {
            out.write(utf8("{}"));
            for (int i = 0; i < CAP / spaces.length; i++) out.write(spaces);
        }
        File lying = new File(file.getPath()) { @Override public long length() { return 1; } };
        require(EtgBackup.readBackup(lying) == null, "legacy API rejects actual bytes despite lying length");
        try {
            EtgBackup.readBackupForImport(lying);
            throw new AssertionError("typed File must reject lying length");
        } catch (IOException expected) { require("Settings backup too large".equals(expected.getMessage()), "sanitized size"); }
        require(EtgBackup.readBackup(file) == null, "known oversize rejected");
        try (RandomAccessFile raf = new RandomAccessFile(file, "rw")) { raf.setLength(CAP); }
        require(EtgBackup.readBackup(file).size() == 0, "exact file cap valid");
    }

    static void invalid(File file) throws Exception {
        for (String input : new String[]{"", " \r\n", "[]", "123", "null"}) {
            byte[] bytes = utf8(input);
            require(uri(new Bytes(bytes, 3)) == null, "empty/non-object null");
            Files.write(file.toPath(), bytes);
            require(EtgBackup.readBackup(file) == null, "legacy null");
        }
        Bytes bytes = new Bytes(utf8("{\"x\":"), 3);
        Provider resolver = new Provider(bytes);
        try { EtgBackup.readBackupForImport(resolver, URI); throw new AssertionError("parse must fail"); }
        catch (JsonParseException expected) {}
        require(bytes.closes == 1 && resolver.opens == 1, "parse failure stream closed");
        Files.write(file.toPath(), utf8("{\"x\":"));
        require(EtgBackup.readBackup(file) == null, "legacy invalid parse returns null without logs");
    }

    static void unavailable() throws Exception {
        Provider empty = new Provider(null);
        try { EtgBackup.readBackupForImport(empty, URI); throw new AssertionError("null stream"); }
        catch (IOException expected) { require("Invalid settings backup".equals(expected.getMessage()), "generic invalid"); }
        require(empty.opens == 1, "null stream opened once");
        Provider denied = new Provider(null);
        denied.deny = true;
        try { EtgBackup.readBackupForImport(denied, URI); throw new AssertionError("denial"); }
        catch (SecurityException expected) {}
        Provider missing = new Provider(null);
        missing.missing = true;
        try { EtgBackup.readBackupForImport(missing, URI); throw new AssertionError("missing"); }
        catch (FileNotFoundException expected) {}
        try { EtgBackup.readBackupForImport(null, URI); throw new AssertionError("null resolver"); }
        catch (IOException expected) {}
        try { EtgBackup.readBackupForImport(empty, null); throw new AssertionError("null URI"); }
        catch (IOException expected) {}
        require(empty.opens == 1, "null URI never opens");
    }

    static void failures() throws Exception {
        Bytes read = new Bytes(utf8("{}"), 1);
        read.readFailure = true;
        read.closeFailure = true;
        try { EtgBackup.readBackupForImport(new Provider(read), URI); throw new AssertionError("read failure"); }
        catch (IOException expected) {
            require("synthetic read failure".equals(expected.getMessage()), "primary failure retained");
            require(expected.getSuppressed().length == 1, "close failure suppressed");
        }
        require(read.closes == 1, "physical close once on read failure");
        Bytes close = new Bytes(utf8("{}"), 2);
        close.closeFailure = true;
        try { EtgBackup.readBackupForImport(new Provider(close), URI); throw new AssertionError("close failure"); }
        catch (IOException expected) { require("synthetic close failure".equals(expected.getMessage()), "close failure retained"); }
        require(close.closes == 1, "physical close once on close failure");
    }

    public static void main(String[] args) throws Exception {
        File file = new File(args[1], "synthetic.extera");
        switch (args[0]) {
            case "plain": plain(file); break;
            case "encrypted": encrypted(file); break;
            case "codec": codec(); break;
            case "encrypted-large": encryptedLarge(); break;
            case "cap-exact": exactCap(); break;
            case "cap-over": oversized(); break;
            case "lying-file": lyingFile(file); break;
            case "invalid": invalid(file); break;
            case "unavailable": unavailable(); break;
            case "failures": failures(); break;
            default: throw new AssertionError(args[0]);
        }
        Files.deleteIfExists(file.toPath());
    }
}
