package ai.omnidot.notes;

/** Host-JVM privacy regression test for the persistent voice diagnostic. */
public final class VoiceDiagnosticsTest {
    private static void equal(String expected, String actual) {
        if (!expected.equals(actual)) throw new AssertionError("Unexpected diagnostic classification");
    }
    public static void main(String[] ignored) {
        String known = "Android could not attach the floating voice controls.";
        equal(known, VoiceDiagnostics.safeMessage(known));
        equal("", VoiceDiagnostics.safeMessage(null));
        equal("", VoiceDiagnostics.safeMessage(""));
        equal("", VoiceDiagnostics.safeMessage("Voice session ended."));
        equal("", VoiceDiagnostics.safeMessage("The device session has ended."));
        String generic = "The voice session encountered a connection or device error.";
        equal(generic, VoiceDiagnostics.safeMessage("Example speech that must stay private"));
        equal(generic, VoiceDiagnostics.safeMessage(known + " untrusted suffix"));
        System.out.println("7 voice diagnostic privacy checks passed");
    }
}
