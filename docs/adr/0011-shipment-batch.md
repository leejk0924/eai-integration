# ADR-0011: 배송 등록 배치

- 상태: 승인됨
- 날짜: 2026-12-17

## 배경
영수증이 끝난 주문(`RECEIPT_UPLOADED`)을 운송회사 DB(`SHIPMENT_TB`)에 등록해야 한다. 등록과 상태 변경이 어긋나면 주문이 배송 없이 `SHIPPED`가 되거나 같은 주문이 두 번 등록된다. 주문량 변동에 맞춰 코드 변경 없이 처리량을 바꿀 수 있어야 한다(NFR-4).

## 결정
- 주문 하나의 처리는 한 트랜잭션이다(`JdbcShipmentRepository.register`). `STATUS`를 `WHERE STATUS = 'RECEIPT_UPLOADED'` 조건으로 `SHIPPED`로 먼저 UPDATE하고, 1건이 갱신된 경우에만 `SHIPMENT_TB`에 INSERT한다. 갱신이 0건이면 이미 다른 처리가 가져간 것이므로 INSERT 없이 건너뛴다. INSERT가 실패하면 UPDATE도 롤백된다.
- SHIPMENT_ID는 ORDER_ID와 같은 규칙(ADR-0004)으로 내 `APPLICANT_KEY`의 `MAX(SHIPMENT_ID)+1`을 발급한다. 서비스 메서드를 `synchronized`로 직렬화해 발급과 저장 사이 충돌을 막는다(단일 인스턴스 가정, ADR-0005).
- 등록이 예외로 실패하면 `RECEIPT_UPLOADED` → `SHIPMENT_FAILED`로 기록하고 다음 주문을 계속 처리한다. 단계마다 JSON 로그(ADR-0003)를 남긴다. 중간 상태가 없으므로(한 트랜잭션) 기동 복구는 필요하지 않다.
- 배치는 영수증 배치(ADR-0010)와 같은 방식이다. `SchedulingConfigurer`의 동적 `Trigger`가 직전 종료 시각에 현재 시간대의 간격을 더해 다음 실행을 정하고, 처리 건수도 현재 시간대의 값을 쓴다. 기본값은 `eai.batch.shipment.interval`, `size`, 시간대별 값은 `bands`(from, to, interval, size)이며 시간대 판정은 `eai.time-zone`의 `Clock`을 쓴다.
- 설정과 스케줄러는 영수증 배치의 것을 공통화하지 않고 별도 클래스(`ShipmentBatchProperties`, `ShipmentBatchScheduler`)로 둔다. 기존 영수증 코드를 건드리지 않기 위해서다.

## 결과
- 상태 변경과 배송 행이 함께 커밋되거나 함께 취소되어 `SHIPPED`인데 배송이 없는 주문이 생기지 않는다.
- 영수증 배치와 배송 배치는 Spring 기본 스케줄러(스레드 1개)를 공유해 같은 스레드에서 순서대로 실행된다. 영수증 업로드가 길어지면 배송 회차가 늦어질 수 있으나, 단일 인스턴스와 소규모 가정에서 허용한다.
- `SHIPMENT_FAILED`는 운영 API 재처리(이슈 #6)로 `RECEIPT_UPLOADED`로 되돌릴 수 있다.
- 영수증 배치와 설정 구조가 중복된다. 배치가 늘어나면 공통화를 검토한다.

## 결과 기준
- `RECEIPT_UPLOADED` 주문이 배치 실행 후 `SHIPPED`가 되고 `SHIPMENT_TB`에 행이 생긴다.
- INSERT가 실패하면 `STATUS`가 바뀌지 않는다.
- 설정의 시간대에 따라 실행 간격과 처리 건수가 바뀐다.

## 결정 대안
- INSERT 후 별도 UPDATE: 두 번째 단계가 0건이어도 이미 INSERT되어 중복 등록되므로 UPDATE를 먼저 한다.
- `SHIPPING` 같은 중간 상태: 한 트랜잭션이라 필요하지 않고 상태 정의를 늘린다(요구사항의 STATUS 흐름과 다르다).
- 영수증 배치와 하나의 공통 스케줄러: 영수증 코드를 수정해야 해서 이번 범위에서 제외한다.
