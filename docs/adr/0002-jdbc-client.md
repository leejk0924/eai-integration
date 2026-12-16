# ADR-0002: 데이터 접근: JdbcClient

- 상태: 승인됨
- 날짜: 2026-12-16

## 배경
ORDER_TB와 SHIPMENT_TB는 이미 정해진 복합키 테이블이고 DDL 권한이 없다. 상태 전이는 `UPDATE … WHERE STATUS = ?` 같은 조건부 갱신이 핵심이다. EAI 흐름에서 어떤 SQL이 나가는지 그대로 보이는 편이 추적과 학습에 유리하다.

## 결정
Spring의 `JdbcClient`로 SQL을 직접 작성한다. JPA는 쓰지 않는다.

## 결과
- 복합키와 직접 채번한 ID를 다루는 반복 코드가 없다.
- 조건부 UPDATE로 상태를 바꾸고 영향 행 수로 충돌을 확인할 수 있다.
- 매핑은 직접 작성해야 하고 SQL 문자열을 관리해야 한다.

## 결과 기준
- 모든 상태 변경이 `WHERE STATUS = 이전상태` 조건을 가진 UPDATE로 이뤄진다.
- 통합 테스트가 Oracle Free에서 통과한다.

## 결정 대안
- JPA: 복합키(`@IdClass`)와 직접 채번 ID는 `save()`가 INSERT 전에 SELECT를 추가로 낸다. 변경 감지는 조건부 UPDATE를 드러내지 못한다. 테이블 간 연관이 없어 ORM의 이점이 작고 `ddl-auto`도 쓸 수 없다.
- Spring Data JDBC: 복합키 지원이 제한적이고 얻는 이점이 작다.
- MyBatis: 별도 의존성과 매퍼 설정이 필요한데 쿼리가 열 개 안팎이라 이점이 작다.
