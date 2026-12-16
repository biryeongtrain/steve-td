---
name: semiontd-register-augment
description: Semion TD에서 일반 증강이나 직업 전용 증강을 새로 등록하거나 등록 방법을 설명할 때 사용한다. 등장 조건, 밸런스 수치, 실제 효과, 26.3 선택 카드와 보유 목록 연결을 다룬다. 기존 증강이 후보에 빠지거나 카드에 잘못 표시될 때도 사용한다.
---

# Semion TD 증강 등록

새 증강은 **정의 → 후보 판정 → 효과 → 상세 설명과 요약 → 검증** 순서로 추적한다. 일반 증강과 직업 전용 증강 중 해당하는 경로 하나만 고른다. 등록 방법을 묻는 요청에는 기존 카드로 설명한다.

Java 경로는 [Semion TD 소스](../../../src/main/java/kim/biryeong/semiontd/) 기준이다. 증강 로직은 [augment/](../../../src/main/java/kim/biryeong/semiontd/augment/)에 모여 있다. 명령은 프로젝트 루트에서 실행한다.

## 1. 등록 경로 선택

먼저 표시 이름, 고유한 `lower_snake_case` ID, 등급(`SILVER`·`GOLD`·`PRISMATIC`), 등장 라운드, 발동 시점, 대상, 중첩과 해제 조건을 정한다. 기존 ID는 저장·설정 호환을 위해 유지한다. 증강 ID는 `semiontd:`, 직업 ID는 `semion-td:`로 시작한다.

### 일반 증강 예시 · 삼각진

`AugmentCatalog.createDefinitions()`에 들어 있는 다음 선언과 같은 형태로 새 ID를 추가한다. 아래 두 코드 예시는 이미 등록되어 있다.

```java
cards.add(card("triangle_formation", "삼각진", SILVER, GENERAL, null, false,
        "가까이 모인 타워들이 더 강하게 공격하고 피해를 덜 받습니다."));
```

- 마지막 세 인자는 `family`, `safe`, 기본 설명이다. `null`이면 ID별 독립 계열이다. 등급만 다른 같은 효과는 계열을 공유시켜 중복 획득을 막는다. `safe`는 후보 세 장 중 우선 확보할 안전 카드 표시다.
- `card()`에서 기본 5·15·25라운드와 예외, 상호 배제할 `conflicts`를 확인한다. `TRADE_OFF`는 한 제안에 최대 한 장, `TOWER`는 한 경기에서 한 장만 획득할 수 있다. 나머지 분류는 `GENERAL`, `INCOME`, `GAME_CHANGER`다.
- **`AugmentService.isEligible()`의 일반 카드 분기에 새 ID를 넣는다.** 기본 반환값은 `false`다. 삼각진은 현재 배치와 무관하게 제안하고 웨이브 시작에 효과를 판정한다. 보드 조건이 필요한 카드는 실제 판정 함수를 사용한다.
- 수치가 있으면 `AugmentConfig.defaultParameters()`에 등록한다. 삼각진은 `put(cards, "triangle_formation", "damageBonus", .20, "damageReduction", .15, "radius", 4, "neighborCount", 2);`를 사용한다.
- 상세 설명은 `AugmentDescriptions.describe()`에, 카드와 목록의 짧은 요약은 `AugmentService.offerSummary()`에 각각 추가한다. 둘 중 하나라도 해당 ID를 처리하지 못하면 예외가 발생한다. 숫자와 비율은 상세에서 `n(values, key)`·`p(values, key)`, 요약에서 `n.apply(key)`·`p.apply(key)`로 읽는다. 현재 보드의 적용 예상치는 `preview()`에 둔다.

### 직업 전용 예시 · 언데드의 두번째 기회

`JobAugmentCatalog.ENTRIES`의 실제 항목이다. 이 목록이 카탈로그와 기본 수치에 자동으로 합쳐진다.

```java
card("J03-G2", "undead_towers", "g2", "두번째 기회", GOLD,
        "언데드 타워가 실제로 죽으면 {reviveDelayTicks:seconds}초 뒤 같은 자리에서 최대 체력의 {reviveHealthRatio:percent}로 부활합니다. 부활한 타워의 공격력이 {damageBonus:percent} 증가합니다. 타워마다 라운드당 1회이며 전투 종료 시 부활 대기를 취소합니다.",
        Map.of("reviveDelayTicks", 20.0, "reviveHealthRatio", 0.6, "damageBonus", 0.6))
```

