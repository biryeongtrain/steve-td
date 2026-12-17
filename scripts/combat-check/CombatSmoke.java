package kim.biryeong.semiontd.combat;

import java.lang.foreign.Arena;
import java.nio.file.Path;

import static java.lang.foreign.ValueLayout.JAVA_DOUBLE;
import static java.lang.foreign.ValueLayout.JAVA_LONG;

/** Run from the command line against the distributed mod and its companion library, without Minecraft. */
public final class CombatSmoke {
    private CombatSmoke() {}

    private static void require(boolean ok, String label) {
        if (!ok) throw new IllegalStateException("Combat check failed at " + label);
    }

    public static void main(String[] args) throws Throwable {
        if (args.length != 1) throw new IllegalArgumentException("Expected a library path");
        var library = new CombatLibrary(Path.of(args[0]).toAbsolutePath());
        try (Arena memory = Arena.ofConfined()) {
            var input = memory.allocate(CombatLibrary.INPUT_BYTES, 8);
            var output = memory.allocate(CombatLibrary.OUTPUT_BYTES, 8);
            input.set(JAVA_LONG, 0, CombatRule.HIT.code);
            double[] hit = {0, 90, 20, 0, 0, 0, 100, 100, 0};
            for (int i = 0; i < hit.length; i++) input.setAtIndex(JAVA_DOUBLE, i + 1, hit[i]);
            require(library.evaluate(input, output, 1) == 0 && output.get(JAVA_DOUBLE, 8) == 75
                    && output.get(JAVA_DOUBLE, 24) == 25, "physical damage");

            var targets = memory.allocate(2L * TargetBatch.BYTES, 8);
            targets.set(JAVA_DOUBLE, 32, 9);
            targets.set(JAVA_DOUBLE, TargetBatch.BYTES + 32, 4);
            require(library.select(2, 0, targets, 2) == 1, "nearest target");

            var positions = memory.allocate(40, 8);
            positions.set(JAVA_DOUBLE, 0, 3);
            var path = memory.allocate(48, 8);
            path.set(JAVA_DOUBLE, 24, 12);
            require(library.lane(input, output, 1, positions, path, 2) == 0
                    && positions.get(JAVA_DOUBLE, 24) == 0.25, "lane progress");

            input.set(JAVA_LONG, 0, CombatRule.BLUEPRINT_HIT.code);
            double[] blueprint = {40, 1, 4, .25, .5, 1, .5, .25, 0, .1, 2};
            for (int i = 0; i < blueprint.length; i++) input.setAtIndex(JAVA_DOUBLE, i + 1, blueprint[i]);
            require(library.evaluate(input, output, 1) == 0 && output.get(JAVA_DOUBLE, 0) == 180,
                    "blueprint execute, boss slayer and critical hit");

            input.set(JAVA_LONG, 0, CombatRule.MONSTER_AI.code);
            double[] swing = {1, 4, 2, 1, 9, 0, 0, 1, 1.1, 0, 0};
            for (int i = 0; i < swing.length; i++) input.setAtIndex(JAVA_DOUBLE, i + 1, swing[i]);
            require(library.evaluate(input, output, 1) == 0 && output.get(JAVA_DOUBLE, 0) == 5
                    && output.get(JAVA_DOUBLE, 8) == 9, "monster attack at range");
            input.set(JAVA_LONG, 0, CombatRule.MONSTER_TRAVEL.code);
            double[] turn = {0, 0, 0, 0, 0, 1, 1, 0, .5, .5, .75};
            for (int i = 0; i < turn.length; i++) input.setAtIndex(JAVA_DOUBLE, i + 1, turn[i]);
            require(library.evaluate(input, output, 1) == 0 && output.get(JAVA_DOUBLE, 0) == -.5
                    && output.get(JAVA_DOUBLE, 24) == .375, "monster displacement and drag");

            long handle = library.create();
            require(handle > 0, "match creation");
            try {
                var spawn = memory.allocate(CombatMatch.SPAWN_BYTES, 8);
                var state = memory.allocate(CombatMatch.STATE_BYTES, 8);
                require(library.step(handle, 1, spawn, 0, state, 1) == 0, "first tick");
                require(library.step(handle, 2, spawn, 0, state, 1) == 0, "next tick");
            } finally {
                require(library.close(handle) == 0, "match cleanup");
            }
        }
        System.out.println("Semion TD combat check passed. All seven native functions responded.");
    }
}
