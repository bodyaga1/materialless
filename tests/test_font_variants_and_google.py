"""Exercise the actual bounded fvar parser, renderer selection, explicit font import
and Google CSS source parsing. No network calls from the tests."""
from pathlib import Path
import struct
import subprocess
import shutil
import os

import pytest

from test_interface_fonts_compatibility import fonts_classes, FONT


def font_bytes(valid=True):
    # SFNT + one fvar table. Two visible axes, one hidden and one out-of-bounds.
    axes = [(b'wght', 100, 400, 900, 0), (b'wdth', 75, 100, 125, 0), (b'opsz', 8, 14, 54, 1)]
    fvar = struct.pack(">I6H", 0x10000, 16, 2, len(axes), 20, 0, 0)
    for tag, low, default, high, flags in axes:
        fvar += struct.pack(">4siiiHH", tag, low * 65536, default * 65536, high * 65536, flags, 256)
    header = struct.pack(">I4H", 0x10000, 1, 0, 0, 0)
    return header + struct.pack(">4sIII", b'fvar', 0, 28 if valid else 500, len(fvar)) + fvar


def test_variable_axes_and_local_fallback(fonts_classes, tmp_path):
    java, out = fonts_classes
    javac = shutil.which("javac")
    good = tmp_path / "variable.ttf"
    bad = tmp_path / "broken.ttf"
    good.write_bytes(font_bytes())
    bad.write_bytes(font_bytes(False))
    probe = tmp_path / "FontVariationProbe.java"
    probe.write_text('''
package app.exteraless.appearance;
import java.io.*;
import java.util.*;
import android.content.Context;
import android.graphics.Typeface;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.AndroidUtilities;
public class FontVariationProbe {
    static void check(boolean yes) {if(!yes) throw new AssertionError();}
    public static void main(String[] args) throws Exception {
        File good=new File(args[0]), bad=new File(args[1]);
        List<InterfaceFontVariants.Axis> axes=InterfaceFontVariants.axes(good);
        check(axes.size()==2 && "wght".equals(axes.get(0).tag) && axes.get(0).max==900);
        check(InterfaceFontVariants.axes(bad).isEmpty());
        String configured=InterfaceFontVariants.variationSettings(axes, "wght=600;wdth=999;opsz=3;bad=1;", 650,false);
        check(configured.equals("'wght' 850.0, 'wdth' 125.0"));
        check(InterfaceFontVariants.readValues("wght=NaN;wdth=Infinity;a=3").isEmpty());
        File root=new File(args[2]);check(root.mkdir());ApplicationLoader.applicationContext=new Context(root);
        int first=InterfaceFonts.CUSTOM, second=first+1;
        InterfaceFonts.Preview fallback;
        try(InputStream in=new FileInputStream(good)){fallback=InterfaceFonts.prepare(in);}
        check(InterfaceFonts.apply(second,0,fallback));
        InterfaceFonts.Preview primary;
        try(InputStream in=new FileInputStream(good)){primary=InterfaceFonts.prepare(in);}
        primary.name="Google example";
        check(InterfaceFonts.saveVariants(first,primary,Map.of("wght",520f),second));
        check(InterfaceFonts.selected()==second); // preview has not replaced active face
        check(!InterfaceFonts.hasSavedFont(first));
        check(InterfaceFonts.variantSample(first,primary,Map.of(),second)!=null);
        check(InterfaceFonts.apply(first,0,primary));
        check(InterfaceFonts.selected()==first && InterfaceFonts.fallbackFamily(first,null)==second);
        check("Google example".equals(InterfaceFonts.localName(first,null)));
        check(InterfaceFonts.axisValues(first,null).get("wght")==520f);
        check("custom-fallback".equals(InterfaceFonts.resolve(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR).name));
        check(!InterfaceFonts.saveVariants(first,null,Map.of(),first));
        int clears=AndroidUtilities.clears;
        check(InterfaceFonts.delete(second));
        check(AndroidUtilities.clears>clears && InterfaceFonts.fallbackFamily(first,null)==-1);
        InterfaceFonts.Preview replacement;
        try(InputStream in=new FileInputStream(good)){replacement=InterfaceFonts.prepare(in);}
        check(InterfaceFonts.apply(second,0,replacement));
        check(InterfaceFonts.fallbackFamily(first,null)==-1); // a newly reused slot is not silently selected as backup
    }
}
''')
    subprocess.run([javac, "-cp", str(out), "-d", str(tmp_path), str(probe)], check=True)
    subprocess.run([java, "-ea", "-cp", str(out) + os.pathsep + str(tmp_path), "app.exteraless.appearance.FontVariationProbe",
                    str(good), str(bad), str(tmp_path / "prefs")], check=True)


