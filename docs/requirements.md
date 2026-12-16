# 요구사항

## 배경
온라인 쇼핑몰의 주문량이 급격히 늘면서 주문 누락과 지연이 자주 발생한다. 쇼핑몰, 회계팀, 운송회사를 EAI 방식으로 연계해 주문이 유실되지 않고 단계별로 추적되게 한다.

## 범위
- MVP는 온프레미스 단일 인스턴스를 기준으로 한다. 클라우드 실행은 확장 지점만 문서로 남긴다.
- 동시성(여러 스레드, 여러 인스턴스)과 요청 멱등성은 이번 범위에서 제외한다.

## 규모 가정
- DAU 25,000명, 구매 전환율 4%로 하루 약 1,000건의 주문이 발생한다.
- 피크 시간대는 평균의 5배로 보며, 시간당 약 210건이다.
- 외부 시스템이 배치로 주문 XML을 한 번에 여러 건씩 전달한다. 요청은 띄엄띄엄 오는 것으로 가정한다.

## 기능 요구사항
| ID | 내용 |
|---|---|
| FR-1 | 주문 XML을 받아 `data/inbox/`에 파일로 보관한 뒤 비동기로 처리한다. 깨진 XML은 400으로 거부하고, 정상이면 202와 fileId를 응답한다 |
| FR-2 | ITEM 하나를 주문 한 건으로 저장하고, USER_ID로 HEADER와 연결해 NAME과 ADDRESS를 채운다. ORDER_ID는 MAX+1로 채번한다 |
| FR-3 | HEADER가 없는 ITEM은 `CUSTOMER_NOT_FOUND`로 저장하고, 이후 같은 USER_ID의 HEADER가 들어오면 NAME과 ADDRESS를 채워 `RECEIVED`로 바꾼다 |
| FR-4 | 필수값(ITEM_ID, ITEM_NAME, PRICE)이 없거나 PRICE가 숫자가 아닌 ITEM은 `INVALID_ITEM`으로 저장하고 이후 단계에서 제외한다 |
| FR-5 | 영수증 배치는 `RECEIVED` 주문마다 영수증 파일을 만들어 FTP에 올린다. 업로드 전에 목록을 조회해 같은 파일이 있으면 완료로 처리한다. 기동 시 `RECEIPT_UPLOADING`에 남은 주문을 복구한다 |
| FR-6 | 배송 배치는 `RECEIPT_UPLOADED` 주문을 `SHIPMENT_TB`에 INSERT하고 `SHIPPED`로 바꾼다. 두 작업은 한 트랜잭션이며 주문 단위로 처리한다 |
| FR-7 | 운영 API: `GET /api/orders/{orderId}`, `GET /api/orders?status=`, `POST /api/orders/{orderId}/retry`(`RECEIPT_FAILED` → `RECEIVED`, `SHIPMENT_FAILED` → `RECEIPT_UPLOADED`) |
| FR-8 | 관리자 알림은 Slack Webhook으로 보내고 파일·배치 단위로 묶어 한 번 보낸다. URL이 없으면 로그로만 남긴다 |
| FR-9 | 기동 시 `inbox/`에 남은 파일은 다시 처리하고, `processing/`에 남은 파일은 관리자에게 확인을 요청한다 |

## 비기능 요구사항
| ID | 내용 |
|---|---|
| NFR-1 | 성능: 수신 API p95 500ms 이하, 주문 접수부터 배송 등록까지 5분 이내 |
| NFR-2 | 신뢰성: 주문 누락 0건. 원본 XML은 처리 결과가 나올 때까지 파일로 보존한다 |
| NFR-3 | 추적성: 현재 위치는 STATUS, 파일 단계는 디렉터리, 이력은 JSON 추적 로그(traceId, orderId, step, from, to, result, error)로 확인한다 |
| NFR-4 | 운영 조정: 배치의 실행 간격과 처리 건수는 시간대별로, executor의 스레드 수와 대기열 크기는 설정으로 바꾼다. 코드 변경이 필요 없어야 한다 |
| NFR-5 | 제약: 테이블·컬럼을 추가하지 않고, DELETE를 쓰지 않으며, FTP 파일을 덮어쓰거나 삭제하지 않는다 |
| NFR-6 | 보안: 접속 정보와 지원자 정보는 `.env`로만 관리하고 저장소에는 `.env.example`만 올린다 |
| NFR-7 | 이식성: 설정은 환경변수로 받고 로그는 콘솔로 출력한다. 클라우드 전환 시 바뀔 지점은 ADR에 남긴다 |

## 상태 정의
| STATUS | 의미 |
|---|---|
| RECEIVED | 주문 저장 완료, 영수증 대기 |
| RECEIPT_UPLOADING | 영수증 FTP 업로드 중 |
| RECEIPT_UPLOADED | 영수증 완료, 배송 대기 |
| SHIPPED | 운송회사 DB 등록 완료 (최종) |
| CUSTOMER_NOT_FOUND | HEADER 없음, 보류 |
| INVALID_ITEM | 필수값 누락, 처리 제외 |
| RECEIPT_FAILED | 영수증 업로드 실패 |
| SHIPMENT_FAILED | 배송 등록 실패 |

## 설정 항목 (.env)
`DB_URL`, `DB_USERNAME`, `DB_PASSWORD`, `APPLICANT_KEY`, `APPLICANT_NAME`, `FTP_HOST`, `FTP_PORT`, `FTP_USERNAME`, `FTP_PASSWORD`, `FTP_REMOTE_DIR`, `SLACK_WEBHOOK_URL`

## 알려진 한계
- 요청 멱등성이 없어 같은 XML을 두 번 보내면 주문이 중복 저장된다.
- DB 커밋과 `done/` 이동 사이에 프로세스가 죽으면 재처리로 주문이 중복될 수 있다. `processing/`에 남은 파일은 자동 재처리하지 않고 관리자가 확인한다.
- ORDER_ID는 대문자 1자와 숫자 3자리 형식이라 지원자당 발급 가능한 수가 제한된다.
