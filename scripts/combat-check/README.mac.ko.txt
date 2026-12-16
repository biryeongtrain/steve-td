Semion TD 26.3  |  macOS arm64  |  Java 25  |  전투 ABI 39

Apple Silicon용 전투 모듈입니다. 기존 Fabric 26.3 서버와 Polymer 등 원래 의존성이 필요합니다.
기본 전투 모드는 Java입니다. 이 폴더 전체를 mods 안에 넣지 마세요.

1. 점검

압축을 푼 폴더에서 터미널로 다음 명령을 실행합니다.

shasum -a 256 -c SHA256SUMS
./check-combat.sh

JDK 25 arm64에서 일곱 네이티브 함수, 설계도 복합 피해, 두 틱의 경기 진행을 검사합니다.
서버는 기동하지 않습니다. checks 폴더는 이 검사에만 필요합니다.

2. 별도 테스트 서버에 적용

기존 서버를 백업하고 서버가 꺼진 상태에서 mods의 Semion TD JAR 한 개만 교체합니다.
libsemion_combat.dylib는 서버 폴더 아래 combat 폴더에 둡니다.
서버 폴더에서 실행할 때 -jar 앞에 아래 JVM 옵션을 추가합니다.

--enable-native-access=ALL-UNNAMED -Dsemion.combat.mode=shadow "-Dsemion.combat.library=$PWD/combat/libsemion_combat.dylib"

서버 로그에서 시작 시 Combat mode=shadow와 종료 시 failure=null을 확인합니다.
검증된 계산에 Rust 결과를 사용하려면 shadow를 native로 바꿉니다.
전투 옵션을 제거하고 서버를 다시 시작하면 Java 모드로 복귀합니다.

3. 서버 없이 전투 시뮬레이션

./simulate.sh --catalog-coverage
./simulate.sh --builder undead --opponent animal --seed 263 --matches 100 --rounds 30 --threads 4 > result.csv

첫 명령은 지원하는 타워를 출력합니다. 두 번째 명령은 언데드와 동물의 라운드별 결과를 저장합니다.
catalog에는 검증에 사용한 타워, 웨이브, 인컴, 주민 ADV 데이터가 들어 있습니다.
고정 배치와 평지에서 독립 레인을 반복합니다. 실제 게임의 지형, 구매 결정, 승패를 재현하는 용도로는 한계가 있습니다.