def test_google_sources_explicit_https_and_full_ttf(fonts_classes, tmp_path):
    java, out = fonts_classes
    javac = shutil.which("javac")
    cache = Path(os.environ.get("GRADLE_USER_HOME", Path.home()/".gradle"))
    jars = list(cache.glob("caches/modules-2/files-2.1/org.json/json/*/*/json-*.jar"))
    if not jars:
        pytest.skip("org.json Gradle cache required")
    probe = tmp_path / "GoogleProbe.java"
    probe.write_text('''
package app.exteraless.appearance;
public class GoogleProbe {
    static void check(boolean yes) {if(!yes) throw new AssertionError();}
    public static void main(String[] args) {
        String good="https://fonts.gstatic.com/s/test/v1/face.ttf";
        String css="@font-face { font-family: 'Test'; font-style: normal; font-weight: 400; src: url("+good+") format('truetype'); }";
        check(good.equals(GoogleInterfaceFonts.source(css,"Test",400,false)));
        check(GoogleInterfaceFonts.source(css,"Other",400,false)==null);
        check(GoogleInterfaceFonts.source(css,"Test",400,true)==null);
        check(GoogleInterfaceFonts.source(css,"Test",700,false)==null);
        check(GoogleInterfaceFonts.source(css.replace("truetype","woff2"),"Test",400,false)==null);
        check(GoogleInterfaceFonts.source(css.replace("font-style:","unicode-range: U+0000-00FF; font-style:"),"Test",400,false)==null);
        check(GoogleInterfaceFonts.source(css.replace(good,"https://fonts.gstatic.com.attacker.example/face.ttf"),"Test",400,false)==null);
        check(!GoogleInterfaceFonts.allowed("https://fonts.gstatic.com@attacker.example/file","fonts.gstatic.com"));
        check(!GoogleInterfaceFonts.allowed("http://fonts.gstatic.com/file","fonts.gstatic.com"));
        check(!GoogleInterfaceFonts.allowed("https://fonts.gstatic.com:444/file","fonts.gstatic.com"));
        check(GoogleInterfaceFonts.allowed(good,"fonts.gstatic.com"));
    }
}
''')
    cp = str(out) + os.pathsep + str(jars[0])
    subprocess.run([javac, "-cp", cp, "-d", str(tmp_path), str(FONT.with_name("GoogleInterfaceFonts.java")), str(probe)], check=True)
    subprocess.run([java, "-cp", cp + os.pathsep + str(tmp_path), "app.exteraless.appearance.GoogleProbe"], check=True)


def test_entry_points_use_real_renderer_and_explicit_import():
    root = FONT.parents[1]
    editor = (root / "settings/MaterialFontsActivity.java").read_text()
    font = FONT.read_text()
    assert "googleFonts.setOnClickListener(v -> openGoogleFonts())" in editor
    assert "list.setOnItemClickListener" in editor
    assert "GoogleInterfaceFonts.download(family)" in editor
    assert "result.discard()" in editor
    assert "InterfaceFonts.variantSample" in editor
    assert "preview.options = config;" in font
    assert ".putString(OPTIONS + preview.file.getName(), preview.options)" in font
    assert "Typeface variant = variantFace(family, path, weight, null)" in font
