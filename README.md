# FixOps – 통합 Docker 및 로컬 개발 가이드

Java 21 / Spring Boot 4.0.9 / Gradle 8.14.3 / Node 22 / Python 3.12. 정확한 버전은 `versions.env` 기준이다.

## 최초 실행

1. Docker Desktop, Java 21, Python을 준비한다. `python scripts/dev.py init`으로 개발용 `.env`와 JWT 키를 준비한다. 기존 설정 및 키를 덮어쓰지 않도록 확인한다.
2. `.env`의 DB·Redis 비밀번호, 서비스 간 인증 키, 플랫폼 관리자, AI API 키 등 필수 설정을 확인한다. 비밀값은 커밋하지 않는다.
3. `docker compose config --quiet`로 설정을 검증한다.
4. `docker compose up -d --build` 실행. 프론트: http://127.0.0.1:8088
5. `docker compose ps -a` 및 `docker compose logs --tail=200 member asset workorder inventory ai-migrate` 확인. ai-migrate의 정상 종료(0)는 정상이다.
6. 일반 종료는 `docker compose down` (데이터 보존).

## Phase 6.6 신규 설치 전환

`feature/single-org-onboarding`에서 기존 개인 입주민 등록 체계를 제거하고 세대 계정 인증을 기본화했다. Member 마이그레이션은 V1~V26으로 재정렬되었다. **기존 DB와 호환되지 않는다.** 전체 개발 데이터를 삭제하기로 승인된 경우에만 [초기화 절차](docs/phase-66g-fresh-install.md)를 적용한다. 공용 DB 및 운영 환경에서 임의로 볼륨을 삭제하지 않는다.

## 로컬 개발

`docker compose up -d postgres redis` 후 `python scripts/dev.py run member` 등 서비스별 실행이 가능하다. 프론트는 `python scripts/dev.py frontend`, Python 서비스는 `python scripts/dev.py python ai` 또는 `python scripts/dev.py python mcp`를 사용한다. 실행 옵션은 `scripts/dev.py` 기준이다. Docker 내부 DB 호스트는 postgres, 호스트 IDE에서는 127.0.0.1 또는 승인된 공용 DB 주소다.

## 공용 DB

호스트의 `DB_BIND_IP`를 실제 LAN IP로 설정하고 승인된 팀원 IP만 방화벽에서 허용한다. 비밀번호·JWT 개인키를 공유하거나 공용 DB를 팀원 임의로 초기화하지 않는다. 서비스별 DB 및 마이그레이션 담당자를 구분한다.

## 마이그레이션

- Java 업무 서비스는 독립 Flyway 이력과 DB를 사용하며 JPA validate 설정을 유지한다. Phase 6.6의 Member 신규 설치 전환을 제외하면 적용된 마이그레이션 수정은 금지하고 신규 버전을 추가한다.
- AI는 별도 Alembic 이력으로 관리하며 ai-migrate 성공 이후 ai가 시작된다. pgvector 확장은 PostgreSQL bootstrap에서 준비한다.
- `python scripts/check_member_fresh_schema.py --static-only`로 정적 검사, 옵션 없이 실행하면 독립 PostgreSQL 16 컨테이너에서 SQL 검증한다. Flyway/JPA 통합 검증을 대체하지 않는다.
- RabbitMQ는 messaging profile 및 관련 활성화 설정이 필요하다. AI·MCP 세대 접근 범위는 Phase 6.6에서 확대하지 않았다.

## 문서

[최신 Member 정책 및 초기화 안내](docs/phase-66g-fresh-install.md), [Member README](member-service/README.md), [계약 안내](contracts/README.md). 이전 설계 및 단계별 변경 기록은 이력으로 보존한다.
