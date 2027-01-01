"""Parse synthetic local timing fixtures through the production Lyrics implementation."""
from pathlib import Path
import shutil
import subprocess
import pytest

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/player'


@pytest.fixture(scope='module')
def compiled(tmp_path_factory):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    output = tmp_path_factory.mktemp('player-local-timing')
    stub = output / 'android/text/TextUtils.java'
    stub.parent.mkdir(parents=True)
    stub.write_text('package android.text; public class TextUtils { public static boolean isEmpty(CharSequence c){return c==null||c.length()==0;} }',encoding='utf-8')
    harness = output / 'LocalTimingProbe.java'
    harness.write_text(r'''
import app.exteraless.player.Lyrics;
public class LocalTimingProbe {
    static void check(boolean yes,String message){if(!yes) throw new AssertionError(message);}
    static Lyrics parse(String text){return Lyrics.parse(text,Lyrics.SOURCE_FILE);}
    public static void main(String[] args){
        final String body="[00:01.050]<00:01.200>Alpha<00:01.500>\n[00:02.500]Beta";
        Lyrics early=parse("[offset:250]\n"+body);
        switch(args[0]){
        case "late-offset": {
            Lyrics late=parse(body+"\n[offset:250]");
            check(late.toText().equals(early.toText()),"offset applies differently depending on metadata location");
            check(late.lines.get(0).time==800 && late.lines.get(1).time==2250,"line timestamps not adjusted");
            Lyrics.Word w=late.lines.get(0).words.get(0);
            check(w.start==950 && w.end==1250,"word timestamps not adjusted");
            break; }
        case "late-negative-offset": {
            Lyrics late=parse(body+"\n[offset:-500]");
            check(late.lines.get(0).time==1550 && late.lines.get(1).time==3000,"negative offset not applied");
            check(late.lines.get(0).words.get(0).start==1700,"negative offset ignored on word");
            break; }
        case "zero-start-word": {
            Lyrics local=parse("[00:00.000]<00:00.000>Alpha<00:00.750>\n[00:02.000]Beta");
            check(local.synced && local.wordSynced,"explicit word at time zero lost its timing");
            Lyrics.Word w=local.lines.get(0).words.get(0);
            check(w.start==0 && w.end==750 && w.from==0 && w.to==5,"zero start span wrong");
            break; }
        case "utf8-bom": {
            Lyrics local=parse("\ufeff[00:00.000]Alpha\r\n[00:02.000]Beta");
            check(local.synced && local.lines.size()==2,"UTF-8 BOM dropped first line");
            check(local.lines.get(0).time==0 && local.lines.get(0).text.equals("Alpha"),"BOM corrupted first line");
            break; }
        case "plain": {
            Lyrics local=parse("[ar:Test]\nAlpha\nBeta");
            check(!local.synced && local.lines.size()==2 && local.lines.get(0).text.equals("Alpha"),"plain local text changed");
            check(early.lines.get(0).time==800 && early.indexAt(0)==-1 && early.indexAt(800)==0,"existing early offset changed");
            break; }
        default: throw new AssertionError();
        }
    }
}
''',encoding='utf-8')
    subprocess.run(['javac','-encoding','UTF-8','-d',str(output),str(stub),str(JAVA/'Lyrics.java'),str(harness)],check=True)
    return output


@pytest.mark.parametrize('scenario', ['late-offset', 'late-negative-offset', 'zero-start-word', 'utf8-bom', 'plain'])
def test_local_timing(compiled, scenario):
    subprocess.run(['java','-cp',str(compiled),'LocalTimingProbe',scenario],check=True)
