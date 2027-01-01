import java.util.*;
import android.text.TextUtils;
import app.exteraless.ai.data.ModelInfo;
import app.exteraless.ai.network.Client;
import app.exteraless.ai.network.ModelsCatalog;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.Utilities;
import okhttp3.FakeNetwork;
import okhttp3.Response;

class ModelsCatalogTest {
    static class View {
        static final int VISIBLE = 0, GONE = 8;
        int visibility = GONE, changes;
        String text;
        void setVisibility(int value) { visibility = value; changes++; }
        int getVisibility() { return visibility; }
        void setText(String value) { text = value; }
        void notifyDataSetChanged() { changes++; }
    }
    static class R {static class string {static int OEAiModelsEmpty;} }
    final View progressView = new View(), emptyView = new View(), adapter = new View();
    final ArrayList<String> models = new ArrayList<>(), filtered = new ArrayList<>();
    String query = "", typed = "", customModel, loadError;
    boolean closed, dismissed;
    okhttp3.Call modelsCall;
    String getString(int id) { return "empty"; }
    boolean isDismissed() { return closed; }
    // PICKER
    static final String CATALOG = """
        {"vendor":{"models":{"mini":{"name":"Zebra","reasoning":true},"two":{"name":"Alpha"}}}}
        """;
    static final String MODELS = """
        {"data":[{"id":"mini"},{"id":"two"}]}
        """;
    static void deliver(int call, String data) throws Exception {
        Utilities.globalQueue.drain();
        FakeNetwork.deliver(FakeNetwork.calls.get(call), new Response(200, data));
        AndroidUtilities.drainUI();
    }
    void run(String scenario) throws Exception {
        List<Boolean> results = new ArrayList<>();
        switch (scenario) {
            case "shared", "shared-failure" -> {
                ModelsCatalog.load(results::add);
                ModelsCatalog.load(results::add);
                Utilities.globalQueue.drain();
                assert FakeNetwork.calls.size() == 1 && results.isEmpty() : results;
                boolean ok = scenario.equals("shared");
                if (ok) deliver(0, CATALOG); else FakeNetwork.fail(FakeNetwork.calls.get(0));
                AndroidUtilities.drainUI();
                assert results.equals(List.of(ok, ok)) : results;
            }
            case "retry", "empty" -> {
                ModelsCatalog.load(results::add);
                deliver(0, scenario.equals("empty") ? "{}" : "not JSON");
                assert results.equals(List.of(false)) : results;
                ModelsCatalog.load(results::add);
                deliver(1, CATALOG);
                assert results.equals(List.of(false, true));
            }
            case "locale" -> {
                Locale.setDefault(Locale.forLanguageTag("tr-TR"));
                ModelsCatalog.load(null);
                deliver(0, CATALOG);
                assert ModelsCatalog.supportsReasoning(" MINI ");
                assert ModelsCatalog.supportsReasoning("provider/MINI");
            }
            case "qualified" -> {
                ModelsCatalog.load(null);
                deliver(0, """
                    {"a":{"models":{"m":{"name":"A","reasoning":true}}},"b":{"models":{"m":{"name":"B"}}}}
                    """);
                assert ModelsCatalog.get("a/m").getName().equals("A") && ModelsCatalog.supportsReasoning("a/m");
                assert ModelsCatalog.get("b/m").getName().equals("B") && !ModelsCatalog.supportsReasoning("b/m");
            }
            case "reentrant" -> {
                ModelsCatalog.load(ok -> {results.add(ok); ModelsCatalog.load(results::add);});
                deliver(0, CATALOG);
                assert results.equals(List.of(true, true)) && FakeNetwork.calls.size() == 1;
            }
            case "cache-ui" -> {
                ModelsCatalog.load(null);
                deliver(0, CATALOG);
                Thread bg = new Thread(() -> ModelsCatalog.load(results::add));
                bg.start(); bg.join();
                assert results.isEmpty();
                AndroidUtilities.drainUI();
                assert results.equals(List.of(true));
            }
            default -> {
                progressView.visibility = View.VISIBLE;
                ModelsCatalog.load(results::add);
                Utilities.globalQueue.drain();
                load();
                assert FakeNetwork.calls.size() == 2;
                switch (scenario) {
                    case "catalog-first" -> {
                        deliver(0, CATALOG);
                        assert progressView.visibility == View.VISIBLE && emptyView.visibility == View.GONE;
                        deliver(1, MODELS);
                        assert filtered.equals(List.of("two", "mini")) : filtered;
                    }
                    case "models-first" -> {
                        deliver(1, MODELS);
                        assert filtered.equals(List.of("mini", "two"));
                        deliver(0, CATALOG);
                        assert filtered.equals(List.of("two", "mini")) : filtered;
                    }
                    case "closed" -> {
                        closed = true;
                        deliver(1, MODELS); deliver(0, CATALOG);
                        assert models.isEmpty() && adapter.changes == 0 && progressView.changes == 0;
                    }
                    case "duplicates" -> {
                        deliver(1, """
                            {"data":[{"id":"mini"},{"id":"mini"},{"id":"  "},{"id":" two "},{}]}
                            """);
                        assert filtered.equals(List.of("mini", "two")) : filtered;
                    }
                    case "typed", "manual-after-error" -> {
                        query = "custom"; typed = "CUSTOM";
                        applyFilter();
                        if (scenario.equals("typed")) deliver(1, MODELS);
                        else FakeNetwork.fail(FakeNetwork.calls.get(1));
                        AndroidUtilities.drainUI();
                        deliver(0, CATALOG);
                        assert filtered.equals(List.of("CUSTOM")) && emptyView.visibility == View.GONE;
                    }
                    default -> throw new AssertionError(scenario);
                }
            }
        }
    }
    public static void main(String[] args) throws Exception {new ModelsCatalogTest().run(args[0]);}
}
