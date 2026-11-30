/** Regression checks for the Maven log formats accepted by the report analyzer. */
class SummarizeTest {
    public static void main(String[] args) {
        check("0.000 s", 0);
        check("4.309 s", 4309);
        check("4,309 s", 4309);
        check("59.999 s", 59999);
        check("01:00 min", 60000);
        check("01:01 min", 61000);
        check("59:59 min", 3599000);
        check("01:00 h", 3600000);
        check("23:59 h", 86340000);
        check("1 d 00:00 h", 86400000);
        check("2 d 03:04 h", 183840000);
        reject("01:60 min");
        reject("24:00 h");
        reject("01:60 h");
        reject("1.5");
        reject("1.5 s trailing text");
        reject("-1.0 s");
        reject("not a duration");
    }

    private static void check(String duration, long expected) {
        long actual = Summarize.mavenMilliseconds("[INFO] BUILD SUCCESS\n[INFO] Total time:  " + duration + "\n");
        if (actual != expected) {
            throw new AssertionError(duration + ": expected " + expected + ", got " + actual);
        }
    }

    private static void reject(String duration) {
        try {
            Summarize.mavenMilliseconds("[INFO] Total time:  " + duration + "\n");
        } catch (IllegalArgumentException expected) {
            return;
        }
        throw new AssertionError("Accepted invalid duration: " + duration);
    }
}
