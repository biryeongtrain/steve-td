package kim.biryeong.semiontd.combat;

/** Isolated JVM test. Never inject a deliberate discrepancy into a running server. */
public final class CombatFallback {
    private CombatFallback() {}

    public static void main(String[] args) {
        if (args.length != 1 || !System.getProperty("semion.combat.mode", "").equals("native")) {
            throw new IllegalArgumentException("Expected a native-mode test case");
        }
        boolean required = Boolean.getBoolean("semion.combat.required");
        boolean divergent = args[0].equals("divergent");
        boolean failed = false;
        try {
            CombatRuntime.start();
            if (divergent) {
                if (!CombatRuntime.enabled()) throw new AssertionError("Expected a compatible library");
                double result = CombatRuntime.decide(CombatRule.BLUEPRINT_FOCUS, () -> -1, 50, 2, 0.25);
                if (result != -1) throw new AssertionError("First encounter did not use Java");
                CombatRuntime.finishTick();
            }
        } catch (IllegalStateException error) {
            if (!required) throw error;
            if (divergent && !error.getMessage().contains("BLUEPRINT_FOCUS")) throw error;
            if (!divergent && !error.getMessage().contains("Cannot start required combat engine")) throw error;
            if (args[0].equals("missing") && !(error.getCause() instanceof java.nio.file.NoSuchFileException)) throw error;
            if (args[0].equals("incompatible") && (!(error.getCause() instanceof IllegalStateException cause)
                    || !cause.getMessage().contains("Unsupported Semion combat ABI"))) throw error;
            failed = true;
        } finally {
            if (CombatRuntime.enabled()) {
                CombatRuntime.stop();
                throw new AssertionError("Failed to deactivate the native library");
            }
        }
        if (failed != required) throw new AssertionError("Unexpected failure mode");
        double result = CombatRuntime.decide(CombatRule.BLUEPRINT_FOCUS, () -> 75, 50, 2, 0.25);
        if (result != 75) throw new AssertionError("Java fallback failed");
        System.out.println("OK " + args[0] + " required=" + required);
    }
}
