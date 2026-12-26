"""Exercise the actual local reader with a controlled streaming parser seam."""
import re
import shutil
import subprocess
from pathlib import Path

import pytest

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
READER = JAVA / "tw/nekomimi/nekogram/helpers/LocalSettingsBackupReader.java"
GSON = JAVA / "tw/nekomimi/nekogram/utils/GsonUtil.kt"

PARSER = r"""
package tw.nekomimi.nekogram.utils;

import java.io.*;
import com.google.gson.JsonObject;

public class GsonUtil {
    public static Reader seen;
    public static int calls, count, hash;
    public static boolean returnNull, fail;
    public static JsonObject readJsonObject(Reader reader) {
        seen=reader;calls++;
        if(fail)throw new IllegalArgumentException("synthetic parser failure");
        if(returnNull)return null;
        try {
            char[] chars=new char[4096];
            int n;
            count=0;hash=0;
            while((n=reader.read(chars))!=-1) {
                for(int i=0;i<n;i++)hash=31*hash+chars[i];
                count+=n;
            }
        } catch(IOException error) {
            throw new UncheckedIOException(error);
        }
        return new JsonObject(count,hash);
    }
    public static JsonObject toJsonObject(String value) {
        throw new AssertionError("Reader must not materialize a full input String");
    }
}
"""

OBJECT = r"""
package com.google.gson;
public final class JsonObject {
    public final int count, hash;
    public JsonObject(int count,int hash){this.count=count;this.hash=hash;}
}
"""

RESOLVER = r"""
package android.content;
import android.net.Uri;
import android.database.Cursor;
import java.io.*;
public abstract class ContentResolver {
    public abstract InputStream openInputStream(Uri uri) throws FileNotFoundException;
    public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order) {
        throw new UnsupportedOperationException();
    }
}
"""

URI = r"""
package android.net;
public final class Uri {
    public final String value;
    private final String scheme,path;
    public Uri(String value){
        this.value=value;
        java.net.URI parsed=java.net.URI.create(value);
        this.scheme=parsed.getScheme();this.path=parsed.getPath();
    }
    public Uri(String value,String scheme,String path){this.value=value;this.scheme=scheme;this.path=path;}
    public String getScheme(){return scheme;}
    public String getPath(){return path;}
}
"""

CURSOR = r"""
package android.database;
public interface Cursor extends AutoCloseable {
    boolean moveToFirst();
    int getColumnIndex(String name);
    String getString(int column);
    void close();
}
"""

OPENABLE_COLUMNS = r"""
package android.provider;
public interface OpenableColumns { String DISPLAY_NAME="_display_name"; }
"""

