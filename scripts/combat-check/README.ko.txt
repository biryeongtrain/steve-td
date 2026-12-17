Semion TD 26.3  |  Windows x64  |  Java 25  |  전투 ABI 40

기존 Fabric 26.3 서버에 사용하는 전투 모듈입니다. 별도 서버 설치본은 포함하지 않습니다.
기존 서버에 설치할 때는 아래 2번의 파일 세 개만 사용합니다. 이 폴더 전체를 mods에 넣지 마세요.

1. 접속 없이 확인

압축을 풀고 명령 프롬프트에서 해당 폴더로 이동한 뒤 check-combat.cmd를 실행합니다.
Java 25 x64로 모드 JAR과 DLL을 함께 불러와 일곱 함수와 몬스터 이동·공격, 설계도 복합 피해, 두 틱의 경기 진행을 확인합니다.
이 검사는 서버를 실행하지 않습니다. checks 폴더는 검사에만 필요합니다.

2. 서버에서 Rust 활성화

서버를 종료하고 기존 파일을 백업합니다. 압축을 푼 폴더에서 아래 파일 세 개만 같은 상대 경로로 복사합니다.
기존 Semion TD JAR은 교체하고 다른 모드와 설정은 유지합니다.

mods/semion-td-1.0-SNAPSHOT+26.3.jar
combat/semion_combat.dll
config/semion-td/combat_engine.json

동봉한 설정은 {"mode":"native"}입니다. start.bat를 기존대로 실행하고 서버 로그에서 Combat mode=native를 확인합니다.
설정 파일을 설치하지 않으면 첫 실행 시 {"mode":"java"}를 생성합니다.
mode를 shadow로 바꾸면 기존 Java 결과를 적용하면서 Rust와 대조합니다. java는 Rust를 끕니다.
변경 후 서버를 다시 시작합니다. 이전 -Dsemion.combat.mode와 -Dsemion.combat.library가 있으면 그 값이 우선합니다.
Java 25 기본 설정에서 네이티브 접근 경고가 표시될 수 있습니다. JVM에서 접근을 차단하면 Java로 복귀합니다.
Windows DLL, macOS dylib 모두 JAR과 같은 ABI 버전을 사용하세요.

3. 서버 없이 전투 시뮬레이션

명령 프롬프트에서 다음 명령을 실행하면 이 폴더의 catalog를 사용합니다.
첫 명령은 지원하는 타워를 출력합니다. 두 번째 명령은 언데드와 동물의 라운드별 결과를 저장합니다.

simulate.cmd --catalog-coverage
simulate.cmd --builder undead --opponent animal --seed 263 --matches 100 --rounds 30 --threads 4 > result.csv

catalog 폴더에는 검증할 때 사용한 타워, 웨이브, 인컴, 주민 ADV 데이터가 들어 있습니다.
고정 배치와 평지에서 독립 레인을 반복합니다. 실제 게임의 지형, 구매 결정, 승패를 재현하는 용도로는 한계가 있습니다.

4. 검증 범위

macOS arm64에서 Java 25와 실제 Fabric 서버를 검증했습니다.
Windows x64용 파일은 교차 빌드했습니다. DLL 계산 일부를 x64 에뮬레이터에서 대조했습니다.
Windows JVM의 DLL 로드, Windows 서버 전투 및 EXE 실행은 아직 검증하지 않았습니다.
