# FixOps v1.0 팀장 구현 범위 / 주의사항

## 완료된 코드 범위
- Member: 회원가입, BCrypt 비밀번호 저장, 로그인, RS256 15분 Access JWT, 랜덤 Refresh Token SHA-256 저장 및 회전, 로그아웃, `/me`
- 조직: 조직 신청(FACTORY/BUILDING), PLATFORM_ADMIN 대기 목록, 승인/반려, 승인시 첫 조직 ADMIN 부여 (단일 DB 트랜잭션)
- Gateway: `/api` 서비스별 경로, RS256 서명·issuer·audience·만료 확인, 사용자 제공 `X-Member-Id` 등 신원 헤더 제거
- Frontend: 가입/로그인/계정/조직 신청/플랫폼 승인 기본 화면 및 Axios
- Flyway: Member DB V1 테이블 및 audit_logs, RSA PEM 생성 스크립트

## 미구현 / 연결 차단 조건
1. 이메일 소유 확인은 실제 발송/검증 미구현. `DEMO_EMAIL_VERIFICATION_BYPASS=true` 는 로컬 시연 전용이며 운영 금지.
2. K-apt API 후보 검색 및 재조회, 단지 중복·실관리권 승인, 건물별 조직·단지 접근 제어는 미구현. 현재 BUILDING 조직 신청만 가능하며 **승인 전에 실관리권 검증이 필요함**. 운영 사용 금지. 기본값은 BUILDING 승인 차단이며 `DEMO_BUILDING_APPROVAL_BYPASS=true`인 로컬 가상 데이터 시연만 예외.
3. Excel 명부 staging/preview/commit, OTP 검증, 주민 동·호수 연결, 초대/가입 신청, 조직별 ADMIN 변경/마지막 ADMIN 보호는 미구현.
4. JWT Refresh 재사용 탐지 시 멤버의 모든 세션 일괄 회수, Refresh 브라우저 쿠키 적용, 요청 Rate Limit, 비밀번호 재설정은 후속 보안 작업.
5. React는 시연용 sessionStorage에 Refresh Token 저장. 실제 운영은 HttpOnly Secure SameSite 쿠키 + CSRF 정책 필요.
6. 기타 서비스 (Asset, WorkOrder, Inventory, AI)는 각자 JWT 서명·org/complex ACL을 검증해야 하며, 인증되지 않은 사용자 헤더를 신뢰하지 말 것.
7. Swagger/OpenAPI·Testcontainers와 실제 Java 통합 빌드는 후속 검증. 작성한 v1.0 코드가 빌드 및 실행된 것으로 간주하지 말 것.
8. 외부 공개 전 CORS, 로그의 개인정보 보호, 계정잠금/Rate Limit, Flyway rollback & backup, Secret Manager를 적용할 것.

## 로컬 실행 절차
1. 개인 Docker DB를 `compose.db.local.yml`로 실행. DB/role `member_db` / `member_app` 생성 확인.
2. 프로젝트 루트에서 `bash scripts/generate-jwt-keys.sh` 또는 PowerShell 버전으로 키 생성.
3. Member와 Gateway Run Config working directory는 **저장소 루트**로 지정하거나 PEM 절대경로로 지정.
4. `DB_URL/DB_USER/DB_PASSWORD`를 IntelliJ Member 실행 환경변수에 입력. 키 환경변수도 환경에 맞게 지정.
5. `PLATFORM_ADMIN_EMAIL`와 16자 이상 암호를 최초 Member 실행 시에만 제공; 첫 실행 후 제거.
6. `./gradlew bootRun` (wrapper 생성 필요) 또는 설치된 호환 Gradle로 Member 8081, Gateway 8080 실행.
7. Frontend: `npm install` (lockfile 생성 뒤 `npm ci` 권장), `npm run dev`; 브라우저 `localhost:5173`.
8. `DEMO_EMAIL_VERIFICATION_BYPASS=true`로 실행하면 데모용 계정의 조직 신청이 가능하지만 **운영에서 금지**.

## API 경로
- 외부: `/api/members/signup`, `/api/members/login`, `/api/members/refresh`, `/api/members/me`, `/api/members/logout`
- 외부: `POST /api/organizations`, `GET /api/organizations/mine`
- 외부: `GET /api/platform/organizations/pending`, `PATCH /api/platform/organizations/{id}/decision`
- Gateway가 `/api` 한 단계 StripPrefix 후 Member로 라우팅. Member 직접 요청은 `/members/*` 경로.

## 서비스별 IP
- Local DB: `jdbc:postgresql://127.0.0.1:5432/member_db`
- Integration DB: `jdbc:postgresql://192.168.0.84:5432/member_db` (사전에 공용 DB 생성·방화벽 구성)
- AWS RDS: 환경변수 `DB_URL`만 변경하고 네트워크/Secret 별도 관리
