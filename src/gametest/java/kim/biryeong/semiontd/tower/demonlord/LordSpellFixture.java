package kim.biryeong.semiontd.tower.demonlord;

import kim.biryeong.semiontd.game.PlayerLane;

/** Pending effects resolve the source through the player's skill slot. */
public final class LordSpellFixture {
    private LordSpellFixture() {}

    public static DemonLordSkillTower equip(PlayerLane lane, DemonLordState state, DemonLordSkill skill, int tier) {
        if (!state.loadout().assign(DemonLordBinding.SLOT_1, skill, 0)) throw new AssertionError("Cannot equip " + skill);
        for (int i = 1; i < tier; i++) {
            if (!state.loadout().upgrade(DemonLordBinding.SLOT_1, 0)) throw new AssertionError("Cannot upgrade " + skill);
        }
        DemonLordService.syncCarriers(lane, state);
        return DemonLordService.orderedAltars(lane, state.playerId()).getFirst();
    }
}
