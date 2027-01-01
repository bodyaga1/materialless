"""Exercise the data handlers with independently completed rate and weather requests."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/pillstack/pills'


@pytest.fixture(scope='module')
def requests(tmp_path_factory):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    out = tmp_path_factory.mktemp('pill-requests')
    rate = (ROOT / 'RatePill.java').read_text('utf8')
    weather = (ROOT / 'WeatherPill.java').read_text('utf8')
    settings = (ROOT / 'weather/WeatherSettingsActivity.java').read_text('utf8')
    harness = '''
import java.math.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
class Utilities { interface Callback<T> { void run(T value); } }
class View { void setVisibility(int i){} void setImageResource(int n){} void setText(String value,boolean animated){} }
class TextUtils { static boolean equals(String a,String b){ return Objects.equals(a,b); } }
class PillStackConfig {
    static double latitude=15;
    static boolean current;
    static boolean useCurrentLocation(){return current;}
    static boolean hasCustomWeatherLocation(){return true;}
    static double customWeatherLatitude(){return latitude;}
    static double customWeatherLongitude(){return 6;}
}
class WeatherSettingsActivity {
    static boolean granted=true;
    static boolean isLocationPermissionGranted(){return granted;}
    static boolean isLocationEnabled(){return true;}
    int pillsRow=1,currentLocationRow=2,customLocationRow=3,mapPreviewRow=4,addressRow=5,permissionRow=6;
    boolean opened,previousPillStack,finished,presented;
    boolean hasPreviousPillStack(){return previousPillStack;}
    void finishFragment(){finished=true;}
    void applyLocationMode(boolean current){PillStackConfig.current=current;}
    void presentFragment(Object f){presented=true;} void requestLocationPermission(){} void openSystemLocationSettings(){}
    void openMapPicker(){opened=true;}
    // CLICK
}
class PillStackSettingsActivity {}
class R { static class string { static int PillStackWeatherPermissionGrant=1,PillStackWeatherServicesEnable=2; } }
class Weather {
    static class State {double lat,lng=6;State(double n){lat=n;}}
    static List<Utilities.Callback<State>> requests=new ArrayList<>();
    static void fetch(boolean b,Utilities.Callback<State> callback){requests.add(callback);}
    static Runnable fetch(double x,double y,Utilities.Callback<State> callback){requests.add(callback);return ()->{};}
    static State getCached(){return null;}
}
class RateInstances {
    static class Instance {String from="USD",to="EUR";}
    static Instance pair=new Instance();
    static Instance get(int id){return pair;}
    static String defaultBase(){return "USD";}
    static int getBaseIcon(String key){return 1;}
}
class ExchangeRates { static String resolveTargetCurrency(String value){return value;} }
class PillCurrencies { static final String AUTO="AUTO"; }
class Base {
    boolean attached=true;
    int visibility=VISIBLE;int getVisibility(){return visibility;}
    boolean isAttachedToWindow(){return attached;}
    void onDetachedFromWindow(){attached=false;}
    boolean isRefreshDue(){return false;}
    final View iconView=new View(),textView=new View();
    String result="empty";
    static final int VISIBLE=0,GONE=8;
    void animateSizeChange(){} void startLoading(){} void stopLoading(){} void markDataUpdated(){}
    void setErrorState(boolean animated){result="error";}
    void setLocationState(int textResId,boolean animated){result="permission";}
    void setData(String value,boolean animated){result=value;}
    void setData(Weather.State value,boolean animated){result="lat="+value.lat;}
}
class PillStackEvents { static void removeListener(Object item){} }
class Rates extends Base {
    final int instanceId=100;
    List<Utilities.Callback<BigDecimal>> requests=new ArrayList<>();
    void fetchRate(String target,boolean force,Utilities.Callback<BigDecimal> cb){requests.add(cb);}
    String formatPrice(BigDecimal n,String c){return n+" "+c;}
    // RATES
}
class Forecast extends Base {
    // FORECAST
}
public class Results {
    public static void main(String[] args){
        Rates a=new Rates(); Forecast b=new Forecast();
        switch(args[0]){
            case "fallback" -> {
                a.onUpdateData(false); a.requests.get(0).run(BigDecimal.TEN);
                RateInstances.pair.to="RUB";
                Rates other=new Rates(); other.onUpdateData(true); other.requests.get(0).run(null);
                assert "error".equals(other.result):"foreign fallback: "+other.result;
            }
            case "pair" -> {
                a.onUpdateData(false); RateInstances.pair.to="GBP";a.onUpdateData(true);
                assert a.requests.size()==2:"new target blocked";
                a.requests.get(1).run(BigDecimal.ONE); a.requests.get(0).run(BigDecimal.TEN);
                assert "1 GBP".equals(a.result):a.result;
            }
            case "detach" -> {
                a.onUpdateData(false); a.onDetachedFromWindow();a.requests.get(0).run(BigDecimal.ONE);
                assert a.result.equals("empty"):"detached price updated";
            }
            case "location" -> {
                b.onUpdateData(false);PillStackConfig.latitude=32;b.onUpdateData(true);
                assert Weather.requests.size()==2:"new location blocked";
                Weather.requests.get(1).run(new Weather.State(32));Weather.requests.get(0).run(new Weather.State(15));
                assert b.result.equals("lat=32.0"):b.result;
            }
            case "permission" -> {
                b.onUpdateData(false);PillStackConfig.current=true;WeatherSettingsActivity.granted=false;
                b.onUpdateData(true);Weather.requests.get(0).run(new Weather.State(15));
                assert b.result.equals("permission"):"old response replaced permission state";
            }
            case "cancel" -> {
                PillStackConfig.current=true;var screen=new WeatherSettingsActivity();
                screen.onItemClick(null,3,0,0);
                assert screen.opened && PillStackConfig.current:"changed location before picker confirmation";
            }
            case "hidden" -> { a.visibility=Base.GONE;a.onUpdateData(true);assert a.requests.isEmpty(); }
            case "back" -> { var screen=new WeatherSettingsActivity();screen.previousPillStack=true;screen.onItemClick(null,1,0,0);assert screen.finished&&!screen.presented; }
            case "same" -> {
                b.onUpdateData(false);b.onUpdateData(false);a.onUpdateData(false);a.onUpdateData(false);
                assert Weather.requests.size()==1 && a.requests.size()==1;
                Weather.requests.get(0).run(new Weather.State(15));a.requests.get(0).run(BigDecimal.ONE);
                assert b.result.equals("lat=15.0") && a.result.equals("1 EUR");
            }
        }
    }
}
'''
    rate_code = rate[rate.index('    private static final class RateCache'):rate.index('    private final int instanceId;')]
    rate_code += rate[rate.index('    private boolean requestInFlight;'):rate.index('    public RatePill(')]
    rate_code += rate[rate.index('    private RateInstances.Instance instance()'):rate.index('    public void setTargetSelection(')]
    rate_code += java_block(rate, 'protected void onDetachedFromWindow()')
    rate_code += java_block(rate, 'public void onUpdateData(')
    weather_code = weather[weather.index('    private boolean requestInFlight;'):weather.index('    public WeatherPill(')]
    weather_code += java_block(weather, 'protected void onDetachedFromWindow()')
    weather_code += weather[weather.index('    private static boolean usesDeviceLocation()'):weather.index('    public void setData(')]
    target = out / 'Results.java'
    target.write_text(harness.replace('// RATES', rate_code).replace('// FORECAST', weather_code.replace('@Override', ''))
                      .replace('// CLICK', java_block(settings, 'protected void onItemClick(')), 'utf8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', out, target], check=True)
    return out


@pytest.mark.parametrize('scenario', ['fallback', 'pair', 'detach', 'location', 'permission', 'cancel', 'same', 'hidden', 'back'])
def test_pill_result(requests, scenario):
    subprocess.run(['java', '-ea', '-cp', requests, 'Results', scenario], check=True)
