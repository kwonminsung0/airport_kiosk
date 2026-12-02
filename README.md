# 셀프체크인·셀프백드랍 미니 키오스크 시스템

공항 키오스크의 셀프체크인과 셀프백드랍 흐름을 작은 규모로 구현하는 개인 프로젝트입니다.

공항 셀프체크인·셀프백드랍 플랫폼과 항공사 시스템 연계 업무를 직접 만들어 보며 이해하기 위해 시작했습니다.

> 개발 중인 프로젝트입니다. "작성 예정" 항목은 기능을 구현하면서 채웁니다.

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| 언어 | Java 17 |
| 프레임워크 | Spring Boot 4.0.10 |
| DB 접근 | MyBatis Spring Boot Starter 4.0.1 (XML 매퍼) |
| DB | Oracle AI Database 26ai Free (23.26.4, 컨테이너) |
| 테스트 DB | H2 (`MODE=Oracle`) |
| 빌드 | Gradle - Groovy |
| 화면 | HTML, CSS, Vanilla JS |
| 테스트 | JUnit 5, Mockito, Spring Boot Test |

## 개발 방식

Claude Code를 보조 도구로 사용했습니다. 요구사항 정의, 설계 결정, 코드 검토, 테스트 확인은 직접 하고, 모든 코드는 직접 설명할 수 있는 범위로만 반영합니다.

## 실행 방법

준비물: JDK 17, Docker 실행 환경(OrbStack 또는 Docker Desktop)

1. 환경 변수 파일을 만들고 `change_me`를 원하는 비밀번호로 바꿉니다.

   ```bash
   cp .env.example .env
   ```

2. Oracle을 실행하고 준비될 때까지 기다립니다. 처음에는 이미지를 내려받아 시간이 걸립니다.

   ```bash
   docker compose up -d --wait
   ```

3. 애플리케이션을 실행합니다. 접속 주소는 `http://localhost:8080`입니다.

   ```bash
   ./gradlew bootRun
   ```

테스트는 H2로 실행하므로 Oracle과 `.env`가 없어도 됩니다.

```bash
./gradlew test
```

- **애플리케이션을 재시작하면 데이터가 초기화됩니다.** 시작할 때마다 `schema.sql`과 `data.sql`로 테이블을 다시 만들며, 출발 시각도 시작한 시각을 기준으로 다시 계산합니다.
- `docker compose down`은 Oracle을 종료하고, `docker compose down -v`는 DB 데이터까지 지웁니다.
- DB 비밀번호는 처음 실행할 때 정해집니다. 나중에 `.env`의 비밀번호를 바꾸려면 `docker compose down -v` 후 다시 실행합니다.

### 설정 (`application.yml`)

| 항목 | 기본값 | 설명 |
|---|---|---|
| `airline.base-url` | `http://localhost:8080/mock-airline` | 연계할 항공사 API 주소 |
| `airline.connect-timeout` | `1s` | 항공사 서버 연결 제한 시간 |
| `airline.read-timeout` | `3s` | 항공사 응답을 기다리는 제한 시간. 넘으면 504 `AIRLINE_TIMEOUT` |
| `mock.airline.delay-ms` | `0` | 가상 항공사가 응답하기 전에 기다리는 시간(ms). 연계 타임아웃 확인용 |
| `checkin.open-before` / `checkin.close-before` | `24h` / `1h` | 체크인 가능 시간 (출발 24시간 전 ~ 1시간 전) |
| `checkin.boarding-before` | `30m` | 탑승 시작 시각 (출발 30분 전, 탑승권에 표시) |

연계 타임아웃을 화면에서 확인하려면 지연을 `read-timeout`보다 길게 주고 실행합니다. 예약 조회가 3초 뒤 "항공사 시스템의 응답이 늦습니다…"로 끝나고, 연계 로그에는 실패(N)로 남습니다.

```bash
./gradlew bootRun --args='--mock.airline.delay-ms=4000'
```

## 주요 기능과 흐름

### 예약 조회

