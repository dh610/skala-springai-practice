# SKALA HelpDesk AI 실험 및 시행착오 기록

이 문서는 최종 제출 보고서에 사용할 수 있도록 구현 중 발생한 중요한 시행착오와 판단 근거를
누적한다. 단순 성공 메시지가 아니라 재현 가능한 관측값과 설정 변경 이유를 기록한다.

## 빠른 요약

| ID | Phase | 주제 | 결론 |
|---|---:|---|---|
| EXP-001 | 0 | Compose 환경 분리 | 디렉터리 기반 프로젝트명으로 새 컨테이너·볼륨이 생성됨 |
| EXP-002 | 0 | Swagger 403 | Spring Security 공개 경로에 Swagger/OpenAPI 경로를 명시해야 함 |
| EXP-003 | 0 | 한글 curl 요청 | 한글 쿼리는 `--data-urlencode`로 인코딩해야 함 |
| EXP-004 | 1 | Memory Advisor 호출 실패 | 모든 AI 호출에 `ChatMemory.CONVERSATION_ID`가 필요함 |
| EXP-005 | 1 | 이름 기억 실험 | 메모리는 저장됐지만 빈 RAG 근거 정책 때문에 답변은 거절됨 |
| EXP-006 | 2 | RAG threshold 보정 | 실제 관련/비관련 점수를 측정해 `0.62`에서 `0.40`으로 조정 |
| EXP-007 | 2 | 재인제스트 중복 | source 기준 삭제 후 삽입하여 청크 수 `4 → 4` 유지 |

---

## EXP-001 — 동일 Compose 파일을 다른 디렉터리에서 실행할 때의 격리

- 날짜: 2026-08-20
- Phase: 0
- 목적: 이전 프로젝트에서 같은 `.env`와 Compose 구성을 사용했을 때 데이터가 이어지는지 확인
- 확인 방법:
  - `docker compose ls`
  - `docker compose up -d`
  - `docker compose ps`
- 관측값:
  - Compose 프로젝트명: `springai-day3`
  - 컨테이너: `springai-day3-pgvector-1`
  - 볼륨: `springai-day3_pgdata`
  - 네트워크: `springai-day3_default`
  - 기존 실행 중인 Compose 프로젝트는 없었음
- 결론: 기본 설정에서는 디렉터리명을 Compose 프로젝트명으로 사용하므로 새 환경이 생성된다.
  단, 동일한 `COMPOSE_PROJECT_NAME`, `docker compose -p`, `container_name`, 외부 볼륨 또는 고정된
  볼륨 이름을 사용하면 리소스가 충돌하거나 공유될 수 있다. 호스트 포트 `5432`도 동시에 하나의
  컨테이너만 사용할 수 있다.
- 반영: 현재 프로젝트 전용 named volume을 그대로 사용하고 pgvector 이미지는 계획과 맞는 `pg17`로
  통일했다.
- 보고서 활용: 개발 환경 격리와 재현 가능한 인프라 구성 근거

## EXP-002 — Swagger 의존성은 있으나 403이 발생한 문제

- 날짜: 2026-08-20
- Phase: 0
- 목적: Swagger UI를 주 검증 수단으로 사용할 수 있는지 확인
- 증상:
  - `/swagger-ui/index.html` → HTTP 403
  - `/v3/api-docs` → HTTP 403
- 원인: `springdoc-openapi` 의존성은 정상이나 Spring Security에서 `/hello`와 health만 공개하고
  Swagger 경로는 인증 대상으로 남겨 두었다.
- 반영:
  - `/swagger-ui/**`
  - `/swagger-ui.html`
  - `/v3/api-docs/**`
  를 공개 경로에 추가했다.
- 결과: Swagger UI와 OpenAPI JSON 모두 HTTP 200.
- 보고서 활용: API 문서 도구와 보안 필터 체인의 관계를 확인한 사례

## EXP-003 — 한글 쿼리를 URL에 직접 넣을 때 HTTP 400

- 날짜: 2026-08-20
- Phase: 0
- 증상: 한글이 완전히 URL 인코딩되지 않은 `/hello?q=...` 요청이 Tomcat에서 HTTP 400으로 거절됨
- 원인: RFC 3986 요청 대상에 허용되지 않는 문자가 URL에 포함됨
- 해결:

  ```bash
  curl --get --data-urlencode 'q=Spring AI를 한 문장으로 설명해 주세요.' \
    http://localhost:8080/hello
  ```

- 결과: 실제 OpenAI 답변 수신 성공.
- 보고서 활용: 한글 API 테스트 명령을 재현 가능하게 작성할 때 사용

## EXP-004 — MessageChatMemoryAdvisor의 conversationId 누락

