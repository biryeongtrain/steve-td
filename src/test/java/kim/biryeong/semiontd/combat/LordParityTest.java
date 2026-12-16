package kim.biryeong.semiontd.combat;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import kim.biryeong.semiontd.config.TowerBalanceConfig;
import kim.biryeong.semiontd.config.TowerBalanceRuntime;
import kim.biryeong.semiontd.tower.demonlord.DemonLordStat;
import kim.biryeong.semiontd.tower.demonlord.DemonLordState;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import static org.junit.jupiter.api.Assertions.*;

@EnabledIfSystemProperty(named = "semion.combat.library", matches = ".+")
final class LordParityTest {
    private record Frame(int tick, int level, double xp, double health, double maximum, double shield, boolean fatal,
                         double attack, double defense, double range, double speed, int points) {}

    @Test
    void damageShieldExpiryHealingAndLevelUpUseTheSameTimeline() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        var old = TowerBalanceRuntime.current();
        try {
            TowerBalanceRuntime.apply(TowerBalanceConfig.defaultConfig());
            var expected = simulate();
            assertTrue(expected.stream().anyMatch(Frame::fatal));
            assertTrue(expected.stream().anyMatch(f -> f.level > 1 && f.shield > 0));
            CombatRuntime.start();
            assertTrue(CombatRuntime.enabled());
            for (int i = 0; i < 2; i++) {
                var actual = simulate();
                for (int j = 0; j < actual.size(); j++) assertEquals(expected.get(j), actual.get(j));
            }
        } finally {
            try {
                CombatRuntime.stop();
            } finally {
                TowerBalanceRuntime.apply(old);
            }
        }
    }

    private static List<Frame> simulate() {
        var random = new Random(263005L);
        var lord = new DemonLordState(new UUID(1, 263));
        var frames = new ArrayList<Frame>();
        lord.enterCombat();
        for (int i = 0; i < 1200; i++) {
            if (i % 7 == 0) lord.addExperience(5.5 + random.nextDouble() * 400);
            lord.allocate(DemonLordStat.values()[i % DemonLordStat.values().length]);
            if (i % 5 == 0) lord.grantShield(120.25, i + 4L);
            if (i % 11 == 0) lord.grantShield(120.25, i + 2L);
            if (i % 13 == 0) lord.grantShield(10, i + 30L);
            lord.expireShieldIfNeeded(i);
            if (i % 3 == 0) lord.heal(80.25);
            boolean fatal = lord.applyDamage(i % 61 == 60 ? 100_000 : 1.0 + random.nextDouble() * 80);
            frames.add(new Frame(i, lord.level(), lord.experience(), lord.health(), lord.maxHealth(), lord.shield(),
                    fatal, lord.damageMultiplier(), lord.damageReduction(), lord.skillRangeMultiplier(),
                    lord.moveSpeedBonus(), lord.unspentPoints()));
            if (fatal) {
                lord.leaveCombat();
                lord.enterCombat();
            }
            CombatRuntime.finishTick();
        }
        lord.leaveCombat();
        return frames;
    }
}