1. 시작 화면에서 [셀프체크인]을 누르고 예약번호와 영문 성을 입력합니다.
2. 키오스크 서버가 가상 항공사 API를 HTTP로 호출해 예약과 항공편을 확인하고, 호출 결과를 연계 로그에 남깁니다.
3. 이미 체크인했는지 확인합니다. 이미 체크인한 예약은 오류가 아니라 상태로 보고, 체크인 가능 시간을 확인하지 않고 기존 탑승권 번호를 돌려줍니다.
   체크인 전이면 체크인 가능 시간(출발 24시간 전 ~ 1시간 전)인지 확인합니다.
4. 체크인할 수 있으면 예약 정보를 보여 줍니다. 이미 체크인한 예약이면 안내와 [탑승권 보기]를 보여 주고, 누르면 발급된 탑승권 화면으로 이동합니다. 체크인 시작 전이면 시작 시각을, 마감 후면 항공사 카운터 문의를 안내합니다.

### 좌석 선택

1. 예약 조회 화면에서 '다음'을 누르면 항공편의 좌석 배치도를 불러옵니다. 이미 배정된 좌석은 고를 수 없습니다.
2. 좌석을 고르면 '다음'이 켜지고, 누르면 확정 화면으로 이동합니다.

### 체크인 확정

1. 확정 화면에서 고른 좌석과 예약 정보를 확인하고 [체크인하기]를 누릅니다. 응답을 기다리는 동안 버튼을 끄고 이동 링크를 숨겨 두 번 요청하지 않게 합니다.
2. 서버는 항공사에서 예약을 다시 확인한 뒤(트랜잭션 밖), 좌석 배정·체크인 기록·탑승권 생성을 한 트랜잭션으로 처리합니다.
3. 그사이 다른 승객이 같은 좌석을 먼저 배정받았으면(409 SEAT_ALREADY_TAKEN) 좌석 화면으로 돌아가 배치를 다시 불러오고, 안내를 하단 띠에 한 번 보여 줍니다.
4. 그사이 다른 곳에서 체크인했으면(409 ALREADY_CHECKED_IN) 조회 화면으로 돌아가, 다시 조회하면 탑승권을 볼 수 있다고 안내합니다.

### 탑승권

1. 체크인이 끝나면 예약 저장값을 지우고 탑승권 번호만 남긴 뒤 탑승권 화면으로 이동합니다. 확정 화면은 방문 기록에서 빠지므로 뒤로 가기로 다시 체크인할 수 없습니다.
2. 탑승권 화면은 이름·구간·편명·출발 시각·좌석·게이트·탑승 시각(출발 30분 전)과 탑승권 번호를 담은 QR을 보여 줍니다. QR 라이브러리를 불러오지 못하면 탑승권 번호 글자만 보여 줍니다.
3. 키오스크는 여러 승객이 함께 쓰므로 '처음으로'를 누르거나 조회 화면에 들어오면 저장값을 지웁니다. 뒤로 가기로 되살아난 화면은 새로 불러와 이전 승객 정보가 보이지 않게 합니다.

### 셀프 백드랍

1. 탑승권 번호를 입력하면(바코드 스캔 대신) 탑승권이 있는지 확인합니다. 탑승권은 체크인 때만 생기므로, 있으면 체크인을 마친 승객입니다. 이미 수하물을 등록했으면 오류가 아니라 태그 번호를 함께 알려 줍니다.
2. 무게를 입력하면(저울 대신, 0.1~99.9kg) 키오스크 서버가 체크인 때 저장한 예약번호·성으로 가상 항공사 API를 호출해 무료 수하물 허용량을 받고, 호출 결과를 연계 로그에 남깁니다.
3. 무게가 허용량 이하(같은 무게 포함)면 수하물을 저장하고 숫자 10자리 태그 번호를 발급합니다. 넘으면 저장하지 않고 초과 무게(예: "허용량(23kg)을 2.5kg 초과")와 카운터 문의를 안내합니다.
4. 수하물은 탑승권당 1개입니다. 이미 등록한 탑승권은 항공사를 부르기 전에 막고, 같은 탑승권으로 동시에 요청해도 DB의 UNIQUE 제약으로 한 번만 저장됩니다.
5. 항공사 시스템에 오류가 있거나(502) 응답이 늦으면(504) 저장하지 않고, 잠시 후 다시 시도하거나 카운터로 문의하도록 안내합니다.