HARNESS = r"""
package tw.nekomimi.nekogram.helpers;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import android.content.ContentResolver;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;
import tw.nekomimi.nekogram.utils.GsonUtil;

public class LocalReaderFixture {
    static void assertClosed() throws Exception {
        try {
            GsonUtil.seen.read();
            throw new AssertionError("Input reader was not closed");
        } catch(IOException expected) {}
    }
    static void valid(File file) throws Exception {
        String input="\ufeff{\"themeconfig\":{\"name\":\"Тема 😀\"},\r\n\"mainconfig\":{\"fontSize\":15}}";
        Files.writeString(file.toPath(),input,StandardCharsets.UTF_8);
        var actual=LocalSettingsBackupReader.read(file);
        assert GsonUtil.calls==1 && actual.count==input.length() && actual.hash==input.hashCode();
        assertClosed();
    }
    static void parserFailure(File file) throws Exception {
        Files.writeString(file.toPath(),"{}",StandardCharsets.UTF_8);
        GsonUtil.fail=true;
        try {
            LocalSettingsBackupReader.read(file);
            throw new AssertionError("Parser exception was swallowed");
        } catch(IllegalArgumentException expected) {}
        assert GsonUtil.calls==1;
        assertClosed();
    }
    static void nullResult(File file) throws Exception {
        Files.writeString(file.toPath(),"null",StandardCharsets.UTF_8);
        GsonUtil.returnNull=true;
        try {
            LocalSettingsBackupReader.read(file);
            throw new AssertionError("Null parsed backup must be rejected");
        } catch(IOException expected) {
            assert "Invalid settings backup".equals(expected.getMessage());
        }
        assert GsonUtil.calls==1;
        assertClosed();
    }
    static void missing(File file) throws Exception {
        assert !file.exists();
        try {
            LocalSettingsBackupReader.read(file);
            throw new AssertionError("Missing backup accepted");
        } catch(IOException expected) {}
        try {
            LocalSettingsBackupReader.read(null);
            throw new AssertionError("Null file accepted");
        } catch(IOException expected) {}
        assert GsonUtil.calls==0;
    }
    static void large(File file) throws Exception {
        // A safe synthetic settings-like file larger than the cloud JSON limit.
        // The streaming seam computes a digest/count, not a whole input String.
        String prefix="{\"themeconfig\":{\"name\":\"";
        String suffix="\"}}";
        int size=33*1024*1024;
        byte[] chunk=new byte[8192];
        java.util.Arrays.fill(chunk,(byte)'a');
        try(OutputStream out=new FileOutputStream(file)){
            out.write(prefix.getBytes(StandardCharsets.UTF_8));
            for(int i=0;i<size/chunk.length;i++)out.write(chunk);
            out.write(suffix.getBytes(StandardCharsets.UTF_8));
        }
        var actual=LocalSettingsBackupReader.read(file);
        assert GsonUtil.calls==1 && actual.count==prefix.length()+size+suffix.length();
        assertClosed();
    }

    static final class CountingInput extends InputStream {
        final ByteArrayInputStream bytes;
        int reads, closes;
        boolean readFailure, closeFailure;
        CountingInput(String text){bytes=new ByteArrayInputStream(text.getBytes(StandardCharsets.UTF_8));}
        @Override public int read() throws IOException {
            reads++;
            if(readFailure)throw new IOException("synthetic read failure");
            return bytes.read();
        }
        @Override public int read(byte[] b,int off,int len) throws IOException {
            reads++;
            if(readFailure)throw new IOException("synthetic read failure");
            return bytes.read(b,off,len);
        }
        @Override public void close() throws IOException {
            closes++;
            if(closeFailure)throw new IOException("synthetic close failure");
        }
    }
    static final class Provider extends ContentResolver {
        final Uri selected=new Uri("content://fixture/selected");
        int opens;
        InputStream input;
        boolean denied, missing;
        Provider(InputStream input){this.input=input;}
        @Override public InputStream openInputStream(Uri uri)throws FileNotFoundException{
            assert uri==selected : "Cannot replace user-selected URI";
            opens++;
            if(denied)throw new SecurityException("synthetic provider denied");
            if(missing)throw new FileNotFoundException("synthetic provider missing");
            return input;
        }
    }
    static void providerValid() throws Exception {
        String text="\ufeff{\"themeconfig\":{\"name\":\"Тема 😀\"}}";
        CountingInput input=new CountingInput(text);
        Provider provider=new Provider(input);
        var actual=LocalSettingsBackupReader.read(provider,provider.selected);
        assert provider.opens==1 && input.reads>0 && input.closes==1;
        assert actual.count==text.length() && actual.hash==text.hashCode();
        assertClosed();
    }
    static void providerNull() throws Exception {
        Provider provider=new Provider(null);
        try {
            LocalSettingsBackupReader.read(provider,provider.selected);
            throw new AssertionError("Null provider stream accepted");
        } catch(IOException expected) {
            assert "Invalid settings backup".equals(expected.getMessage());
        }
        assert provider.opens==1 && GsonUtil.calls==0;
        try {
            LocalSettingsBackupReader.read(provider,null);
            throw new AssertionError("Null URI accepted");
        } catch(IOException expected) {}
        try {
            LocalSettingsBackupReader.read(null,provider.selected);
            throw new AssertionError("Null resolver accepted");
        } catch(IOException expected) {}
        assert provider.opens==1 && GsonUtil.calls==0;
    }
    static void providerOpenFailure(boolean denied) throws Exception {
        CountingInput input=new CountingInput("{}");
        Provider provider=new Provider(input);
        provider.denied=denied;provider.missing=!denied;
        try {
            LocalSettingsBackupReader.read(provider,provider.selected);
            throw new AssertionError("Unavailable provider accepted");
        } catch(SecurityException expected) {assert denied;}
          catch(FileNotFoundException expected) {assert !denied;}
        assert provider.opens==1 && GsonUtil.calls==0 && input.closes==0 : "Never own a stream absent successful open";
    }
    static void providerParseFailure(boolean nullObject, boolean closeFailure) throws Exception {
        CountingInput input=new CountingInput("{}");
        Provider provider=new Provider(input);
        GsonUtil.returnNull=nullObject;GsonUtil.fail=!nullObject;input.closeFailure=closeFailure;
        try {
            LocalSettingsBackupReader.read(provider,provider.selected);
            throw new AssertionError("Parser failure accepted");
        } catch(IllegalArgumentException expected) {
            assert !nullObject;
            if(closeFailure)assert expected.getSuppressed().length==1 &&
                    "synthetic close failure".equals(expected.getSuppressed()[0].getMessage());
        } catch(IOException expected) {
            assert nullObject && "Invalid settings backup".equals(expected.getMessage());
        }
        assert provider.opens==1 && GsonUtil.calls==1 && input.closes==1;
        assertClosed();
    }
    static void providerReadFailure() throws Exception {
        CountingInput input=new CountingInput("{}");
        Provider provider=new Provider(input);
        input.readFailure=true;
        try {
            LocalSettingsBackupReader.read(provider,provider.selected);
            throw new AssertionError("Read failure accepted");
        } catch(UncheckedIOException expected) {}
        assert provider.opens==1 && GsonUtil.calls==1 && input.closes==1;
        assertClosed();
    }
    static void providerCloseFailure() throws Exception {
        CountingInput input=new CountingInput("{}");
        Provider provider=new Provider(input);
        input.closeFailure=true;
        try {
            LocalSettingsBackupReader.read(provider,provider.selected);
            throw new AssertionError("Close failure swallowed");
        } catch(IOException expected) {
            assert "synthetic close failure".equals(expected.getMessage());
        }
        assert provider.opens==1 && GsonUtil.calls==1 && input.closes==1;
        assertClosed();
    }
    static void providerLarge() throws Exception {
        // Stream a synthetic JSON token beyond the cloud byte limit; no cache
        // file or full input buffer is needed in this controlled parser seam.
        final byte[] prefix="{\"themeconfig\":{\"name\":\"".getBytes(StandardCharsets.UTF_8);
        final byte[] suffix="\"}}".getBytes(StandardCharsets.UTF_8);
        final int content=33*1024*1024;
        final int size=prefix.length+content+suffix.length;
        final int[] closes={0};
        InputStream input=new InputStream(){
            int position;
            @Override public int read(){
                if(position>=size)return -1;
                int next=position++;
                if(next<prefix.length)return prefix[next]&255;
                if(next<prefix.length+content)return 'a';
                return suffix[next-prefix.length-content]&255;
            }
            @Override public void close(){closes[0]++;}
        };
        Provider provider=new Provider(input);
        var result=LocalSettingsBackupReader.read(provider,provider.selected);
        assert provider.opens==1 && result.count==size && closes[0]==1;
        assertClosed();
    }

    static final class MetadataCursor implements Cursor {
        String name;
        boolean row=true, moveFailure, columnFailure, stringFailure, closeFailure;
        int column=0, closes, reads;
        MetadataCursor(String name){this.name=name;}
        public boolean moveToFirst(){
            if(moveFailure)throw new IllegalStateException("synthetic move failure");
            return row;
        }
        public int getColumnIndex(String key){
            assert OpenableColumns.DISPLAY_NAME.equals(key);
            if(columnFailure)throw new IllegalStateException("synthetic column failure");
            return column;
        }
        public String getString(int index){
            assert index==column && column>=0;
            reads++;
            if(stringFailure)throw new IllegalStateException("synthetic string failure");
            return name;
        }
        public void close(){
            closes++;
            if(closeFailure)throw new IllegalStateException("synthetic close failure");
        }
    }
    static final class MetadataProvider extends ContentResolver {
        final Uri selected;
        final MetadataCursor cursor;
        int queries, opens;
        boolean queryFailure;
        MetadataProvider(String uri,MetadataCursor cursor){this(new Uri(uri),cursor);}
        MetadataProvider(Uri uri,MetadataCursor cursor){this.selected=uri;this.cursor=cursor;}
        @Override public InputStream openInputStream(Uri uri){
            opens++;
            throw new AssertionError("Metadata classification must not open provider bytes");
        }
        @Override public Cursor query(Uri uri,String[] projection,String selection,String[] args,String order){
            assert uri==selected && projection.length==1 && OpenableColumns.DISPLAY_NAME.equals(projection[0]);
            assert selection==null&&args==null&&order==null;
            queries++;
            if(queryFailure)throw new SecurityException("synthetic metadata denial");
            return cursor;
        }
    }
    static void metadataName(){
        MetadataCursor json=new MetadataCursor("BACKUP.JsOn");
        MetadataProvider p=new MetadataProvider("content://fixture/opaque",json);
        assert LocalSettingsBackupReader.isJsonUri(p,p.selected);
        assert p.queries==1&&p.opens==0&&json.closes==1&&json.reads==1;

        MetadataCursor etg=new MetadataCursor("backup.etg");
        MetadataProvider other=new MetadataProvider("content://fixture/looks.json",etg);
        assert !LocalSettingsBackupReader.isJsonUri(other,other.selected):"Display name precedes path";
        assert other.queries==1&&other.opens==0&&etg.closes==1;

        MetadataCursor blank=new MetadataCursor("");
        MetadataProvider empty=new MetadataProvider("content://fixture/looks.json",blank);
        assert !LocalSettingsBackupReader.isJsonUri(empty,empty.selected):"Empty nonnull display name retains legacy routing";
        assert empty.queries==1&&empty.opens==0&&blank.closes==1;
    }
    static void metadataFallback(String mode){
        MetadataCursor cursor="null-cursor".equals(mode)?null:new MetadataCursor(null);
        String path="content://fixture/fallback.JSON";
        MetadataProvider p=new MetadataProvider(path,cursor);
        if("query-failure".equals(mode))p.queryFailure=true;
        if("no-row".equals(mode))cursor.row=false;
        if("no-column".equals(mode))cursor.column=-1;
        if("move-failure".equals(mode))cursor.moveFailure=true;
        if("column-failure".equals(mode))cursor.columnFailure=true;
        if("string-failure".equals(mode))cursor.stringFailure=true;
        assert LocalSettingsBackupReader.isJsonUri(p,p.selected):"Fallback to path: "+mode;
        assert p.queries==1&&p.opens==0;
        if(cursor!=null)assert cursor.closes==(p.queryFailure?0:1):"Cursor closes once";
        if(cursor!=null&&("no-row".equals(mode)||"no-column".equals(mode)))assert cursor.reads==0;
    }
    static void metadataPath(){
        MetadataProvider file=new MetadataProvider("file:///tmp/Synthetic.JSON",null);
        assert LocalSettingsBackupReader.isJsonUri(file,file.selected);
        assert file.queries==0&&file.opens==0:"Non-content scheme never queried";
        MetadataProvider nonJson=new MetadataProvider("file:///tmp/Synthetic.etg",null);
        assert !LocalSettingsBackupReader.isJsonUri(nonJson,nonJson.selected);
        assert nonJson.queries==0&&nonJson.opens==0;
        MetadataProvider noPath=new MetadataProvider(new Uri("synthetic-unknown","content",null),null);
        assert !LocalSettingsBackupReader.isJsonUri(noPath,noPath.selected);
        assert noPath.queries==1&&noPath.opens==0;
        assert !LocalSettingsBackupReader.isJsonUri(file,null);
        assert !LocalSettingsBackupReader.isJsonUri(file,new Uri("relative.json",null,"relative.json"));
        assert file.queries==0&&file.opens==0;
        // A missing metadata resolver still permits the path fallback, never opens bytes.
        assert LocalSettingsBackupReader.isJsonUri(null,new Uri("content://fixture/path.json"));
    }
    static void metadataCloseFailure(){
        MetadataCursor cursor=new MetadataCursor("backup.json");
        cursor.closeFailure=true;
        MetadataProvider provider=new MetadataProvider("content://fixture/opaque",cursor);
        assert LocalSettingsBackupReader.isJsonUri(provider,provider.selected):"A read display name remains usable";
        assert provider.queries==1&&provider.opens==0&&cursor.closes==1;
    }

    public static void main(String[] args) throws Exception {
        File file=new File(args[1],"backup.json");
        switch(args[0]){
            case "valid":valid(file);break;
            case "parser-failure":parserFailure(file);break;
            case "null-result":nullResult(file);break;
            case "missing":missing(file);break;
            case "large":large(file);break;
            case "uri-valid":providerValid();break;
            case "uri-null":providerNull();break;
            case "uri-denied":providerOpenFailure(true);break;
            case "uri-missing":providerOpenFailure(false);break;
            case "uri-parse-failure":providerParseFailure(false,false);break;
            case "uri-parse-and-close-failure":providerParseFailure(false,true);break;
            case "uri-null-result":providerParseFailure(true,false);break;
            case "uri-read-failure":providerReadFailure();break;
            case "uri-close-failure":providerCloseFailure();break;
            case "uri-large":providerLarge();break;
            case "metadata-name":metadataName();break;
            case "metadata-null-cursor":metadataFallback("null-cursor");break;
            case "metadata-null-name":metadataFallback("null-name");break;
            case "metadata-no-row":metadataFallback("no-row");break;
            case "metadata-no-column":metadataFallback("no-column");break;
            case "metadata-query-failure":metadataFallback("query-failure");break;
            case "metadata-move-failure":metadataFallback("move-failure");break;
            case "metadata-column-failure":metadataFallback("column-failure");break;
            case "metadata-string-failure":metadataFallback("string-failure");break;
            case "metadata-path":metadataPath();break;
            case "metadata-close-failure":metadataCloseFailure();break;
            default:throw new AssertionError(args[0]);
        }
    }
}
"""