- 날짜: 2026-08-20
- Phase: 1
- 목적: 공통 ChatClient에 JDBC Memory Advisor를 연결한 뒤 `/hello` 동작 확인
- 증상: `/hello` 호출이 실패하고 서버 로그에 다음 예외가 발생

  ```text
  IllegalArgumentException: conversationId cannot be null
  ```

- 원인: `MessageChatMemoryAdvisor`를 기본 Advisor로 연결하면 모든 호출에 대화 ID를 전달해야 한다.
- 반영: `/hello`에 `sessionId` 파라미터를 추가하고 다음 Advisor 파라미터로 전달했다.

  ```java
  advisor.param(ChatMemory.CONVERSATION_ID, sessionId)
  ```

- 결과: `/hello` 정상 응답 및 `spring_ai_chat_memory` 테이블에 USER/ASSISTANT 2행 저장.
- 보고서 활용: 세션 단위 대화 격리 구현의 필수 조건

## EXP-005 — 이름 기억 실험에서 `확인되지 않습니다`가 반환된 이유

- 날짜: 2026-08-20
- Phase: 1
- 실험:
  1. 같은 `sessionId=phase1-memory`로 `나는 윤동현이야` 요청
  2. 이어서 `내 이름이 뭐라고 했지?` 요청
- 증상: 두 요청 모두 `확인되지 않습니다.` 반환
- DB 관측값:

  ```text
  USER      나는 윤동현이야
  ASSISTANT 확인되지 않습니다.
  USER      내 이름이 뭐라고 했지?
  ASSISTANT 확인되지 않습니다.
  ```

- 추가 관측: 당시 `vector_store` 행 수는 0이었다.
- 결론: JDBC 메모리 저장 실패가 아니다. 대화는 정확히 저장됐지만, 모든 질문에 적용된
  `QuestionAnswerAdvisor`와 근거 우선 시스템 정책이 빈 RAG 결과를 근거 없음으로 처리했다.
- 판단: Phase 1 완료 기준인 설정 주입, 앱 기동, `/hello`, JDBC 저장 자체는 통과한다. 일반 대화와
  규정 질문을 구분하는 라우팅은 이후 Chat 업무 흐름에서 보완할 후보로 남긴다.
- 보고서 활용: Memory와 RAG가 함께 있을 때 발생하는 정책 충돌 사례

## EXP-006 — 실제 임베딩 점수를 이용한 RAG threshold 보정

- 날짜: 2026-08-20
- Phase: 2
- 목적: 계획값 `similarityThreshold=0.62`가 실제 한국어 규정 문서에 적합한지 확인
- 질문: `단순 변심 반품은 며칠 이내인가요?`
- 관측값:

  | 순위 | 출처 | score | 판정 |
  |---:|---|---:|---|
  | 1 | 반품교환규정.md | 0.4481 | 직접 관련 |
  | 2 | 반품교환규정.md | 0.4238 | 관련 문서의 환불 시점 청크 |
  | 3 | 회원등급혜택.md | 0.1992 | 비관련 |
  | 4 | 배송정책.md | 0.1764 | 비관련 |

- 문제: threshold `0.62`에서는 직접 관련된 1위 청크도 제외된다.
- 결정: 관련 문서 최저 구간과 비관련 문서 최고 구간 사이인 `0.40`으로 threshold를 조정했다.
- 결과: 공통 ChatClient RAG 호출에서 `수령 후 7일 이내`라는 답과 반품·교환 규정 출처가 반환됐다.
- 주의: 문서 또는 golden set이 늘어나면 threshold를 다시 측정해야 한다. 현재 값은 3개 문서에 대한
  초기 보정값이다.
- 보고서 활용: 임의의 상수 대신 실제 검색 품질 측정으로 하이퍼파라미터를 결정한 근거

## EXP-007 — 문서 재인제스트의 중복 방지

- 날짜: 2026-08-20
- Phase: 2
- 목적: 동일 문서를 다시 적재했을 때 검색 결과가 중복 청크로 오염되지 않는지 확인
- 방법: 세 문서를 인제스트한 뒤 같은 API를 한 번 더 호출하고 `vector_store` 행 수 비교
- 관측값:
  - 첫 인제스트: 반품 2 + 배송 1 + 회원 1 = 총 4개 청크
  - 두 번째 인제스트 후: 총 4개 청크
- 결론: `source` 메타데이터 기준 삭제 후 재삽입이 정상 동작한다.
- 보고서 활용: 운영 중 규정 개정과 재색인을 고려한 멱등성 증거

---

## 후속 확인 항목

- 문서 수와 질문 golden set이 늘어난 뒤 threshold `0.40` 재평가
- 일반 대화에는 Memory만, 규정 질문에는 RAG를 적용하는 라우팅 여부 결정
- 현재 개발 단계에서 공개한 `/api/admin/**`를 Phase 7에서 ADMIN 역할로 제한
- Spring 시작 로그의 Bean Validation provider 경고를 DTO 검증 도입 시 함께 정리