화면은 탑승권 확인 → 무게 입력 → 수하물 태그 순서로 진행합니다.

1. 시작 화면에서 [셀프 백드랍]을 누르고 탑승권 번호를 입력합니다. 확인되면 승객·항공편 정보와 '다음'을 보여 줍니다. 이미 수하물을 등록한 탑승권이면 하단 띠에 안내와 [태그 보기]를 보여 주고, 누르면 태그 화면에서 태그 번호를 볼 수 있습니다.
2. 무게 화면에서 무게를 입력하고 [등록]을 누릅니다. 입력칸은 터치 화면에서 숫자 키패드가 뜨게 하고, 입력한 글자를 바꾸지 않고 그대로 보내 형식 검사는 서버가 합니다. 응답을 기다리는 동안 버튼을 끄고 '처음으로'를 숨겨, 등록은 됐는데 태그를 보지 못하는 일이 없게 합니다.
3. 허용량을 넘으면(422) 서버 문구로 초과 무게를 보여 주고, 입력값을 그대로 둔 채 짐을 줄여 다시 입력할 수 있습니다. 형식 오류(400)와 항공사 장애(502·504)도 다시 보낼 수 있습니다. 그사이 다른 곳에서 먼저 등록했으면(409) 처음 화면에서 탑승권을 다시 확인하면 태그를 볼 수 있다고 안내합니다.
4. 등록이 끝나면 태그 화면으로 이동해 태그 번호와 승객·항공편, 무게·허용량(예: 18.5kg / 허용량 23kg)을 보여 줍니다. 무게 화면은 방문 기록에서 빠지므로 뒤로 가기로 다시 등록할 수 없습니다. 이미 등록한 탑승권으로 왔으면 무게·허용량은 보여 주지 않습니다.
5. 화면 사이 값은 등록에 쓰는 값과 태그 화면에 보여 줄 값을 나눠 저장합니다. 탑승권 확인 화면에 들어올 때와 '처음으로'를 누를 때 둘 다 지우고, 등록이 끝나면 등록에 쓰는 값을 지웁니다. 저장값 없이 무게·태그 화면에 들어오면 탑승권 확인 화면으로 보냅니다.

## ERD