- 기존 직업의 번호를 유지하고 `reviewId`와 접미사를 고유하게 정한다. 기본 `s/g1/g2/p`가 차 있으면 `J30-S2`·`J30-G3`처럼 같은 등급의 다음 빈 번호를 쓴다. 위 예시의 카드 ID는 `semiontd:job_undead_towers_g2`, 소유 직업은 `semion-td:undead_towers`다.
- `JobAugmentCatalog.card()`의 직업 별칭을 `job/JobRegistry`와 대조한다. `atlantis_towers`, `developer_towers`, `gamble`은 각각 `atlantis`, `developer`, `gamble_towers`에 연결된다. `AugmentService.isEligible()`은 직업이 맞으면 일반 분기 전에 허용하므로 추가 제한은 해당 반환 경로에 연결한다.
- 상세 문구는 선언의 템플릿을 사용한다. `JobAugmentSummaries.describe()`에 `case "job_undead_towers_g2"`처럼 짧은 ID로 요약을 넣는다. 생략하면 긴 상세 문구가 사용된다. `{key}`는 수치, `{key:percent}`는 비율, `{key:seconds}`는 틱을 초로 표시한다. 예시의 20틱은 1초, 0.6은 60%다.

## 2. 실제 효과와 설정 연결

전투 수식이나 대상 판정이 바뀌면 [Rust 전투 스킬](../semiontd-rust-combat/SKILL.md)을 함께 사용한다. `AugmentCombat`에서 웨이브 시작에 저장한 값과 공격 시점에 읽는 값을 구분하고, 기존 `CombatRule`에 새 조건과 수치가 전달되는지 확인한다. 후보·카드 문구만 바뀌면 아래 등록과 표시 검증을 따른다.

- **발동 지점에 효과를 구현한다.** 삼각진은 `AugmentCombat.startWave()`에서 `snapshot.has("triangle_formation")`과 주변 타워 수를 확인하고 `damageBonus()`와 `incomingDamage()`에 반영한다. 두번째 기회는 `tower/undead/UndeadAugments.SECOND_CHANCE`를 따라 사망, 부활 대기, 라운드 종료 정리를 확인한다.
- 즉시 보상은 `AugmentService.commitSelection()`에서 호출하는 `AugmentEconomyService.onSelected()` 등 담당 서비스에 연결한다. 재설정·미리보기·중복 클릭으로 두 번 지급되지 않게 한다. 타워 제공형은 `tower/augment/AugmentTowers`의 ID 연결과 `AugmentTowerService.canSelect()`, 실제 배치 처리를 함께 확인한다.
- 대상을 지정하면 `targetCount()`, `eligibleTargets()`, `validChoice()`와 재지정·판매 시 처리를 확인한다. 모드를 고르면 `modes()`와 `modeName()`을 연결한다. 돌격·엄호처럼 별도 카드로 나누면 `AugmentCatalog.STANCES`와 `splitStances()`를 따른다. 표시 ID는 각자 유지하고 수치는 `effectId()`로 공유하며 `fixedMode()`로 모드를 읽는다.
- 수치와 문구는 같은 경기의 `AugmentConfig`를 사용한다. 새 키가 정수·양수·비율 제한을 요구하면 `parameterLimits()`를 확인한다. Java에 등록되지 않은 수치 키는 설정 로드 시 거부된다. 번들 `src/main/resources/semiontd/balance-defaults/augment_balance.json`과 실제 `config/semion-td/augment_balance.json`의 재정의 여부를 확인한다. 운영 설정 변경과 배포는 요청 범위에 맞춘다.

## 3. 선택 카드와 보유 목록

**새 증강마다 이미지 생성이나 개별 PNG가 필요하지 않다.** `SemionTd`가 초기화한 `ui/rp/AugmentCardPack`은 Polymer 팩을 만들 때 `AugmentCatalog.definitions()` 전체의 이름과 요약을 그린다. `ui/AugmentOfferDialog`와 `ui/AugmentListDialog`가 같은 요약을 사용한다.

- `AugmentCardPack.icon()`은 ID 키워드, 직업 접미사, 분류 순으로 `sigils.png`의 4×4 문양 중 하나를 고른다. `AugmentCardArt.portrait()`이 등급 색을 입힌다. 제안에 문양이 겹치면 `portraits()`가 대체 문양을 쓸 수 있다. 특정 문양을 원할 때만 기존 매핑을 조정한다. 현재 ID별 PNG를 자동으로 읽는 경로는 없다.
- 발동 조건과 핵심 수치를 앞에 쓴다. `AugmentCardArt.wrap()`에서 다섯 줄을 넘어 `…`가 생기면 요약을 줄인다. 목록에서도 숫자와 단위가 읽히는지 확인한다.
- 새 글자가 들어가면 [글꼴 검사 도구](scripts/augment_fonts.py)에 실제 이름과 **수치 치환이 끝난 요약**을 넘긴다. `cards.ttf`는 이름과 요약, `titles.ttf`는 이름을 검사한다.

