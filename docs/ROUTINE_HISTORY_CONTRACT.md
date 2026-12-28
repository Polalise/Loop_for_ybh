# 선택 루틴의 요일과 운동 구성 이력

Orca item:271 · OC1229 · D265 승인 e3489 · 기준 [dev 073fdfe0](https://github.com/Polalise/Loop_for_ybh/commit/073fdfe0f8aac944eb0dffd673ef970579022cb7). 아래 저장 형식과 v2는 구현 제안이다. 승인된 동작을 검증할 때까지 새 쓰기와 편집 화면은 닫아 둔다.

## 현재 경계

| 경로 | 유지하거나 연결할 동작 |
| --- | --- |
| [26.sql](../uhabits-core/assets/main/migrations/26.sql), [27.sql](../uhabits-core/assets/main/migrations/27.sql), [RoutineRepository](../uhabits-core/src/commonMain/kotlin/org/isoron/uhabits/core/database/RoutineRepository.kt) | RoutineHabitMeta는 UUID별 분류, RoutineTemplateItems는 기본 처방, RoutineProgramState는 프로그램 설치 상태다. 어느 것도 사용자별 변경 이력을 담지 않는다. |
| [TodayActivity](../uhabits-android/src/main/java/org/isoron/uhabits/activities/today/TodayActivity.kt), [RoutineReport](../uhabits-core/src/commonMain/kotlin/org/isoron/uhabits/core/models/RoutineReport.kt), [PlannedRate](../uhabits-core/src/commonMain/kotlin/org/isoron/uhabits/core/models/PlannedRate.kt) | 홈·목록의 workoutDay/isWorkoutDue와 DAILY 분기를 공통 조회로 모은다. [#117](https://github.com/Polalise/Loop_for_ybh/pull/117)의 날짜별 UUID 집합 계산과 직접 기록의 count를 각각 재사용한다. |
| [RoutineDescription](../uhabits-android/src/main/java/org/isoron/uhabits/activities/today/RoutineDescription.kt), [WorkoutDetailViews](../uhabits-android/src/main/java/org/isoron/uhabits/activities/today/WorkoutDetailViews.kt), [WorkoutEditDraft](../uhabits-android/src/main/java/org/isoron/uhabits/activities/today/WorkoutEditDraft.kt) | parse는 표시용이다. 현재 일별 기록과 별도로 영속 종목 체크를 신설한다. [#118](https://github.com/Polalise/Loop_for_ybh/pull/118)의 위치 기반 편집과 전체 취소를 유지한다. |
| [AutoBackup](../uhabits-android/src/main/java/org/isoron/uhabits/database/AutoBackup.kt), [DatabaseUtils](../uhabits-android/src/main/java/org/isoron/uhabits/utils/DatabaseUtils.kt), [LoopDBImporter](../uhabits-core/src/commonMain/kotlin/org/isoron/uhabits/core/io/LoopDBImporter.kt) | saveDatabaseCopy는 안정화한 DB를 복사한다. 가져오기는 소스 마이그레이션 후 UUID로 생성·수정하고 Repetitions를 날짜별로 반영한 다음 RoutineRepository.importFrom을 호출한다. 마지막 단계에서만 충돌을 찾으면 앞선 변경이 남는다. |
| [PcSync](../uhabits-android/src/main/java/org/isoron/uhabits/sync/PcSync.kt), [loop_server.py](../server/loop_server.py) | exportRecords/applyRecords는 habit:UUID와 entry:UUID:unixTime을 교환한다. 서버 validate는 키와 필드를 제한한다. 기존 synchronize는 snapshot 전에 finishPending으로 전송 또는 저장된 응답 적용을 할 수 있다. |

## 1. 순수 이력 조회와 편집 전이

첫 변경은 core commonMain의 RoutineHistory와 jvmTest의 RoutineHistoryTest로 한정한다. DB·Android·시계 없이 기준 상태, 버전 목록, 체크, 명시적 날짜와 새 ID 공급자를 입력한다. `resolve(uuid, day)`는 그날의 요일 집합과 순서 있는 운동 행을 반환하고 `edit(uuid, expectedHead, localToday, operations)`는 새 불변 상태 또는 충돌을 반환한다.

- 키는 Habits.uuid다. 같은 이름의 루틴과 로컬 숫자 ID를 구분한다. 기준 상태에 최초 편집 직전의 기본 규칙과 원문을 고정한다. 기본 UUID 끝 101/102/103/104는 각각 월/화/목/토다. 나머지는 기존 DAILY 운동 분기를 유지하고 주 n회 목표에서 특정 요일을 추론하지 않는다. 선택하지 않은 루틴과 빈도·알림 요일은 변경하지 않는다.
- 저장 시점 기기의 현지 달력일을 effectiveFrom으로 한 번 읽는다. 화면의 과거 선택일이나 서버 수신일을 쓰지 않는다. 날짜는 YYYY-MM-DD로 교환하고 시간대 변경 후에도 재해석하지 않는다. 기준 이후 버전은 versionId, parentId, effectiveFrom, 전체 요일·구성 스냅샷을 갖는다. 조회일 이하인 마지막 버전을 고른다. 같은 날 연속 저장은 부모를 잇는 마지막 자식이 이긴다. 다른 축은 직전 값을 복사한다. 이전 날짜로 역행하거나 부모가 갈라지면 보류한다.
- 원본 description 전체와 각 행의 원문·처방·안내·휴식·도입부·섹션을 보존한다. 파싱 결과로 원문을 다시 만들지 않는다. 미인식 문단과 수정하지 않은 범위 표기까지 그대로 둔다. 최초 행마다 별도 exerciseId를 한 번 발급하고 초안 연산과 함께 이동한다. 이름·현재 위치로 체크를 재연결하지 않는다. 세트와 반복은 각각 양수 하한 ≤ 상한이며 단일값도 허용한다. 수정한 숫자 외 각 다리·근육 표기는 유지한다. 해석 불가 처방의 숫자 편집은 거부한다.
- 체크 키는 (habitUuid, localDay, exerciseId)다. 이동과 수량 수정은 ID를 유지한다. 추가와 교체는 동명이어도 새 ID로 미체크에서 시작한다. 삭제·교체한 옛 체크는 과거 버전에 남기고 현재 목록에서만 제외한다. 체크 해제도 명시적으로 저장한다. 취소는 ID 배열까지 복구하고 쓰기 0건이다. 일별 originalEntries의 완료·미완료·건너뜀·수치·메모는 별개다. 전체 종목을 체크해도 하루 완료를 쓰지 않으며 그 역도 같다.

**완료 조건**은 다음 합성 사례가 순수 테스트에서 통과하는 것이다. 2026-10-14 수요일에 월요일 루틴 A만 수·금으로 바꾸면 12일 월요일은 여전히 예정이고 14·16일은 예정, 19일은 제외다. 동명 B는 그대로다. 같은 날 두 번째 편집과 자정 이후 조회에도 앞선 날짜의 결과가 같다. 동명 행 X·Y와 Z를 모두 체크한 뒤 Y를 맨 앞으로 이동하고 X의 2~3세트 × 각 다리 8~12회를 수정하면 체크 셋이 같다. Y만 교체하면 새 행만 꺼지고 X·Z 및 전날 Y와 당일 하루 완료·메모가 남는다. 마지막 행 삭제, 역전 범위, 오래된 head는 무변경으로 거부한다.

## 2. 로컬 저장과 복원 (1 이후)

[현재 DB 버전 27](../uhabits-core/src/commonMain/kotlin/org/isoron/uhabits/core/Constants.kt) 다음 빈 마이그레이션에 버전(루틴 UUID, 버전 ID, 부모, 적용일, 기준 규칙, 요일, 원문), 행(버전, 종목 ID, 순번, 처방 원문과 범위·안내), 체크(위 키, 상태, 참조 버전)를 추가한다. 기준 버전은 시작일 제한이 없다. 기존 DB는 이력 없이 읽을 수 있어야 한다. 첫 저장에서 기준과 새 버전을 함께 기록한다. 루틴별 부모·날짜 단조성, 버전별 순번과 행 ID 유일성, 체크의 소속을 검사하고 head 재확인부터 전체 쓰기까지 한 트랜잭션으로 묶는다. 보관 시 이력을 유지한다.

자동·수동 DB 백업에 세 표를 함께 포함한다. 가져오기는 임시 복사본에서 버전 검사·이관·전체 참조 검증을 먼저 끝낸다. UUID 기준으로 같은 버전·같은 내용은 한 번만 적용하고 동일 계보의 확장만 수용한다. 이력이 없는 옛 백업은 신규 UUID에 기준 규칙을 쓰며 기존 이력과 원문을 덮을 경우 적용 전에 중단한다. 미래 형식, 누락된 부모, 다른 내용의 동일 ID, 서로 다른 체크의 우선순위 불명은 전체 보류한다. 기존 생성·수정 명령과 메타 가져오기까지 검증된 임시 DB에서 끝낸 후 일괄 교체하고 모델을 다시 읽는다. CSV는 전체 복원 경로에서 제외한다.

**완료 조건**은 합성 v27 → 신규 DB → 백업 → 다른 숫자 ID의 DB로 두 번 복원해 UUID별 버전·원문·순서·범위·체크와 Repetitions의 timestamp/value/notes가 같고 중복이 없는 것이다. 마지막 행 오류·복사 실패 시 기존 DB와 메모리 모두 이전 상태여야 한다.

## 3. PC 왕복과 차단 (2 이후, 2와 함께 출시)

- Android와 서버에 v2 snapshot/commit 및 읽기 전용 기능 협상을 함께 도입한다. 기존 두 키를 유지하고 history:UUID 하나에 형식 버전, 기준·전체 버전·행·날짜별 체크를 넣어 원자적으로 검증한다. 양쪽에서 부모 habit, 참조, 범위, 크기를 검사한다. 누락이나 잘림을 삭제로 처리하지 않는다. 서버의 변경 이력·재전송 응답·백업과 앱의 capture/base/pending에도 전체 내용을 포함한다.
- 앱은 **finishPending 이전**에 서버 ID와 지원 형식을 확인한다. 구서버·미응답·미지원 형식·옛 pending 또는 캐시 응답이면 전송·병합·로컬 적용·base 변경 없이 중단하고 업데이트 안내를 표시한다. v1로 재시도하지 않는다. 서버는 전환 시 DB에 최소 프로토콜을 고정하고 같은 잠금 아래 v1 snapshot/commit을 캐시 재생과 쓰기 전에 거부한다. 옛 클라이언트의 빈 전체 전송과 대량 삭제 승인도 우회할 수 없다.
- 기존 server_id, base_revision, request_id와 3자 병합을 유지한다. 독립 UUID는 병합하고 양쪽이 같은 이력을 다르게 수정했거나 한쪽이 부모를 삭제하면 전체 적용을 보류한다. 전체 보존·삭제 승인으로 이력 충돌을 해소하지 않는다. 서버 승인 후 로컬 실패 시 원래 pending을 유지하고 같은 요청의 응답을 검증한 뒤 원자 적용에 성공해야 base를 전진시킨다.
- 전환 전 쓰기를 멈추고 양쪽 DB와 동기화 상태를 한 쌍으로 백업한다. 실패 시 쓰기·동기화를 잠그고 새 상태를 별도 보존한다. 신규 기록이 없을 때만 검증한 전환 전 쌍과 호환 버전을 함께 복원한다. 신규 기록이 있으면 기능만 끄고 호환 버전에서 대조·복구할 때까지 구버전 실행을 보류한다.

**완료 조건**은 합성 A → PC → B 왕복과 동일 요청 재전송에서 2의 비교값이 일치하는 것이다. 신앱/구서버, 구앱/전환 서버, 옛 pending, 분기 충돌, 고아 체크 각각에서 양쪽 데이터·revision·base·pending 변화가 0건이어야 한다. 응답 유실 후 재개와 전환 전 복구도 각각 검증한다.

## 4. 화면 연결 (1~3 통과 후)

[PR #116 후속 TODO](https://github.com/Polalise/Loop_for_ybh/pull/116/files) 1·3의 계약 부분을 이 문서로 충족한다. 해당 항목의 화면 구현과 2의 분기·네 차트·접근성은 기존 작업에 남긴다. 홈·오늘·상세·[ReportDashboardView](../uhabits-android/src/main/java/org/isoron/uhabits/activities/today/ReportDashboardView.kt)가 같은 날짜별 조회를 사용한다. 드래그와 이동 버튼은 같은 초안 연산을 쓰고 저장 직전 head와 원문을 재검사한다. 과거 화면에서 소급 저장하지 않는다.

**완료 조건**은 같은 날짜의 예정 UUID가 모든 화면에서 일치하고 취소·재진입·백업 복원 후에도 구성과 체크가 일치하는 것이다. 월·수·금 예정 중 수·금 완료와 화요일 보충 완료라면 예정 2/3(67%), 직접 기록 3/3(100%)이다. 미래는 제외하고 예정 0건은 비율 없음으로 표시한다. 직접 기록 전체 기간과 수치 목표 판정은 유지한다.

**결정 전 보류** 대상은 기존 이력과 다른 자유 입력 원문의 재해석, 두 기기가 각각 발급한 동명 행의 동일성, 분기한 이력의 승자 선택, 삭제한 루틴의 영구 이력 정리다. 자동 대응이나 마지막 수신값으로 덮어쓰지 않는다.
