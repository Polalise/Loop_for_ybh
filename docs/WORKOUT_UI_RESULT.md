# 운동 상세 시안 구현 · 2026-10-28

기준은 `outputs/workout-ui-concepts-20261028/`의 별도 시안 5종이다. Android Views / Material Components로 구현했으며, 화면 자체를 이미지로 덮지 않는다. 승인한 주황·네이비와 기존 덤벨 배너를 사용한다. 생성한 노트·연필 에셋은 `design/assets/workout-detail-v1/memo-empty.png`에 원본을 보존한다.

## 동작

- 기록 화면은 날짜·상태, 선택한 날의 메모, 최근 기록, 접힌 범례·전체 기록 순서다. 날짜 화살표와 최근 날짜 선택은 메모와 하단 기록 대상까지 함께 갱신한다.
- 동작 펼침은 세트·횟수·부위, 명시된 휴식, 수행 요령, 주의할 점으로 구분한다. 같은 페이지 객체를 재사용하여 메모 편집 및 탭 왕복 후 펼침을 보존한다. 모두 접기로 동작을 한 번에 닫는다.
- 휴식 안내는 원문의 실제 표를 네이티브 열로 표시하고, 강도·준비·회복 안내를 접어 제공한다. 연결된 동작 안내로 돌아갈 수 있다.
- 점검 질문은 저장되는 체크박스로 표현하지 않는다. 몸 상태·루틴 유지 질문과 메모 예시를 먼저 보여주며 나머지 질문·조정 원칙·전체 기록 양식은 접어 제공한다. 예시 복사는 시스템 클립보드, 메모 쓰기는 실제 선택 날짜의 편집 경로를 사용한다.
- 원본 설명과 DB 스키마, 루틴 단위 기록, 미기록/자동 완료/미래 의미를 유지한다. 시안의 예시 기록을 사용자 DB에 설치하지 않는다. 미래 쓰기는 기존 저장 경로와 UI 양쪽에서 차단한다.

## 비교 방법

`outputs/workout-ui-implementation-20261028/index.html`에서 시안과 실제 에뮬레이터 PNG/XML 및 여는 조작을 확인한다. 기기 프레임·시스템 시각·예시 날짜·실제 기록 내용은 비교에서 제외한다. 구성 30점, 색상 20점, 글자 위계 20점, 컴포넌트 20점, 에셋 10점으로 사람이 비교하는 시각 평가이며 픽셀 동일률이나 자동 측정치가 아니다. 실제 처방을 보존하므로 시안에 생략된 휴식 행과 원문 문구가 포함될 수 있다.

| 화면 | 수동 평가 | 시안 | 에뮬레이터 |
|---|---:|---|---|
| 기록 빈 상태 | 93/100 | [시안](../design/workout-detail-v1/01-records-empty.png) | [실제](images/workout-concepts/01-records-empty.png) |
| 기록 작성 상태 | 90/100 | [시안](../design/workout-detail-v1/02-records-filled.png) | [실제](images/workout-concepts/02-records-filled.png) |
| 운동 동작 펼침 | 94/100 | [시안](../design/workout-detail-v1/03-exercise-expanded.png) | [실제](images/workout-concepts/03-exercise-expanded.png) |
| 공통 휴식 안내 | 91/100 | [시안](../design/workout-detail-v1/04-rest-guide.png) | [실제](images/workout-concepts/04-rest-guide.png) |
| 점검·메모 예시 | 92/100 | [시안](../design/workout-detail-v1/05-review-memo-example.png) | [실제](images/workout-concepts/05-review-memo-example.png) |

고유 네이티브 테스트 **8개**, Android 단위 **9개**, 코어 **283개**의 최신 결과가 성공이다. 4개 루틴의 어두운 기록 화면과 글꼴 130%의 기록·메모·점검 상태를 추가 캡처했다. 리뷰 102개 항목은 공통 구현 적용 표시이며 102개 상태를 각각 재촬영한 결과가 아니다.

## 검증 경로

`WorkoutConceptTest`는 격리된 `.quality` 에뮬레이터에서 5종 캡처와 날짜별 저장·취소·원본 상태 보존·클립보드, 4개 루틴의 어두운 화면, 130% 글꼴을 확인한다. `RoutineDetailTest`는 기존 기록·메모·날짜·미래·일반 수치 루틴 경로를 검증한다. 테스트는 일반 사용자 앱에서 실행할 수 없다. 최종 점수와 실행 결과는 `docs/quality/workout-ui-20261028.json`에 기록한다. 실제 휴대폰·TalkBack·API31 이상은 이번 검증 범위에 포함하지 않는다.

화면 재배치 후 기존 테스트의 위치·클릭 가정을 갱신했다. 전체 실행과 필요한 개별 재검증 로그를 함께 보존하며 고유 테스트별 최신 결과로 집계한다. 예전 실패 로그를 성공 로그로 대체하지 않는다.
