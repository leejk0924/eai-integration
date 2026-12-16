# ADR-0013: CUSTOMER_NOT_FOUND 주문 해소

- 상태: 승인됨
- 날짜: 2026-12-17

## 배경
HEADER 없이 들어온 ITEM은 `CUSTOMER_NOT_FOUND`로 보류된다(FR-3). 고객 정보는 나중 파일에 올 수 있으므로, 같은 USER_ID의 HEADER가 들어오면 사람 손 없이 이어서 처리해야 누락이 생기지 않는다. 테이블과 컬럼을 추가할 수 없고(NFR-5), 파일 처리는 스레드 하나로 순차 실행된다(ADR-0001).

## 결정
- 파일 하나를 저장한 직후, 그 파일의 HEADER를 USER_ID별로 하나씩(같은 파일에 같은 USER_ID가 여럿이면 먼저 나온 것, `OrderAssembler`와 같은 규칙) 보류 주문 해소에 쓴다. 같은 파일 안의 ITEM은 `OrderAssembler`가 이미 짝지으므로 이 단계는 이전 파일에서 보류된 주문만 대상이다.
- `OrderRepository.resolveCustomer(header)`가 같은 지원자의 `USER_ID`가 같고 `STATUS = CUSTOMER_NOT_FOUND`인 주문을 ORDER_ID 순으로 읽어, 주문마다 `NAME`, `ADDRESS`를 채우고 `RECEIVED`로 바꾼다. 갱신은 `WHERE STATUS = CUSTOMER_NOT_FOUND` 조건부 UPDATE이며, 갱신된 ORDER_ID만 돌려준다. 하나의 트랜잭션이다.
- NAME과 ADDRESS는 저장 때와 같이 `ColumnValue.fit`으로 100바이트에 맞춘다.
- 해소된 주문마다 `resolve-customer` 단계의 JSON 로그(`CUSTOMER_NOT_FOUND` → `RECEIVED`, traceId는 해소를 일으킨 파일의 fileId)를 남긴다(ADR-0003).
- `INVALID_ITEM`은 필수값이 빠진 주문이라 HEADER가 와도 바꾸지 않는다. 해소 알림은 보내지 않는다. 보류 알림(ADR-0012)은 보류가 생겼을 때만 의미가 있다.
- `RECEIVED`로 바뀐 주문은 기존 영수증 배치(ADR-0010)가 이어서 가져간다. 별도 트리거를 두지 않는다.

## 결과
- USER16 ITEM만 있는 파일 뒤에 USER16 HEADER가 있는 파일을 처리하면 그 주문이 `RECEIVED`가 되고 NAME, ADDRESS가 채워진다.
- 해소 시점은 HEADER가 들어온 파일 처리 때뿐이다. 이미 저장된 HEADER를 따로 보관하지 않으므로(테이블 추가 불가) 그 이전에 들어온 HEADER로 소급해서 해소하지는 않는다.
- 해소는 파일 저장 트랜잭션과 고객별 트랜잭션으로 나뉜다. 저장 뒤 해소 전에 강제 종료되면 파일이 `processing`에 남고, 기동 복구(ADR-0007)는 자동 재처리 없이 관리자에게 알리기만 한다(FR-9). 해소 중 예외가 나면 저장과 앞선 고객의 해소는 이미 커밋되고 파일은 `error`로 이동하며 남은 고객은 자동 해소되지 않는다. 두 경우 모두 관리자가 fileId의 `save-order`·`resolve-customer` 로그와 DB를 대조하고, 해소되지 않은 HEADER만 담은 파일을 다시 투입한다. 원본 전체를 다시 넣으면 ITEM이 중복 저장되므로(ADR-0005) 피한다.
- USER_ID가 100바이트를 넘는 ITEM은 잘려 저장하면 다른 고객과 섞일 수 있으므로 `INVALID_ITEM`으로 보류한다(PRICE와 같은 규칙). `INVALID_ITEM`은 해소 대상이 아니므로 잘린 값이 다른 고객의 HEADER로 해소되지 않는다. HEADER의 USER_ID가 100바이트를 넘으면 일치하는 보류 주문이 없어 아무것도 해소하지 않는다.

## 결과 기준
- 같은 USER_ID의 `CUSTOMER_NOT_FOUND` 주문만 `RECEIVED`가 되고 NAME, ADDRESS가 채워진다. 다른 USER_ID, `INVALID_ITEM`, 다른 지원자의 주문은 바뀌지 않는다.
- 해소된 주문마다 `resolve-customer` 로그가 한 줄 남는다.

## 결정 대안
- 보류 주문 전용 배치로 주기 조회: 해소할 HEADER 정보를 어디에도 보관하지 않으므로(테이블 추가 불가) 배치가 채울 값이 없다. HEADER가 도착한 시점에 처리하는 편이 단순하다.
- 저장 트랜잭션 안에서 함께 해소: 저장과 해소가 원자적이 되지만 `saveAll`의 책임이 커진다. 해소는 멱등한 조건부 UPDATE라 분리해도 안전하다고 보았다.
- 해소 때 알림 발송: 사람이 개입할 일이 없는 정상 흐름이라 로그만 남긴다.
