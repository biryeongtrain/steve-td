---
name: semiontd-rust-combat
description: Semion TD에서 빌더·타워·증강의 전투 판정을 Rust 엔진에 연동하거나 Java와의 결과 차이를 조사할 때 사용한다. combat-engine, Java FFM, 전투 ABI, 독립 시뮬레이터, combat_engine.json 및 네이티브 로딩 검증을 다룬다. 카드 표시나 모델만 바뀌는 작업은 제외한다.
---

# Semion TD Rust 전투 엔진

서버 전투의 기준은 Fabric의 실제 호출부와 Java 계산이다. 먼저 바뀌는 판정의 입력, 출력, 상태를 적용하는 위치를 찾는다. Java 경로만으로도 같은 게임을 진행할 수 있게 유지한다.

## 수정 범위 결정

프로젝트 루트에서 [Java 전투 코드](../../../src/main/java/kim/biryeong/semiontd/combat/)와 [Rust 소스](../../../combat-engine/src/)를 대조한다. 직업별 구현 범위는 [전투 문서의 적용 범위](../../../docs/rust-combat.ko.md#적용-범위)에서 해당 직업만 확인한다.

| 바뀌는 동작 | 먼저 추적할 경로 |
|---|---|
| 설정 수치, 기존 규칙의 입력 | Java 호출부에서 변경값이 이미 Rust 인수로 넘어가는지 확인한다. 값만 바뀌면 같은 규칙을 재사용하고 기본값을 Rust에 복제하지 않는다. |
| 피해, 스택, 증강 배율 등 순수 계산 | `CombatRuntime.decide` → `CombatRule` → `bridge.rs`의 `Input::evaluate` → 해당 수식. 여러 결과를 함께 돌려줄 때는 `CombatRuntime.pressure`를 참고한다. |
| 타겟, 진형, 레인 진행, 광역 처리 | `TargetBatch`, `FormationBatch`, `SurvivalBatch`, `LaneBatch.Task` 중 같은 동작의 호출부와 Rust 처리기를 함께 찾는다. 후보 순서와 동률 처리, 레인 필터, 버퍼 한도 초과 시 Java 경로를 보존한다. |
| 몬스터 이동, 추격, 공격 주기 | [몬스터 행동과 이동](../../../docs/rust-combat.ko.md#몬스터-행동과-이동)의 `MonsterOrders`와 `monster_ai.rs`를 함께 변경한다. 행동 적용 전 입력을 다시 확인하고, 이동과 타격의 월드 반영은 엔티티 순서대로 한 번만 수행한다. `report.py --baseline`으로 틱별 이동 해시와 전투 결과를 대조한다. |
| 독립 경기, 시뮬레이터 | `CombatMatch`와 `match_bridge.rs`의 명령·상태를 대조하고 `battle.rs`, `battle/`, `bin/simulator.rs`에서 요청된 경로를 확인한다. 서버의 실제 호출 여부는 별도로 추적한다. |

빌더의 등록·업그레이드는 [빌더 스킬](../semiontd-builder-tower-dev/SKILL.md), 증강의 후보·설명·중복 방지는 [증강 스킬](../semiontd-register-augment/SKILL.md)을 따른다. 월드 조회, 난수 추출, 피해·보상 반영, 엔티티와 Polymer 연출은 Java에서 담당한다. 같은 판정에 필요한 난수는 한 번만 뽑아 공유한다.

## 실전 예시

- **처치 스택**은 `FoxTower` → `CombatRuntime.cappedStack` → `STACK` → `bridge.rs`의 순서로 추적한다. 이전 값·증가량·상한을 넘기고 반환값만 한 번 저장한다. 한도 직전과 초과, 같은 입력을 다음 틱에 다시 넣는 경우를 검증한다.
- **마왕 적 레인 파견**은 `IncomeTowerBalance.enemyDispatchRatio` → `DISPATCH` → `rules.rs::dispatch`를 따른다. 적 레인과 아군 호위가 같은 연산을 쓴다. 두 경로의 구분값, 레벨 경계, 설정 재정의, 웨이브 보정 후 실제 체력과 공격력을 `IncomeTowerGameTest`에서 확인한다.
- **증강**은 `AugmentCombat.startWave`에서 고정한 상태와 공격 시점의 값을 구분한다. `damageBonus`의 `AUGMENT_ATTACK`과 `AUGMENT_ROLE`처럼 계산 단계별로 어떤 보너스가 이미 반영됐는지 확인한다. 증강 전용 타워의 독립 경기 구현은 `augment.rs`도 살핀다.

## 새 판정을 연결할 때

1. Java 기본 계산을 독립적으로 남긴다. `native`의 일반 수식은 처음에는 Java 값을 사용하고, 배치 검증을 통과한 **같은 규칙과 전체 입력**에만 Rust 결과를 재사용한다. 캐시 적중 시 공급 함수가 실행되지 않으므로 상태 변경을 함수 밖에 둔다. 설정값, 스택, 보스 여부처럼 결과를 바꾸는 값을 빠짐없이 인수로 전달한다.
2. 기존 수식으로 표현할 수 없으면 `CombatRule(code, arity)`과 `bridge.rs`에 같은 번호와 인수 순서를 추가한다. 기존 번호를 보존하고 레인 작업 등 다른 명령의 번호와 충돌하는지 확인한다. 일반 행은 `u64` 명령과 `f64` 11칸, 출력은 `f64` 4칸이다. Java의 연산 순서, float 변환, 반올림, 상한과 동률 처리를 맞춘다. `CombatBatch.observe`에 넘긴 배열은 다시 수정하지 않는다.
3. 레인·타겟 일괄 처리는 캐시된 수식과 달리 즉시 적용될 수 있다. 서버 스레드에서 입력을 모으고 빌린 버퍼를 반환한 뒤 월드 콜백을 실행한다. `CombatMatch` 핸들은 생성한 스레드에서 닫는다.
4. 새 명령, 레이아웃 또는 의미 변경으로 이전 라이브러리와 호환되지 않으면 `bridge.rs::semion_combat_abi`와 `CombatLibrary`의 버전 검사를 함께 갱신한다. 구조체를 바꾸면 양쪽 크기·정렬·오프셋·개수 검사와 잘못된 입력 테스트도 맞춘다. JAR과 대상 OS·CPU용 라이브러리를 한 쌍으로 검증한다.

## 검증 선택

- 새 연산은 [CombatBridgeTest](../../../src/test/java/kim/biryeong/semiontd/combat/CombatBridgeTest.java)의 `verifiesEveryOperationAgainstABoundaryCase`에 독립적으로 계산한 기댓값을 추가한다. 이 테스트는 모든 규칙의 비교 횟수를 확인하며 라이브러리 지정 없이 실행하면 건너뛴다. Rust 단위 테스트와 실제 호출부의 JUnit 또는 GameTest로 중복 적용과 누락을 확인한다.
- [로컬 빌드와 검증](../../../docs/rust-combat.ko.md#로컬-빌드와-검증)의 Cargo와 Gradle 명령을 사용한다. 빠른 연동 확인은 아래처럼 같은 플랫폼용 라이브러리의 절대 경로를 `LIB`에 지정해 실행한다. 배포 전에는 저장소 전체 검증 절차도 수행한다.

```sh
rtk proxy ./gradlew test --rerun --tests 'kim.biryeong.semiontd.combat.*' \
  -PcombatMode=native "-PcombatLibrary=$LIB" --console=plain --no-daemon
```

- `shadow`에서는 Java 결과를 적용하고 Rust와 대조한다. `native`에서는 대상 규칙의 실제 적용 여부도 확인한다. 종료 로그의 `Combat results`에서 `failure=null`과 규칙별 `비교/적용` 횟수를 함께 읽는다. 불일치는 최초 틱·규칙·입력으로 재현한다. 로딩·복귀 변경은 [실패 시 Java 복귀 확인](../../../docs/rust-combat.ko.md#실패-시-java-복귀-확인)을 따른다.
- 서버 기동은 [설정 안내](../../../docs/rust-combat.ko.md#서버에서-켜기)를 따른다. `config/semion-td/combat_engine.json`은 기동 시 읽는다. 파일이 없으면 `java`, 배포 ZIP의 동봉 파일은 `native`다. 기존 JVM의 모드·라이브러리 지정이 우선한다. `combat/`의 DLL 등은 별도 파일이며 설치, 모드 변경, 재시작은 각각 요청 범위에 맞춘다.
- [다인 부하 측정](../../../docs/rust-combat.ko.md#전용-서버와-동시-접속자-측정)에서 설정을 검증할 때는 `run.py --from-config`를 사용한다. `direct`는 검증 도구의 실행 이름이며 설정값은 `native`다. 결과 차이와 틱 시간, Netty CPU·지연을 구분해 보고한다. [독립 시뮬레이터](../../../docs/rust-combat.ko.md#시뮬레이터)의 `exportCombatCatalog`는 내장 기본값을 사용한다. 실제 운영 수치와의 비교에는 사용한 설정의 출처를 명시한다.
