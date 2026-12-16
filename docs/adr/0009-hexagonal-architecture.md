# ADR-0009: 헥사고날 아키텍처와 의존 규칙 테스트

- 상태: 승인됨
- 날짜: 2026-12-16

## 배경
수신·처리·복구 코드가 `receive` 패키지 하나에 섞여 있다. 컨트롤러가 파일 저장소를 직접 호출하고 대기열 포화 시 파일 삭제와 503 판단까지 맡는 등 정책이 여러 곳에 흩어져 있다. 이벤트 전달(Spring Event → Kafka), 데이터 접근(JDBC → JPA), 수신 프로토콜과 데이터 형식을 나중에 바꿀 수 있어야 한다. 확정된 교체 요구는 없지만, 간접 계층이 늘어나는 비용을 감수하고 교체 가능한 구조를 먼저 갖추기로 했다.

## 결정
- 포트와 어댑터(헥사고날) 구조로 재배치한다. 패키지는 `com.eai.integration` 아래에 둔다.
  - `domain`: 업무 규칙과 값 객체. 프레임워크에 의존하지 않는다.
  - `application.port.in`: 유스케이스 인터페이스. 인바운드 어댑터가 호출한다.
  - `application.port.out`: 외부 자원 인터페이스(이벤트 발행, 파일 저장소). 아웃바운드 어댑터가 구현한다.
  - `application.service`: 유스케이스 구현. 정책(검증, 포화 시 정리, 복구 순서)이 여기 모인다.
  - `adapter.in.web`, `adapter.in.event`, `adapter.in.startup`: 인바운드 어댑터. 포트 `in`만 호출한다. `startup`은 기동 시 스냅샷 수집과 복구 실행을 유스케이스에 연결한다.
  - `adapter.out.event`, `adapter.out.file`: 아웃바운드 어댑터. 포트 `out`을 구현한다.
  - `config`: 빈 조립과 설정 바인딩. 복구 서비스처럼 재시도 간격 같은 값을 주입해야 하는 서비스는 `application`이 Spring의 `@Autowired`를 쓸 수 없으므로 여기서 조립한다.
- 서비스 빈 등록: 빈 의존성(포트)만 받는 서비스는 `@Service`와 생성자 주입으로 등록한다. 지원자 이름이나 재시도 간격 같은 설정값을 생성자에 넘겨야 하는 서비스는 `config`에서 `@Bean`으로 조립한다.
- 도메인 이벤트(`OrderFileReceivedEvent`)는 도메인에 둔다. 아웃바운드 어댑터(`out.event`)가 발행하고 인바운드 어댑터(`in.event`)가 받는데, 어댑터끼리 서로 의존하면 안 되므로 둘이 공유하는 메시지 타입은 도메인이 가진다.
- 복구 정책(processing 잔류 경고, inbox 오래된 순 재발행, 포화 시 재시도와 최대 대기)은 `RecoverOrderFilesService`가 가진다. executor 종료 여부 판정은 Spring 타입을 아는 발행 어댑터가 하고, 거절을 `OrderQueueFullException`으로 바꿀 때 종료 여부를 담아 서비스에 알린다. 수신 서비스는 종료 여부와 무관하게 포화(503)로 처리한다.
- 의존 방향은 어댑터 → 애플리케이션 → 도메인 한 방향이다. 이를 ArchUnit 테스트(`ArchitectureTest`)로 강제한다.
  - 도메인은 애플리케이션, 어댑터, `config`, Spring, `java.sql`에 의존하지 않는다.
  - 애플리케이션은 어댑터, `config`에 의존하지 않고, Spring은 `org.springframework.stereotype`만 쓴다.
  - 어댑터는 종류와 방향(`in.web`, `in.event`, `out.event`, `out.file` 등)이 다른 어댑터에 의존하지 않는다. 새 어댑터도 같은 규칙을 받는다.
  - 인바운드 어댑터는 애플리케이션 중 `port.in`만, 아웃바운드 어댑터는 `port.out`만 쓴다. `service`와 반대 방향 포트는 쓸 수 없다.
  - 배치 규칙: 메인 클래스(`EaiIntegrationApplication`)를 제외한 모든 클래스는 `domain`, `application`, `adapter`, `config` 중 하나에 있어야 한다(`receive` 같은 옛 패키지 재발 방지). `adapter` 아래는 `adapter.in.<종류>` 또는 `adapter.out.<종류>`여야 하고(`adapter.in` 직속 금지), `application` 아래는 `port.in`, `port.out`, `service` 중 하나여야 한다.
- 의존성은 `archunit-junit5`를 테스트 범위로만 추가한다.
- ADR-0002(JdbcClient)는 유지한다. DB 포트(`OrderRepository`)와 JDBC 어댑터는 이슈 #3에서 만든다.
- 전환은 세 PR로 나눴다. 첫 PR은 규칙만 추가해 해당 패키지가 비어 있었으므로 빈 대상에도 통과하게 두었고(`allowEmptyShould`), 마지막 PR에서 이를 제거했다. 이제 각 규칙의 검사 대상 전체가 비면 규칙이 실패한다. 특정 하위 패키지(예: `adapter.in.startup`)가 비는 것까지 잡지는 않는다.

## 결과
- 이벤트 전달, 파일 저장소, 수신 프로토콜 교체가 어댑터 추가만으로 가능해진다.
- 의존 규칙 위반이 빌드(테스트)에서 바로 드러난다.
- 유스케이스마다 포트와 서비스가 늘어 클래스 수와 간접 호출이 증가한다.
- 테스트 의존성이 하나 늘고, 패키지 이동으로 기존 테스트의 위치와 접근 제한이 바뀐다.

## 결과 기준
- 도메인·애플리케이션 클래스가 어댑터와 Spring 구현 타입에 의존하면 `ArchitectureTest`가 실패한다.
- 구조 전환 전후로 `./gradlew test`의 동작 검증이 동일하게 통과한다.
- 이벤트 발행 구현과 파일 저장소 구현을 바꿔도 `application` 패키지의 코드는 수정하지 않는다.

## 결정 대안
- 현재의 `receive` 패키지 유지: 변경이 없고 단순하지만 정책이 분산된 채 교체 지점이 없다.
- 기능별 패키지(`receive`, `process`)에서 계층 구분 없이 분리: 이동 비용은 작지만 프레임워크 의존이 도메인으로 번지는 것을 막지 못한다.
- 멀티 모듈로 컴파일 시점에 강제: 경계는 확실하지만 단일 모듈 결정(ADR-0001)과 규모에 비해 과하다.
- ArchUnit 없이 코드 리뷰로만 유지: 의존성은 늘지 않으나 규칙이 시간이 지나면 깨진다.
