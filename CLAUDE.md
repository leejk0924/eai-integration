# eai-integration

온라인 쇼핑몰 주문을 EAI 방식으로 연계하는 시스템이다. EAI 솔루션을 이해하기 위한 학습 프로젝트이며 REST API 기반이다.

## 기술 스택
- Java 25, Spring Boot 4.0.x, Gradle(Kotlin DSL)
- Oracle DB, 데이터 접근은 `JdbcClient` (JPA를 쓰지 않는다. 근거는 `docs/adr`)
- 비동기 처리는 Spring Event와 `@Async`, 배치는 `SchedulingConfigurer`의 동적 `Trigger`
- 테스트는 JUnit 5와 Testcontainers(Oracle Free), 내장 FTP 서버
- 필요한 라이브러리만 의존성에 넣는다. 기능마다 최소로 쓰고, 불필요한 플랫폼·부가 기능은 추가하지 않는다. Lombok은 생성자 주입용 `@RequiredArgsConstructor`로만 쓴다(ADR-0008).

## 명령어
- 로컬 인프라: `docker compose up -d` (Oracle Free, FTP). 로컬 DB를 초기화할 때(`docker compose down -v`)는 `data/ftp`도 함께 비운다(ADR-0010)
- 실행: `./gradlew bootRun`
- 테스트: `./gradlew test` (Docker 필요)
- 프로필: 기본은 `local`(docker compose 기본값 사용), 운영은 `SPRING_PROFILES_ACTIVE=prod`(접속 정보를 환경변수나 `.env`로 모두 받는다)
- 설정 파일: `application.yml`(공통), `application-local.yml`, `application-prod.yml`

## 문서
- 요구사항: `docs/requirements.md`
- 설계 결정(ADR): `docs/adr/` (제목, 상태, 배경, 결정, 결과, 결과 기준, 결정 대안)
- 새 설계 결정을 내리면 ADR을 추가한다. 모든 문서는 한글로 쓴다.

## 코딩 규칙
- 기능 구현 코드(Java, SQL, yml)에 주석과 javadoc을 넣지 않는다. 설명은 이름, 구조, 문서로 한다.
- 변수명·함수명은 영어, 커밋 메시지와 문서는 한글이다.
- 사용자에게 보이는 응답은 한국어로 한다.
- 이슈, PR 제목과 본문, 커밋 메시지, 문서는 모두 한국어로 쓴다.
- 패키지 의존·배치 규칙은 ADR-0009와 `ArchitectureTest`를 따른다.

## 데이터 제약
- 테이블과 컬럼을 추가하지 않는다. `ORDER_TB`, `SHIPMENT_TB`만 쓰고 DELETE를 쓰지 않는다 (SELECT, INSERT, UPDATE만 허용).
- 문자열 컬럼은 모두 `VARCHAR2(100)`이고 PK는 `(ID, APPLICANT_KEY)` 복합키다.
- ORDER_ID, SHIPMENT_ID는 대문자 1자 + 숫자 3자리(예: A001)다.
- 처리 단계는 `ORDER_TB.STATUS`에 이름 그대로 저장한다.
- FTP는 목록 조회와 신규 업로드만 가능하다. 다운로드, 덮어쓰기, 이름 변경, 삭제는 불가하다. 파일명에 지원자 이름(한글)이 반드시 들어간다.

## STATUS 흐름
`RECEIVED` → `RECEIPT_UPLOADING` → `RECEIPT_UPLOADED` → `SHIPPED`
- 보류·오류: `CUSTOMER_NOT_FOUND`(HEADER 없음), `INVALID_ITEM`(필수값 누락), `RECEIPT_FAILED`, `SHIPMENT_FAILED`

## 코드리뷰 (hc로 Codex에게 시킬 때)
- `hc run`으로 Codex에게 PR 코드리뷰를 시키면 리뷰 문서를 프로젝트 루트의 `.chat/` 디렉터리에 PR마다 하나씩 남긴다. 파일명은 `.chat/review-pr{PR번호}.md`다.
- `.chat/`은 `.gitignore` 대상이며 커밋하지 않는다. 리뷰 문서는 한글로 쓴다.

## 비밀 정보와 커밋 금지 파일
- 접속 정보와 지원자 정보는 `.env`에 두고 커밋하지 않는다. 저장소에는 `.env.example`만 올린다.
- `docs/assignment/`(과제 원본 이미지와 샘플 XML), `data/`, `logs/`, `.chat/`은 `.gitignore` 대상이며 절대 커밋하지 않는다.

## 작업 흐름
- GitHub 이슈를 티켓으로 쓴다. 이슈 하나를 여러 PR로 나눠 `gh stack`으로 쌓고, 아래부터 순서대로 squash merge 한다.
- 브랜치 이름은 `feat/{이슈번호}-{주제}`, 커밋은 작업 단위로 `feat: …` 형식의 한글 메시지로 쓴다.
- PR 본문은 `.github/pull_request_template.md`를 따른다.
- 커밋의 작성자(author, committer)는 git 설정의 사용자 본인이다. `Co-Authored-By: Claude` 같은 공동 작성자 줄과 "Generated with Claude" 문구를 커밋 메시지와 PR 본문에 넣지 않는다.
- `gh`로 PR·이슈 본문을 쓸 때는 `hint:`나 `gh event listen` 안내문이 섞이지 않았는지 확인한다.
