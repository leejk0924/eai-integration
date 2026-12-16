# eai-integration

온라인 쇼핑몰 주문을 EAI 방식으로 연계하는 시스템입니다.

- 주문 XML 수신 → 쇼핑몰 DB(ORDER_TB) 저장
- 주문별 영수증 파일 → 회계팀 FTP 업로드
- 주문 정보 → 운송회사 DB(SHIPMENT_TB) 주기 등록
- 주문별 처리 단계 추적과 장애 확인

작업은 GitHub 이슈로 관리합니다.
