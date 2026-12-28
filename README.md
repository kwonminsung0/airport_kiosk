# 셀프체크인·셀프백드랍 미니 키오스크 시스템

공항 키오스크의 셀프체크인과 셀프백드랍 흐름을 작은 규모로 구현하는 개인 프로젝트입니다.

▶ **[시연 영상 보기 (YouTube, 2분 32초)](https://youtu.be/gMaaprBC_Gw)** — 예약 조회 → 좌석·탑승권 → 이미 체크인 → 같은 좌석 동시 선택 → 무게 초과 → 태그 발급 → 연계 타임아웃

영상은 1차 완성본(v1.0) 기준입니다. 이후 추가한 운항 상태 표시와 김포 → 제주 노선은 아래 [화면 캡처](#주요-기능과-흐름)에서 볼 수 있습니다.

공항 셀프체크인·셀프백드랍 플랫폼과 항공사 및 공항공사 시스템 연계 업무를 직접 만들어 보며 이해하기 위해 시작했습니다.

- **셀프 체크인**: 예약 조회 → 좌석 선택 → 체크인 확정 → QR 탑승권
- **셀프 백드랍**: 탑승권 확인 → 수하물 무게 판정 → 태그 발급
- **항공사 시스템 연계**: 가상 항공사 API를 HTTP로 호출하고, 호출마다 연계 이력을 남기며, 장애(502)·지연(504)을 구분해 안내
- **공항공사 시스템 연계**: 한국공항공사 실시간 운항정보 API로 운항 상태를 확인해 결항이면 체크인을 막고(422), 연계에 실패해도 체크인은 계속

## 목차

1. [기술 스택](#기술-스택)
2. [개발 방식](#개발-방식)
3. [실행 방법](#실행-방법)
4. [주요 기능과 흐름](#주요-기능과-흐름)
5. [ERD](#erd)
6. [API 목록](#api-목록)
7. [테스트](#테스트)
   - [동시성·장애 검증](#동시성장애-검증)
8. [트러블슈팅](#트러블슈팅)
9. [단순화한 부분](#단순화한-부분)

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| 언어 | Java 17 |
| 프레임워크 | Spring Boot 4.0.10 |
| DB 접근 | MyBatis Spring Boot Starter 4.0.1 (XML 매퍼) |
| DB | Oracle AI Database 26ai Free (23.26.4, 컨테이너) |
| 테스트 DB | H2 (`MODE=Oracle`) |
| 빌드 | Gradle - Groovy |
| 화면 | HTML, CSS, Vanilla JS (CSS 프레임워크·웹폰트 없음), QR 표시는 qrcode-generator 2.0.4 (CDN, SRI 무결성 검사) |
| 항공사 연계 | Spring `RestClient` (연결 1초·읽기 3초 타임아웃) |
| 공항공사 연계 | Spring `RestClient` (연결 1초·읽기 2초 타임아웃), 한국공항공사 실시간 운항정보 API |
| 테스트 | JUnit 5, Mockito, Spring Boot Test |

## 개발 방식

Claude Code를 보조 도구로 사용했습니다. 요구사항 정의, 설계 결정, 코드 검토, 테스트 확인은 직접 하고, 모든 코드는 직접 설명할 수 있는 범위로만 반영했습니다.

- **기능 단위 진행**: 기능마다 GitHub 이슈 → `feature/{이슈번호}-{기능명}` 브랜치 → PR → 리뷰 → 병합(merge commit) 순서로 진행했습니다. 커밋 하나에는 의미 있는 변화 하나만 담았습니다.
- **커밋 전 확인**: 실패하는 테스트를 먼저 쓰고 구현했습니다. 코드를 일부러 틀리게 바꿔(변형) 테스트가 잡는지 확인한 뒤 되돌렸습니다. 오류 경로까지 실제 Oracle에서 띄운 앱으로 확인했습니다.
- **기록**: 설계 결정과 그 이유, 겪은 문제와 해결 과정을 개발 기록으로 남겼습니다. 공개용 요약은 [트러블슈팅](#트러블슈팅)에 있습니다.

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

### 실제 운항정보 API 사용 (선택)

인증키가 없어도 그대로 실행됩니다. 기본 설정은 같은 애플리케이션 안의 [가상 공항공사 API](#가상-공항공사-api)를 부릅니다. 실제 한국공항공사 API를 부르려면 아래처럼 설정합니다.

1. [공공데이터포털](https://www.data.go.kr)에서 "한국공항공사_실시간 항공기 운항정보 검색_GW"(15160195)를 활용신청하고 일반 인증키를 받습니다.
2. `.env`에서 아래 두 줄의 맨 앞 `#`을 지우고 키를 넣습니다. 두 줄이 없으면 추가합니다.

   ```properties
   KAC_BASE_URL=https://apis.data.go.kr/B551178/flight-search
   KAC_SERVICE_KEY=포털에서_받은_인증키
   ```

3. 애플리케이션을 다시 시작합니다.

- 주소는 End Point까지만 씁니다. `/info`는 코드가 붙입니다.
- 인증키는 이미 인코딩된 값(`%2B`, `%3D` 등)입니다. 고치지 않고 그대로 넣습니다.
- 값 뒤에 같은 줄로 `#` 설명을 붙이지 않습니다. 설명까지 값으로 읽힙니다.
- 가상 API로 돌아가려면 두 줄을 다시 주석으로 만듭니다. 값만 지우면 기본 주소 대신 빈 주소가 됩니다.
- 키를 넣으면 예약 조회와 체크인 확정 때 실제 운항 상태를 확인하고(API 응답의 `flightStatus`), 셀프 체크인 화면에 보여 줍니다([화면 표시](#운항-상태-화면-표시)).
- 실제 API의 응답 시간은 2026-12-22 실측 42~323ms(7회)였습니다(앱 호출 6회의 `elapsed_ms`와 직접 호출 1회). 읽기 제한 시간 2초에 충분한 여유가 있어 그대로 둡니다.

### 설정 (`application.yml`)

| 항목 | 기본값 | 설명 |
|---|---|---|
| `airline.base-url` | `http://localhost:8080/mock-airline` | 연계할 항공사 API 주소 |
| `airline.connect-timeout` | `1s` | 항공사 서버 연결 제한 시간 |
| `airline.read-timeout` | `3s` | 항공사 응답을 기다리는 제한 시간. 넘으면 504 `AIRLINE_TIMEOUT` |
| `kac.base-url` | `http://localhost:8080/mock-kac` | 연계할 공항공사 운항정보 API 주소. `.env`의 `KAC_BASE_URL`로 바꿈 |
| `kac.service-key` | (빈 값) | 공공데이터포털 인증키. `.env`의 `KAC_SERVICE_KEY`에만 둠 |
| `kac.airport-code` | `GMP` | 키오스크가 설치된 공항. 이 공항에서 출발하는 편만 조회 |
| `kac.connect-timeout` | `1s` | 공항공사 서버 연결 제한 시간 |
| `kac.read-timeout` | `2s` | 공항공사 응답을 기다리는 제한 시간. 넘으면 운항 상태는 `UNKNOWN`(확인 불가) |
| `mock.airline.delay-ms` | `0` | 가상 항공사가 응답하기 전에 기다리는 시간(ms). 연계 타임아웃 확인용 |
| `mock.kac.status` | `NORMAL` | 가상 공항공사가 응답할 운항 상태: `NORMAL`(정상) · `DELAYED`(지연, 변경 시각 있음) · `DELAYED_NO_TIME`(지연, 변경 시각 미정) · `CANCELLED`(결항) |
| `mock.kac.delay-ms` | `0` | 가상 공항공사가 응답하기 전에 기다리는 시간(ms). 연계 타임아웃 확인용 |
| `checkin.open-before` / `checkin.close-before` | `24h` / `1h` | 체크인 가능 시간 (출발 24시간 전 ~ 1시간 전) |
| `checkin.boarding-before` | `30m` | 탑승 시작 시각 (출발 30분 전, 탑승권에 표시) |

연계 타임아웃을 화면에서 확인하려면 지연을 `read-timeout`보다 길게 주고 실행합니다. 예약 조회가 3초 뒤 "항공사 시스템의 응답이 늦습니다…"로 끝나고, 연계 로그에는 실패(N)로 남습니다.

```bash
./gradlew bootRun --args='--mock.airline.delay-ms=4000'
```

결항·지연·운항 정보 확인 불가는 가상 공항공사의 설정으로 재현합니다. `ABC123` / `KIM`으로 예약을 조회하면 결항은 422 `FLIGHT_CANCELLED` 안내, 지연은 변경 시각, 응답 지연은 2초 뒤 "운항 정보 확인 불가"가 화면에 보입니다. `.env`에 실제 API 주소를 넣었다면 `--kac.base-url=http://localhost:8080/mock-kac`를 함께 줍니다.

```bash
./gradlew bootRun --args='--mock.kac.status=CANCELLED'
./gradlew bootRun --args='--mock.kac.status=DELAYED'
./gradlew bootRun --args='--mock.kac.delay-ms=3000'
```

### 시연 데이터

시작 화면 `http://localhost:8080`에서 아래 값으로 확인할 수 있습니다. 편명과 이름은 모두 가상입니다.

| 예약번호 / 성 | 항공편 | 확인할 수 있는 것 |
|---|---|---|
| `ABC123` / `KIM`, `DEF456` / `LEE` | ZZ101 (출발 5시간 후) | 정상 체크인, 허용량 23kg |
| `GHI789` / `PARK` | ZZ101 | 정상 체크인, 허용량 15kg (백드랍 초과 무게 확인용) |
| `JKL012` / `CHOI` | ZZ102 (출발 30분 후) | 체크인 마감 후 422 |
| `MNO345` / `JUNG` | ZZ103 (출발 30시간 후) | 체크인 시작 전 422 |
| `STU111` / `YOON`, `VWX222` / `KANG`, `YZA333` / `HAN` | ZZ101 | 이미 체크인한 승객. 조회하면 탑승권 보기 |

이미 체크인한 승객의 탑승권 번호는 `H7KQ3XW2PA`(STU111), `M4TZ8RD6NE`(VWX222), `B9VC5GJ3LY`(YZA333)이며, 셀프 백드랍 확인에 쓸 수 있습니다.

- 출발 시각은 **앱을 시작한 시각을 기준으로** 정해집니다. ZZ101은 출발 1시간 전에 체크인이 마감되므로, 앱을 4시간 넘게 켜 두면 조회가 422로 끝납니다. 앱을 다시 시작하면 시각이 새로 정해지고 데이터도 처음 상태로 돌아갑니다.

## 주요 기능과 흐름

화면 캡처는 모두 1440×900 크기에 시연 데이터로 찍었습니다. 기준 화면 크기는 가로형 키오스크(1920×1080)이고, 노트북 화면에서도 같은 배치로 보입니다. 출발 시각은 앱을 시작한 시각으로 정해지므로, 따로 실행해 찍은 화면끼리는 시각이 다를 수 있습니다.

![시작 화면](docs/images/01-start.png)

### 셀프 체크인 흐름도

```mermaid
flowchart TD
    A["예약번호·성 입력"] --> B{"항공사 API로 예약 조회"}
    B -- "예약 없음" --> E1["404 RESERVATION_NOT_FOUND"]
    B -- "장애·지연" --> E2["502 AIRLINE_ERROR / 504 AIRLINE_TIMEOUT"]
    B -- "예약 있음" --> C{"이미 체크인했나?"}
    C -- "예" --> P1["기존 탑승권 보기<br>(운항 상태도 함께 응답, 결항이어도 오류 아님)"]
    C -- "아니오" --> D{"체크인 가능 시간인가?<br>출발 24시간 전 ~ 1시간 전"}
    D -- "아니오" --> E3["422 CHECKIN_NOT_AVAILABLE<br>시작 시각 또는 카운터 문의 안내"]
    D -- "예" --> K{"공항공사 API로 운항 상태 확인"}
    K -- "결항" --> E6["422 FLIGHT_CANCELLED<br>카운터 문의 안내"]
    K -- "정상 · 지연(변경 시각) · 확인 불가" --> S["좌석 선택"]
    S --> F["확정: 항공사에서 예약 다시 확인<br>→ 이미 체크인 → 시간 → 운항 상태 (조회와 같은 순서)"]
    F --> T["한 트랜잭션<br>좌석 배정 → 체크인 기록 → 탑승권 생성"]
    T -- "좌석을 먼저 배정받은 승객이 있음" --> E4["409 SEAT_ALREADY_TAKEN<br>좌석 화면으로 돌아가 다시 선택"]
    T -- "같은 예약이 먼저 체크인됨" --> E5["409 ALREADY_CHECKED_IN<br>다시 조회하면 탑승권 보기"]
    T -- "성공" --> P2["QR 탑승권"]
```

### 예약 조회

1. 시작 화면에서 [셀프 체크인 시작]을 누르고 예약번호와 영문 성을 입력합니다.
2. 키오스크 서버가 가상 항공사 API를 HTTP로 호출해 예약과 항공편을 확인하고, 호출 결과를 연계 로그에 남깁니다.
3. 이미 체크인했는지 확인합니다. 이미 체크인한 예약은 오류가 아니라 상태로 보고, 체크인 가능 시간을 확인하지 않고 기존 탑승권 번호를 돌려줍니다.
   체크인 전이면 체크인 가능 시간(출발 24시간 전 ~ 1시간 전)인지 확인합니다.
4. 체크인 가능 시간이면 공항공사 운항정보 API로 운항 상태를 확인합니다. 결항이면 422로 막고, 지연이면 변경 시각을 함께 응답하며, 연계에 실패하면 `UNKNOWN`으로 응답하고 계속합니다. 이미 체크인한 예약도 운항 상태를 함께 응답합니다([공항공사 운항정보 연계](#공항공사-운항정보-연계)).
5. 체크인할 수 있으면 예약 정보와 운항 상태를 보여 줍니다. 이미 체크인한 예약이면 안내와 [탑승권 보기]를 보여 주고, 누르면 발급된 탑승권 화면으로 이동합니다. 이미 체크인한 예약이 결항이면 안내에 항공사 카운터 문의를 덧붙입니다. 체크인 시작 전이면 시작 시각을, 마감 후면 항공사 카운터 문의를 안내합니다.

| 예약 조회 | 이미 체크인한 예약 조회 |
|---|---|
| ![예약 조회 화면](docs/images/02-lookup.png) | ![이미 체크인한 예약 조회 화면](docs/images/06-lookup-checked-in.png) |

### 좌석 선택

1. 예약 조회 화면에서 '다음'을 누르면 항공편의 좌석 배치도를 불러옵니다. 이미 배정된 좌석은 고를 수 없습니다.
2. 좌석을 고르면 '다음'이 켜지고, 누르면 확정 화면으로 이동합니다. 조회할 때 받은 운항 상태를 좌석·확정 화면의 예약 정보에도 보여 줍니다.

![좌석 선택 화면](docs/images/03-seat.png)

### 체크인 확정

1. 확정 화면에서 고른 좌석과 예약 정보를 확인하고 [체크인하기]를 누릅니다. 응답을 기다리는 동안 버튼을 끄고 이동 링크를 숨겨 두 번 요청하지 않게 합니다.
2. 서버는 항공사에서 예약을 다시 확인하고, 조회와 같은 순서(이미 체크인 → 체크인 가능 시간 → 운항 상태)로 다시 확인한 뒤 좌석 배정·체크인 기록·탑승권 생성을 한 트랜잭션으로 처리합니다. 항공사·공항공사 호출은 트랜잭션 밖에서 끝내, 외부 응답을 기다리는 동안 DB 연결을 잡고 있지 않습니다. 결항이면 트랜잭션을 시작하지 않고 422로 끝납니다(화면만 막으면 확정 요청을 직접 보내 우회할 수 있으므로 서버가 다시 막습니다).
3. 그사이 다른 승객이 같은 좌석을 먼저 배정받았으면(409 SEAT_ALREADY_TAKEN) 좌석 화면으로 돌아가 배치를 다시 불러오고, 안내를 하단 띠에 한 번 보여 줍니다.
4. 그사이 다른 곳에서 체크인했으면(409 ALREADY_CHECKED_IN) 조회 화면으로 돌아가, 다시 조회하면 탑승권을 볼 수 있다고 안내합니다.
5. 그사이 결항됐으면(422 FLIGHT_CANCELLED) 서버 문구를 보여 주고 운항 상태를 '결항'으로 바꿉니다. 다시 눌러도 결과가 같으므로 저장값을 지우고 '처음으로'만 남깁니다.

![체크인 확정 화면](docs/images/04-confirm.png)

### 탑승권

1. 체크인이 끝나면 예약 저장값을 지우고 탑승권 번호와 운항 상태만 남긴 뒤 탑승권 화면으로 이동합니다. 확정 화면은 방문 기록에서 빠지므로 뒤로 가기로 다시 체크인할 수 없습니다.
2. 탑승권 화면은 이름·구간·편명·출발 시각·좌석·게이트·탑승 시각(출발 30분 전)과 탑승권 번호를 담은 QR을 보여 줍니다. QR 라이브러리를 불러오지 못하면 탑승권 번호 글자만 보여 줍니다.
3. 출발 시각 옆에 운항 상태를 보여 줍니다. 탑승권 조회 API는 공항공사를 부르지 않으므로 예약 조회나 체크인 확정 때 받은 상태를 씁니다. 지연이면 "탑승 시각도 바뀔 수 있습니다."를, 결항이면 카운터 문의를 한 줄로 안내하고, 결항일 때는 "탑승구에서 이 QR을 보여 주세요."를 숨깁니다.
4. 키오스크는 여러 승객이 함께 쓰므로 '처음으로'를 누르거나 조회 화면에 들어오면 저장값을 지웁니다. 뒤로 가기로 되살아난 화면은 새로 불러와 이전 승객 정보가 보이지 않게 합니다.

![QR 탑승권 화면](docs/images/05-boarding-pass.png)

### 셀프 백드랍

```mermaid
flowchart TD
    A["탑승권 번호 입력"] --> B{"탑승권이 있나?"}
    B -- "없음" --> E1["404 BOARDING_PASS_NOT_FOUND"]
    B -- "이미 수하물 등록" --> G["태그 번호 안내"]
    B -- "있음" --> C["무게 입력 0.1 ~ 99.9kg"]
    C --> R{"이미 등록했나?"}
    R -- "예" --> E4["409 BAGGAGE_ALREADY_REGISTERED"]
    R -- "아니오" --> D{"항공사 API로 허용량 조회"}
    D -- "장애·지연" --> E2["502 / 504, 저장하지 않음"]
    D -- "허용량 받음" --> F{"무게 ≤ 허용량?"}
    F -- "아니오" --> E3["422 OVERWEIGHT<br>초과 무게 안내, 저장하지 않음"]
    F -- "예" --> H["수하물 저장 + 숫자 10자리 태그 발급"]
    H -- "동시 요청이 먼저 저장됨 (UNIQUE 위반)" --> E4
```

1. 탑승권 번호를 입력하면(바코드 스캔 대신) 탑승권이 있는지 확인합니다. 탑승권은 체크인 때만 생기므로, 있으면 체크인을 마친 승객입니다. 이미 수하물을 등록했으면 오류가 아니라 태그 번호를 함께 알려 줍니다.
2. 무게를 입력하면(저울 대신, 0.1~99.9kg) 키오스크 서버가 체크인 때 저장한 예약번호·성으로 가상 항공사 API를 호출해 무료 수하물 허용량을 받고, 호출 결과를 연계 로그에 남깁니다.
3. 무게가 허용량 이하(같은 무게 포함)면 수하물을 저장하고 숫자 10자리 태그 번호를 발급합니다. 넘으면 저장하지 않고 초과 무게(예: "허용량(23kg)을 2.5kg 초과")와 카운터 문의를 안내합니다.
4. 수하물은 탑승권당 1개입니다. 이미 등록한 탑승권은 항공사를 부르기 전에 막고, 같은 탑승권으로 동시에 요청해도 DB의 UNIQUE 제약으로 한 번만 저장됩니다.
5. 항공사 시스템에 오류가 있거나(502) 응답이 늦으면(504) 저장하지 않고, 잠시 후 다시 시도하거나 카운터로 문의하도록 안내합니다.

화면은 탑승권 확인 → 무게 입력 → 수하물 태그 순서로 진행합니다.

1. 시작 화면에서 [셀프 백드랍 시작]을 누르고 탑승권 번호를 입력합니다. 확인되면 승객·항공편 정보와 '다음'을 보여 줍니다. 이미 수하물을 등록한 탑승권이면 하단 띠에 안내와 [태그 보기]를 보여 주고, 누르면 태그 화면에서 태그 번호를 볼 수 있습니다.
2. 무게 화면에서 무게를 입력하고 [등록]을 누릅니다. 입력칸은 터치 화면에서 숫자 키패드가 뜨게 하고, 입력한 글자를 바꾸지 않고 그대로 보내 형식 검사는 서버가 합니다. 응답을 기다리는 동안 버튼을 끄고 '처음으로'를 숨겨, 등록은 됐는데 태그를 보지 못하는 일이 없게 합니다.
3. 허용량을 넘으면(422) 서버 문구로 초과 무게를 보여 주고, 입력값을 그대로 둔 채 짐을 줄여 다시 입력할 수 있습니다. 형식 오류(400)와 항공사 장애(502·504)도 다시 보낼 수 있습니다. 그사이 다른 곳에서 먼저 등록했으면(409) 처음 화면에서 탑승권을 다시 확인하면 태그를 볼 수 있다고 안내합니다.
4. 등록이 끝나면 태그 화면으로 이동해 태그 번호와 승객·항공편, 무게·허용량(예: 18.5kg / 허용량 23kg)을 보여 줍니다. 무게 화면은 방문 기록에서 빠지므로 뒤로 가기로 다시 등록할 수 없습니다. 이미 등록한 탑승권으로 왔으면 무게·허용량은 보여 주지 않습니다.
5. 화면 사이 값은 등록에 쓰는 값과 태그 화면에 보여 줄 값을 나눠 저장합니다. 탑승권 확인 화면에 들어올 때와 '처음으로'를 누를 때 둘 다 지우고, 등록이 끝나면 등록에 쓰는 값을 지웁니다. 저장값 없이 무게·태그 화면에 들어오면 탑승권 확인 화면으로 보냅니다.

| 탑승권 확인 | 무게 입력 (허용량 초과 422) | 수하물 태그 |
|---|---|---|
| ![셀프 백드랍 탑승권 확인 화면](docs/images/07-bagdrop-verify.png) | ![허용량 초과 안내가 보이는 무게 입력 화면](docs/images/08-weight-overweight.png) | ![수하물 태그 화면](docs/images/09-baggage-tag.png) |

### 항공사 연계

키오스크 서버는 예약 조회, 체크인 확정(예약 재확인), 수하물 등록(허용량 조회) 때 가상 항공사 API를 호출합니다. 키오스크 코드는 항공사 테이블을 직접 읽지 않고, 반드시 연계 클라이언트(`AirlineClient`)로 HTTP 호출합니다.

```mermaid
sequenceDiagram
    participant K as 키오스크 화면
    participant S as 키오스크 서버 (AirlineClient)
    participant A as 가상 항공사 API
    participant L as INTERFACE_LOG
    K->>S: 예약 조회 / 체크인 확정 / 수하물 등록
    S->>A: POST /mock-airline/reservations/search<br>{ pnr, lastName } (성은 주소가 아니라 본문으로)
    alt 3초 안에 응답
        A-->>S: 200 예약·항공편 또는 404 예약 없음
        S->>S: 응답 값 검사 (필수값, 예약번호 일치, 저장 컬럼 길이, 허용량 0 이상)
    else 3초 안에 응답 없음
        S->>S: 읽기 타임아웃
    end
    S->>L: 연계명, 요청 요약, 결과 코드, 성공 여부, 소요 시간(ms)<br>(별도 트랜잭션이라 본 처리가 롤백돼도 남음)
    S-->>K: 다음 단계 또는 { code, message }
```

| 항공사 호출 결과 | 연계 로그 (결과 코드 / 성공 여부) | 키오스크 응답 |
|---|---|---|
| 200, 응답 값 정상 | `200` / Y | 다음 단계 진행 |
| 404 예약 없음 (`RESERVATION_NOT_FOUND` 본문) | `404` / Y (장애가 아니므로 성공) | 404 `RESERVATION_NOT_FOUND` |
| 그 밖의 404·5xx, 응답 형식·값 오류, 연결 실패 | 상태 코드 또는 `ERROR` / N | 502 `AIRLINE_ERROR` |
| 읽기 타임아웃 (`airline.read-timeout` 3s) | `TIMEOUT` / N | 504 `AIRLINE_TIMEOUT` |

서버 로그에는 실패 원인을 남기되, 이름·응답 본문처럼 개인정보가 들어갈 수 있는 값은 남기지 않습니다.

### 공항공사 운항정보 연계

키오스크 서버는 예약 조회와 체크인 확정 때 한국공항공사 실시간 운항정보 API로 운항 상태를 확인합니다. 기본 설정은 같은 애플리케이션 안의 가상 공항공사 API를 부르고, `.env`에 실제 주소와 인증키를 넣으면 실제 API를 부릅니다([실행 방법](#실제-운항정보-api-사용-선택)). 키오스크 코드는 연계 클라이언트(`KacFlightClient`)로만 HTTP 호출합니다.

- 탑승권·화면에는 가상 항공사 편명(ZZ101)을 쓰고, 운항 상태 조회에만 `FLIGHT.ops_flight_no`의 실제 운항 편명(KE1013)을 씁니다. 공동운항의 판매 편명·운항 편명과 같은 구조입니다.
- **항공사 연계는 필수, 공항공사 연계는 부가 정보입니다.** 예약 정보가 없으면 체크인할 수 없으므로 항공사 연계가 실패하면 502/504로 막습니다. 운항 상태는 없어도 체크인할 수 있으므로 공항공사 연계가 실패하면 `UNKNOWN`(확인 불가)으로 응답하고 계속합니다.

```mermaid
sequenceDiagram
    participant K as 키오스크 화면
    participant S as 키오스크 서버 (KacFlightClient)
    participant DB as FLIGHT / INTERFACE_LOG
    participant A as 공항공사 운항정보 API
    K->>S: 예약 조회 / 체크인 확정
    Note over S: 항공사 확인 → 이미 체크인 → 체크인 가능 시간을 통과한 뒤
    S->>DB: 운항 편명 조회 (ops_flight_no)
    alt 운항 편명 없음
        S->>S: 호출하지 않고 UNKNOWN (연계 로그 없음)
    else 운항 편명 있음
        S->>A: GET /info?serviceKey=…&schFln=KE1013&schAirCode=GMP&schIOType=O&type=json
        alt 2초 안에 응답
            A-->>S: 운항 상태(rmkKor), 예정·변경 시각(std·etd)
        else 2초 안에 응답 없음
            S->>S: 읽기 타임아웃 → UNKNOWN
        end
        S->>DB: 연계명, 운항 편명, 결과 코드, 성공 여부, 소요 시간(ms) (인증키는 남기지 않음)
    end
    S-->>K: flightStatus { status, changedTime } 또는 422 FLIGHT_CANCELLED
```

**검사 순서:** 항공사 예약 확인 → 이미 체크인 → 체크인 가능 시간 → 운항 상태

| 상황 | 예약 조회 | 체크인 확정 |
|---|---|---|
| 이미 체크인 + 결항 | 200 + 탑승권 번호 + `flightStatus.status: CANCELLED` (이미 체크인은 오류가 아니라 상태) | 409 `ALREADY_CHECKED_IN` (공항공사 호출 안 함) |
| 체크인 시간 밖 + 결항 | 422 `CHECKIN_NOT_AVAILABLE` (공항공사 호출 안 함) | 같음 |
| 체크인 가능 + 결항 | 422 `FLIGHT_CANCELLED` | 422 `FLIGHT_CANCELLED` (트랜잭션 시작 전) |

결항을 맨 앞에서 보지 않는 이유: 실제 API는 날짜를 지정할 수 없어 **오늘** 같은 편명의 상태만 줍니다. 출발까지 24시간 넘게 남은 예약에서 결항을 먼저 보면, 오늘 같은 편명의 결항으로 다른 날 승객을 잘못 막을 수 있습니다.

| 공항공사 호출 결과 | 연계 로그 (결과 코드 / 성공 여부) | 운항 상태 |
|---|---|---|
| `rmkKor`가 비어 있음(수속 전) 또는 수속중·탑승중·출발 등 | `00` / Y | `NORMAL` |
| `rmkKor` "지연" | `00` / Y | `DELAYED` + 변경 시각(`etd`, 없으면 null) |
| `rmkKor` "결항" (실제 응답에서 확인하지 못한 가정한 글자) | `00` / Y | `CANCELLED` |
| 목록에 없는 `rmkKor` | `00` / Y (값은 경고 로그로 남김) | `UNKNOWN` |
| 요청한 편명의 결과 없음 | `00` / N | `UNKNOWN` |
| 인증 오류 등 게이트웨이 오류 | `returnReasonCode`(예: `30`) / N | `UNKNOWN` |
| 그 밖의 HTTP 오류, 응답 형식 이상, 연결 실패 | 상태 코드 또는 `ERROR` / N | `UNKNOWN` |
| 읽기 타임아웃 (`kac.read-timeout` 2s) | `TIMEOUT` / N | `UNKNOWN` |

- 상태는 `rmkKor`로만 판단하고, `std`와 `etd`의 차이로 지연을 판단하지 않습니다. 2026-12-22 실제 응답의 KE1013은 `std` 0630, `etd` 0647이었지만 `rmkKor`는 "출발"이라 `NORMAL`로 응답했습니다.
- 공공데이터포털 인증키는 이미 인코딩된 값이라 공항공사 요청 주소는 다시 인코딩하지 않습니다(`%`가 `%25`로 바뀌면 인증 오류). 통신 오류 메시지에는 키가 든 요청 주소가 담기므로, 서버 로그에는 예외 종류 이름만 남깁니다.
- 2026-12-22 실제 API 확인: 실측 42~323ms(7회), `Content-Type: application/json`, 연계 로그 `00` / Y, 앱 로그·연계 로그에 인증키 0건.

#### 운항 상태 화면 표시

조회·좌석·확정·탑승권 화면에 같은 글자로 보여 줍니다. 색만으로 구분하지 않고 항상 글자를 함께 씁니다.

| 운항 상태 | 화면 글자 | 승객이 할 수 있는 일 |
|---|---|---|
| `NORMAL` | 정상 | 체크인 진행 |
| `DELAYED` | 지연 (변경 시각 15:35) / 지연 (변경 시각 미정) | 체크인 진행. 탑승권에 "탑승 시각도 바뀔 수 있습니다." 안내 |
| `UNKNOWN` | 운항 정보 확인 불가 | 체크인 진행 |
| `CANCELLED` | 체크인 전: 화면 위 한 줄 "결항된 항공편입니다. 항공사 카운터로 문의해 주세요."<br>이미 체크인: 결항 | 체크인 불가. 이미 체크인한 승객은 탑승권을 볼 수 있고 카운터 문의를 안내 |

| 지연 탑승권 | 확인 불가 (체크인은 계속) |
|---|---|
| ![변경 시각과 안내가 보이는 지연 탑승권 화면](docs/images/13-boarding-pass-delayed.png) | ![운항 정보 확인 불가가 보이는 예약 조회 화면](docs/images/10-lookup-unknown.png) |

| 결항 (예약 조회 422) | 확정하는 사이 결항 (체크인 확정 422) |
|---|---|
| ![결항 안내가 보이는 예약 조회 화면](docs/images/11-lookup-cancelled.png) | ![결항 안내가 보이고 처음으로만 남은 체크인 확정 화면](docs/images/12-confirm-cancelled.png) |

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
        VARCHAR2(10) ops_flight_no "운항 편명, 공항공사 운항정보 조회용 (NULL 가능)"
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

| 메서드 | 주소 | 설명 |
|---|---|---|
| POST | /mock-airline/reservations/search | 예약 조회 |

#### POST /mock-airline/reservations/search

예약 조회 (성은 대소문자 무시)

- 요청: `{ pnr, lastName }`
- 응답 200: `{ pnr, lastName, firstName, baggageAllowanceKg, flightId, flightNo, depAirport, arrAirport, depTime, gate }`
- 에러: 400 값 누락 · 404 예약 없음(`{ code: RESERVATION_NOT_FOUND, message }`)
- 참고: 성이 주소와 접속 기록에 남지 않도록 본문으로 받음

### 가상 공항공사 API

공항공사 운항정보 API를 대신하는 API입니다. 응답 구조는 실제 API와 같고, 인증키는 검사하지 않습니다.

| 메서드 | 주소 | 설명 |
|---|---|---|
| GET | /mock-kac/info | 운항 편명으로 운항 상태 조회 |

#### GET /mock-kac/info

운항 편명으로 운항 상태 조회 (상태는 `mock.kac.status` 설정값)

- 요청: `?schFln=KE1013&schAirCode=GMP&schIOType=O` (`schFln` 필수)
- 응답 200: `{ response: { header: { resultCode, resultMsg }, body: { numOfRows, pageNo, totalCount, items: { item: [{ airFln, std, etd, io, line, rmkKor, rmkEng, city, airport }] } } } }`
- 에러: 400 `schFln` 누락
- 참고: `std`(예정)와 `etd`(변경)는 `HHmm`. 정상이면 `rmkKor`가 null이고, `etd`는 `DELAYED`일 때만 예정 시각 + 30분. 해당 편이 없으면 오류가 아니라 `item`이 빈 배열. "결항" 글자는 실제 응답에서 확인하지 못한 가정한 값

### 키오스크 API

| 메서드 | 주소 | 설명 |
|---|---|---|
| POST | /api/checkin/reservations/lookup | 예약 조회와 체크인 가능 여부·운항 상태 확인 |
| GET | /api/checkin/flights/{flightId}/seats | 좌석 배치도 조회 |
| POST | /api/checkin | 체크인 확정과 탑승권 발급 |
| GET | /api/checkin/boarding-passes/{boardingPassNo} | 탑승권 조회 |
| POST | /api/bagdrop/boarding-passes/verify | 셀프 백드랍 탑승권 확인 |
| POST | /api/bagdrop/baggages | 셀프 백드랍 수하물 등록·태그 발급 |

#### POST /api/checkin/reservations/lookup

예약 조회와 체크인 가능 여부 확인 (출발 24시간 전 ~ 1시간 전)

- 요청: `{ pnr, lastName }`
- 응답 200: `{ pnr, lastName, firstName, flightId, flightNo, depAirport, arrAirport, depTime, gate, checkedIn, boardingPassNo, flightStatus: { status, changedTime } }` (체크인 전이면 `checkedIn: false`, `boardingPassNo: null`). `status`는 `NORMAL` · `DELAYED` · `CANCELLED` · `UNKNOWN`, `changedTime`은 지연일 때의 변경 시각(`"HH:mm:ss"`, 미정이면 null)
- 에러: 400 INVALID_INPUT · 404 RESERVATION_NOT_FOUND · 422 CHECKIN_NOT_AVAILABLE · 422 FLIGHT_CANCELLED · 502 AIRLINE_ERROR · 504 AIRLINE_TIMEOUT
- 참고: 이미 체크인한 예약은 오류가 아니라 200 + `checkedIn: true`와 탑승권 번호로 응답하고, 체크인 가능 시간은 확인하지 않음. 운항 상태도 함께 응답하며 결항이어도 오류가 아니라 `status: CANCELLED`로 응답. 운항정보 연계 실패는 오류가 아니라 `status: UNKNOWN`으로 응답하고 체크인할 수 있음. 검사 순서는 [공항공사 운항정보 연계](#공항공사-운항정보-연계) 참고

#### GET /api/checkin/flights/{flightId}/seats

좌석 배치도 조회 (1A~10F 행 번호 순서)

- 요청: 주소의 `flightId`
- 응답 200: `{ flightId, seatRows, seatCols, seats: [{ seatId, seatNo, status }] }` (status: `AVAILABLE` 선택 가능, `ASSIGNED` 배정됨)
- 에러: 400 INVALID_INPUT · 404 FLIGHT_NOT_FOUND
- 참고: 누가 앉았는지(pnr)는 응답하지 않음

#### POST /api/checkin

체크인 확정과 탑승권 발급

- 요청: `{ pnr, lastName, seatId }`
- 응답 201 Created: `{ boardingPassNo, lastName, firstName, flightNo, depAirport, arrAirport, depTime, seatNo, gate, boardingTime, flightStatus: { status, changedTime } }` (탑승 시각 = 출발 30분 전)
- 에러: 400 INVALID_INPUT · 404 RESERVATION_NOT_FOUND · 404 SEAT_NOT_FOUND · 409 ALREADY_CHECKED_IN · 409 SEAT_ALREADY_TAKEN · 422 CHECKIN_NOT_AVAILABLE · 422 FLIGHT_CANCELLED · 502 AIRLINE_ERROR · 504 AIRLINE_TIMEOUT
- 참고: 항공사 재확인 → 이미 체크인(409, 공항공사 호출 안 함) → 체크인 가능 시간 → 운항 상태(결항이면 422)를 트랜잭션 밖에서 확인한 뒤, 좌석 배정·체크인 기록·탑승권 생성을 한 트랜잭션으로 처리. 운항정보 연계 실패는 `status: UNKNOWN`으로 응답하고 체크인함

#### GET /api/checkin/boarding-passes/{boardingPassNo}

탑승권 조회 (탑승권 번호는 짐작하기 어려운 무작위 10자)

- 요청: 주소의 `boardingPassNo`
- 응답 200: POST /api/checkin의 응답과 같음. 단 공항공사를 부르지 않아 `flightStatus`는 null
- 에러: 404 BOARDING_PASS_NOT_FOUND
- 참고: 예약번호(pnr)는 응답하지 않음

#### POST /api/bagdrop/boarding-passes/verify

셀프 백드랍 탑승권 확인 (바코드 스캔 대신 번호 입력)

- 요청: `{ boardingPassNo }` (앞뒤 공백 제거·대문자로 정리, 영문·숫자 10자리)
- 응답 200: `{ boardingPassNo, lastName, firstName, flightNo, depAirport, arrAirport, depTime, seatNo, tagNo }` (수하물 등록 전이면 `tagNo: null`)
- 에러: 400 INVALID_INPUT · 404 BOARDING_PASS_NOT_FOUND
- 참고: 탑승권이 있으면 체크인을 마친 승객. 이미 수하물을 등록했으면 오류가 아니라 `tagNo`로 알려 줌. 예약번호(pnr)는 응답하지 않음

#### POST /api/bagdrop/baggages

셀프 백드랍 수하물 등록·태그 발급 (저울 대신 무게 입력, 탑승권당 1개)

- 요청: `{ boardingPassNo, weightKg }` (무게는 0.1~99.9kg, 소수 첫째 자리까지)
- 응답 201 Created: `{ tagNo, weightKg, baggageAllowanceKg, lastName, firstName, flightNo, depAirport, arrAirport }`
- 에러: 400 INVALID_INPUT · 404 BOARDING_PASS_NOT_FOUND · 404 RESERVATION_NOT_FOUND · 409 BAGGAGE_ALREADY_REGISTERED · 422 OVERWEIGHT(초과 무게 안내) · 502 AIRLINE_ERROR · 504 AIRLINE_TIMEOUT
- 참고: 무료 수하물 허용량은 체크인 때 저장한 예약번호·성으로 항공사 API에서 받음(트랜잭션 밖). 허용량 이하(같은 무게 포함)면 저장하고 태그 번호(수하물 번호로 만든 숫자 10자리) 발급, 초과하면 저장하지 않음

에러 응답 형식은 `{ "code": "RESERVATION_NOT_FOUND", "message": "예약을 찾을 수 없습니다. 예약번호와 성을 확인해 주세요." }`입니다. JSON이 아닌 요청은 415 UNSUPPORTED_MEDIA_TYPE, 예상하지 못한 오류는 500 INTERNAL_ERROR로 응답합니다. `/api/` 아래의 없는 주소는 404 NOT_FOUND, 지원하지 않는 메서드는 405 METHOD_NOT_ALLOWED(쓸 수 있는 메서드는 `Allow` 헤더)로 같은 형식에 담아 응답합니다.

## 테스트

`./gradlew test`로 실행합니다 (JUnit 테스트 407개). 테스트는 Oracle 호환 모드의 H2(`MODE=Oracle`)를 쓰고, H2와 Oracle이 다르게 동작할 수 있어 같은 전체 테스트를 실제 Oracle에서도 실행해 확인합니다.

### 요구사항별 검증

| 요구사항 | 확인하는 것 | 테스트 |
|---|---|---|
| 예약 조회 | 성공, 예약 없음 404, 입력 형식 400, 실제 HTTP로 가상 항공사 호출 | `CheckinServiceImplTest`(Mockito로 `AirlineClient` 대체)<br>`CheckinControllerTest`<br>`MockAirlineControllerTest`<br>`AirlineClientIntegrationTest` |
| 체크인 가능 시간 | 출발 24시간 전·1시간 전 정각은 가능, 1초라도 벗어나면 422, 이미 체크인한 예약은 시간 확인 없이 200 + 탑승권 번호 | `CheckinServiceImplTest` |
| 좌석 조회·선택 | 행 순서, 좌석 상태, 응답에 예약번호 없음, 조건부 UPDATE가 0행이면 409 | `SeatServiceImplTest`<br>`SeatControllerTest`<br>`SeatMapperTest` |
| 체크인 트랜잭션 | 탑승권 생성 단계에서 예외가 나면 좌석 배정과 체크인 기록이 함께 롤백 | `CheckinCompletionServiceImplTest`<br>`CheckinRollbackTest` |
| 탑승권 조회 | 200, 404, 응답에 예약번호 없음 | `CheckinControllerTest`<br>`BoardingPassMapperTest` |
| 연계 이력 로그 | 성공 Y·실패 N, 소요 시간 기록, 호출한 쪽이 롤백돼도 로그는 남음 | `InterfaceLogServiceTest`<br>`AirlineClientTest` |
| 연계 장애 | 서버 오류·연결 실패·응답 형식 오류는 502, 응답 지연은 504. 서버 로그에 개인정보를 남기지 않음 | `AirlineClientTest`<br>`AirlineTimeoutIntegrationTest` |
| 공항공사 운항정보 연계 | 실제 응답 샘플로 정상·지연 해석(결항 글자는 가정한 값), 모르는 상태 값·오류·타임아웃·결과 없음은 `UNKNOWN`, 운항 편명이 없으면 호출하지 않음, 인증키를 두 번 인코딩하지 않음, 로그에 인증키를 남기지 않음 | `KacFlightStatusInterpreterTest`<br>`KacFlightClientTest`<br>`KacFlightClientIntegrationTest`<br>`MockKacControllerTest`<br>`MockKacMapperTest` |
| 운항 상태에 따른 체크인 처리 | 결항이면 예약 조회·체크인 확정 모두 422 `FLIGHT_CANCELLED`(확정은 트랜잭션을 시작하지 않음), 지연이면 체크인하고 응답에 변경 시각(없으면 null), 연계 실패·운항 편명 없음은 `UNKNOWN`으로 체크인 성공. 검사 순서(이미 체크인 → 체크인 가능 시간 → 운항 상태)를 테스트 이름에 `[검사 순서]`로 표시, 시간 밖·이미 체크인이면 공항공사를 부르지 않음. 테스트는 `.env`의 실제 주소·인증키가 아니라 테스트용 주소와 가짜 키를 씀 | `CheckinServiceImplTest`(Mockito로 `KacFlightClient` 대체)<br>`CheckinControllerTest`<br>`CheckinFlightStatusIntegrationTest`(실제 클라이언트, 연결 실패 주소)<br>`KacTestPropertiesTest` |
| 셀프 백드랍 | 체크인한 탑승권만 통과, 허용량 이하(같은 무게 포함)면 태그 발급, 초과면 422와 초과 무게 안내, 무게 경계값 | `BagdropServiceImplTest`<br>`BagdropControllerTest`<br>`BaggageMapperTest` |

### 동시성·장애 검증

#### 좌석 동시 선택

- 방법: 스레드 10개가 `CountDownLatch`로 동시에 출발해 같은 빈 좌석(ZZ101 8C)을 각자 다른 예약번호로 배정 요청 (`SeatConcurrencyTest`)
- 결과: 성공 1건, `SEAT_ALREADY_TAKEN` 9건, 좌석에는 성공한 예약번호만 남음. H2와 Oracle AI Database 26ai Free에서 같은 결과. 조건부 UPDATE의 `status = 'AVAILABLE'` 조건을 빼면 10건 모두 성공하고 마지막 예약번호로 덮어써지는 것을 확인

#### 같은 예약 동시 체크인

- 방법: 같은 예약으로 다른 좌석 10개에 동시에 체크인 (`CheckinConcurrencyTest`)
- 결과: 성공 1건, `ALREADY_CHECKED_IN` 9건, 좌석은 하나만 배정

#### 같은 탑승권 동시 수하물 등록

- 방법: 10개 요청이 모두 '등록 전' 확인을 통과한 뒤 저장하도록 맞춰 실행 (`BaggageConcurrencyTest`)
- 결과: 성공 1건, `BAGGAGE_ALREADY_REGISTERED` 9건, 수하물 1행. 사전 확인을 지나쳐도 UNIQUE 제약이 막는 것을 확인

#### 연계 타임아웃

- 방법: 실제 HTTP로 가상 항공사 응답을 4000ms 늦추고, 읽기 타임아웃 3초로 호출 (`AirlineTimeoutIntegrationTest`)
- 결과: `AIRLINE_TIMEOUT`(504), 연계 로그 `TIMEOUT` / N, 소요 시간 3초 이상 4초 미만 (타임아웃에서 끊김)

#### 외부 호출과 트랜잭션

- 방법: 체크인 확정에서 항공사 호출·공항공사 호출·좌석 배정이 일어나는 순간에 트랜잭션이 열려 있는지 기록 (`CheckinExternalCallTransactionTest`)
- 결과: 항공사 `false`, 공항공사 `false`, 좌석 배정 `true`. 외부 응답을 기다리는 동안 DB 연결을 잡지 않음. 확정 서비스에 `@Transactional`을 붙이면 세 값이 모두 `true`가 되어 테스트가 실패하는 것을 확인

### 화면 확인

화면은 Playwright로 실제 Chrome을 띄워 확인했습니다. 실제 브라우저처럼 뒤로 가기 캐시(bfcache)를 켜고 아래 항목을 봤습니다.

- 정상 흐름과 오류 안내(400·404·409·422·502·504)
- 뒤로 가기·'처음으로' 뒤에 이전 승객 정보가 남지 않는지
- 두 번 누르기
- QR 읽기
- 1920×1080·1440×900에서 화면이 넘치지 않는지

확인 스크립트는 저장소에 포함하지 않았습니다.

### 실제 Oracle에서 실행

> **주의:** 테스트가 `schema.sql`·`data.sql`을 다시 실행해 개발 DB의 테이블을 모두 지우고 새로 만듭니다. 체크인·수하물·연계 로그 기록은 사라집니다. 키오스크 앱을 먼저 종료하고 실행하세요. 앱을 다시 시작하면 시연 데이터가 새로 들어갑니다.

`.env`를 읽은 뒤 접속 정보를 환경 변수로 덮어쓰고 전체 테스트를 실행합니다.

```bash
set -a; . ./.env; set +a
unset KAC_BASE_URL KAC_SERVICE_KEY
SPRING_DATASOURCE_URL=jdbc:oracle:thin:@//localhost:1521/FREEPDB1 \
SPRING_DATASOURCE_USERNAME=$APP_USER SPRING_DATASOURCE_PASSWORD=$APP_USER_PASSWORD \
SPRING_DATASOURCE_HIKARI_MINIMUMIDLE=1 \
./gradlew test --rerun
```

- `SPRING_DATASOURCE_HIKARI_MINIMUMIDLE=1`: 테스트 중에는 연결 풀이 여러 개 생기므로, 쓰지 않는 연결을 풀마다 1개로 줄여 Oracle의 연결 한도에 여유를 둡니다. 최대 연결 수(10개)는 그대로라 동시성 테스트에 영향이 없습니다.
- `unset`: 테스트는 원래 테스트용 주소와 가짜 키를 쓰지만, `.env`의 실제 공항공사 주소와 인증키가 환경 변수로 넘어가지 않게 한 번 더 막습니다.
- 결과: H2는 건너뜀 0건, Oracle은 1건입니다. Oracle에서 건너뛰는 것은 H2에 연결됐는지 확인하는 `DatabaseInitTest`의 테스트입니다. 건너뜀은 빌드 실패로 표시되지 않으므로 보고서(`build/reports/tests/test/index.html`)의 skipped 수로 확인합니다.

## 트러블슈팅

| 날짜 (2026) | 문제 | 해결 |
|---|---|---|
| 11-24 | JAVA_HOME이 잡히지 않아 Gradle JVM 오류 | JDK 홈 경로로 `JAVA_HOME`을 다시 지정 |
| 11-25 | `data.sql` 추가 후 테스트에서 시퀀스를 찾지 못함 | 테스트 프로필에서 H2를 Oracle 모드로 지정 |
| 11-25 | 항공사 연계가 실패해도 서버 로그에 원인이 남지 않음 | 실패 처리에 `log.warn`을 추가하고 개인정보가 들어갈 수 있는 내용은 제외. 다른 경로로 응답 본문이 남던 것도 오류 응답을 JSON으로 고정해 막음 |
| 11-30 | 뒤로 가기 확인이 bfcache가 꺼진 조건에서만 통과함 | 실제 Chrome처럼 bfcache를 켜고 확인. 되살아난 화면은 `pageshow`의 `persisted`로 알아내 새로 불러옴 |
| 12-01 | 한글 이름 17자가 H2 테스트는 통과하고 Oracle에서는 저장되지 않음 | Oracle은 `VARCHAR2`를 바이트로 셈. 항공사 응답 값을 UTF-8 바이트 길이로 검사해 500 대신 502와 실패 로그로 처리 |
| 12-16 | `curl`로 응답 샘플을 받을 때, 이미 인코딩된 인증키를 다시 인코딩해 인증 오류가 남 | 키를 그대로 보내 해결. 앱은 처음부터 공항공사 `RestClient`에만 `EncodingMode.NONE`을 설정하고, 요청 주소에 `%25`가 없는지 테스트로 확인 |
| 12-18 | 실제 운항정보 응답의 `rmkKor` null에서 NPE가 남 | `Set.of`는 `contains(null)`에서 NPE. null을 빈 값으로 바꿔 '수속 전 예정 편'으로 정상 처리하고, 다른 시간대 실제 응답으로 테스트 보강 |
| 12-21 | 결과 코드가 비어 있으면 연계 로그가 저장되지 않음 | Oracle은 빈 문자열을 NULL로 봐서 NOT NULL 위반(`ORA-01400`). 빈 값도 `ERROR`로 바꿔 저장 |
| 12-22 | 환경 변수가 테스트용 공항공사 주소와 가짜 키를 덮어씀 | 환경 변수가 설정 파일보다 우선. `build.gradle`에서 더 우선하는 Java 시스템 속성으로 고정 |
| 12-23 | 운항 상태 값이 없으면 좌석 배치도까지 나오지 않음 | 값이 없는 `flightStatus`를 읽다가 스크립트가 멈춤. 값이 없으면 "운항 정보 확인 불가"로 표시하고 계속 진행 |
| 12-26 | 가끔 나던 `CK_SEAT_STATUS` 테스트 실패 | H2가 제약을 검사할 때 이미 닫힌 연결을 사용. 실행 순서로 재현한 뒤 테스트 컨텍스트마다 H2 DB를 분리 |

자세한 내용은 [docs/troubleshooting.md](docs/troubleshooting.md)에 있습니다.

## 단순화한 부분

- 항공사 시스템은 같은 애플리케이션 안의 가상 항공사 API로 대신합니다. 키오스크는 이 API를 HTTP로 호출합니다.
- 키오스크는 김포공항(GMP)에 설치된 것으로 가정하고, 항공편은 모두 김포 출발입니다. 가상 항공편 ZZ101에 실제 운항 편명(`ops_flight_no`)을 연결해 운항 상태만 실제 데이터로 확인할 수 있게 했습니다. 예약·좌석·출발 시각은 가상이라 실제 항공편과 다릅니다.
- 바코드 스캐너와 저울은 화면 입력으로, 프린터는 화면 표시로 대신합니다.
- 예약 1건은 승객 1명, 편도 항공편 1구간입니다.
- 실제 IATA 규격을 따르지 않습니다.
- 항공사가 주는 출발 시각에는 시간대 정보가 없습니다. 키오스크가 출발 공항에 있다고 보고, 출발 시각과 키오스크 시각을 모두 한국 시각(Asia/Seoul)으로 계산합니다.
- 로그인·결제(초과 수하물 요금)·여권 스캔·다구간·다승객 예약은 다루지 않습니다. 수하물은 탑승권당 1개입니다.

### 알려진 한계

- **연계 전체 시간 제한이 없습니다.** `airline.read-timeout`(3s)과 `kac.read-timeout`(2s)은 한 번 읽을 때 기다리는 시간이라, 상대 시스템이 응답을 조금씩 계속 보내면 전체가 제한 시간을 넘어도 끊기지 않습니다.
- **실제 운항정보 API는 오늘 운항편만 조회합니다.** 날짜를 지정할 수 없어, 내일 출발하는 편은 같은 편명의 오늘 상태가 조회될 수 있습니다. 체크인 가능 시간을 운항 상태보다 먼저 확인해 출발까지 24시간 넘게 남은 예약은 조회하지 않지만, 체크인 가능 시간 안의 내일 출발편(예: 오늘 저녁에 조회한 내일 아침 편)은 여전히 오늘 상태를 받을 수 있습니다.
- **결항 처리는 가정한 글자를 기준으로 합니다.** 정상·지연 글자는 실제 응답에서 확인했지만 "결항"은 아직 확인하지 못했습니다. 실제 글자가 다르면 `UNKNOWN`(확인 불가)이 되고, 그 값을 경고 로그로 남깁니다.
- **운항 상태는 조회·확정 시점의 값입니다.** 예약 조회와 체크인 확정 때만 확인하고 화면을 자동으로 새로 고치지 않습니다. 그 뒤에 지연·결항으로 바뀌어도 이미 열린 화면이나 탑승권에는 반영되지 않으며, 예약을 다시 조회하면 새 상태가 보입니다.
- **실제 API를 쓰면 출발 시각과 변경 시각이 맞지 않을 수 있습니다.** 출발 시각은 앱을 시작한 시각으로 정한 가상 값이고 변경 시각은 실제 운항편의 값이라, 변경 시각이 출발 시각보다 이르게 보일 수도 있습니다. 가상 공항공사 API는 가상 출발 시각에 30분을 더해 응답하므로 맞습니다.
- **셀프 백드랍은 운항 상태를 확인하지 않습니다.** 체크인한 뒤 결항된 항공편도 수하물을 등록할 수 있습니다.
- **좌석 배치도는 10행 기준입니다.** 동체를 옆으로 눕힌 가로형이라 1920 화면에 10행이 들어가고, 좌석을 44px까지 줄여도 13행이 한계입니다. 행이 더 많은 항공기는 가로 스크롤이나 구역 나누기가 필요합니다.
- **통로 위치는 3-3 배치에서만 맞습니다.** 좌석 열 문자는 서버가 준 좌석 번호에서 꺼내지만, 통로 위치와 열 수는 항공편의 `seat_cols`로 계산합니다. `seat_cols`와 실제 열 문자 수가 다르면 어긋납니다.
- **탑승권 번호를 아는 사람은 이름을 볼 수 있습니다.** 탑승권 조회(`GET /api/checkin/boarding-passes/{boardingPassNo}`)와 셀프 백드랍 탑승권 확인은 번호만으로 승객 이름과 항공편을 응답합니다. 번호는 헷갈리는 글자(0·O·1·I)를 뺀 무작위 10자라 짐작하기는 어렵지만, 번호가 알려지면 본인 확인 없이 조회됩니다.
- **승객이 중간에 떠나도 자동으로 처음 화면으로 돌아가지 않습니다.** 이전 승객 정보는 '처음으로'를 누르거나 조회·탑승권 확인 화면에 들어올 때 지웁니다. 일정 시간 입력이 없으면 초기화하는 기능은 없습니다.
