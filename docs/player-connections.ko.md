# Semion TD 26.3 접속 기록

플레이어가 서버 접속을 마치면 Fabric의 `ServerPlayConnectionEvents.JOIN`에서 한 건을 기록한다. 로비에만 머물러도 기록되며 재접속할 때마다 새 행이 생긴다. 로그인 실패, 퇴장, 리스폰, 게임 참여 및 경기 결과는 이 테이블에 기록하지 않는다. 차단, 계정 연결, ELO 계산에는 사용하지 않는다.

## 저장 위치

첫 네트워크 접속 때 서버 폴더의 `config/semion-td/private/player-connections.db`에 SQLite 테이블 `player_connections`가 생성된다. 경기·레이팅 DB와 분리되어 있다.

| 열 | 내용 |
| --- | --- |
| `id` | 저장 순서 |
| `joined_at` | 서버에서 접속을 확인한 시각. Unix 밀리초 |
| `player_id` | 접속 당시 서버가 확인한 UUID |
| `player_name` | 접속 당시 프로필의 유저명 |
| `ip_address` | 서버 연결에서 확인한 IPv4 또는 IPv6. 포트 제외 |

프록시 환경에서는 서버에 전달된 주소가 기록된다. IP를 확인할 수 없는 내부 연결은 건너뛴다. 가족, PC방, 통신사 공유망 또는 프록시를 거치면 서로 다른 사람도 같은 IP로 보일 수 있다.

## 운영자 조회

서버 폴더에서 `sqlite3 config/semion-td/private/player-connections.db`로 기존 파일을 연다. 다음 쿼리의 `ExamplePlayer`를 확인할 이름으로 바꾼다. 이름 변경 전후 기록은 같은 UUID를 기준으로 조회할 수 있다.

```sql
PRAGMA query_only = ON;
SELECT strftime('%Y-%m-%d %H:%M:%f', joined_at / 1000.0, 'unixepoch', '+9 hours') AS joined_kst,
       player_name, player_id, ip_address
FROM player_connections
WHERE player_name = 'ExamplePlayer' COLLATE NOCASE
ORDER BY joined_at DESC, id DESC
LIMIT 100;
```

주소별 기록이 필요하면 위 조건을 `WHERE ip_address = '192.0.2.17'`처럼 바꾼다. 인게임 명령어나 웹 조회 기능은 없다.

DB와 `-wal`, `-shm` 파일에는 원본 주소와 유저명이 남을 수 있다. 운영자만 읽도록 폴더 권한을 관리하고 배포용 서버팩에서 `private/`를 제외한다. 자동 삭제 기능은 없으므로 운영 방침에 맞춰 보관 기간과 정리 시점을 정한다.

DB 쓰기는 별도 스레드에서 처리한다. 저장 실패, 대기열 포화 또는 비정상 종료 시 일부 기록이 누락될 수 있다. 기록 실패로 접속을 중단하지 않으며 저장 오류 경고에는 유저명과 IP를 넣지 않는다.