```mermaid
erDiagram
    FLIGHT ||--o{ AL_RESERVATION : "예약됨"
    FLIGHT ||--o{ SEAT : "보유"
    FLIGHT ||--o{ CHECKIN : "대상 항공편"
    AL_RESERVATION ||..o| CHECKIN : "체크인 (논리 관계)"
    AL_RESERVATION |o..o| SEAT : "좌석 배정 (논리 관계)"
    SEAT ||--o| CHECKIN : "배정"
    CHECKIN ||--|| BOARDING_PASS : "발급"
    BOARDING_PASS ||--o| BAGGAGE : "위탁 (2단계)"

    FLIGHT {
        NUMBER(19) flight_id PK
        VARCHAR2(10) flight_no "편명"
        VARCHAR2(3) dep_airport "출발 공항"
        VARCHAR2(3) arr_airport "도착 공항"
        TIMESTAMP dep_time "출발 시각"
        VARCHAR2(5) gate "탑승구"
        NUMBER(3) seat_rows "좌석 행 수"
        NUMBER(3) seat_cols "좌석 열 수"
    }
    AL_RESERVATION {
        VARCHAR2(6) pnr PK "예약번호"
        VARCHAR2(50) last_name "영문 성"
        VARCHAR2(50) first_name "영문 이름"
        NUMBER(19) flight_id FK
        NUMBER(3) baggage_allowance_kg "무료 수하물 허용량"
    }
    SEAT {
        NUMBER(19) seat_id PK
        NUMBER(19) flight_id FK "UNIQUE(flight_id, seat_no)"
        VARCHAR2(4) seat_no "좌석 번호, 예: 12A"
        VARCHAR2(10) status "CHECK: AVAILABLE 또는 ASSIGNED"
        VARCHAR2(6) pnr "CHECK: AVAILABLE이면 NULL, ASSIGNED이면 필수"
    }
    CHECKIN {
        NUMBER(19) checkin_id PK
        VARCHAR2(6) pnr UK "중복 체크인 방지"
        VARCHAR2(50) last_name "체크인 시점의 성"
        VARCHAR2(50) first_name "체크인 시점의 이름"
        NUMBER(19) flight_id FK
        NUMBER(19) seat_id FK, UK "좌석 중복 배정 방지"
        TIMESTAMP checked_in_at "체크인 시각"
    }
    BOARDING_PASS {
        VARCHAR2(20) boarding_pass_no PK "탑승권 번호"
        NUMBER(19) checkin_id FK, UK
        VARCHAR2(5) gate "발급 시점의 탑승구"
        TIMESTAMP boarding_time "탑승 시각"
        TIMESTAMP issued_at "발급 시각"
    }
    BAGGAGE {
        NUMBER(19) baggage_id PK
        VARCHAR2(20) boarding_pass_no FK, UK "탑승권당 1개"
        NUMBER weight_kg "무게, NUMBER(5,2), CHECK 0 초과"
        VARCHAR2(10) tag_no UK "태그 번호, 숫자 10자리"
        TIMESTAMP registered_at "등록 시각"
    }
    INTERFACE_LOG {
        NUMBER(19) log_id PK
        VARCHAR2(50) interface_name "연계명"
        VARCHAR2(500) request_summary "요청 요약"
        VARCHAR2(50) result_code "결과 코드"
        CHAR(1) success_yn "CHECK: Y 또는 N"
        NUMBER(10) elapsed_ms "소요 시간"
        TIMESTAMP created_at "기록 시각"
    }
```

- 실선은 DB의 외래 키(FK), 점선은 FK 없이 값으로만 연결되는 논리 관계입니다.
- `AL_RESERVATION`은 가상 항공사, `FLIGHT`는 공용, 나머지는 키오스크의 테이블입니다.
- `INTERFACE_LOG`는 다른 테이블과 관계없이 연계 기록만 쌓습니다.
- `NUMBER` 타입 PK는 Oracle SEQUENCE로 생성합니다.

### 설계 결정

| 결정 | 이유 |
|---|---|
| `CHECKIN`에 `last_name`, `first_name`을 저장 | 탑승권에 이름이 필요합니다. 항공사 테이블을 직접 읽지 않도록 체크인 시점의 이름을 저장합니다. |
| 키오스크 테이블의 `pnr`에는 `AL_RESERVATION` FK를 걸지 않음 | 항공사는 외부 시스템 역할이므로 FK 대신 항공사 API 조회로 예약을 확인합니다. |
| `CHECKIN`에 `UNIQUE(seat_id)` 추가 | 좌석 중복 배정은 조건부 UPDATE로 1차, DB 제약으로 2차 방어합니다. |
| `BAGGAGE`에 `UNIQUE(boarding_pass_no)` 추가 | 수하물은 탑승권당 1개라는 범위를 DB 제약으로도 지킵니다. |
| H2는 테스트에서만 사용 | Oracle 설정이 빠졌을 때 H2로 실행되지 않고 오류가 바로 드러나게 합니다. |

## API 목록

### 가상 항공사 API

외부 항공사 시스템을 대신하는 API입니다. 키오스크 서버가 HTTP로 호출합니다.

| 메서드 | 주소 | 설명 | 요청 | 응답 | 에러 |
|---|---|---|---|---|---|
| POST | /mock-airline/reservations/search | 예약 조회 (성은 대소문자 무시). 성이 주소와 접속 기록에 남지 않도록 본문으로 받음 | `{ pnr, lastName }` | `{ pnr, lastName, firstName, baggageAllowanceKg, flightId, flightNo, depAirport, arrAirport, depTime, gate }` | 400 값 누락, 404 예약 없음(`{ code: RESERVATION_NOT_FOUND, message }`) |