```bash
rtk proxy uv run --no-project --with fonttools python .agents/skills/semiontd-register-augment/scripts/augment_fonts.py \
  '두번째 기회' '언데드 사망 1초 후 체력 60%로 부활. 공격력 +60%, 라운드당 1회'
```

누락 시 종료 코드 1과 해당 글자가 나온다. 같은 명령 끝에 `--sources "$SANS_TTF" "$SERIF_TTF"`를 붙이고 두 변수에 Noto Sans KR와 Noto Serif KR의 전체 가변 글꼴 경로를 지정한다. 도구는 기존 글자를 보존해 550·800 굵기의 후보를 `build/augment-fonts-*/`에만 만든다. 후보를 검토한 뒤 필요할 때 `src/main/resources/semiontd/augment-ui/`의 같은 이름 파일 두 개를 교체하고 OFL 고지를 유지한다.

## 4. 검증

1. `AugmentCatalogStateTest`의 고유 ID·총수·등급별 수, 직업 전용이면 직업별 ID 집합과 `JobAugmentCatalogTest`의 검토 ID·기본값을 실제 추가분에 맞춘다. 분리 카드 수는 `definitions()` 기준이다. 신규 ID의 허용·거부 조건, 수치 변경 시 효과와 문구 일치, 중복 발동과 종료 정리를 검사한다. 선택과 재설정은 `AugmentLifecycleGameTest` 또는 `BuilderAugmentTransactionGameTest`에서 해당 흐름을 다룬다.
2. Java 25와 [26.3 빌드 절차](../../../docs/minecraft-26.3.ko.md)에 따라 준비한 밸런스 사본으로 증강 테스트와 전체 검증을 실행한다. 사본 경로가 다르면 환경 변수를 맞춘다. 외부 저장소 없이 변수를 생략하면 계약 테스트 두 개가 빠진다.

```bash
rtk proxy env SEMIONTD_BALANCE_REPOSITORY=build/balance-26.3 ./gradlew test --tests '*Augment*Test' --console=plain --no-daemon
rtk proxy env SEMIONTD_BALANCE_REPOSITORY=build/balance-26.3 ./gradlew test runGameTest remapJar build --continue --console=plain --no-daemon
```

3. `AugmentCardPackTest`의 글자 누락과 잘림 검사를 통과한 뒤 격리 서버에서 새 Polymer 팩을 생성하고 클라이언트로 받는다. 일반 제안은 `enabled`와 `publicPoolEnabled`가 켜진 NORMAL 경기의 생존 참가자로 확인한다. 번들 기본값은 둘 다 꺼져 있다. 샌드박스와 튜토리얼에서는 비활성화된다.
4. 관리자 플레이어로 `/semiontd augment force <5|15|25> <새ID> <비교ID1> <비교ID2>`를 쓰면 시험 제안을 만들 수 있다. 진행 중인 제안이 없을 때 미사용 라운드를 고른다. 세 장 모두 해당 라운드의 예정 등급과 일치하고 계열은 서로 달라야 하며, 안전 카드가 한 장 이상 필요하다. 예를 들어 5라운드가 실버면 `/semiontd augment force 5 triangle_formation engagement_plan_quick emergency_loan`에서 첫 ID를 호환되는 새 실버 ID로 바꾼다. 거부되면 `AugmentService.isEligible()`에서 직업·보드 조건을, `PlayerAugmentState.isEligible()`과 `fits()`에서 `disabledIds`와 카드 간 충돌을 확인한다.
5. `/증강`에서 요약과 상세, 클릭 후 효과를 확인하고 `/증강 목록`에서 같은 이름·수치와 재설정을 확인한다. 팩이 없거나 `AugmentCardPack.matches()`에서 경기 요약과 팩 요약이 다르면 텍스트 화면이 열린다. 자동 검사와 실제 클라이언트 확인을 구분해 보고한다. [기존 화면과 검증 기록](../../../docs/reviews/2026-12-13-26.3-augment-ui.ko.md)을 참고한다.
