Semion TD 26.3  |  Windows x64  |  Java 25  |  전투 ABI 39

기존 Fabric 26.3 서버에 사용하는 전투 모듈입니다. 별도 서버 설치본은 포함하지 않습니다.
기본 모드는 Java입니다. 이 폴더를 그대로 mods에 넣지 마세요.

1. 접속 없이 확인

압축을 풀고 명령 프롬프트에서 해당 폴더로 이동한 뒤 check-combat.cmd를 실행합니다.
Java 25 x64로 모드 JAR과 DLL을 함께 불러와 일곱 함수와 설계도 복합 피해, 두 틱의 경기 진행을 확인합니다.
이 검사는 서버를 실행하지 않습니다. checks 폴더는 검사에만 필요합니다.

2. 별도 테스트 서버

기존 서버와 설정을 백업해 두고, 서버가 꺼진 상태에서 적용합니다.
mods에는 semion-td-1.0-SNAPSHOT+26.3.jar 하나만 교체합니다. 다른 의존성은 그대로 둡니다.
semion_combat.dll은 서버 폴더 아래 combat에 둡니다. semion-simulator.exe는 별도 시뮬레이터입니다.

서버 실행 명령에서 -jar 앞에 다음 JVM 옵션을 추가하면 Shadow 모드로 비교합니다.
아래 예시의 DLL 경로를 실제 절대 경로에 맞춥니다.

--enable-native-access=ALL-UNNAMED -Dsemion.combat.mode=shadow "-Dsemion.combat.library=C:\SemionTD\combat\semion_combat.dll"

서버 로그의 Combat mode=shadow와 종료 로그의 failure=null을 확인합니다.
검증한 경로에 Rust 결과를 쓰려면 shadow를 native로 바꿉니다.
전투 관련 JVM 옵션을 제거하고 다시 시작하면 Java 모드로 돌아갑니다.
DLL과 JAR은 같은 ABI를 사용해야 합니다.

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
