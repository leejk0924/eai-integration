# ADR-0003: 처리 단계 추적: STATUS 이름, 파일 디렉터리, JSON 로그

- 상태: 승인됨
- 날짜: 2026-12-16

## 배경
장애나 데이터 불일치가 생기면 어떤 주문이 어디까지 처리됐고 어느 단계에서 실패했는지 알 수 있어야 한다. 테이블과 컬럼을 추가할 수 없어 이력 테이블을 둘 수 없다.

## 결정
- 주문의 현재 위치는 `ORDER_TB.STATUS`에 이름 그대로 저장한다: `RECEIVED`, `RECEIPT_UPLOADING`, `RECEIPT_UPLOADED`, `SHIPPED`, `CUSTOMER_NOT_FOUND`, `INVALID_ITEM`, `RECEIPT_FAILED`, `SHIPMENT_FAILED`.
- XML 파일의 단계는 `inbox`, `processing`, `done`, `error` 디렉터리로 나타낸다.
- 단계가 바뀔 때마다 `traceId`, `orderId`, `step`, `from`, `to`, `result`, `error`를 JSON 한 줄로 로그에 남긴다.
- 운영 API로 주문 상태 조회, 상태별 목록, 재처리를 제공한다.

## 결과
- 현재 상태는 DB에서, 이력과 실패 원인은 로그에서 확인한다.
- 이력은 로그에만 있으므로 로그 보관 정책이 추적 가능 기간을 정한다.
- STATUS 값은 별도 코드표 없이 읽을 수 있다. 컬럼이 `VARCHAR2(100)`이라 길이도 충분하다.

## 결과 기준
- 주문 ID로 로그를 검색하면 단계별 이력이 시간순으로 나온다.
- 실패한 주문이 `RECEIPT_FAILED` 또는 `SHIPMENT_FAILED`로 조회되고 재처리 API로 이전 정상 상태로 돌아간다.

## 결정 대안
- 이력 테이블: 가장 정확하지만 테이블 추가가 금지되어 있다.
- 숫자 코드(100, 200, 500 등): 범위 조회는 쉽지만 코드 문서를 따로 관리해야 한다.
- 로그만 사용: 현재 위치를 즉시 조회할 수 없다.
