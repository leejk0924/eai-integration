# 설계 결정 기록 (ADR)

각 문서는 제목, 상태, 배경, 결정, 결과, 결과 기준, 결정 대안으로 구성한다.

| 번호 | 제목 | 상태 |
|---|---|---|
| [0001](0001-integration-architecture.md) | 연계 구조: 단일 애플리케이션, 파일 inbox, Spring Event | 승인됨 |
| [0002](0002-jdbc-client.md) | 데이터 접근: JdbcClient | 승인됨 |
| [0003](0003-status-tracking.md) | 처리 단계 추적: STATUS 이름, 파일 디렉터리, JSON 로그 | 승인됨 |
| [0004](0004-id-generation.md) | ID 채번: MAX+1 | 승인됨 |
| [0005](0005-scope-and-limitations.md) | 제외 범위와 알려진 한계 | 승인됨 |
| [0006](0006-receive-validation-and-backpressure.md) | 수신 검증과 대기열 포화 처리 | 승인됨 |
| [0007](0007-startup-recovery.md) | 기동 시 복구 | 승인됨 |
| [0008](0008-lombok.md) | Lombok 도입: 생성자 주입 보일러플레이트 제거 | 승인됨 |
| [0009](0009-hexagonal-architecture.md) | 헥사고날 아키텍처와 의존 규칙 테스트 | 승인됨 |
| [0010](0010-receipt-ftp-batch.md) | 영수증 FTP 업로드 배치 | 승인됨 |
| [0011](0011-shipment-batch.md) | 배송 등록 배치 | 승인됨 |
| [0012](0012-ops-api-and-admin-notification.md) | 운영 API와 관리자 알림 | 승인됨 |
| [0013](0013-customer-resolution.md) | CUSTOMER_NOT_FOUND 주문 해소 | 승인됨 |