def test_reader_uses_existing_lenient_gson():
    source = GSON.read_text(encoding="utf-8")
    assert source.count("GsonBuilder()") == 1
    assert ".setStrictness(Strictness.LENIENT)" in source
    assert re.search(r"@JvmStatic\s+fun readJsonObject\(reader: Reader\): JsonObject\?\s*\{\s*"
                     r"return gson\.fromJson\(reader, JsonObject::class\.java\)", source)
    assert "FileLog" not in READER.read_text(encoding="utf-8")


@pytest.fixture(scope="module")
def reader_jvm(tmp_path_factory):
    java, javac = shutil.which("java"), shutil.which("javac")
    if not java or not javac:
        pytest.skip("JDK required")
    root = tmp_path_factory.mktemp("local-reader")
    parser = root / "GsonUtil.java"
    parser.write_text(PARSER, encoding="utf-8")
    obj = root / "JsonObject.java"
    obj.write_text(OBJECT, encoding="utf-8")
    fixture = root / "LocalReaderFixture.java"
    fixture.write_text(HARNESS, encoding="utf-8")
    resolver = root / "ContentResolver.java"
    resolver.write_text(RESOLVER, encoding="utf-8")
    uri = root / "Uri.java"
    uri.write_text(URI, encoding="utf-8")
    cursor = root / "Cursor.java"
    cursor.write_text(CURSOR, encoding="utf-8")
    columns = root / "OpenableColumns.java"
    columns.write_text(OPENABLE_COLUMNS, encoding="utf-8")
    subprocess.run([javac, "-encoding", "UTF-8", "-d", str(root), str(READER), str(parser), str(obj),
                    str(resolver), str(uri), str(cursor), str(columns), str(fixture)], check=True)
    return java, root


@pytest.mark.parametrize("scenario", [
    "valid", "parser-failure", "null-result", "missing", "large",
    "uri-valid", "uri-null", "uri-denied", "uri-missing", "uri-parse-failure",
    "uri-parse-and-close-failure", "uri-null-result", "uri-read-failure", "uri-close-failure", "uri-large",
    "metadata-name", "metadata-null-cursor", "metadata-null-name", "metadata-no-row", "metadata-no-column",
    "metadata-query-failure", "metadata-move-failure", "metadata-column-failure", "metadata-string-failure",
    "metadata-path", "metadata-close-failure",
])
def test_local_reader(reader_jvm, tmp_path, scenario):
    java, root = reader_jvm
    subprocess.run([java, "-ea", "-Xmx96m", "-cp", str(root),
                    "tw.nekomimi.nekogram.helpers.LocalReaderFixture", scenario, str(tmp_path)], check=True, timeout=30)
