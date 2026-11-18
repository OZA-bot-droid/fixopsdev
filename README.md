# FixOps v1.0 — 팀장 영역 Member + Gateway + Frontend

## 개요
팀장 담당 Member, Gateway 및 공통 프론트 인증 흐름의 초기 구현 코드가 포함된 기존 스캐폴드 확장본입니다. **모든 기능이 완성된 운영 코드가 아니며 실제 Java 빌드/DB 연동 검증은 필요합니다.**

자세한 API, 보안 제한, 시범 실행 방법: [docs/leader-implementation.md](docs/leader-implementation.md)

### 빠른 실행
1. `compose.db.local.yml` + `.env.db.local`을 통해 로컬 PostgreSQL 실행
2. `bash scripts/generate-jwt-keys.sh` 또는 `scripts/generate-jwt-keys.ps1` 로 PEM 생성
3. DB 환경변수와 PEM 경로 설정, IntelliJ에서 Member 8081, Gateway 8080 순으로 실행
4. Frontend 폴더에서 `npm install` + `npm run dev`; http://localhost:5173
5. 통합 DB(192.168.0.84) 접속 시 `DB_URL`만 전환

### Git 권장 배치
`feature/member`: `member-service/`, `frontend/src/features/member/`
`feature/gateway`: `gateway/`
`feature/frontend-common`: `frontend/src/app/`, `frontend/src/api/`
`feature/infra`: `scripts/generate-jwt-keys.*`, `compose.db.*`, `infra/postgres/bootstrap/`

### 문서상 기능과 실제 구현의 차이
이 패키지는 가입/로그인/토큰 회전/조직 신청·승인과 프론트 흐름을 구현한 **기초 단계**입니다. K-apt, 거주 명부 XLSX, 세대 및 초대/멤버십 관리, 이메일 인증/OTP, 확장된 세션 보안은 아직 미구현입니다. 특히 미구현 검증 없이 공동주택 조직의 운영 승인을 허용하지 않도록 차단합니다.
