import java.util.*;
import java.util.regex.*;

public class ReleaseVersionTest {
    // PRODUCTION_VERSION

    static void expect(int[] expected,String... sources) {
        int[] actual=version(sources);
        if(!Arrays.equals(expected,actual))throw new AssertionError(Arrays.toString(sources)+": "+Arrays.toString(actual));
    }
    static void expectOrder(int expected, String left, String right) {
        VersionInfo a = parseVersion(left);
        VersionInfo b = parseVersion(right);
        if (a == null || b == null) throw new AssertionError("unparsed beta version");
        int actual = Integer.compare(compareVersionInfo(a, b), 0);
        if (actual != expected) throw new AssertionError(left + " vs " + right + ": expected " + expected + ", got " + actual);
    }
    static void expectUpdateOrder(int expected, String left, Long leftCode,
                                  String right, Long rightCode, boolean beta) {
        int actual = Integer.compare(compareUpdateVersion(parseVersion(left), leftCode,
                parseVersion(right), rightCode, beta), 0);
        if (actual != expected) throw new AssertionError(left + " (" + leftCode + ") vs "
                + right + " (" + rightCode + "), beta=" + beta + ": " + actual);
    }

    public static void main(String[] args) {
        expect(new int[]{1,7,4},"v1.7.4");
        expect(new int[]{1,7,4},"materialless-1.7.4-x86_64.apk");
        expect(null,(String)null,"ci-123abcd");
        expect(new int[]{1,7,5},"9999999999999999999.1.2","release-1.7.5.apk");
        expect(new int[]{1,7,5},"9999999999999999999.1.2 then 1.7.5");
        expect(null,"1.7.4.2");
        expectOrder(-1, "1.9.0-beta.1", "1.9.0");
        expectOrder(1, "1.9.1-beta.1", "1.9.0");
        expectOrder(1, "1.9.1-beta.2", "1.9.1-beta.1");
        expectOrder(-1, "1.9.1-beta.2", "1.9.1");
        expectOrder(1, "v1.9.1", "1.9.1-beta.2");
        expectUpdateOrder(1, "1.9.2-beta.3", 1348L, "1.9.2-v2", 1347L, true);
        expectUpdateOrder(-1, "1.9.2-beta.3", 1348L, "1.9.2-v2", 1347L, false);
        expectUpdateOrder(-1, "1.9.2-beta.2", 1347L, "1.9.2-v2", 1347L, true);
        expectUpdateOrder(-1, "1.9.2-beta.2", null, "1.9.2-v2", 1347L, true);
        expectUpdateOrder(-1, "1.9.2-beta.3", 1348L, "v1.9.3", 1347L, true);
        expectUpdateOrder(1, "1.9.2-beta.3", 1348L, "1.9.2-beta.2", 1347L, true);
        expectUpdateOrder(1, "v1.9.2", 1349L, "1.9.2-beta.3", 1348L, true);
        expectUpdateOrder(-1, "1.9.2-v2", 1347L, "1.9.2-beta.3", 1348L, true);
        if (!isBetaVersion("1.9.1-beta.1") || isBetaVersion("1.9.1")) throw new AssertionError("beta detection");
        System.out.println("Release version parsing: all checks passed");
    }
}
