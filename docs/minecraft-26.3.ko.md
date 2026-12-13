# Semion TD 26.3 전환 및 점검

## 새 서버 준비

1. 1.21.8 서버의 실행 스크립트와 서버를 중지한 뒤 서버 루트를 통째로 백업한다. 월드, 설정, SQLite 파일과 저널, 모드와 이전 Java 실행 환경을 함께 보관한다.
2. 별도 경로에 Java 25, Minecraft 26.3, Fabric Loader 0.20.1을 준비한다. 1.21.8의 mods 디렉터리를 복사하지 않는다. 아래 7개 JAR로 기동을 확인했다.
3. 설정과 운영 데이터를 사본으로 검증한다. 로비와 아레나는 템플릿으로 재생성한다. 26.3에서 저장한 월드를 1.21.8에 다시 넣지 않는다. 롤백할 때는 이전 서버 루트 전체를 복원한다.
4. Polymer 리소스팩 자동 배포를 쓸 때는 서버의 `config/polymer/auto-host.json`에서 `enabled`와 `required`를 켜고 클라이언트가 팩을 정상 수신하는지 확인한다. 전용 서버는 온라인 인증을 유지한다.
5. 서버 콘솔에서 `semiontd create`, `semiontd status`, `semiontd reload`를 확인한다. 플레이어가 빌더를 고르고 샌드박스에 입장한 뒤 배치, 강화, 전투, 퇴장, 리셋과 종료를 확인한다.

| 모드 | 검증한 버전 |
|---|---|
| Semion TD | 1.0-SNAPSHOT+26.3 |
| Fabric API | 0.166.2+26.3 |
| Polymer Bundled | 0.18.7+26.3 |
| Resourceful Lib Fabric | 6.0.1 (26.3) |
| Friends & Foes Fabric | 5.0.4+mc26.3 |
| Flowery Mooblooms Fabric | 3.0.3+mc26.3 |
| Friends & Foes Polymer | 5.0.4-0+26.3 |

Friends & Foes 패치가 등록된 무블룸 변종을 처리한다. 기존 Flowery 전용 패치를 추가하지 않는다. 구리 골렘은 `minecraft:copper_golem`을 사용한다.

Night Lights 치장은 `patches/nightlights`에서 기존 아이템 ID를 등록한다. 빌드 시 [원본 26.1 리소스](https://modrinth.com/mod/nightlights/version/JX4K66qZ)의 SHA-256을 검증하고 버섯·문어·개구리 각 16색과 번역을 포함한다. 장식 블록 전체를 지원하는 모드는 아니다. Night Lights 본체와 동시 설치할 수 없다. APEL, GCB, minigame-lib, BIL 등 내장 모드의 버전은 `gradle.properties`를 따른다. Carpet은 개발과 테스트 전용이다.

## 빌드와 데이터 검증

```bash
python3 scripts/stage-balance-26.3.py ../semiontd-balance build/balance-26.3
SEMIONTD_BALANCE_REPOSITORY=build/balance-26.3 ./gradlew test runGameTest remapJar build --console=plain --no-daemon
python3 scripts/check-pack-26.3.py
```

첫 명령은 새 디렉터리에만 쓴다. 기존 경로가 있으면 새 경로를 지정한다. 현재 코드에서 이미 폐기된 `warlock_global.awakeningAbsorptions`, `warlock_global.damageSoftCap`, `base_warlock_tower.fatalHeal`만 제외하고 기존 파일 전체를 `archive/`에 보존한다. 외부 저장소 원본은 키 계약 검사에 실패한다. 운영 데이터 전체를 이 사본으로 덮어쓰지 않는다. 외부 저장소 없이 빌드할 때는 첫 명령과 환경 변수를 생략하면 계약 테스트 2개가 제외된다.

Gradle 9.7.1과 Loom 1.18.2가 `build/libs/semion-td-1.0-SNAPSHOT+26.3.jar`를 생성한다. `remapJar`는 기존 실행 명령과의 호환을 위해 `jar`를 호출한다. 개발 서버는 `run/26.3/`을 사용한다. 비공개 모델 원본이 없는 체크아웃에서는 동일한 리소스팩을 생성할 수 없다. 빌드 결과와 팩은 외부에 공개하지 않는다.

## 확인 범위

- 26.3 전용 서버와 Vision 클라이언트 한 대에서 리소스팩 다운로드, 로비, 빌더 선택창, 샌드박스 HUD, 민들레에서 해바라기 무블룸으로 강화, 전투, 구리 골렘, 검은 버섯 모델과 sky_27 개인 배경을 확인했다. 배치와 강화에는 명령어를 사용했다.
- 무블룸 12종의 엔티티 연결 및 제거를 GameTest에서 검사한다. 팩 검사기는 12종의 모델과 텍스처, 치장 48개, 텍스처 애니메이션 시간을 확인한다.
- 서버를 리셋하고 바로 종료할 때 작업 카운터가 남아 저장이 멈추는 현상을 재현했다. 전용 서버 틱 루프 종료 후 카운터를 정리하고 월드 저장 후 아바타 작업 풀을 종료한다. 카운터가 누적되는 최초 원인은 확정하지 못했다.
- [후속 버그 점검 기록](reviews/2026-12-12-26.3-bug-audit.ko.md)에 타워 중복, 인벤토리, 광역 공격, 리소스팩, 알림 등의 수정과 남은 경고를 정리했다. 관리형 서버는 배포 적용 알림을 사용한다. 기존 GitHub 알림을 추가로 쓰려면 SEMION_BALANCE_GITHUB_NOTIFICATIONS=true로 지정한다.
- 실사용 인원 규모의 장시간 부하, 선택형 클라이언트 모드 조합, 모든 치장 구매 및 착용, 스피커 출력과 운영 데이터 전환은 별도 확인이 필요하다.
