package kim.biryeong.semiontd.augment;

/** Short offer copy only. Parameter names and units match the full descriptions in JobAugmentCatalog. */
final class JobAugmentSummaries {
    private JobAugmentSummaries() {}

    static String describe(AugmentDefinition card, AugmentConfig config) {
        String template = switch (AugmentService.shortId(card.id())) {
            case "job_villager_towers_s" ->
                    "첫 전사 성장 타워의 영구 스택 {inheritRatio:percent}를 가까운 같은 계열에 임시 상속";
            case "job_villager_towers_g1" ->
                    "성장 타워 영구 스택 +{initialStacks}. 웨이브마다 스택당 추가 공격 1회, 최대 {maxExtraAttacks}회";
            case "job_villager_towers_g2" ->
                    "라클 캣 시체 폭발 반경 +{radiusBonus}블록. 폭발 처치 시 최대 {maxChainDepth}단계 연쇄 폭발";
            case "job_villager_towers_p" ->
                    "지정 철 골렘 체력 +{maxHealthBonus:percent}. {intervalTicks:seconds}초마다 주변 적에게 최대 체력의 {healthDamageRatio:percent} 피해";
            case "job_villager_adv_towers_s" ->
                    "최저 경험치 주민이 최고 경험치 주민의 라운드 지급량 {experienceRatio:percent}를 추가 획득";
            case "job_villager_adv_towers_g1" ->
                    "승급 경험치 제한 해제. 비용 +{upgradeCostBonus:percent}, 티어 경험치 {tierExperienceMultiplier}배";
            case "job_villager_adv_towers_g2" ->
                    "주민 {requiredKinds}계열 이상 생존 시 {intervalTicks:seconds}초마다 계열별 최고 경험치 타워 추가 행동";
            case "job_villager_adv_towers_p" ->
                    "최고 경험치 공격 타워가 레인 전체 공격 가능. {extraTargets}기에 {damageRatio:percent} 추가타";
            case "job_undead_towers_s" ->
                    "언데드 초과 흡혈량의 {overflowRatio:percent}를 반경 {radius}블록 내 최저 체력 아군에 전달";
            case "job_undead_towers_g1" ->
                    "최대 성장 스켈레톤은 주변 적 {deathsPerCharge}기 사망마다 최대 {targetCount}기에 {damageRatio:percent} 추가타 충전";
            case "job_undead_towers_g2" ->
                    "언데드 사망 {reviveDelayTicks:seconds}초 후 체력 {reviveHealthRatio:percent}로 부활. 공격력 +{damageBonus:percent}, 라운드당 1회";
            case "job_undead_towers_p" ->
                    "지정 스켈레톤 공격력·체력 +{statBonus:percent}. 주변 적 {deathsPerSummon}기 사망마다 복제본 {copiesPerSummon}기 소환";
            case "job_animal_towers_s" ->
                    "각 동물이 다른 종 1기를 같은 무리로 취급. 우두머리 승급 조건 제외";
            case "job_animal_towers_g1" ->
                    "우두머리 체력 +{maxHealthBonus:percent}, 공격력 +{damageBonus:percent}. 기본 공격 시 {damageRatio:percent} 광역 추가 피해";
            case "job_animal_towers_g2" ->
                    "동종 공격 {everyAttacks}회 적중 시 같은 종 최대 {maxAllies}기가 {damageRatio:percent} 피해로 지원 공격";
            case "job_animal_towers_p" ->
                    "우두머리 {requiredLeaderKinds}종 생존 시 모든 동물이 우두머리 효과를 {auraMultiplier}배로 공유";
            case "job_warlock_towers_s" ->
                    "흡수된 제물이 가장 가까운 적에게 공격력의 {damageRatio:percent} 피해";
            case "job_warlock_towers_g1" ->
                    "제물 흡수 시 영구 성장 +{growthBonus:percent}. 폭발로 최대 {maxTargets}기에 제물 체력 {healthRatio:percent} 피해";
            case "job_warlock_towers_g2" ->
                    "각성 해금. 체력 {healthThreshold:percent} 이하면 아군 생존 중에도 각성. 각성 피해 +{damageBonus:percent}";
            case "job_warlock_towers_p" ->
                    "{secondCoreCost}다이아로 두 번째 핵심 설치 가능. 제물 성장과 회복 공유";
            case "job_legion_towers_s" ->
                    "라운드당 한 번 복제본을 써서 사망을 막고 체력 {healRatio:percent} 회복";
            case "job_legion_towers_g1" ->
                    "동종·동급 복제본 합체. 체력·공격력 합산, 공격 시 {damageRatio:percent} 광역 추가 피해";
            case "job_legion_towers_g2" ->
                    "본체 기본 공격 {attacks}회 적중마다 모든 복제본의 다음 공격 피해 {damageRatio:percent}";
            case "job_legion_towers_p" ->
                    "최고 투자 본체의 복제본이 첫 공격 때 증식. 능력치 {childRatio:percent}, 최대 {maxGeneration}세대";
            case "job_resonance_towers_s" ->
                    "웨이브 시작 시 최저 공명 무블룸이 미연결 타 종과 추가 연결";
            case "job_resonance_towers_g1" ->
                    "연결 범위 {linkRange}블록. 공명 {requiredLinks} 이상이면 공격력 +{damageBonus:percent}, 체력 +{maxHealthBonus:percent}";
            case "job_resonance_towers_g2" ->
                    "최대 공명 시 {everyAttacks}회 적중마다 주변 최대 {maxTargets}기에 {damageRatio:percent} 추가 마법 피해";
            case "job_resonance_towers_p" ->
                    "{intervalTicks:seconds}초마다 최고 공명 무블룸 최대 {maxTowers}기가 사거리 내 적을 즉시 공격";
            case "job_illager_towers_s" ->
                    "우민의 첫 기본 공격에 {markDurationTicks:seconds}초 표식. 내 우민에게 받는 피해 +{markDamageBonus:percent}";
            case "job_illager_towers_g1" ->
                    "웨이브 시작 즉시 습격. 첫 {durationTicks:seconds}초간 우민 공격 속도 +{attackSpeedBonus:percent}";
            case "job_illager_towers_g2" ->
                    "표식 적 처치 시 주변 최대 {targetCount}기에 표식 전이 및 {damageRatio:percent} 마법 피해";
            case "job_illager_towers_p" ->
                    "습격 중 추가 게이지 {gaugePerVolley}마다 공격 중인 우민이 {damageRatio:percent} 추가 물리 공격";
            case "job_nether_s" ->
                    "체력 {healthRatio:percent} 자연 감소마다 그만큼 기본 공격에 추가 마법 피해 충전";
            case "job_nether_g1" ->
                    "저체력 효과가 체력 {healthThreshold:percent} 이하부터 발동. 자연 감소량 {decayReduction:percent} 감소";
            case "job_nether_g2" ->
                    "좀비 전환 후 {durationTicks:seconds}초간 체력 1 이상 유지. 기본 공격에 {damageRatio:percent} 광역 피해 추가";
            case "job_nether_p" ->
                    "좀비 사망 {reviveDelayTicks:seconds}초 뒤 체력 {reviveHealthRatio:percent}로 부활. 피해 +{damageBonus:percent}, 라운드당 1회";
            case "job_end_towers_s" ->
                    "힘 전달한 자리에 지뢰 설치. 최대 {maxTargets}기에 타워 체력 {healthRatio:percent} 마법 피해";
            case "job_end_towers_g1" ->
                    "힘 전달 시간 {durationMultiplier:percent}로 단축. {transfersPerCharge}기 전달마다 다음 공격에 {damageRatio:percent} 마법 피해 추가";
            case "job_end_towers_g2" ->
                    "{intervalTicks:seconds}초마다 브레스 {shots}회 발사. 회당 최대 {maxTargets}기에 {damageRatio:percent} 마법 피해";
            case "job_end_towers_p" ->
                    "매 웨이브 부화 직후 본체 체력·공격력의 {statRatio:percent}인 복제본 1기 생성";
            case "job_ocean_s" ->
                    "소프트캡에 도달하면 같은 공급원에서 물이 가장 적은 타워에 양도";
            case "job_ocean_g1" ->
                    "물 공급량과 소프트캡 {supplyMultiplier}배. 웨이브 시작 시 물 최소 {openingWater} 확보";
            case "job_ocean_g2" ->
                    "물 {waterPerCharge} 소모마다 해류 충전. 다음 공격 시 주변 최대 {targets}기에 {damageRatio:percent} 마법 피해";
            case "job_ocean_p" ->
                    "{periodTicks:seconds}초마다 {durationTicks:seconds}초간 바다 타워의 물을 소프트캡 이상으로 유지";
            case "job_ancient_city_s" ->
                    "내 스컬크 위에 감지 표식 부여 시 반경 {radius}블록 내 최대 {targets}기에 전파";
            case "job_ancient_city_g1" ->
                    "스컬크 위의 고대 도시 타워가 내 스컬크 위의 적을 거리 무시 공격";
            case "job_ancient_city_g2" ->
                    "워든 소닉 붐 대상 +{extraTargets}기. 보조 대상에 {secondaryRatio:percent} 피해와 표식 피해 증가 적용";
            case "job_ancient_city_p" ->
                    "{cooldownTicks:seconds}초마다 표식 적 아래 최대 {centers}곳에서 최강 워든 소닉 붐의 {damageRatio:percent} 충격파";
            case "job_hero_party_s" ->
                    "용사 기본 공격 {everyAttacks}회 적중마다 동료 1기가 순서대로 즉시 공격";
            case "job_hero_party_g1" ->
                    "무기 1·3·5강 효과 즉시 해금. 실제 5강부터 효과 위력 {effectMultiplier}배";
            case "job_hero_party_g2" ->
                    "동료 {companions}명 생존 시 용사 {everyAttacks}회 적중마다 합산 공격력 {damageRatio:percent} 광역 마법 피해";
            case "job_hero_party_p" ->
                    "용사 무기 공격력 +{weaponDamageBonus:percent}, 체력 +{healthBonus:percent}. {everyAttacks}회 적중마다 {damageRatio:percent} 관통 공격";
            case "job_succubus_s" ->
                    "잠든 아군 공격 타워가 {intervalTicks:seconds}초마다 공격력의 {damageRatio:percent}로 기본 공격";
            case "job_succubus_g1" ->
                    "아군 꿈 스택 수면 면역. 꿈 스택의 공격력·공격 속도 증가량 +{dreamBonus:percent}";
            case "job_succubus_g2" ->
                    "잠든 적 사망 시 주변 최대 {maxTargets}기가 {durationTicks:seconds}초간 수면. 최대 {maxDepth}단계 전염";
            case "job_succubus_p" ->
                    "잠든 적 최대 {maxTargets}기가 {intervalTicks:seconds}초마다 다른 적에게 공격력의 {damageRatio:percent} 마법 피해";
            case "job_adversary_towers_s" ->
                    "여우 외 타워가 대적자 처치 시 주변에 대적자 체력 {healthRatio:percent} 마법 피해";
            case "job_adversary_towers_g1" ->
                    "자기 라이벌 처치 시 전직 점수 {scoreMultiplier}배. 체력 {healRatio:percent} 회복, {durationTicks:seconds}초간 공격력 +{damageBonus:percent}";
            case "job_adversary_towers_g2" ->
                    "여우가 라이벌 처치 시 전투 동안 최대 체력 {healthRatio:percent}, 공격력 {damageRatio:percent} 흡수";
            case "job_adversary_towers_p" ->
                    "최종 전직 여우 공격력 +{damageBonus:percent}, 체력 +{healthBonus:percent}. 라이벌 처치 후 {durationTicks:seconds}초간 표적 +{extraTargets}기";
            case "job_engineer_towers_s" ->
                    "디스펜서 공격이 표적 뒤 최대 {extraTargets}기를 관통해 같은 피해";
            case "job_engineer_towers_g1" ->
                    "발사기 작동 {activeTicks:seconds}초. {shotSpacingTicks}틱 간격으로 3점사, 두 번째와 세 번째 탄환은 {followupRatio:percent} 피해";
            case "job_engineer_towers_g2" ->
                    "TNT 폭발 {delayTicks:seconds}초 뒤 같은 위치에서 첫 피해의 {repeatDamageRatio:percent}로 재폭발";
            case "job_engineer_towers_p" ->
                    "발판에 연결된 타워가 {intervalTicks:seconds}초마다 자동 작동. 기술자 타워 피해 +{damageBonus:percent}";
            case "job_queen_towers_s" ->
                    "자이언트 처형 시 반경 {radius}블록 내 적 1기에 축소량의 {transferRatio:percent} 전달";
            case "job_queen_towers_g1" ->
                    "붉은 여왕 반경 {radius}블록 내 카드병정의 공격 속도 +{attackSpeedBonus:percent}";
            case "job_queen_towers_g2" ->
                    "무료 조커 {tickets}기 배치권. 최적 족보 적용, 같은 줄 카드병정 공격 속도 +{attackSpeedBonus:percent}";
            case "job_queen_towers_p" ->
                    "자이언트가 경로 끝에서 돌아오며 적마다 다시 접촉해 처형 시도";
            case "job_atlantis_towers_s" ->
                    "거북이가 {intervalTicks:seconds}초마다 고압 구역 가장자리 적 1기를 최대 {distance}블록 당김";
            case "job_atlantis_towers_g1" ->
                    "돌고래 공격 시 주변 최대 {targets}기에 압력 +{stacks}. 수압 피해 상한 공격력 {damageCap}배";
            case "job_atlantis_towers_g2" ->
                    "거북이 사망 시 고압 구역 내 최대 {targets}기의 압력을 채우고 즉시 폭발";
            case "job_atlantis_towers_p" ->
                    "폭발 시 주변 최대 {targets}기에 압력 {transferRatio:percent} 전달. 최대 {chainTargets}기 연쇄 폭발";
            case "job_plant_towers_s" ->
                    "내 토양에 처음 들어온 적을 {stunTicks:seconds}초간 기절. 적마다 라운드당 1회";
            case "job_plant_towers_g1" ->
                    "내 토양 식물 성장 +{growthRounds}라운드. 새 식물은 동계열 최고 성장 {inheritRatio:percent} 계승";
            case "job_plant_towers_g2" ->
                    "버섯 최대 {explosions}회 폭발. {rearmTicks:seconds}초 후 재무장, 후속 폭발 피해 {repeatDamageRatio:percent}";
            case "job_plant_towers_p" ->
                    "지정 지형 반경 {radius}블록에 모든 식물 배치 가능. 공격력·체력 +{statBonus:percent}";
            case "job_army_s" ->
                    "라운드에 웨이브 적 {killsRequired}기 처치 시 한 계급 진급. 타워당 1회";
            case "job_army_g1" ->
                    "지휘 범위 동종 후임이 {attacksRequired}회 공격할 때마다 말년병이 {damageRatio:percent} 지원 사격";
            case "job_army_g2" ->
                    "전역 시 무료 전투병 스타터 배치권 획득. 신병 즉시 진급, 최대 1장";
            case "job_army_p" ->
                    "최근 전역한 2기가 매 웨이브 복귀. 체력 {healthRatio:percent}, 계급 페널티 전 공격력 {damageRatio:percent}";
            case "job_thunder_s" ->
                    "전력 충분·표적 없을 때 {chargeTicks:seconds}초마다 {damageRatio:percent} 추가탄 1발 준비. 최대 {maxShots}발";
            case "job_thunder_g1" ->
                    "피뢰침 발전량 +{generationBonus:percent}. 전투 중 파괴되어도 발전 유지";
            case "job_thunder_g2" ->
                    "뇌신 람쥐썬더 번개 전이 대상 +{extraTargets}기. 전이 피해 {damageRatio:percent}";
            case "job_thunder_p" ->
                    "번개가 람쥐 최대 {maxRelays}기를 경유. 경유마다 새 적 최대 {targetsPerRelay}기에 {damageRatio:percent} 피해";
            case "job_demon_lord_towers_s" ->
                    "공격 스킬 적중 후 {windowTicks:seconds}초 내 첫 기본 공격에 {damageRatio:percent} 물리 피해 추가";
            case "job_demon_lord_towers_g1" ->
                    "체력 {healthThreshold:percent} 이하 시 {healRatio:percent} 회복 및 쿨타임 초기화. {durationTicks:seconds}초간 피해 +{damageBonus:percent}, 1회";
            case "job_demon_lord_towers_g2" ->
                    "{windowTicks:seconds}초 내 스킬 {distinctSkills}종 적중 시 공격 스킬 쿨타임 {cooldownReductionTicks:seconds}초 감소. {durationTicks:seconds}초간 스킬 피해 +{damageBonus:percent}";
            case "job_demon_lord_towers_p" ->
                    "{windowTicks:seconds}초 내 공격 스킬 2종 적중 시 분신이 {damageRatio:percent} 피해로 재현. 쿨타임 {cooldownTicks:seconds}초";
            case "job_gamble_s" ->
                    "지원 주사위 1·2에 반대 눈의 전투 효과 {oppositeEffectRatio:percent} 추가. 다이아 제외";
            case "job_gamble_g1" ->
                    "주사위를 두 번 굴려 높은 눈 사용. 슬롯머신 제외";
            case "job_gamble_g2" ->
                    "홀짝·두 주사위 실패 시 손실 점수 {failureScoreMultiplier}배. {statReversalChance:percent} 확률로 능력치 감소 반전";
            case "job_gamble_p" ->
                    "도박 최대 {maxAttempts}회 연속 정산. 성공 시 {jackpotDamageRatio:percent} 잭팟 폭발, 전패 시 추가 -{allFailedScoreLoss}점";
            case "job_body_s" ->
                    "눈 타워의 빔이 사거리 내 가장 가까운 적을 조준";
            case "job_body_g1" ->
                    "심장 박동 {normalBeats}회마다 추가 박동 1회. 다른 신체도 함께 행동";
            case "job_body_g2" ->
                    "심장 체력 +{healthBonus:percent}. 첫 {healthThreshold:percent} 이하 도달 시 {healRatio:percent} 회복, {fastBeats}회 박동 간격 {intervalRatio:percent}";
            case "job_body_p" ->
                    "피부가 적에게 체력 {healthLossRatio:percent}를 잃을 때마다 심장 추가 박동. {cooldownTicks:seconds}초당 1회";
            case "job_pet_towers_s" ->
                    "주인의 마당 범위가 {yardRadius}칸으로 증가";
            case "job_pet_towers_g1" ->
                    "지정 대장 {hitsRequired}회 적중 시 같은 마당 다른 종 최대 {maxAllies}마리가 {damageRatio:percent} 지원 공격";
            case "job_pet_towers_g2" ->
                    "어린 개·고양이도 성체 능력 사용. 새는 자신과 반려 {healTargets}마리 동시 회복";
            case "job_pet_towers_p" ->
                    "마당에 성체 3종 보유 시 독립·무리 효과 확장. 새가 최대 {healTargets}마리 회복";
            case "job_developer_towers_s" ->
                    "첫 조건부 피해 버그의 이점만 가까운 개발자 전투 타워에 {bonusRatio:percent} 복사";
            case "job_developer_towers_g1" ->
                    "5종 버그의 추가 피해가 조건 없이 발동. 기존 불이익 유지";
            case "job_developer_towers_g2" ->
                    "첫 핫픽스 성공 시 능력치 증가량 {statMultiplier}배. 불안정 추가 없음";
            case "job_developer_towers_p" ->
                    "첫 정식 패치 성공 시 모든 개발자 전투 타워에 일괄 예약. 횟수 1회 소모";
            case "job_frost_s" ->
                    "냉매 적 사망 시 반경 {radius}블록에 {durationTicks:seconds}초간 빙판 생성. 이동 속도 -{slow:percent}";
            case "job_frost_g1" ->
                    "냉기 방출 파동의 한기 부여량 {chillMultiplier}배. 아군과 적 모두 적용";
            case "job_frost_g2" ->
                    "해동 시 주변 최대 {maxTargets}기에 {damageRatio:percent} 추가 마법 피해. 대상별 {cooldownTicks:seconds}초마다 발동";
            case "job_frost_p" ->
                    "냉매 적이 {intervalTicks:seconds}초마다 주변에 한기 {chill:percent} 전파. 냉매 부여 시 {stunTicks:seconds}초 기절";
            case "job_pirate_s" ->
                    "라운드 첫 만기 개봉 시 기본 보물상자 무료 설치권 1장. 최대 1장";
            case "job_pirate_g1" ->
                    "만기 보상 +{rewardBonus:percent}. 첫 만기 개봉 시 남은 상자 {roundReduction}라운드 조기 개봉";
            case "job_pirate_g2" ->
                    "제독·항해사 첫 {openingAttacks}회 공격에 포탄 {extraShots}발 추가. 발당 {damageRatio:percent} 광역 피해";
            case "job_pirate_p" ->
                    "즉시 함포 {initialStacks}중첩. 만기 {chestsPerStack}회마다 {diamondReward}다이아와 1중첩. 중첩당 포격 {shots}회";
            case "job_mage_towers_s" ->
                    "공격 주문으로 처치 시 소모 마나 {refundRatio:percent} 환급. 주문당 1회";
            case "job_mage_towers_g1" ->
                    "즉시 마나 +{initialMana}. 자연 생산량 {productionMultiplier}배. 주문을 쓴 마법사도 생산 참여";
            case "job_mage_towers_g2" ->
                    "마법사마다 매 {castInterval}번째 공격 주문은 마나 소모 없이 {damageRatio:percent} 피해 추가";
            case "job_mage_towers_p" ->
                    "마나 {manaCost} 이상이면 {manaCost}을 써서 레인 전체 최대 {maxTargets}기 공격. 차원 붕괴 제외";
            case "job_insect_towers_s" ->
                    "부활한 벌레가 처음 받는 피해 1회를 무효화";
            case "job_insect_towers_s2" ->
                    "벌레 타워 최대 체력 +{maxHealthBonus:percent}, 받는 피해 +{incomingDamageBonus:percent}";
            case "job_insect_towers_g1" ->
                    "첫 {revivalCount}회 부활 대기 -{waitReduction:percent}. 부활 시 주변 최대 {maxNeighbors}기의 대기 {neighborReductionTicks:seconds}초 감소";
            case "job_insect_towers_g2" ->
                    "원본 벌레 사망 시 능력치 {statRatio:percent} 유충 최대 {spawnCount}기 생성. 동시 최대 {activeCap}기";
            case "job_insect_towers_p" ->
                    "생존한 원본 벌레도 부활 거점으로 사용. 스포너가 사라져도 부활 가능";
            case "job_insect_towers_g3" ->
                    "벌레 타워 최대 체력 +{maxHealthBonus:percent}, 받는 피해 +{incomingDamageBonus:percent}";
            case "job_future_agency_towers_s" ->
                    "요원과 연결 생존자가 {windowTicks:seconds}초 내 같은 적 공격 시 {durationTicks:seconds}초 속박. 쿨타임 {cooldownTicks:seconds}초";
            case "job_future_agency_towers_g1" ->
                    "다음 웨이브에 생존자 체력 전부 회복. 첫 {durationTicks:seconds}초간 전 레인 사거리, 공격력 +{damageBonus:percent}";
            case "job_future_agency_towers_g2" ->
                    "연결 생존자 한도 {survivorCap}기. 함께 생존 시 원본 요원이 받는 피해 {damageReduction:percent} 감소";
            case "job_future_agency_towers_p" ->
                    "첫 사망 위기에 요원과 연결 생존자 체력 복원. 사망한 생존자도 복귀";
            case "job_blueprint_s" ->
                    "모듈 {maxModuleKinds}종 이하인 설계 타워가 기본 공격 {everyAttacks}회마다 한 번 더 공격";
            case "job_blueprint_g1" ->
                    "이미 보유한 설계 타워를 추가 건설할 때 비용 {discountRatio:percent} 감소";
            case "job_blueprint_g2" ->
                    "웨이브 시작 시 {radius}블록 내 설계 타워에서 전투 모듈 1개 복사. 최대 {maxModuleLevel}단계";
            case "job_blueprint_p" ->
                    "설계 타워 소모 슬롯 -{slotReduction}. 최소 1슬롯 사용";
            case "job_fantasy_towers_s" ->
                    "여명 생산 타워가 초당 체력 {healPerSecond} 회복. 초과분은 최대 체력 {shieldRatio:percent}까지 보호막";
            case "job_fantasy_towers_g1" ->
                    "금빛 시기로 라운드를 마치면 에메랄드 +{emeraldReward}, 다이아 +{diamondReward}";
            case "job_fantasy_towers_p" ->
                    "검은 시기까지의 상한 +{thresholdBonus}. 검은 시기에서 벗어날 때마다 상한 +{thresholdPerEscape}";
            case "job_animal_adv_towers_s" ->
                    "무리 스택당 주는 피해 +{damagePerStack:percent}. 최대 +{damageCap:percent}.";
            case "job_animal_adv_towers_g1" ->
                    "같은 종 첫 사망 시 {firstDeathStacks}스택. 최대 스택 생존자의 공격력과 체력은 {survivorMultiplier}배로 감소.";
            case "job_animal_adv_towers_p" ->
                    "선택한 종은 동료를 잃고 {survivors}마리만 남아도 모두 마지막 한 마리 효과를 받습니다.";
            case "job_queen_adv_towers_s" ->
                    "작은 패를 완성한 카드병정의 공격당 축소량 +{shrinkBonus:percent}.";
            case "job_queen_adv_towers_g1" ->
                    "무료 조커 {tickets}기 배치권. 작은 패에 가장 유리한 수를 대신합니다.";
            case "job_queen_adv_towers_g2" ->
                    "작은 패의 공격 속도 보너스 {speedMultiplier}배. 고정 추가 체력은 {flatHealthMultiplier:percent}만 적용.";
            case "job_queen_adv_towers_p" ->
                    "준비 때 일반 병정 최대 2장을 뒤집습니다. A와 K, 2와 Q가 바뀝니다.";
            case "job_undead_adv_towers_s" ->
                    "유산을 받은 좀비와 말은 받는 피해 {damageReduction:percent} 감소.";
            case "job_undead_adv_towers_g1" ->
                    "승급 해골의 유산을 가장 가까운 1기에게만 {legacyMultiplier}배로 지급.";
            case "job_undead_adv_towers_p" ->
                    "지정한 좀비나 말의 유산 효과를 승급 해골 전체가 {shareRatio:percent}씩 얻습니다.";
            case "job_insect_adv_towers_s" ->
                    "탈피할 때마다 기본 체력의 {healthPerRevival:percent}만큼 최대 체력 증가.";
            case "job_insect_adv_towers_g1" ->
                    "스포너와 연결된 벌레의 사망 폭발 피해 +{explosionBonus:percent}. 부활 대기 +{extraWaitTicks:seconds}초.";
            case "job_insect_adv_towers_p" ->
                    "부활 시 같은 스포너에서 대기 중인 최대 {extraRevivals}마리도 부활. 스포너당 전투 중 1회.";
            default -> card.description();
        };
        return AugmentDescriptions.renderTemplate(template, config.parametersFor(card.id()));
    }
}