### 키오스크 API

| 메서드 | 주소 | 설명 | 요청 | 응답 | 에러 |
|---|---|---|---|---|---|
| POST | /api/checkin/reservations/lookup | 예약 조회와 체크인 가능 여부 확인 (출발 24시간 전 ~ 1시간 전). 이미 체크인한 예약은 오류가 아니라 200 + `checkedIn: true`와 탑승권 번호로 응답하고, 체크인 가능 시간은 확인하지 않음 | `{ pnr, lastName }` | `{ pnr, lastName, firstName, flightId, flightNo, depAirport, arrAirport, depTime, gate, checkedIn, boardingPassNo }` (체크인 전이면 `checkedIn: false`, `boardingPassNo: null`) | 400 INVALID_INPUT, 404 RESERVATION_NOT_FOUND, 422 CHECKIN_NOT_AVAILABLE, 502 AIRLINE_ERROR, 504 AIRLINE_TIMEOUT |
| GET | /api/checkin/flights/{flightId}/seats | 좌석 배치도 조회 (1A~10F 행 번호 순서). 누가 앉았는지(pnr)는 응답하지 않음 | 주소의 `flightId` | `{ flightId, seatRows, seatCols, seats: [{ seatId, seatNo, status }] }` (status: `AVAILABLE` 선택 가능, `ASSIGNED` 배정됨) | 400 INVALID_INPUT, 404 FLIGHT_NOT_FOUND |
| POST | /api/checkin | 체크인 확정과 탑승권 발급. 항공사에서 예약을 다시 확인한 뒤(트랜잭션 밖) 좌석 배정·체크인 기록·탑승권 생성을 한 트랜잭션으로 처리. 201 Created | `{ pnr, lastName, seatId }` | `{ boardingPassNo, lastName, firstName, flightNo, depAirport, arrAirport, depTime, seatNo, gate, boardingTime }` (탑승 시각 = 출발 30분 전) | 400 INVALID_INPUT, 404 RESERVATION_NOT_FOUND, 404 SEAT_NOT_FOUND, 409 ALREADY_CHECKED_IN, 409 SEAT_ALREADY_TAKEN, 422 CHECKIN_NOT_AVAILABLE, 502 AIRLINE_ERROR, 504 AIRLINE_TIMEOUT |
| GET | /api/checkin/boarding-passes/{boardingPassNo} | 탑승권 조회 (탑승권 번호는 짐작하기 어려운 무작위 10자). 예약번호(pnr)는 응답하지 않음 | 주소의 `boardingPassNo` | POST /api/checkin의 응답과 같음 | 404 BOARDING_PASS_NOT_FOUND |
| POST | /api/bagdrop/boarding-passes/verify | 셀프 백드랍 탑승권 확인 (바코드 스캔 대신 번호 입력). 탑승권이 있으면 체크인을 마친 승객. 이미 수하물을 등록했으면 오류가 아니라 `tagNo`로 알려 줌. 예약번호(pnr)는 응답하지 않음 | `{ boardingPassNo }` (앞뒤 공백 제거·대문자로 정리, 영문·숫자 10자리) | `{ boardingPassNo, lastName, firstName, flightNo, depAirport, arrAirport, depTime, seatNo, tagNo }` (수하물 등록 전이면 `tagNo: null`) | 400 INVALID_INPUT, 404 BOARDING_PASS_NOT_FOUND |
| POST | /api/bagdrop/baggages | 셀프 백드랍 수하물 등록·태그 발급 (저울 대신 무게 입력, 탑승권당 1개). 무료 수하물 허용량은 체크인 때 저장한 예약번호·성으로 항공사 API에서 받음(트랜잭션 밖). 허용량 이하(같은 무게 포함)면 저장하고 태그 번호(수하물 번호로 만든 숫자 10자리) 발급, 초과하면 저장하지 않음. 201 Created | `{ boardingPassNo, weightKg }` (무게는 0.1~99.9kg, 소수 첫째 자리까지) | `{ tagNo, weightKg, baggageAllowanceKg, lastName, firstName, flightNo, depAirport, arrAirport }` | 400 INVALID_INPUT, 404 BOARDING_PASS_NOT_FOUND, 404 RESERVATION_NOT_FOUND, 409 BAGGAGE_ALREADY_REGISTERED, 422 OVERWEIGHT(초과 무게 안내), 502 AIRLINE_ERROR, 504 AIRLINE_TIMEOUT |

