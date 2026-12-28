"""The solid Material picker must not register an unused live blur drawable."""
import subprocess
from pathlib import Path

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/org/telegram/ui/Components"


def test_share_picker_solid_surface_does_not_allocate_hidden_blur(tmp_path):
    source = (JAVA / "ShareAlert.java").read_text()
    branch = java_block(source, "if (pickerBottomLayout != null) {", "captionContainerBg = iBlur3FactoryLiquidGlass.create(")
    branch = branch.replace("app.exteraless.features.", "")
    code = r'''
class ShareAlert {
 static class BuiltInFeatures { static boolean redesign; static boolean redesignsEnabled(){return redesign;} }
 static class Theme { static int key_dialogBackground=1; static Solid createRoundRectDrawable(int radius,int color){return new Solid(radius,color);} }
 record Solid(int radius,int color) {}
 static class BlurredBackgroundDrawable { int pad,radius; void setPadding(int p){pad=p;}void setRadius(int r){radius=r;} }
 static class BlurredBackgroundProviderImpl { static int calls; static Object inputFieldShareAlert(Object provider){calls++;return provider;} }
 static class Picker { Object bg; int pad, padV; void setBackground(Object b){bg=b;}void setBackgroundColor(int color){bg=color;}void setPadding(int l,int t,int r,int b){if(l!=r||t!=b)throw new AssertionError();pad=l;padV=t;} }
 static class Factory { int registrations; BlurredBackgroundDrawable create(Picker v,Object provider){registrations++;return new BlurredBackgroundDrawable();} }
 boolean materialShareLink; final Object resourcesProvider = new Object();final Factory iBlur3FactoryLiquidGlass = new Factory(); Picker pickerBottomLayout = new Picker();
 int getThemedColor(int key){return 0x85e2a2b3;}
 static int dp(int d){return d*2;}
 void build(){ // BRANCH
 }
 public static void main(String[] args) {
   ShareAlert a=new ShareAlert();BuiltInFeatures.redesign=true;a.build();
   if(!(a.pickerBottomLayout.bg instanceof Solid s)||s.radius()!=44||s.color()!=0xffe2a2b3||a.pickerBottomLayout.pad!=18)throw new AssertionError("user solid surface/padding changed");
   if(a.iBlur3FactoryLiquidGlass.registrations!=0||BlurredBackgroundProviderImpl.calls!=0)throw new AssertionError("solid surface registered hidden blur");
   BuiltInFeatures.redesign=false;a.build();
   if(!(a.pickerBottomLayout.bg instanceof BlurredBackgroundDrawable d)||d.pad!=18||d.radius!=44||a.pickerBottomLayout.pad!=18)throw new AssertionError("classic glass surface changed");
   if(a.iBlur3FactoryLiquidGlass.registrations!=1||BlurredBackgroundProviderImpl.calls!=1)throw new AssertionError("classic exactly one blur");
   a.materialShareLink=true;BuiltInFeatures.redesign=true;a.build();
   if(!(a.pickerBottomLayout.bg instanceof Integer color)||color!=0xffe2a2b3||a.pickerBottomLayout.pad!=32||a.pickerBottomLayout.padV!=12)throw new AssertionError("edge-to-edge solid footer / safe inner margins changed");
   if(a.iBlur3FactoryLiquidGlass.registrations!=1||BlurredBackgroundProviderImpl.calls!=1)throw new AssertionError("Material footer registers hidden blur");
   a.pickerBottomLayout=null;a.build();if(a.iBlur3FactoryLiquidGlass.registrations!=1)throw new AssertionError("absent picker cannot allocate blur");
 }
}
'''
    p = tmp_path / "ShareAlert.java"
    p.write_text(code.replace("// BRANCH", branch))
    subprocess.run(["javac", str(p)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "ShareAlert"], check=True)
