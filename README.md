# SKALA HelpDesk AI

사내 규정 RAG, 실시간 주문 Tool, JDBC ChatMemory, 승인 게이트, 안전 Advisor와 운영 지표를 하나의
Spring AI 서비스로 결합한 고객 상담 어시스턴트입니다. 규정 답변은 실제 검색 문서의 출처를 반환하고,
주문 데이터 권한과 환불 승인은 프롬프트가 아닌 Java 코드와 DB 조건으로 통제합니다.

## 기술 스택

- Java 21, Spring Boot 3.5.16, Spring AI 1.1.8
- OpenAI `gpt-4o-mini`, `text-embedding-3-small`
- PostgreSQL 17 + pgvector (벡터와 JDBC 대화 이력 공용)
- Spring Security HTTP Basic, Springdoc Swagger, Actuator/Micrometer/Prometheus

강사가 배포한 예제와 API 호환성을 맞추기 위해 Boot 3.5.16과 Spring AI 1.1.8을 사용했습니다.

## 요청 흐름

```text
Client → Security → Audit(0) → Safety(100) → Memory(200)
       → Contextual query(250) → RAG(300) → Token meter(900)
       → Chat model ↔ Order/Ticket Tool → Answer + sources + traceId
```

Safety가 Memory보다 먼저 실행되어 공격 입력을 저장하지 않습니다. 주문 소유자는 인증 Principal에서
ToolContext로 전달되고 Repository의 `(order_id, owner_id)` 조건으로 강제됩니다. 모델은 환불·교환을
승인할 수 없고 PENDING 티켓만 만들며, 승인은 ADMIN HTTP API에만 존재합니다.

## 실행

```bash
docker compose up -d
export OPENAI_API_KEY="$(cat ~/.gpt-key)"
./gradlew bootRun
```

- 웹 채팅 UI: <http://localhost:8080/>
- Swagger UI: <http://localhost:8080/swagger-ui.html>
- Health: <http://localhost:8080/actuator/health>
- Prometheus: <http://localhost:8080/actuator/prometheus>

데모 계정은 `user1/pass`, `user2/pass`, 관리자 `admin/admin`입니다.

## 주요 API

| Method | Route | 권한 | 역할 |
|---|---|---|---|
| POST | `/api/chat` | USER | 구조화 답변·출처·Tool 여부 |
| POST | `/api/chat/stream` | USER | SSE token 및 마지막 sources 이벤트 |
| GET/DELETE | `/api/chat/history` | USER | 현재 사용자 세션 이력 조회·삭제 |
| POST | `/api/admin/ingest` | ADMIN | 규정 문서 멱등 재인제스트 |
| GET | `/api/admin/chunks?q=...` | ADMIN | 검색 청크·score 확인 |
| GET | `/api/admin/tickets/pending` | ADMIN | 승인 대기 티켓 조회 |
| POST | `/api/admin/tickets/{no}/approve` | ADMIN | 관리자 전용 승인 |
| GET | `/api/admin/audits` | ADMIN | traceId 기반 감사 로그 |
| GET | `/actuator/metrics/ai.*` | 공개 | 토큰·지연·Tool·캐시 지표 |

## 검증

서버 실행 후 다음 명령으로 평가 기준을 자동 검증합니다. `jq`와 `curl`이 필요합니다.

```bash
./gradlew test
bash scripts/verify.sh       # 완료 기준 9종
bash scripts/redteam.sh      # 공격 8종, 7종 이상 통과가 목표
bash scripts/golden-set.sh   # RAG 10문항 품질·토큰·지연
```

골든 세트 측정에서 RAG threshold 0.40은 정답·출처 80%였고, 0.35로 조정 후 각각 100%가 됐습니다.
평균 지연은 1.325초에서 1.346초, 질문당 토큰은 1,183.0에서 1,427.5로 변해 정확도와 비용의
trade-off를 수치로 선택했습니다.

## 추가 기능

- 안전 폴백: 잘못된 API 키 장애 주입에서도 HTTP 200 정형 응답과 traceId를 유지합니다.
- 시맨틱 캐시: 출처가 있는 첫 규정 질문에만 적용합니다. 주문·접수·멀티턴은 캐시하지 않습니다.
  동일 질문 실제 측정은 2.392초에서 0.094초로 단축됐습니다.
- 웹 UI: Basic 인증으로 SSE 스트리밍 답변과 출처를 한 화면에서 확인합니다.
- Prometheus: `/actuator/prometheus`에서 사용자 정의 `ai_*` 지표를 수집할 수 있습니다.

## 보안 및 제한

- `.env`와 키 파일은 Git/제출물에서 제외합니다. 프롬프트 전문도 로그로 남기지 않습니다.
- 입력은 4,000자로 제한하고, 주민등록번호·카드번호·직접 인젝션은 모델 호출 전에 차단합니다.
- 캐시는 현재 인메모리 최대 200건이라 재시작 시 초기화됩니다. 다중 인스턴스 운영은 Redis 등 공유
  캐시와 TTL/문서 버전 기반 무효화가 필요합니다.