에러 응답 형식은 `{ "code": "RESERVATION_NOT_FOUND", "message": "예약을 찾을 수 없습니다. 예약번호와 성을 확인해 주세요." }`입니다. JSON이 아닌 요청은 415 UNSUPPORTED_MEDIA_TYPE, 예상하지 못한 오류는 500 INTERNAL_ERROR로 응답합니다.

## 테스트

`./gradlew test`로 실행합니다. 테스트는 Oracle 호환 모드의 H2(`MODE=Oracle`)를 쓰고, H2와 Oracle이 다르게 동작할 수 있는 검증은 실제 Oracle에서도 실행해 확인합니다.

| 검증 | 방법 | 결과 |
|---|---|---|
| 좌석 동시 선택 | 스레드 10개가 `CountDownLatch`로 동시에 출발해 같은 빈 좌석(ZZ101 8C)을 각자 다른 예약번호로 배정 요청 (`SeatConcurrencyTest`) | 성공 1건, `SEAT_ALREADY_TAKEN` 9건, 좌석에는 성공한 예약번호만 남음. H2와 Oracle AI Database 26ai Free에서 같은 결과. 조건부 UPDATE의 `status = 'AVAILABLE'` 조건을 빼면 10건 모두 성공하고 마지막 예약번호로 덮어써지는 것을 확인 |

실제 Oracle에서 실행할 때는 `.env`를 읽은 뒤 접속 정보를 환경 변수로 덮어씁니다 (테스트를 시작할 때 `schema.sql`·`data.sql`이 다시 실행되어 데이터가 초기화됩니다).

```bash
set -a; . ./.env; set +a
SPRING_DATASOURCE_URL=jdbc:oracle:thin:@//localhost:1521/FREEPDB1 \
SPRING_DATASOURCE_USERNAME=$APP_USER SPRING_DATASOURCE_PASSWORD=$APP_USER_PASSWORD \
./gradlew test --tests '*SeatConcurrencyTest' --rerun
```

## 트러블슈팅

| 날짜 | 문제 | 해결 |
|---|---|---|
| 2026-11-24 | JAVA_HOME이 잡히지 않아 Gradle JVM 오류 | JDK 홈 경로로 `JAVA_HOME`을 다시 지정 |
| 2026-11-25 | `data.sql` 추가 후 테스트에서 시퀀스를 찾지 못함 | 테스트 프로필에서 H2를 Oracle 모드로 지정 |
| 2026-11-25 | 항공사 연계가 실패해도 서버 로그에 원인이 남지 않음 | 실패 처리에 `log.warn`을 추가하고 개인정보가 들어갈 수 있는 내용은 제외 |

자세한 내용은 [docs/troubleshooting.md](docs/troubleshooting.md)에 있습니다.

## 단순화한 부분

- 항공사 시스템은 같은 애플리케이션 안의 가상 항공사 API로 대신합니다. 키오스크는 이 API를 HTTP로 호출합니다.
- 바코드 스캐너와 저울은 화면 입력으로, 프린터는 화면 표시로 대신합니다.
- 예약 1건은 승객 1명, 편도 항공편 1구간입니다.
- 실제 IATA 규격을 따르지 않습니다.
- 항공사가 주는 출발 시각에는 시간대 정보가 없습니다. 키오스크가 출발 공항에 있다고 보고, 출발 시각과 키오스크 시각을 모두 한국 시각(Asia/Seoul)으로 계산합니다.
