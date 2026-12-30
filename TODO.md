# 회귀 테스트

- [x] **286 · HabitBull 같은 루틴·같은 날짜 충돌 행은 파일 전체 거부(Orca 조사 285).** 수정 전 새 충돌 시험 4건이 실패했고 행 순서에 따라 마지막 값·메모만 남았다. 수정 후 HabitBull 시험 41건이 통과했다. 충돌 시 신규 루틴·기록 0건과 기존 UUID·값·메모 보존을 확인했다. 동일한 중복은 한 건으로 저장하고 다른 루틴의 같은 날짜 기록은 따로 보존한다.
- [x] **280 · 1600년 이전 날짜의 CSV 내보내기 왜곡 방지(Orca 조사 277).** 수정 전 새 시험에서 `1599-12-31`이 `1600-01-00`으로 출력됐다. 수정 후 `0001-01-01`, `1599-12-31`, `1600-01-01`의 Unix 시간 왕복과 CSV 문자열을 검증한 `DatesTest` 15건이 모두 통과했다.
- [x] **278 · HabitBull 날짜에 초과 조각이 있으면 가져오기 거부(Orca 조사 277).** 수정 전 `2025-03-01-99`와 `3/1/2025/99`가 예외 없이 처리돼 새 시험 2건이 실패했다. 수정 후 HabitBull 시험 36건 통과. 정상 행과 오류 행의 순서를 바꿔도 신규 루틴·기록은 0건이며 기존 루틴 UUID와 3월 1일 값·메모를 보존한다.
- [x] **279 · 목표 카드의 큰 누적량이 Int 상한에서 잘리지 않게 표시(Orca 조사 277).** `TargetCardPresenterTest.largeTotalsExcludeSkippedDaysWithoutSaturating`에서 원시값 11억 두 건과 건너뜀 하루의 주·월·분기·연 합계가 수정 전 2,147,483.647로 잘렸고 수정 후 2,200,000으로 표시됐다. 기존 `EntryListTest.testNumericalGroupedSumAboveIntMax`도 변경 없이 통과했다.
- [x] **270 · 저장 전 운동 구성을 편집하고 취소하면 전체 원본을 복원한다(Orca item:270, D265).** `WorkoutEditDraftTest`에서 같은 이름의 종목을 위치별로 구분해 추가·삭제·교체·순서 이동과 세트·반복 범위 수정을 검증한다. 미편집 처방과 안내를 보존하고 잘못된 위치와 빈 구성을 거부한다. 완료 체크·영구 ID·이력 정책은 268 결정 대기다.
- [x] **269 · 주·월·분기 예정 달성률과 전기 비교를 독립 계산한다(Orca item:269, D265).** 현지 날짜별 UUID 집합에서 오늘까지의 예정만 합산한 뒤 반올림한다. 2026-10-12~18 월·수·금 중 수·금 완료 시 예정 67%, 직접 기록 100%이며 화요일 보충 기록은 보존하고 예정 집계에서 제외한다.
- [x] **260 · HabitBull CSV에서 빈 이름·공백뿐인 이름을 그룹화 전에 거부한다(Orca item:260, 조사 257 후보 ③).** `73420907` · `ImportTest.testHabitBullRejectsEmptyName`과 `testHabitBullRejectsWhitespaceName`에서 두 기록의 병합을 재현했고 수정 후 양방향 입력에서 신규 저장 0건과 기존 UUID·기록·메모 보존을 확인했다.
- [x] **258 · 월 목표 3에서 12일을 건너뛰면 원시값 1800은 최소·최대 목표를 모두 달성하고 1799는 최대, 1801은 최소만 달성한다** (Orca item:258, 조사 item:257 후보 ①, `7fe1cc1a`, `EntryListTest.testMonthlyCompletionAtTargetAdjustedForSkips` 수정 전 최대 목표 실패, 수정 후 통과).
- [x] **249 · CSV ZIP에서 한글 루틴 폴더명과 선택 순서를 보존하고 경로 구분자와 금지 문자를 제거한다** (Orca item:249, 조사 item:246 후보 ③, `9c46bb16`, `HabitsCSVExporterTest` 6건 통과).
- [x] **234 · PC 서버 시작 백업은 원본·복사 폴더별로 유효한 UTC 시각 이름의 최신 14개만 유지하고 그 외 파일은 보존한다(Orca item:234, 출처 조사 item:233 후보 1).**
- [x] **229 · HabitBull CSV에서 첫 레코드가 표준 헤더일 때만 건너뛰고, 헤더 없는 첫 행과 이름이 `HabitName`인 습관의 완료 기록과 메모를 보존한다(Orca item:229, 출처 조사 item:226 후보 3).**
- [x] **230 · HabitBull CSV의 BOM과 선행 빈 줄을 건너뛰고 첫 레코드의 앞 6열이 표준 헤더와 일치할 때만 인식한다(Orca item:230, 229 후속).**
- [x] **247 · HabitBull CSV에서 인용되지 않은 메모 중간의 큰따옴표를 그대로 보존하고 다음 행과 분리한다(Orca item:247, 조사 246 후보 ①).** `808355e3` · `ImportTest.testHabitBullPreservesQuotesInsideUnquotedNotes`에서 수정 전 1건, 수정 후 두 날짜의 메모 2건을 확인했다.
- [x] **259 · HabitBull CSV에 음수가 있으면 저장 전에 파일 전체를 거부하고 기존 습관 UUID·기록·메모를 보존한다(Orca item:259, 조사 257 후보 ②).** `a893cc07` · `ImportTest.testHabitBullRejectsNegativeValue*`에서 단독·수치형 혼합 입력의 -1000 저장을 재현했고 수정 후 HabitBull 시험 32건이 통과했다.
- [x] **228 · 오늘·목록·상세 수치 입력에 코어 반올림 규칙을 공통 적용하고 예약값 충돌을 거부하되 명시적 건너뜀은 유지한다(Orca item:228, 출처 조사 item:226 후보 1).**
- [x] **227 · HabitBull CSV 수치 값의 1000배 환산 결과가 Int 범위를 벗어나면 저장 전에 파일 전체를 거부한다(Orca item:227, 출처 조사 item:226 후보 2).**
- [x] **220 · 일일 수치 목표의 분기 진행률에 실제 분기 일수 적용(Orca item:220, 출처 조사 item:217 후보 3).**
  - `9b8e09aa`에서 하루 1씩 기록하면 2025년 3월 31일에는 90/91, 9월 29일에는 91/91로 표시됐다. 분기 목표를 구할 때 해당 분기 세 달의 일수를 더한 뒤 일일 목표에 곱하도록 수정했다.
  - `TargetCardPresenterTest` 4건이 통과했다. 평년·윤년 1분기 90·91일, 2분기 91일, 3·4분기 92일의 마지막 날에 실적과 목표가 일치하며, 건너뜀 하루 차감과 주·월·연 목표 및 분기 라벨 키 91이 유지된다.
  - 코어 JVM 321건, Android JVM 36건과 `assembleDebug`가 통과했다. 기존 실패 0건, 새 실패 0건.

- [x] **219 · 주간·월간 수치 목표 판정의 정수 오버플로 방지(Orca item:219, 출처 조사 item:217 후보 2).**
  - 기준 `1788847e`에서 원시값 11억 두 건의 합이 음수로 바뀌어 목표 200만에 주간 최소 목표는 미달, 월간 리포트의 최대 목표는 달성으로 표시됐다. `recomputeCompletion`에서 각 값을 `Long`으로 변환해 더하도록 수정했다.
  - 집중 JVM 25건이 통과했다. 주간·월간 합계 220만에서 최소 목표 달성·최대 목표 초과, 건너뜀에 따른 목표 조정, 미기록 제외와 원본 값·메모 보존을 확인했다.
  - 전체 코어 JVM 317건 중 305건이 통과했고, 공용 임시 파일 잠금으로 실패한 마이그레이션 12건은 잠금 해제 후 모두 통과했다. Android JVM 36건과 `assembleDebug`도 통과했다.
  - [x] 후속 · `computeWeekdayFrequency`와 `groupedSum`의 수치 합계가 `Int` 범위를 넘을 때의 처리 방식을 검토한다.
    - 항목 221 · 두 함수에서 원시값 11억 두 건의 합이 -2,094,967,296으로 바뀌는 문제를 재현하고, `Long`으로 더한 뒤 `Int.MAX_VALUE`로 포화되는 것을 JVM 시험으로 확인했다.
  - [x] 후속 · 코어 JVM 테스트의 임시 경로를 실행별로 분리해 동시 실행 시 파일 잠금을 방지한다.
    - 항목 222 · 시험별 임시 폴더를 사용하고 DB 연결을 닫은 뒤 폴더를 삭제한다. 코어 JVM 두 실행에서 각각 330건이 통과했고 파일 잠금과 남은 시험 폴더는 0건이었다.

- [x] **218 · HabitBull CSV에서 존재하지 않는 날짜로 인한 기록 덮어쓰기 차단(Orca item:218, 출처 조사 item:217).**
  - 기준 `1788847e`에서 `2025-02-29`와 `2/29/2025`가 모두 3월 1일로 처리돼 새 시험 2건이 실패했다. 이제 입력한 연·월과 해당 월의 일수로 날짜를 검사해 잘못된 행이 있으면 저장 전에 가져오기를 거부한다.
  - 두 형식과 두 행 순서 모두 메모리 DB에 추가된 습관·기록이 0건이고 기존 3월 1일 기록의 메모와 습관 UUID가 유지됐다. 실제 윤일인 2024년 2월 29일은 두 형식 모두 저장됐다.
  - F1(P2) · `6bc92c9d`에서 `1816801652-11-31` 입력은 3초 뒤에도 `Dates.kt:128`에서 반복 중이었다. 날짜 생성 전에 연도가 1~9999년인지 검사하도록 수정했다. 별도 JVM에서 범위를 벗어난 입력 4개를 두 행 순서로 검사하는 시험이 812ms에 통과했고 신규 습관·기록은 0건이었다.
  - F2(P3) · `6bc92c9d`에서 `1599-12-31`과 `12/31/1599`가 모두 거부됐다. 역변환을 없애고 기존 월별 일수 계산을 공유한 뒤 두 형식 모두 메모리 DB에서 1600년 1월 1일 전날과 당일의 값·메모를 각각 확인했다.
  - 수정 후 `ImportTest` 24건을 포함한 집중 시험 47건, 전체 코어 JVM 321건, Android JVM 36건과 `assembleDebug`가 통과했다. 기존 실패 0건, 새 실패 0건.

- [x] **210 · 수치형 요일별 합계에서 건너뜀·미기록 제외(Orca item:210, 출처 조사 item:208).**
  - `origin/dev` `b4f4d4fc`에서 합성 기록으로 시험 2건이 실패했다. 같은 달 토요일의 1000·건너뜀·메모만 있는 미기록 합계는 1002, 건너뜀 단독은 3이었다. 수치형 합산에 `clampedValue`를 적용한 뒤 각각 1000과 0으로 집계됐다.
  - `./gradlew :uhabits-core:jvmTest --tests org.isoron.uhabits.core.models.EntryListTest --console=plain --offline --no-daemon`으로 수정 후 18건이 통과했다. 원시값 0·1·2, 월·요일 구분, 체크형 직접 완료 횟수와 원본 값·메모 보존을 확인했다.
  - `./gradlew :uhabits-core:jvmTest :uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug --console=plain`으로 코어 JVM 314건, Android JVM 36건과 디버그 빌드가 통과했다. 기존 실패 0건, 새 실패 0건.

- [x] **209 · HabitBull CSV에서 여러 줄 메모 보존(Orca item:209, 출처 조사 item:208).**
  - 기준 `origin/dev` `a3579664`에서 합성 CSV를 가져와 재조회하니 LF·CRLF 모두 메모의 첫 줄만 남아 새 시험 2건이 실패했다. 원문에서 따옴표 밖의 줄바꿈만 행 경계로 처리하도록 수정했다.
  - `./gradlew :uhabits-core:jvmTest --tests org.isoron.uhabits.core.io.ImportTest --tests org.isoron.platform.io.StringsTest --console=plain --offline --no-daemon`으로 수정 후 16건이 통과했다. 쉼표·겹따옴표·원래 줄바꿈이 든 메모와 뒤 행, 날짜별 값 1000·2000, 기록 2건, 기존 동명 습관의 UUID·기록을 재조회해 확인했다. 짧은 행 건너뛰기와 기존 단일 행 자료도 통과했다.
  - `./gradlew :uhabits-core:jvmTest :uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug --console=plain`으로 코어 JVM 306건, Android JVM 36건과 디버그 빌드가 통과했다. 기존 실패 0건, 새 실패 0건.
  - R1(P1) · `265b0c89`에서 짧은 행이나 메모의 따옴표가 닫히지 않으면 뒤 기록이 누락되고 앞 행만 저장될 수 있어 시험 3건이 실패했다. 파일 끝까지 따옴표가 닫히지 않으면 저장 전에 가져오기를 거부하도록 수정했다. 세 입력 모두 DB 무변경을 확인했고 4줄 메모와 빈 메모를 포함해 집중 20건, 코어 JVM 310건, Android JVM 36건과 디버그 빌드가 통과했다.

- [x] **200 · 식사 DB v3 1단계 변환 시험 보강(PR #87, R1·R2).** 격리한 `MealPayload` 사본에 두 결함을 하나씩 넣고 `c5fbcbfd`의 시험과 수정한 시험을 비교했다. 앱의 저장 경로는 v2로 유지한다.
  - R1 · `join`이 결과를 복사한 뒤 입력의 `title`을 지워도 기존 6건은 모두 통과했다. 실제 인수 전체를 호출 전후 대조하자 같은 결함으로 3건이 실패했다.
  - R2 · 잘린 JSON은 파서가 거부해 `split` 호출이 0회였다. 파서 시험을 분리하고 사진 필드 누락과 잘못된 자료형 등 8개 입력을 `split`에 직접 전달한다. 내용이 있는 배열·객체를 빈 문자열로 바꾸는 결함은 기존 6건이 놓쳤고 새 시험 1건이 잡았다.
  - 원래 구현에서 `MealPayloadTest` 7건을 포함한 Android JVM 36건과 코어 JVM 303건이 통과했다. 서명을 끈 `assembleDebug`는 최신 상태였다.

- [x] **185 · 삭제된 drawable 경로와 WebP 출처 정리(항목 180 대조 보고 C01).** `origin/dev` `3532355e`에 없는 경로를 가리키는 lint 항목 4건만 제거하고 나머지 742건을 유지했다. [리소스 경로 기록](design/RESOURCE_PATHS.md)에 운동 메모의 WebP 전환과 기존 출처 기록 13건의 현황(유지 7건, 삭제 6건)을 정리했다.
  - 코어 JVM 303건(캐시), Android JVM 29건과 `assembleDebug`가 통과했다. debug APK에서 유지된 WebP 7개와 운동 메모 WebP를 확인했고, 삭제된 WebP 6개와 PNG 4개는 없었다.

- [x] **167 · DB 신규 생성과 백업 복원에 쓰는 SQL 파일명을 ASCII 숫자로 고정(Orca `item:167`, 출처 조사 `item:164`).** `HabitsDatabaseOpener`와 `LoopDBImporter`의 파일명 생성만 바꿨다.
  - 기준 `origin/dev` `d873a233`에서 `en-US`는 두 경로가 통과했다. `ar-u-nu-arab`에서는 코어 JVM과 API 28 `.quality` 신규 생성이 `٠٩.sql`, 합성 v26 백업 복원이 `٢٧.sql`을 요청해 실패했다. 복원 실패 뒤 기존 건너뜀 기록과 메모는 유지됐다.
  - 수정 후 두 로캘에서 `09.sql`부터 `27.sql`까지 19개 경로와 APK 안의 원본 파일을 대조했다. 신규 생성과 v26→27 복원이 통과했고 재조회한 UUID·수치형 km·날짜별 1250과 0·메모가 일치했다. SQL 파일 누락 시 기존 기록 보존을 포함해 집중 JVM 16건, 생성·복원·백업 계측 6건이 통과했다.
  - 격리 PC 서버(`127.0.0.1:18671`)에서 충돌 선택·응답 유실 후 재시도·DB 교체와 복원 보호 계측 5건이 통과했다. 별도로 같은 합성 행을 저장해 409 거절 후 중복 요청이 revision을 올리지 않았고 PC 백업 사본의 전체 기록이 일치했다. 시험 프로세스의 로캘을 복구하고 두 패키지와 일회용 AVD를 제거했으며 서버 종료를 확인했다. PC 시험용 임시 파일은 삭제가 차단돼 격리 폴더에 남았다.
  - 전체 코어 JVM 303건, Android JVM 29건, `assembleDebug`, `git diff --check`가 통과했다. 서버 테스트는 54건 중 53건이 통과했고 사용자 사진 결과가 필요한 1건은 건너뛰었다.

- [x] **171 · 리포트 날짜 선택 계측 후 하루 시작 지연 설정 복구(L1, `e1950` P3-1).** 항목 145 구현 `ctx_42f3892bb774`의 독립 리뷰 `ctx_aba43a054c0a`에서 발견한 P3 후속 후보를 2.2 지시에 따라 별도 교정했다. 당시 정책에 따라 #74(`35143ad314ff8870d4eb41f4eee9d179947332b7` → `dev` `e9780cefb68fd30f4ad453fd6bd2550063f7f95b`)는 병합하고 항목을 종료했다.
  - 리포트 4건 뒤에는 지연 설정이 파일에 `true`로 남고 식단까지 7건 뒤에는 기본값 `false`가 남았다. 종료 시 메모리에서 복구한 값의 비동기 저장이 끝나도록 기다린다. API 28 `.quality`에서 초기값 두 가지, 정상·단언 실패·예외, 단독·순서 변경 18개 조합 모두 종료 직후 저장값과 다음 프로세스의 값이 원래 값과 일치했다.
- [x] **145 · 리포트 날짜 선택 첫 화면의 미래 날짜 비활성화(조사 141).** 첫 그리드와 날짜 확정에 앱 기준 오늘을 같은 상한으로 사용한다.
  - `origin/dev` `d873a233`의 격리 API 28 `.quality`에서 미래 셀이 활성화된 리포트 실패 3건을 재현했다. 같은 합성 날짜·시간대 오프셋·자정 지연 설정에서 후보는 첫 그리드, 주간·월간 선택과 취소, 자정 지연 경계를 모두 통과했다.
  - 기준본과 후보 모두 오늘 화면에서 2026-12-19를 선택한 뒤 운동 카드의 실제 안내인 `예정된 날짜 · 기록 전`이 표시됐다. 이전 계측은 화면에 붙지 않은 요약 문구를 찾고 있었다. 후보에서 #73 식사의 동일일 확정·취소·다른 날 이동을 포함해 집중 계측 7건, 코어 JVM 300건, Android JVM 29건과 debug APK 빌드가 통과했다.
- [x] **165 · `Habits.csv`의 수치형 목표값 정밀도 보존(Orca `item:165`, 출처 조사 `item:164`).** 저장된 목표값을 다시 읽을 수 있도록 소수 자릿수를 정하고, 기존 로캘별 소수점과 정수 목표의 소수 한 자리를 유지한다.
  - 기준 `origin/dev` `1a355f30`에서 합성 목표 `0.04`가 상세·전체 ZIP 모두 `en-US`에서 `0.0`, `de-DE`에서 `0,0`으로 바뀌었다. 집중 JVM 19건 중 기존 16건이 통과하고 새 회귀 테스트 3건이 실패했다.
  - 수정 후 같은 입력으로 두 로캘의 ZIP에서 `Habits.csv`를 파싱해 헤더·각 행의 12열, 목표 `0.04`·`2.0`의 수치와 표기, 체크형 목표 빈칸, 상세의 선택 습관과 전체의 모든 습관을 대조했다. 출력 실패·재시도를 포함한 집중 JVM 19건이 모두 통과했다.
  - 코어 JVM 296건, Android JVM 29건, `assembleDebug`, `git diff --check`가 통과했다. 기기 계측은 실행하지 않았다.

- [x] **159 · 오늘·리포트 설정의 습관 가져오기 연결 복구(Orca 조사 158).** 오늘·리포트에서 설정의 가져오기 결과를 받아 전체 기록과 같은 문서 가져오기 작업을 호출한다.
  - 기준 `afa578d4`의 API 28 `.quality`에서 오늘·리포트는 선택기가 열리지 않았고 전체 기록은 통과했다. 이전 묶음 계측에서는 DocumentsUI가 마지막 Downloads 위치를 기억해 툴바와 내비게이션 패널에 같은 제목이 표시됐다. 제목을 구분하지 않은 조작으로 패널이 열린 채 파일을 눌러 Android의 선택 결과가 반환되지 않았고, 이어진 화면 시작도 시간 초과됐다. 패널 내부 항목으로 선택 범위를 제한하고 케이스별 실행 태스크를 정리했다.
  - 실제 선택기에서 설정 닫기, 파일 선택 취소, 지원하지 않는 파일 거부 후 재시도, 합성 백업 복원을 세 진입점 각각 확인했다. 조작마다 선택기가 한 번 열렸고 취소·오류 뒤 기존 기록이 보존됐다. 복원한 UUID·분류·날짜별 원시값(0 포함)·메모와 레코드 수를 대조했다. 진입점별 3건, 기존 순서의 묶음 3건, 종전 디스플레이 설정의 묶음 3건과 CSV 공유 3건이 통과했다.
  - 코어 JVM 293건, Android JVM 29건, debug APK 빌드, 시크릿 스캔과 diff 검사를 통과했다. 공개 Downloads 전체 백업의 파일 생성 실패 1건은 기준·수정본 공통의 기존 실패이며 PR #35에서 조사한 경로다. 새 실패는 0건이다. 화면·결과 전달 및 검증 로그는 해당 작업 트리의 `work/loop-159/pilot21/`에 보관했다.

- [x] **166 · HabitBull CSV 가져오기에서 수치형 습관과 기록 단위 보존(Orca `item:166`, 출처 조사 `item:164`).** 습관별로 1보다 큰 값이 있는지 확인한 뒤 유형을 정해 추가하고, 수치형 기록은 모두 1000배로 저장한다.
  - 기준 `origin/dev` `e1836781`에서 날짜별 1·2를 섞은 합성 CSV를 원순서와 역순으로 가져왔다. 임시 SQLite에서 다시 읽은 결과가 두 경우 모두 `YES_NO`와 2·2000으로 나와 새 회귀 테스트 2건이 실패했다.
  - 수정 후 두 순서 모두 재조회한 유형이 `NUMERICAL`이고 날짜별 값은 1000·2000이었다. 메모와 별도 체크 습관의 0·1 처리, 동명 기존 습관의 기록 보존, 짧은 행 무시·잘못된 숫자 대체·날짜 오류를 포함해 `ImportTest` 11건이 통과했다.
  - 코어 JVM 300건, Android JVM 29건, `assembleDebug`, `git diff --check`가 통과했다. 합성 CSV와 임시 SQLite를 이용한 코어 테스트로 재조회까지 검증해 기기 계측은 실행하지 않았다.

- [x] **211 · PC 관리 CLI에서 체크형 루틴의 잘못된 상태 저장 차단(Orca item:211, 출처 조사 item:208).**
  - `origin/dev` `a3579664`에서 임시 Store와 합성 클라이언트로 실행한 `test_entry_rejects_invalid_check_values`가 실패했다. 체크형에 4를 입력하자 기존 값 2와 메모가 덮어써지고 revision이 1에서 2로 올랐다.
  - 수정 후 `entry`는 체크형에 1·4를 입력하면 허용값(-1·0·2·3)을 안내하고 조회 1회·저장 0회로 실패 종료한다. 기록·메모·revision 보존, 체크형 허용값 저장과 -1의 메모 유무에 따른 보존·삭제, 수치형 원시값 1·2·1000 저장과 409 충돌 처리를 확인했다.
  - `python -m unittest discover -s server -p test_manage.py -v` 11건 통과. `python -m unittest discover -s server -v` 56건 중 55건 통과, 사용자 사진 결과가 필요한 1건은 건너뛰었다.

- [x] **152 · PC 기록 관리 CLI에 동시 수정 거절 안내(출처 `item:149`).** `rename`과 `entry`의 저장 요청이 HTTP 409 `revision_changed`로 거절되면 저장되지 않았다고 알리고 `list`로 최신 기록을 확인하도록 안내한 뒤 실패 종료한다.
  - `origin/dev` `5fdf133a`에서 두 명령이 사용 안내 없이 HTTP 409 예외로 종료되는 것을 재현했다. 수정본은 합성 클라이언트와 임시 SQLite로 두 명령의 요청이 조회 1회·저장 시도 1회로 끝나고 선행 변경과 revision이 보존되는 것을 확인했다. 정상 저장과 다른 HTTP 오류도 검증했다.
  - 합성 클라이언트를 사용한 별도 Python 프로세스에서 두 명령의 종료 코드 1과 안내 문구를 확인했다. CLI 집중 회귀 9건과 전체 서버 검증 50건 중 49건이 통과했다. 사용자 사진 결과가 필요한 기존 테스트 1건은 건너뛰었다. `git diff --check`가 통과했다.

- [x] **139 · 촬영 중 화면 재생성과 앱 프로세스 종료 뒤 식사 사진 처리 검증.** [PR #70](https://github.com/Polalise/Loop_for_ybh/pull/70) 독립 리뷰 후속으로 `origin/dev` `e2eda6be`의 일회용 API 28 `.quality`에서 4개 경로를 확인했다.
  - 별도 프로세스의 합성 카메라가 촬영 출력 URI에 32×32 JPEG를 쓴 뒤 결과를 보류했다. 에뮬레이터를 회전한 두 경로는 동일 앱 PID에서 `MealActivity` 재생성과 새 `onCreate`를 확인했다. 앱이 백그라운드에 있는 동안 `am kill`을 실행한 두 경로는 기존 PID가 사라진 뒤에도 카메라 PID와 요청 파일이 유지됐고, 결과를 반환하자 새 앱 PID에서 같은 식사 화면이 복원됐다.
  - 성공 두 건은 결과 1회와 미리보기 1개를 확인했다. `이 사진 사용`을 누르기 전에는 기존 기록이 그대로였고, 누른 뒤 합성 사진이 저장됐다. 취소 두 건은 미리보기 없이 돌아왔고 저장된 사진·음식·확인 상태·메모·버전·dirty·분석 ID를 보존했다. 네 경로 모두 해당 요청의 출력 파일만 정리하고 별도 요청을 대표하는 파일의 바이트를 유지했다.
  - 기준 코드에서 결함이 재현되지 않아 검증 결과만 기록했다. `MealShowcaseTest` 4건, 코어 JVM 292건, Android JVM 29건, debug APK 빌드와 `git diff --check`가 통과했다. `.quality` 앱·계측·합성 카메라 APK는 빌드본과 설치본의 SHA-256이 각각 일치했다. 합성 JPEG·실행 스크립트·계측 로그·해시는 작업 트리의 `work/loop-139/`에 보관했다.
  - 실기기·실제 카메라·최신 Android·전체 계측은 실행하지 않았다. 성공 결과 반환 후 사진 변환 도중의 프로세스 종료는 후속 검증 후보로 남겼다.

- [x] **144 · 같은 식사 날짜를 다시 선택해도 확인 저장과 일일 합계 유지(Orca 조사 141).** PC 미연결 격리 API 28 `.quality`에서 실제 날짜 버튼을 사용한 `MealDateTest` 3건을 통과했다. 같은 날짜 확정과 날짜 선택 취소는 저장 상태와 합계를 유지했고, 다른 날짜로 옮긴 식사는 재확인한 뒤 새 날짜 합계에 반영됐다. 코어 JVM 292건(캐시 복원), Android JVM 29건, debug APK 빌드가 통과했다.

- [x] **138 · 다시 촬영을 취소할 때 요청의 카메라 임시 파일 정리.** [PR #68](https://github.com/Polalise/Loop_for_ybh/pull/68) 독립 리뷰에서 지적한 카메라 결과의 조기 반환 경로를 확인했다.
  - 기준 `origin/dev` `5ec92932`의 일회용 API 28 `.quality`에서 합성 카메라 결과의 준비 완료를 보류했다. 뒤로 가기로 미리보기를 닫고 결과를 풀자 `meal-camera.jpg`가 남았다. 카메라 화면의 취소 결과와 정상 촬영·명시적 저장은 통과했다.
  - 수정본은 요청별 카메라 파일을 만들고 해당 요청이 끝날 때 정리한다. 회귀 계측에서 취소한 요청의 출력만 삭제됐고 원래 사진·음식·확인 상태·버전·분석 ID와 별도 파일이 보존됐다. 정상 촬영 결과는 미리보기로 나타났고 `이 사진 사용`을 누른 뒤에 저장됐다. 기존 앨범 회귀 2건이 통과했고, 큰 글꼴 삭제 대조는 AVD의 해상도·밀도와 애니메이션을 기존 검증 설정에 맞춘 뒤 통과했다.
  - 코어 JVM 292건(캐시 복원), Android JVM 29건, debug APK 빌드와 `git diff --check`를 통과했다. 기준·수정본의 빌드 APK와 설치본 SHA-256이 각각 일치했다. `.quality` 패키지 제거와 일회용 AVD 종료를 확인했다. 로그는 `work/orca-138/`에 보관했다.

- [x] **135 · 식사 사진 교체를 취소한 뒤 미리보기 닫힘 유지(Orca 조사 134 후보 1).** 사진 A 미리보기에서 B를 선택하고 준비 중 뒤로 가면 늦은 결과를 폐기한다.
  - 기준 `origin/dev` `08e2903c`의 격리 API 28 `.quality`에서 합성 B의 준비 완료 응답을 보류했다. 뒤로 가기로 미리보기가 닫힌 뒤 응답을 풀자 `이 사진 사용` 버튼이 돌아와 새 회귀 검증 1건이 실패했다.
  - 수정본에서 `MealShowcaseTest` 3건이 통과했다. 같은 지연을 재현해 미리보기와 임시 파일이 돌아오지 않고 원본 사진·음식·확인 상태·dirty·버전·분석 ID가 유지됨을 확인했다. 정상 교체에서는 B 미리보기가 하나 표시됐고 `이 사진 사용`을 누른 뒤에만 저장됐다. 앨범 취소 후에는 기존 미리보기와 식사 상태가 유지됐다.
  - 코어 JVM 292건, Android JVM 29건, debug APK 빌드를 통과했다. 기준과 수정본의 빌드·설치 APK SHA-256이 각각 일치했으며 계측 로그·해시·필수 Gradle 로그는 `work/loop-135/`에 보관했다.

- [x] **136 · 리포트 기간이 연도를 넘을 때 종료 연도 표시(Orca 조사 134 후보 2).** 조사 기준 `08e2903ce0de`의 `ReportActivity.kt:229–230`에서 빠졌던 종료 연도를 화면과 `contentDescription`에 표시한다. 같은 해의 종료일은 기존 월·일 표기를 유지한다.
  - `origin/dev` `5ec92932`에서 시작해 일회용 API 28 `.quality`로 `ReportDashboardTest` 8건을 통과했다. 합성 기록으로 `2019.12.30 – 2020.1.5` 주간, `2020.1.1 – 1.31` 월간, `2018.12.28`부터 오늘까지의 전체 기간을 검증했다. 각 기간의 표시·접근성 안내·집계를 대조하고 원본 5건의 날짜·값·메모가 보존됨을 확인했다.
  - 코어 JVM 292건(캐시 복원), Android JVM 29건, debug APK 빌드와 `git diff --check`를 통과했다. 빌드·설치 APK 해시, 집중 계측과 Gradle 로그는 `work/loop-136/`에 보관했다. 전체 계측과 실기기 검증은 실행하지 않았다.

- [x] **127 · PC 연결 설정에서 복귀할 때 식사 화면의 연결 안내 갱신(Orca 조사 125의 후보 2).** 사진을 첨부한 빈 초안의 연결 안내와 설정 버튼을 갱신하고 초안과 스크롤 위치를 유지한다.
  - `origin/dev` `a7978b9c`의 격리 API 28 `.quality` 앱에서 연결 성공 뒤 설정 버튼이 남고, 연결 해제 뒤 버튼이 나타나지 않는 문제를 재현했다. 변경 없이 돌아오는 경우는 통과했다.
  - 같은 테스트 APK로 수정본의 `MealPcReturnTest` 3건이 통과했다. 실제 설정 화면에서 연결 파일 가져오기·연결 해제·변경 없이 복귀를 실행하고, 연결 안내·버튼과 초안 ID·사진·내용·버전·분석 ID 보존을 확인했다.
  - 연결 파일을 가져올 때의 `GET /v1/snapshot` 1건만 합성 TLS fixture에 기록됐다. 식사로 돌아오거나 분석 확인 대화상자를 취소할 때 분석·동기화 요청은 없었다. 계측 로그와 APK 해시는 `work/loop-127/baseline/`과 `work/loop-127/final/`에 보관했다.
  - 코어 JVM 292건(캐시 복원), Android JVM 29건, debug APK 빌드와 `git diff --check`를 통과했다. 필수 빌드 로그는 `work/loop-127/required-build.log`에 보관했다.

- [x] **126 · 식사 편집에서 로캘 소수점으로 g·kcal 입력 허용(Orca 조사 125의 후보 1).** 음식 편집에서 앱 로캘의 소수점으로 중량과 100g당 칼로리를 표시하고 입력받는다. 잘못된 구분자와 범위를 벗어난 값은 반영을 거부한다.
  - 조사 기준 `origin/dev` `c0ed68ca`의 일회용 API 28 `.quality`에서 합성 식사를 열었다. `de-DE`에서 초기값이 점으로 표시되고 입력 연결이 쉼표를 제거했다. 잘못된 점 구분자는 값으로 반영됐다. 새 검증 3건에서 재현했고 기존 3건은 통과했다.
  - 같은 테스트 APK로 수정본의 `MealEditingPrecisionTest` 6건이 모두 통과했다. `de-DE`의 `123,45`, `76,54`와 `en-US`의 `123.45`, `76.54`가 음식 편집을 통해 각각 저장됐고, 합계는 94.48863 kcal(화면 94.5 kcal)였다. 초기 표시의 소수 자릿수, 잘못된 구분자·범위 검사와 동일 값을 반영했을 때 확인 상태·dirty·버전·분석 ID 보존을 확인했다.
  - 기준·수정본의 앱과 테스트 APK는 빌드·설치 SHA-256이 각각 일치했다. 계측 로그와 해시는 이 작업 트리의 `work/loop-126/baseline-valid/`와 `work/loop-126/final/`에 보관했다.
  - 코어 JVM 292건(캐시 복원), Android JVM 29건, debug APK 빌드와 `git diff --check`를 통과했다. 필수 Gradle 실행 로그는 `work/loop-126/required-build.log`에 보관했다.

- [x] **120 · 리포트 조회 실패 중 이전 집계 재표시 방지(Orca 조사 118).** 조회에 실패하면 이전 조회 결과를 비운다. 기간과 보관 필터를 바꿔도 오류·재시도 안내를 유지하고 요약·루틴 행·상세 링크를 표시하지 않는다. 재시도 한 번으로 최신 필터의 집계와 행을 복구하고 원본 기록·메모를 보존한다.
  - `origin/dev` `9b39ef50`의 격리 API 28 `.quality`에서 합성 기록을 정상 조회한 뒤 `readSnapshot`을 한 번 실패시켰다. 주간 탭을 누르자 실패 안내 아래 `기간 요약`이 다시 나타나 신규 회귀 검증 1건이 실패했고 기존 6건은 통과했다.
  - 같은 테스트 APK로 수정본의 `ReportDashboardTest` 7건이 모두 통과했다. 주간·보관 포함 선택마다 오류·재시도 안내와 요약·행·상세 링크의 부재를 확인했다. 재시도 한 번으로 최신 주간 집계와 보관 행이 표시됐고, 해당 루틴 상세로 연결됐으며 원본 기록과 메모를 조회해 대조했다. PR #57의 필터를 유지한 재시도도 통과했다.
  - 코어 JVM 292건(캐시 복원), Android JVM 29건, debug APK 빌드와 `git diff --check`가 통과했다. 일회용 `Loop_Report_120_API28`의 빌드·설치 APK SHA-256은 각각 일치했다. 계측 로그와 해시는 이 작업 트리의 `work/loop-120/baseline/`과 `work/loop-120/final/`에, 필수 빌드 로그는 `work/loop-120/required-build.log`에 보관했다.

- [x] **117 · 날짜 조회 중 생활·프로젝트 패널의 이전 기록 체크 잠금(PR #60 후속).** 새 날짜를 조회하는 동안 열린 패널의 이전 체크를 흐리게 표시하고 “기록 불러오는 중”을 안내한다. 이 상태에서는 체크를 누르거나 기록 메뉴를 열 수 없다.
  - 최신 기준 `origin/dev` `b2f321aa`에서 PR #60과 같은 모델 잠금으로 날짜 조회를 지연했다. 일회용 API 28 `.quality`에서 두 패널 모두 전날 체크가 활성·불투명 상태로 남아 눌림 반응을 보였고 로딩 문구가 없었다. 지연 중 탭은 저장되지 않았다.
  - 같은 계측 APK로 수정본의 집중 8건이 모두 통과해 기준 대비 신규 실패는 0건이었다. 두 패널에서 비활성·눌림 없음·흐린 체크·로딩 문구·저장 없음과, 조회 후 다시 연 패널의 첫 체크가 새 날짜와 대상 UUID에만 저장됨을 확인했다. 전날 기록과 메모, 다른 UUID의 기록, 오늘 본문과 과거 날짜 선택·정정도 검증했다.
  - 기준·수정본의 앱과 테스트 APK는 각각 빌드·설치 SHA-256이 일치했다. 계측 로그와 해시는 이 작업 트리의 `work/loop-117/baseline/`과 `work/loop-117/final/`에 보관했다.
  - 코어 JVM 292건(캐시 복원), Android JVM 29건, debug APK 빌드와 `git diff --check`를 통과했다. 필수 Gradle 실행 로그는 `work/loop-117/required-build.log`에 보관했다.

- [x] **115 · 날짜 전환 중 오늘 화면의 이전 기록 체크 잠금(PR #58 후속).** 조회가 끝날 때까지 이전 체크를 흐리게 표시하고 “기록 불러오는 중”을 안내한다. 새 날짜의 기록을 표시하면 해당 날짜에 체크할 수 있다.
  - 일회용 API 28 `.quality`에서 테스트 프로세스의 날짜를 넘기고 모델 잠금으로 조회를 지연했다. `dev` `4d452f6a`에서는 전날 체크가 활성·불투명 상태로 남아 터치에 눌림 상태를 보였다. 지연 중 탭은 저장되지 않았고, 조회 후 첫 체크는 새 날짜에만 저장됐다.
  - 수정본의 `TodayFlowTest` 집중 6건은 모두 통과했다. `checkShowsLoadingAndIgnoresTapUntilNewDateLoads`는 지연 중 비활성·눌림 없음·흐린 체크·로딩 문구·저장 없음과 조회 후 첫 체크의 새 날짜 저장을 검증했다. 과거 날짜·분류 선택, 과거 날짜 정정 및 기존 메모 보존도 확인했다.
  - 코어 JVM 292건, Android JVM 29건, debug APK 빌드와 `git diff --check`가 통과했다. 계측 로그와 빌드·설치 APK의 일치 해시는 이 작업 트리의 `work/todo-115/`에 보관했다.

- [x] **104 · 날짜가 바뀌면 리포트 전체 기간 갱신(Orca 조사 102).** 리포트 화면 복귀와 재생성 시 전체 기간의 종료일을 오늘로 갱신한다. 과거 주간·월간에서 고른 기간은 유지한다.
  - 일회용 API 28 `.quality`에서 테스트 프로세스의 시간대만 조정해 날짜 경계를 재현했다. `dev` `2a4d254e`는 복귀와 재생성 모두 종료일이 전날에 머물러 계측 6건 중 2건이 실패했다. 수정본은 6건 모두 통과했다. 종료일·최근 7일·새 날짜 기록 집계, 과거 주간·월간 선택, UUID로 조회한 원본 기록과 메모, 리포트 설정 CSV 공유를 확인했다.
  - 집중 `RoutineReportTest` 4건, 필수 Gradle 검증(코어 JVM 290건, Android JVM 29건, debug APK 빌드), `git diff --check`가 통과했다. 계측 로그와 빌드·설치 APK 해시는 이 작업 트리의 `work/loop-104/baseline/`과 `work/loop-104/final/`에 보관했다.

- [x] **112 · 날짜가 바뀐 뒤 오늘 화면의 첫 기록을 새 날짜에 저장(Orca 조사 111).** 복귀와 재생성에서 자동 추적 중인 오늘을 갱신하고 직접 고른 과거 날짜와 분류를 유지한다.
  - 일회용 API 28 `.quality`에서 테스트 프로세스의 시간대만 조정했다. `dev` `b212ebcc`에서는 복귀와 재생성 후 새 날짜 표시 검증 2건이 실패했다. 수정본의 `TodayFlowTest` 집중 6건은 모두 통과했다. 첫 체크가 새 날짜의 대상 UUID에만 저장되고 전날 값·메모와 다른 루틴의 기록이 유지됨을 확인했다.
  - 코어 JVM 290건, Android JVM 29건, debug APK 빌드와 `git diff --check`가 통과했다. 계측 로그와 빌드·설치 APK 해시는 이 작업 트리의 `work/loop-112/`에 보관했다.

- [x] **103 · 오늘·리포트 설정의 CSV 공유 복구(Orca 조사 102).** 오늘·리포트·전체 기록에서 연 설정이 기존 CSV 내보내기 작업과 Android ZIP 공유를 한 번 호출한다. 설정에서 열면 보관 루틴을 포함한 전체를 내보내고, 습관 상세에서는 열린 습관만 내보낸다.
  - `dev` `70230ad2`의 격리 API 28 `.quality`에서 동일한 CSV 진입점 계측 4건 중 오늘·리포트만 `No CSV share was launched`를 재현했다. 전체 기록과 상세는 통과했다.
  - 수정본에서 `BacklogUiTest`의 `todaySettingsSharesAllHabitsOnce`, `reportSettingsSharesAllHabitsOnce`, `allRecordsSettingsSharesAllHabitsOnce`, `detailShareIncludesOnlyTheOpenedHabit`로 실제 진입점과 공유 ZIP을 대조했다. 각 설정 경로는 합성 A와 보관 B를, 상세 경로는 A만 포함했다. Android 공유를 닫으면 원래 화면으로 돌아왔고, 설정을 닫거나 공유를 취소했을 때 추가 공유 호출은 없었다.
  - 집중 CSV JVM 12건과 필수 Gradle 검증(코어 JVM 290건, Android JVM 29건, debug APK 빌드), `git diff --check`가 통과했다. 작업 당시 빌드·설치본 해시와 계측 로그인 `complete-apk-sha256.txt`, `instrument-dev.log`, `instrument-complete.log`는 #103 구현 작업 트리의 `work/loop-103/`에 보관했다. `/work/`는 Git에서 제외되므로 다른 체크아웃의 같은 상대 경로에서는 이 파일을 열 수 없다.

- [x] **105 · 설정 CSV 공유 검증 증빙 경로 정리.** 같은 Orca 프로필의 TODO에서 완료된 `item:103`을 찾아 `독립 리뷰 PASS` 댓글(기록 ID `1241`)에 첨부된 `instrument-pr54.log`를 연다. 다른 작업 트리에서 이 첨부와 독립 리뷰 원본을 대조했다. 두 파일은 각각 6,842바이트이며 SHA-256은 `1fd924265063b19c5ce348fa0958226c12ada8238e9668a39755e5a5385cb74c`로 일치했다.
  - 독립 리뷰가 확인한 PR head는 `f644c9ecf9b0d1ac5d29f054a16c15cc71ca99dc`이고, `dev` 병합 커밋은 `2a4d254ed73365357535c873f140779096986244`다. [PR #54](https://github.com/Polalise/Loop_for_ybh/pull/54), [검토한 커밋](https://github.com/Polalise/Loop_for_ybh/commit/f644c9ecf9b0d1ac5d29f054a16c15cc71ca99dc)
  - 격리 API 28 `.quality`에서 앱·테스트 APK의 빌드본과 설치본 SHA-256이 각각 일치했다. `BacklogUiTest`에서 위 네 CSV 메서드와 `settingsNavigationPreservesPreferenceAcrossRecreation`을 실행해 5건 모두 통과했다. 설정 공유 ZIP에는 합성 A와 보관 B, 상세 공유 ZIP에는 A만 포함됐고, 취소 후 원래 화면으로 복귀하며 추가 공유는 0회였다. [검토한 테스트 코드](https://github.com/Polalise/Loop_for_ybh/blob/f644c9ecf9b0d1ac5d29f054a16c15cc71ca99dc/uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/BacklogUiTest.kt#L91-L204)
  - 독립 리뷰의 집중 CSV JVM 12건, 코어 JVM 290건, Android JVM 29건, `assembleDebug`와 `git diff --check`가 통과했다. PR #54의 GitHub CI 두 검사도 통과했다. [PR #54 CI 실행](https://github.com/Polalise/Loop_for_ybh/actions/runs/48627140438)

- [x] **114 · 출력 폴더를 만들 수 없을 때 CSV 내보내기 오류 표시(Orca 조사 111).** 설정과 습관 상세에서 CSV 출력 폴더를 확보하지 못하면 기존 실패 안내를 표시하고 같은 화면에서 다시 시도할 수 있다.
  - 격리 API 28 `.quality` 앱의 외부 파일 폴더 자리에 합성 일반 파일을 만들어 폴더 조회가 실패하는 조건을 확인했다. 설정과 상세 모두 실패 안내 1회, 공유 0회, 크래시 0회였다. 폴더를 복구해 재시도하자 설정은 활성 A와 보관 B, 상세는 열린 A만 담은 ZIP을 각각 1회 공유했다.
  - 기존 CSV 진입점 4건과 실패·재시도 2건, 집중 JVM 15건, 코어 JVM 292건, Android JVM 29건, `assembleDebug`와 `git diff --check`가 통과했다. APK 빌드본·설치본 해시와 실행 로그는 구현 작업 트리의 `work/loop-114/`에 보관했다.

- [x] **151 · CSV에서 수치형 0·0.001·0.002를 체크 상태와 구분(출처 `item:149`).** 개별·통합 `Checkmarks.csv`에 원시 정수 `0`·`1`·`2`를 출력한다. 일반 수치도 원시 정수 표현을 유지한다.
  - 기준 `origin/dev` `5fdf133a`에서 합성 SQLite 기록의 `2`·`1`·`0`이 개별 CSV의 `YES_MANUAL`·`YES_AUTO`·`NO`로 출력되는 것을 재현했다. 수정 후 `testArchiveDistinguishesNumericalValuesFromCheckmarkStates`로 전체 ZIP을 파싱해 두 CSV의 수치값과 상태 문자열, 메모, 날짜, 선택 순서·범위, 파일·헤더 구성 및 내보내기 전후 저장값을 대조했다.
  - 집중 CSV JVM 10건, 코어 JVM 293건, Android JVM 29건, `assembleDebug`, `git diff --check`를 통과했다. 로컬 실행 로그와 기준 실패 단언은 작업 트리의 `work/loop-151/`에 보관했다. 실기기와 계측 테스트는 미실행했다.

- [x] **89 · 습관 상세 CSV를 선택한 습관으로 제한(Orca 후속 조사 86, 제품 결정 88).** 상세 화면 공유에서는 선택한 습관만 내보내고, 설정의 CSV 내보내기에서는 전체 습관을 포함한다. `Habits.csv`의 `Position`, 통합 `Scores.csv`·`Checkmarks.csv`의 열, 습관별 폴더 번호에 같은 선택 순서를 적용했다.
  - `HabitsCSVExporterTest.testArchiveUsesSelectedHabitsForMetadataColumnsAndFolders`는 전체 목록에서 두 번째인 합성 습관 A의 상세 ZIP에 A의 이름·질문·설명과 `001 Fixture A` 폴더만 포함되는지, 전체 ZIP에서 B·A 순서로 두 습관의 메타데이터·열·폴더가 대응하는지 확인한다.
  - 집중 코어 테스트 34건이 통과했다. [PR #51](https://github.com/Polalise/Loop_for_ybh/pull/51)의 `de-DE`·`en-US` 점수 검증을 포함한다. 필수 Gradle 실행의 로컬 코어 JVM 290건 중 기존 실패 2건, 새 실패 0건이었다. 아래 87의 두 ZIP 개수 단언에서 기존 임시 ZIP 3개로 인해 각각 1개 대신 4개가 집계됐다.
  - 코어 실패로 중단된 로컬 필수 실행에서 남은 `:uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug`를 별도로 실행해 Android JVM 29건과 debug APK 빌드가 통과했다.

- [x] **87 · 소수점 쉼표 로캘의 통합 `Scores.csv` 열 밀림 수정(Orca 후속 조사 86).** 점수 행에 기존 CSV 직렬화를 적용했다. `HabitsCSVExporterLocaleTest`는 2015-01-24~25 합성 습관 A/B를 B/A 순서로 내보내 `de-DE`와 `en-US`의 헤더와 각 행의 4필드, 점수 열 대응, 소수점 네 자리, 마지막 빈 필드와 습관별 점수 파일을 검증한다.
  - 수정 전에는 `de-DE` 데이터 행에서 6필드를 재현했고 수정 후 집중 CSV 테스트 5건이 통과했다. 로컬 필수 실행에서 코어 JVM 289건 중 기존 실패 2건, 새 실패 0건이었다. 기준 코드에서도 `ListHabitsBehaviorTest.testOnExportCSV`와 `ShowHabitMenuPresenterTest.testOnExport`의 ZIP 개수 단언이 실패했다.
  - 코어 실패로 중단된 로컬 필수 실행에서 남은 `:uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug`는 별도로 실행해 Android JVM 29건과 debug APK 빌드가 통과했다.
  - [x] **90 · 코어 JVM CSV 테스트의 임시 디렉터리 격리.** 두 테스트가 호출마다 JUnit `TemporaryFolder`로 고유 폴더를 만들고, 단언 실패 시에도 그 폴더를 정리한다.
    - `ListHabitsBehaviorTest.testOnExportCSV`와 `ShowHabitMenuPresenterTest.testOnExport`를 같은 설정에서 `:uhabits-core:jvmTest --rerun --no-build-cache`로 연속 두 번 실행해 매회 2건이 통과했다.
    - 로컬 필수 Gradle 명령에서 코어 JVM 290건, Android JVM 29건(캐시 복원), debug APK 빌드가 통과했다. 이전 ZIP 개수 실패 2건이 해소됐고 신규 실패는 0건이었다.

- [x] **80 · 앱 첫 실행 온보딩과 오늘 화면 복귀(77 후속).** 격리 API 28 `.quality`에서 앱 데이터 초기화 후 실제 런처로 실행해 온보딩이 한 번 열리고, 첫 페이지에서 Android 뒤로 가기를 누르면 오늘 화면으로 돌아가며, 앱을 강제 종료하고 다시 열면 오늘 화면으로 바로 진입함을 확인했다.
  - `IntroAFlowTest` 4건이 통과했다. 온보딩 문구와 페이지 재생성, 마지막 페이지의 시작 버튼으로 복귀, 오늘 화면 재생성·다시 실행·전체 기록 진입 후 재표시 방지, 기존 완료 상태로 직접 진입을 검증했다. 코어 JVM 284건, Android JVM 29건, debug APK 빌드와 `git diff --check`가 통과했다. 로컬 근거는 `work/first-launch-onboarding/launcher-and-intro-01.log`, `runtime-logcat-01.log`, `build-required-isolated-assets.log`에 보관했다.

- [x] **79 · 홈 위젯 삭제 후 남은 설정 정리(77 후속).** `74c9e82e`의 격리 API 28 `.quality`에서 삭제 브로드캐스트를 호출해 연결 루틴이 사라진 위젯의 키 제거와 반복·미등록 ID 통지 후 다른 위젯 매핑 보존을 확인했다. 집중 계측 1건과 필수 Gradle 검증을 통과했다. [실행 명령과 검증 근거](https://github.com/Polalise/Loop_for_ybh/pull/48)

- [x] **78 · 당일 CSV 공유본 덮어쓰기 방지.** 조사 77에서 확인한 날짜 고정 ZIP 이름 충돌을 수정했다. `ExportCSVTaskTest` 3건에서 고정일 합성 A/B의 연속·동시 내보내기 경로 분리, 첫 ZIP 내용 보존, 부분 쓰기 실패 후 정리와 재시도를 확인했다.

- [x] **113 · 리포트 재시도 성공 시 지워진 내용 복구(Orca 조사 111).** 조회 실패로 대시보드를 비울 때 마지막 표시 상태도 초기화해 같은 응답으로 요약과 목록을 다시 그린다.
  - 원격 `dev` `b212ebcc`의 동작에 합성 실패 주입과 단언을 추가했다. 격리 API 28 `.quality`에서 정상 표시 후 한 번 실패했고, 실패 안내에서 재시도 한 번으로 조회가 성공했지만 요약이 사라진 상태를 재현했다.
  - 수정본의 `ReportDashboardTest` 6건이 통과했다. 동일한 기록으로 기간 요약·최근 7일·루틴 상세 진입이 복구됐고, 전체 기간·보관 제외 선택 및 원본 기록·메모가 유지됐다. 빌드와 설치 APK 해시가 각각 일치했으며 동일한 테스트 APK를 기준과 수정본에 사용했다.
  - 집중 `RoutineReportTest` 4건, 필수 Gradle 검증(코어 JVM 290건 캐시 복원, Android JVM 29건, debug APK 빌드), `git diff --check`가 통과했다. 계측 로그와 APK 해시는 이 작업 트리의 `work/loop-113/dev/`와 `work/loop-113/final/`에 보관했다.

- [x] **288 · PC 관리 도구의 수치형 범위 밖 입력은 저장 요청 전 안내(Orca 조사 285).**
  - 수정 전 임시 DB에서 `-2`와 `2147483648`이 저장 단계까지 전달돼 새 시험 두 사례가 실패했다. 수정 후 두 값 모두 종료 코드 2·범위 안내·저장 요청 0회·revision과 원본 불변을 확인했다. `-1` 삭제, `0`과 `2147483647` 저장, 메모 유지·교체·비우기도 통과했다. 서버 unittest 64건 통과, 사용자 사진 의존 1건 건너뜀.
- [x] **287 · PC 관리 도구에서 메모를 생략한 값 정정은 기존 메모 보존(Orca 조사 285).**
  - 수정 전 임시 DB에서 체크형·수치형 모두 2→0 정정 시 메모 A가 사라져 새 시험 2개 하위 사례가 실패했다. 수정 후 메모 유지·교체·비우기, 신규 빈 메모와 `-1` 삭제를 확인했다. 서버 unittest 63건 통과, 사용자 사진 의존 1건 건너뜀.
- [x] **248 · PC 관리 도구에서 없는 날짜와 서버 범위 밖 날짜를 입력 오류로 안내한다.** `dca75da5`에서 저장 요청 0회·revision 유지와 윤일·경계일의 UTC 자정 저장을 검증했다. 서버 unittest 62건 통과, 사용자 사진 의존 1건 건너뜀.
- [x] **235 · PC 관리 도구 복원 직전 백업도 `LOOP_BACKUP_COPY`에 복사한다. 복사가 끝난 뒤에만 .db 이름을 부여하고 실패하면 임시 파일을 정리하고 복원을 중단한다.**

- [x] **150 · Windows PC 서버 시작 중 중복 실행과 추적 누락 방지 (출처 `item:149`).**
  - 기준 `origin/dev` `5fdf133a`의 격리 Windows PowerShell에서 PID 게시 전 시작 두 건을 겹치자 자식 두 개와 시작 백업 두 개가 생겼다. 기준 스크립트의 대기 횟수를 줄인 시간 초과 실험에서는 해당 호출이 띄운 자식이 PID 파일 없이 살아 있었다.
  - 시작과 중지는 데이터 폴더별 잠금을 공유한다. Python은 시작 백업과 포트 바인딩을 마친 뒤 PID를 한 번 게시한다. 시작이 실패하면 해당 호출이 띄운 자식의 종료를 기다리고 그 자식의 PID 파일을 정리한다.
  - `python -m unittest discover -s server -p test_windows_startup.py -v`로 임시 데이터 디렉터리와 OS가 할당한 루프백 포트에서 정상 시작·중지·재시작을 확인했다. 겹친 시작에서 자식 PID와 시작 백업이 각각 하나였고, PID 게시 직전의 30초 시간 초과 뒤 해당 자식이 종료되고 임시 PID 파일이 제거됐으며 `server.pid`도 없었다.
  - `origin/dev` `ad408e1d`를 반영한 뒤 `python -m unittest discover -s server -v` 51건 중 50건이 통과했고 사용자 사진 결과가 필요한 기존 1건은 건너뛰었다. `git diff --check`가 통과했다.
  - PR #77의 첫 리뷰 기준 `2f5a2d2c`에서 NTFS junction으로 같은 폴더를 가리키면 시작 잠금이 분리되어 두 번째 자식이 백업 직전까지 진행했고, 실제 경로의 중지는 별칭으로 시작한 호출을 기다리지 않았다.
  - 시작과 중지는 실제 데이터 폴더의 볼륨 일련번호와 파일 인덱스로 잠금을 공유한다. 실제 경로·상위 폴더 junction·데이터 폴더 junction을 섞은 합성 검증에서 시작 한 건과 시작 백업 하나, 별칭을 통한 중지와 정상 재시작, 시간 초과 뒤 해당 자식과 PID 파일 정리를 확인했다. 별도 폴더의 서버는 시작 대기 중에도 실행됐고, 그 PID를 다른 폴더의 PID 파일에 기록한 뒤 중지를 호출해도 별도 서버와 파일은 보존됐다.
  - 리뷰 수정 후 Windows 집중 회귀, 전체 서버 테스트 51건 중 50건(기존 사용자 사진 의존 테스트 1건 건너뜀), `git diff --check`가 통과했다.
  - 사용자 지정 재개 1회에서 기존 시도 2/2, 질문 0/2, 수정 1/1 이력을 유지했다. `dev` `ef18d671`을 병합하며 #150과 #160 기록을 모두 보존했다.
  - 재리뷰 기준 `101e157c`에서 합성 서버에 `--data 경로`와 `--data=경로`를 섞어 주자 Python이 마지막 폴더에 PID와 백업을 기록했지만 앞 폴더의 오래된 PID로 서버를 종료할 수 있었다. 수정본은 마지막 값을 사용한다. 같은 입력으로 앞 폴더에서 중지한 뒤에도 마지막 폴더의 HTTP 응답·PID·파일이 보존됐고, 마지막 폴더에서 중지하자 대상 서버만 종료됐다.
  - Windows 집중 회귀 2건, 서버 테스트 52건 중 51건(기존 사용자 사진 의존 테스트 1건 건너뜀), `git diff --check`를 통과했다. P2의 Windows 회귀 타이밍 개선은 후속 후보로 남겼다.
  - 기존 시도 2/2·질문 0/2·리뷰 수정 1/1과 `e1881`·`e1882` 보류 기록을 유지했다. 지정 재개 사이클의 첫 리뷰 P1 한 건을 수정했다.
  - 기준 `e8b62728`에서 공백과 끝 역슬래시를 포함한 따옴표 경로를 `--data`로 전달하면 중지가 성공을 반환하고 PID 파일을 지운 뒤에도 대상 서버가 HTTP 200을 반환했다. 수정본은 닫는 따옴표 앞의 짝수 역슬래시를 해석하며, 살아 있는 PID의 소유권을 확인할 수 없으면 오류와 함께 PID 파일을 보존한다.
  - 같은 입력에서 대상 종료·포트 반환·같은 포트의 정상 재시작을 확인했다. 소유권 불명 시 HTTP와 PID 보존, 중복 `--data`의 마지막 폴더 적용, 다른 폴더의 서버·파일 보존, junction·겹친 시작·시간 초과 정리도 통과했다. Windows 검증 로그는 작업 트리의 `work/loop-150-e1881/`에 있다.
  - Windows 집중 회귀 4건, 전체 서버 테스트 54건 중 53건(기존 사용자 사진 의존 테스트 1건 건너뜀), `git diff --check`를 통과했다.

- [x] **160 · 대상 루틴이 삭제된 다시 알림 선택기에서 앱 종료 방지(Orca 조사 158).** 루틴을 찾을 수 없으면 선택기를 즉시 닫는다.
  - `origin/dev` `78ee9eec` 기준으로 수정했다. 일회용 API 28 `.quality`에서 `SnoozeDelayPickerTest` 3건이 통과했다. 합성 루틴을 삭제한 뒤 선택기를 재생성하자 새 예약 없이 닫혔고, 다른 루틴의 예약과 다시 알림 시각은 유지됐다. 지연 선택과 지정 시각 확정은 각각 한 번 예약됐다.
  - 코어 JVM, Android 단위 테스트, debug APK 빌드와 `git diff --check`를 통과했다. 계측·빌드 로그와 APK 해시는 작업 트리의 `work/loop-160/`에 보관했다.

## P2 · 계측 테스트 — 후속 작업

- [x] **128 · 개발자 계측 안내를 Loop의 `.quality` 실행 경로로 수정(Orca 조사 125 후보 3).** [계측 안내](docs/TEST.md#running-instrumented-tests)에 일회용 AVD 확인, `TodayFlowTest` 집중 실행과 `.quality` 앱·테스트 패키지를 기록했다.
  - `dev` `c0ed68ca`의 GUIDELINES 문서 경로, README 명령, Gradle 설정, 테스트 메서드와 레거시 `build.sh` 설치·러너 경로를 정적으로 대조했다. `git diff --check`가 통과했고 [기준 이미지 결정](docs/STATUS.md#5번-완료-판정)을 유지했다.

- [x] **187 · 합성 TLS fixture의 protocol 1 회귀 분리(항목 180 C03).** 첫 commit 전 조회는 revision 0을 유지하고, 오래된 기준의 쓰기는 `409 revision_changed`로 거절한다. 첫 entry 저장 응답은 기준 기록을 보존하고, 이후 첫 조회에 PC 변경과 새 revision을 함께 반환한다. 변경은 한 번만 주입한다.
  - `dev` `38597b1c`에서 첫 저장 전 조회·오래된 쓰기·단일 충돌 회귀 3건이 실패했다. 정상 저장은 수정 전후 모두 통과했다.
  - PR #88 첫 리뷰 F1·F2에서 `4a7d96c0`의 기존 시험이 놓친 409를 재현했다. 앱 편집 후 한 번만 조회하고 받은 revision으로 저장하면 수정 전에는 1로 요청해 거절됐고, 수정 후에는 2로 요청해 3으로 저장됐다. [Python 상태 시험](tools/test_interaction_sync_fixture.py)과 루프백 TLS 시험 각 5건이 통과했다. 앱 계측은 실행하지 않았다.

- [ ] [리디자인 이전 계측 테스트 정리 및 전체 실행 복구](docs/STATUS.md#p2)
  - [PR #30](https://github.com/Polalise/Loop_for_ybh/pull/30)의 격리 계측 기록은 337개 중 334개 실행, 기존 실패 134건이다. 11/25 통합 APK 쌍의 351개 결과(실패 127건, JUnit 실패 알림 129건)와 11/26 APK 쌍의 356개 결과(실패 88건)는 각각 별도 기록이다. 집중 실행과 별도 로캘 테스트 APK의 결과도 각 실행에만 귀속한다.
  - 로컬 근거는 `work/p2-integrated-measurement-20261125T0210/FINAL_REPORT.md`, `work/p2-nov26-remediation/FINAL-REPORT.md` 및 같은 디렉터리의 `case-mapping.json`이다. 클래스·메서드와 APK 쌍으로 대조하고, 후속 APK에서 통과한 부분은 별도 수정 후보에서 제외한다. 식사 편집·오프라인 체크는 PR #30, 팝업 날짜·루틴 추가 경로는 `work/p2-popup-route-verification-20261125/result.json`, 폼 라벨은 `work/p2-final-snapshot-measurement-20261125/FOLLOW_UP_REPORT.md`를 확인한다. detached-dialog 재현, 카드 테마 인플레이션, PC 동기화·식사 저장소·합성 TLS의 통과 범위는 통합 및 11/26 보고서를 따른다.
  - 후속 검증은 [`.quality` init 스크립트](tools/interaction-quality.init.gradle)를 사용한 격리 API 28 에뮬레이터에서 진행한다. 에뮬레이터와 Gradle 출력은 작업 간 공유하므로 실행을 직렬화하고, TLS 연결을 검증하는 PC·상호작용 시나리오에는 각각 격리된 합성 fixture를 사용한다. 1번에서 현행 `dev` 비교 기준을 확인하고, 2~5번 이후 같은 APK 쌍의 단일 전체 실행으로 크래시·미완료·미실행과 남은 실패를 확인한다. 전제 부족으로 인한 assumption과 ignore는 따로 기록한다.

  1. [x] **S · 전체 실행 중단 여부와 비교 기준 확인.** 현행 `dev`의 `.quality` APK로 `NativeARecordListTest#numericalSelectsKeepSelectedValuesAndImmediateCallbacks` → `NativeARecordsTest#dayGridWritesTheTappedDatesAndPreservesBothNotes` → `#completeSkipNoUnknownCycleAndMultiSelectionPreserveRecords`를 격리 에뮬레이터의 같은 프로세스에서 한 번 실행한다. `STATUS.md`의 전체 실행 중단 기록 및 이 순서를 통과한 보관 APK 로그와 대조한다. APK 식별자·실행 순서·중단 여부·첫 실패 및 미실행 범위를 기록하면 완료다. 수정이나 전체 재실행이 필요하면 별도 후속으로 남긴다.
     - `dev` `3026ccd0`에서 `.quality` 앱·테스트 APK를 빌드하고 기존 격리 `Loop_UI_API28`에서 계측을 한 번 호출했다. 로그의 시작 순서는 위와 같고 세 종료 이벤트 모두 PID 3115다. 첫 두 케이스는 통과했고 세 번째는 `NativeARecordsTest.kt:146`에서 `1개 선택` 문구를 찾지 못해 `NoMatchingViewException`으로 실패했다. 러너는 정상 종료했고 중단·미완료·미실행은 각각 0건이다.
     - 이번 실행에서 설치된 두 APK의 SHA-256은 각각 빌드 파일과 일치했다. `org.isoron.uhabits.quality`는 `4d15fea4543dcd0bbc261a9102b7d3de6eee080dde98fdea8b23a38a0c70554e`, `org.isoron.uhabits.quality.test`는 `c55ed08931dbb6266373539ec3e1e3df0292b8f3305616a48d648f26778da789`다. 새 작업 트리의 `work/p2-baseline/`에 APK 쌍, `run-01.json`, `run-01.log`, `logcat-01.log`를 보관했다.
     - `STATUS.md`와 PR #30의 전체 실행 기록에서는 `completeSkipNoUnknownCycleAndMultiSelectionPreserveRecords`에서 프로세스가 종료되어 136번째 이후 범위가 이어서 실행되지 않았고 뒤쪽 51개 클래스는 따로 실행했다. 11/25 보관 APK 쌍(앱 `1b94b488…`, 테스트 `dcf8d695…`)은 `work/p2-integrated-measurement-20261125T0210/ordered-dialog.log`에서 같은 순서로 3건 모두 통과했다. 현행 APK의 집중 실행에서는 프로세스 중단이 재현되지 않았다. 다중 선택 문구 조회 실패의 원인 확인과 같은 APK 쌍의 전체 실행은 후속 후보로 둔다.
     - [x] 후속 후보 · 다중 선택 문구 조회 실패 원인 확인. `origin/dev` `350f5461`을 일회용 `Loop_P2_Multiselect_API28`(`emulator-5564`, API 28, `en-US`)의 `.quality` 앱에서 단독 실행했다. 최초 실패는 `NativeARecordsTest.kt:146`의 `NoMatchingViewException`이었다. 화면의 선택 모드 제목은 `1 selected`였고 첫 카드만 선택돼 있었다. 테스트는 한국어 문구 `1개 선택`을 고정 조회했다.
       - 테스트에서 선택 모드 제목을 찾아 현재 로캘의 선택 개수를 검증하고, 두 카드의 단일 선택·다중 선택·뒤로 가기 후 해제를 직접 확인했다. 기존 날짜별 상태 전환과 원본 값·메모 단언까지 통과했다. 위 세 메서드를 같은 순서로 호출해 모두 통과했고, 시작·종료는 동일 프로세스(PID 3414)에 기록됐다. 필수 Gradle 명령과 `git diff --check`도 통과했다. 전체 계측은 아직 실행하지 않았다.
       - 증빙은 `F:/DevSpace/Loop_for_ybh/work/p2-multiselect-records/350f5461-ctx_898233a39de0/`의 `base/`, `ordered/`, `build-required.log`에 있다. 두 실행의 앱 APK SHA-256은 같았고 각 앱·테스트 APK의 빌드본과 설치본 해시가 일치했다.
  2. [x] **M · 리디자인 이후 선택자·테스트 fixture 정리.** `ListHabitsRegressionTest`의 추가 유형·Filter 경로와 `HabitsTest`의 생성·다중 선택에서 현재 UI와 어긋난 영어 캡션·툴바 진입점을 확인한다. `BacklogUiTest#mealAnalysisPresentationAndManualRecoveryPreserveDraft`는 제거된 `analysisInProgressId`에 의존하는 fixture를 현재 상태 경로로 옮긴다. `NumericRecordFlowTest#typedSkipCollisionCannotTurnARecordIntoSkip`은 별도 로캘 APK가 `R.id.value` 조회에서 먼저 실패했으므로 입력부터 충돌 오류 검증까지 확인한다. 대상 메서드를 집중 실행해 콜백·초안 보존·저장값 검증까지 통과하면 완료다. 1번의 기준과 격리 에뮬레이터·합성 식사 데이터를 사용한다.
     - 격리 `Loop_UI_API28`에서 대상 8개를 같은 순서로 실행했다. PR #32 보관 `.quality` APK 쌍에서는 선택자 6건, 수치 화면 시작 1건, 제거된 식사 fixture 1건이 실패했다. 최종 `.quality` APK 쌍에서는 8건 모두 통과했고 미완료·미실행은 0건이다. 로컬의 `work/p2-selectors/base/`와 `work/p2-selectors/attempt-02/`에 실행 로그와 설치본 해시를 보관했다.
  3. [x] **S · 설정의 About 경로와 PC 연결 화면 실패 지점 확인.** [PR #33](https://github.com/Polalise/Loop_for_ybh/pull/33)이 머지된 `origin/dev` `8ac0c48308c68fd00e015deaebfb3b55b10ace34`에서 `.quality` APK 쌍을 빌드했다. 격리 `Loop_UI_API28`의 `.quality` 앱 데이터를 초기화해 PC 연결 설정이 없는 상태에서 두 메서드만 한 번 실행했다. 2건 모두 실패로 종료했고 크래시·미완료·미실행은 각각 0건이다.
     - `AboutTest#shouldDisplayAboutScreenFromSettings`는 `AboutTest.kt:49`에서 오버플로 메뉴의 `Settings`를 찾지 못해 `NoMatchingViewException`으로 실패했다. 설정 진입과 `Translators` 크레딧 확인에 도달하지 못했다.
     - `CommonSurfaceInteractionTest#settingsInternalLinksUseInstalledPackage`는 `SettingsActivity`를 열고 `aboutApp` 클릭 처리까지 진행했다. `CommonSurfaceInteractionTest.kt:270`에서 `tvVersion`을 5초 안에 찾지 못했고, 로그에 `AboutActivity` 시작은 없었다. `AboutActivity`의 재개 상태 검증, 설정 복귀, `pcConnection` 진입과 미연결 문구 `아직 연결하지 않았어요` 확인에는 도달하지 못했다.
     - 11/25 보관 `.quality` APK 쌍은 About 경로 변경을 포함했다. 당시 크레딧과 `AboutActivity` 진입·설정 복귀는 통과했고, `CommonSurfaceInteractionTest.kt:283`의 PC 미연결 문구 조회에서 실패했다. `work/settings-about-route-20261125T175310Z/runtime-final/`의 `summary.json`, `run-01.log`, `failure-source.txt`를 직접 대조했다. 현행 `SettingsFragment.kt`의 SHA-256은 보관 당시 변경 전 파일과 일치한다. 현행 실행은 두 경로 모두 더 이른 단계에서 실패해 11/25 PC 실패의 재현 여부는 미확인이다.
     - 11/25 통합 및 11/26 전체 실행의 `full/run-01.log`도 대조했다. 두 기록의 `CommonSurfaceInteractionTest.kt:270` 실패는 현행 실행에서 재현됐다. 두 기록의 `AboutTest.kt:51`은 `Translators` 조회 실패였고, 현행 실행에서 관측한 `Settings` 조회 실패(`:49`)는 이 비교 범위의 새로운 첫 실패 지점이다.
     - 빌드 파일과 설치본의 SHA-256이 각각 일치했다. `org.isoron.uhabits.quality`는 `9e514ae18a589a60f1914af376fdfee670175983868ad33a5f87e56bc6956dd2`, `org.isoron.uhabits.quality.test`는 `4d2dd00ea3d48ea1eb464fcac0a4f8d49f9498a26a400eeaccffa749e84525d4`다. 작업 트리의 `work/p2-settings-about/`에 APK 쌍과 `run-01.json`, `run-01.log`, `logcat-01.log`를 보관했다. 필수 Gradle 명령은 성공했고 두 JVM 테스트 작업은 `FROM-CACHE`였다. `assembleDebug`는 실행됐으며 기록은 `build-required.log`에 있다.
     - 후속 후보는 현행 설정 진입점에 맞춘 `AboutTest` 선택자 확인, 11/25의 About 라우팅 변경 반영 여부 검토와 진입·복귀 재검증, About 경로를 통과한 뒤 격리 PC 미연결 문구의 확인이다.
     - [x] 후속 후보 1. `AboutTest#shouldDisplayAboutScreenFromSettings`에서 오늘 화면의 `설정` 탭과 `앱 설정·백업 복원`을 사용한다. 격리 API 28 `.quality`에서 `About` 선택 후 기존 `Translators` 검증까지 통과하면 완료다.
       - 격리 `Loop_P2_About_API28`에서 대상 메서드만 실행했다. `SettingsActivity` 진입과 `About` 항목 클릭까지 진행했다. 클릭 후 설정 화면에 머물렀고 `AboutActivity` 시작 기록 없이 `AboutTest.kt:56`의 `Translators` 조회에서 `NoMatchingViewException`으로 실패했다. 제품의 About 라우팅을 복구한 뒤 같은 검증을 다시 실행한다. APK 쌍, 설치본 해시와 로그는 작업 트리의 `work/p2-about-entry-selector/`에 보관했다.
       - PR #39의 라우팅 복구(`c6067997`)를 반영한 뒤 일회용 격리 API 28의 `.quality` APK 쌍으로 대상 메서드만 다시 실행했다. `SettingsActivity`와 `AboutActivity`의 시작이 순서대로 기록됐고 기존 `Translators` 검증이 통과했다(1건 성공). APK 쌍, 설치본 해시와 로그는 `work/p2-about-entry-selector/attempt-02/`에 보관했다.
  4. [ ] **M · 동작·데이터 의미와 런타임 예외 분리.** 2번 후에도 남는 `NativeARecordListTest` 정렬·선택, `ScreenRedesignTest` 통계·달력 기록 수, `RoutineManagementSheetTest` 반복 확인 시간 초과, 알람·백업 등의 첫 실패 지점을 확인한다. `NumericRecordFlowTest`의 밀도 540·글꼴 1.3에서 Skip/Unknown이 초기 화면에 들어와야 한다는 요구는 제품 판단 전까지 유지한다. 각 시나리오를 단독 및 원래 실행 순서에서 비교해 테스트 전제·제품 결함·환경 전제를 구분하고, 기존 기록·날짜·UUID 및 도달성 검증을 지켜 대상 테스트를 통과시키거나 별도 제품 결정으로 이관하면 완료다. 1~2번과 격리 에뮬레이터·합성 DB가 필요하며 PC 연결 케이스는 격리 PC fixture를 사용한다.
  5. [x] **M · 렌더 비교와 API 28 Ripple 예외 진단.** 통계 카드 7종의 독립 컴포넌트 계약과 실제 화면 테마 계약을 확인하고, `StreakCardViewTest`의 날짜·횟수, `HistoryWidgetTest`·`AndroidCanvasTest`의 이미지 차이, `HabitCardViewTest`의 Ripple 예외 3건을 각각 추적한다. 같은 API·밀도·로캘에서 집중 실행하여 실제·기대 이미지와 데이터 차이를 설명하고, 예외와 미해결 렌더 계약의 처리 근거를 남기면 완료다. 1번 기준을 사용하고 4번과 통계 의미를 대조한다. 기존 golden과 임계값을 유지하며 의도된 스타일 차이의 승인과 이미지 변경은 별도 작업으로 둔다.
     - [완료 판정](docs/STATUS.md#5번-완료-판정)에서 1번의 비교 기준과 4번의 통계 의미를 대조했다. PR #46 병합으로 위젯 기준 이미지 처리의 보류 사유가 해소됐다. PR #44 결정에 따라 통계 카드 7종과 Canvas의 기준 이미지는 유지하며, 해당 이미지 불일치와 HabitCard의 기존 이미지 실패는 진단 근거에 남긴다. 전체 계측은 위의 2~5번 완료 및 같은 APK 쌍의 단일 전체 실행 조건을 따른다.
     - PR #36에서 격리 API 28의 `.quality` 쌍으로 카드·위젯·Canvas 14건을 실행했다. 통계 카드 7종과 Canvas는 이미지 비교까지 도달했고, HabitCard 4건은 집중·단독 호출 모두 이미지 비교에서 실패했다. 당시 HistoryWidget 2건은 부모 Activity 조회에서 멈춰 해당 빌드의 이미지 비교에 도달하지 못했다. 실제 통계·달력의 원본 행 대조는 별도 호출에서 통과했다. [PR #36 실행 근거](docs/STATUS.md#계측-후속-5번-렌더와-ripple-진단)를 참조한다.
     - PR #37에서 부모 Activity 조회 복구 후 기존 HistoryWidget PNG 비교의 셀 경계·글리프 차이를 재현했다. 위젯 기준 이미지 결정은 후속 후보 6에 기록했다.
     - [x] 후속 후보 1. 독립 카드 7종의 fixture와 실제 A 상세 화면의 테마 적용 경로를 대조했다. 격리 API 28에서 Streak의 자동 완료 포함 기준과 Canvas 배경·글리프의 비교 영향을 검증했다. [집중 검증 근거](docs/STATUS.md#후속-후보-1-통계-카드와-canvas-렌더-계약)를 참조한다.
     - [x] 후속 후보 2. `.quality` 위젯의 부모 Activity 조회를 복구했다. 같은 fixture에서 위젯 설치 검사가 통과했고 기존 이미지 비교에서 셀 경계·글리프 차이를 재현했다. [집중 검증 근거](docs/STATUS.md#후속-후보-2-위젯-부모-activity와-이미지-비교)를 참조한다.
     - [x] 후속 후보 3. 보관 APK와 현행 Ripple 로딩 경로를 대조했다. 격리 API 28의 테마 적용 Activity에서 선택·미선택 카드의 그리기와 탭을 검증했다. 기존 이미지 차이와 런타임 예외는 [집중 검증 근거](docs/STATUS.md#후속-후보-3-habitcard-ripple과-선택-상태)에 기록했다.
     - [x] 후속 후보 4. `HabitCardViewTest#testActivityUnselectedCardDrawsAndOpensHabit`에서 상세 화면을 연 뒤 습관 ID 단언이 실패해도 `ShowHabitActivity`가 종료되는지 검증한다.
       - `adb devices -l`로 확인한 격리 `Loop_UI_API28`(`emulator-5558`)에서 `tools/interaction-quality.init.gradle`로 빌드한 `.quality` APK 쌍을 실행했다. 기준 `f9d26aa5`에서는 Ripple·미선택 상세 진입·선택 해제 3건이 통과했다. 수정 후에는 기존 3건과 실패 경로 1건이 모두 통과했다. 정상 경로는 실제 상세의 습관 ID를 비교했다. 실패 경로는 잘못된 ID 단언에서 발생한 같은 오류 객체가 전달되고 열린 `ShowHabitActivity`가 `DESTROYED`에 도달함을 확인했다.
       - 최종 빌드와 설치본의 SHA-256이 일치했다. 앱은 `1ae0fda0c7eb6022694997c5d07ad35c9f760aecd63ee8c7f013bf6af2d82cc5`, 테스트는 `69f5d1f05260e702d04c3ca209466718e2ae31e8be87526c8d54ec359de20bdb`다. APK 쌍·집중 실행 로그·Gradle 로그는 작업 트리의 `work/p2-habitcard-detail-cleanup/`에 보관했다. 필수 Gradle 명령과 `git diff --check`는 통과했다. 두 JVM 테스트 작업은 `FROM-CACHE`였고 `assembleDebug`는 실행됐다. 전체 계측은 생략했다.
     - [x] 후속 후보 5. 사용자 [제안 승인]에 따라 독립 통계 카드 7종과 Canvas의 기존 기준 이미지를 유지하고 이미지 갱신을 보류한다.
     - [x] 후속 후보 6 (Orca 61). API 28·420 dpi·en-US에서 PR #37의 위젯 이미지를 바이트 단위로 재현했다. 1×2 지원의 요일 간격과 동일한 날짜·셀 배치를 확인해 불투명 400×400 HistoryWidget 기준 PNG 한 개를 갱신했다. 기존 임계값으로 설치·렌더 2건이 두 실행에서 모두 통과했고 근접 렌더의 기존 실패 2건을 확인했다. [검증 근거](docs/STATUS.md#후속-후보-6-historywidget-기준-이미지-갱신)를 참조한다.

  - [x] **3번 후속 후보 2 · About 라우팅 재적용과 진입·복귀 재검증.** `f865713b`에서 `aboutApp`의 XML 인텐트가 제거됐고 `origin/dev` `1a03e7fa`의 설정 클릭 처리에도 해당 키의 분기가 없었다. [PR #34](https://github.com/Polalise/Loop_for_ybh/pull/34)의 `tvVersion` 조회 실패와 [PR #38](https://github.com/Polalise/Loop_for_ybh/pull/38)의 새 설정 진입점에서 About을 눌러도 설정에 머문 결과가 일치한다. 11/25 보관 APK의 DEX에서 확인한 `IntentFactory.startAboutActivity` 호출을 복구했다. 변경한 `SettingsFragment.kt`의 SHA-256도 당시 변경 후 기록과 일치했다.
    - 격리 `Loop_UI_API28`에서 `settingsAboutOpensInstalledActivityAndReturns`가 통과했다. 실제 설정 항목을 눌러 설치된 `AboutActivity`에서 버전 `2.3.2`를 확인했고 Android Back으로 기존 `SettingsActivity`에 돌아왔다.
    - 같은 실행에서 기존 `settingsInternalLinksUseInstalledPackage`는 About 진입과 설정 복귀를 통과한 뒤 `CommonSurfaceInteractionTest.kt:319`의 기존 PC 미연결 문구 `아직 연결하지 않았어요` 단언에서 실패했다. PC 설정과 adb reverse가 없는 상태에서 11/25의 같은 실패를 재현했으며, PC 화면 시작 기록은 없었다. 집중 계측 2건 중 1건 통과, 기존 실패 1건, 크래시·미완료·미실행 각 0건이다.
    - 빌드와 설치본의 SHA-256이 각각 일치했다. `org.isoron.uhabits.quality`는 `14b178aead8e70deface07829d61676de321f44036bb0eeba0a7047e79c3234a`, `org.isoron.uhabits.quality.test`는 `fef1ab89a3f4adaf908d25e6c134e125553cc0f8ebbb4990a76ff9ed817d2cfb`다. APK 쌍, 집중 실행과 Gradle 로그를 작업 트리의 `work/p2-about-routing/`에 보관했다.

  - [x] **3번 후속 후보 3 · About 복귀 후 PC 연결 화면의 미연결 상태 확인.** 설정의 `PC 연결` 항목을 실제로 눌러 설치된 `PcConnectionActivity`의 `아직 연결하지 않았어요` 표시와 Back 복귀를 확인했다. 같은 테스트 APK로 수정 전 1건 통과·기존 실패 1건, 수정 후 2건 통과를 기록했다. [집중 검증 근거](docs/STATUS.md#후속-3번-후보-3-설정의-pc-연결과-미연결-상태)를 참조한다.

# 문서

- [x] **146 · PC 없이 식사·사진 JSON 백업·복원 경로 안내(Orca 조사 141).** README에 식사 관리 메뉴와 습관·PC 백업 범위를 안내했다. 같은 Git 트리의 메뉴 이름 두 개, JSON의 사진 포함 및 복원 시 데이터 보존 범위, 상세 안내의 상대 링크·앵커를 대조하고 `git diff --check`를 통과했다. 로컬 빌드·계측은 실행하지 않았다.

- [x] **137 · README의 현재 UI 기준을 승인 A안으로 정정(Orca 조사 134 후보 3).** 네이티브 UI 소개에 사용자 승인 A안과 상대 링크 `DESIGN.md`를 반영했다.
  - 원격 `dev` 기준 커밋 `08e2903ce0def87352dc13af93be66a9f00f01ef`의 `README.md:12`, `PRODUCT.md:10`, `DESIGN.md:157`을 대조해 승인 A안이 앱 화면과 앱 소유 팝업·선택·입력 상태에 적용되는 현재 시각 기준임을 확인했다.
  - README 기준으로 상대 링크가 같은 커밋에서 추적하는 `DESIGN.md`로 해석되는지 확인하고 `git diff --check`를 통과했다.

# 추후 적용할 루틴과 건강 데이터 연동

## 식단 — 보류
- [ ] 실제 식사 패턴과 소화 적응 상태를 확인한 뒤 식단 루틴을 결정한다.
- [ ] 오전·오후 단백질 보완의 시간·양·완료 기준을 확정한 뒤 적용한다.
- [ ] 기존 식단 기본 항목은 보관 상태로 유지하고, 과거 기록을 삭제하지 않는다.

## 생활 — 보류
- [ ] 주간 운동·걸음 수·체중 확인 등 생활 루틴의 범위와 주기를 결정한다.
- [ ] 식후 걷기를 별도 체크 항목으로 유지할지, 걸음 수 연동과 함께 제공할지 결정한다.

## 삼성 헬스 / 휴대폰 건강 데이터의 걸음 수 가져오기
- [x] 실제 휴대폰에서 삼성 헬스 → Health Connect의 걸음 수 제공 여부와 OS 지원을 확인한다.
  - 2026-12-27(Orca 항목 243) S25 Ultra의 Loop YBH(`906716ab`)에서 Health Connect 읽기 권한을 허용한 뒤 생활 관리에서 최근 7일과 오늘 ‘집계 중’ 표시를 확인했다. 출처 목록에 삼성 헬스가 표시됐다.
  - 새로고침하면 조회 시각이 갱신되고 이전 6일의 값은 유지됐다.
- [x] 생활 관리에서 [Health Connect 통합 걸음 수](docs/HEALTH_CONNECT_STEPS.md)를 읽는다.
- [x] 사용자 동의와 필요한 최소 읽기 권한, 권한 거절·철회·건강 데이터 미제공 상태를 구현한다.
- [x] 여러 앱과 기기의 중복 처리를 Health Connect 통합 집계에 맡기고, 현지 날짜·시간대·당일 미완성 데이터를 처리한다.
- [x] 걸음 수는 출처·마지막 갱신 시각과 함께 보여 주며, 운동 완료 체크와 구분한다.
- [x] 화면 종료 후 추가 집계를 막고, 공급자 취소 시 재시도를 허용하며, 조회 중 날짜·시간대가 바뀌면 표시 전에 다시 읽는다.
- [ ] PC 동기화·백업 확장은 별도 결정까지 보류한다. 현재는 화면에서만 표시한다.
- [x] 실제 휴대폰에서 삼성 헬스의 날짜별 합계와 비교 검증한다.
  - Orca 항목 243에서 현지 기준 어제 하루만 대조했다. Loop 표시, Health Connect 통합 집계, 삼성 헬스 앱의 일일 합계가 일치했다. 삼성 헬스만 집계에 기여했는지는 확인하지 않았다.

## 운동의 후속 확장
- [ ] 2~3주 수행 후 원본 문서의 점검 목록으로 피로·회복·수행 기록을 검토한다.
- [ ] 현재 날짜별 메모로 남기는 중량·밴드·세트별 반복·RIR을 구조화된 입력으로 확장할지 결정한다.
- [x] **271 · [선택 루틴 요일·운동 이력 구현 계약](docs/ROUTINE_HISTORY_CONTRACT.md) 확정(Orca item:271, D265 e3489).** 270의 결정 대기 사항과 PR #116 후속 1·3의 계약 범위를 다룬다. 화면 및 통계 연결은 #116 후속에 남긴다.
- [x] **272 · 계약 1의 순수 이력 조회·편집 전이 구현(Orca item:272).** `RoutineHistoryTest` 8건으로 현지 날짜별 예정, 동명 종목의 체크 보존, 하루 기록 독립, 취소와 충돌을 검증했다. PR #120 P2 회귀로 입력 이력의 동일 종목에서 세트·반복 범위가 역전되면 거부하는지 확인했다.
- [x] **274 · 계약 2의 비활성 로컬 저장·복원 기반(Orca item:274).** 합성 v27 복사본에서 UUID별 버전·종목·체크와 일별 기록을 두 번 복원하고 충돌 및 실패 시 원본 보존을 검증했다. 제품 DB는 v27이며 앱 저장·복원은 연결하지 않았다.
  - [x] PR #121 P1·P2 회귀로 이력이 없는 동일 UUID의 원문 충돌과 같은 루틴·시각의 중복 기록을 이관 전에 거부하고, 신규 UUID와 동일 원문은 두 번 복원해도 한 건씩 남는지 확인했다.
- [x] **275 · 계약 3의 비활성 이력 교환 형식과 호환 판정(Orca item:275).** 합성 `history:UUID`의 앱→PC→앱 왕복과 공통 거부 사례를 검증했다. v2 전송과 제품 저장은 연결하지 않았다.
  - [x] PR #122 회귀로 첫 이력과 반대편 부모 삭제·원문 변경 충돌(P1), 1600년 하한·요청 ID 80코드 포인트·공백 없는 UTF-8 JSON 크기 경계(P2), 표현 범위를 넘는 목표값 거부(P3)를 양쪽에서 확인했다.
  - [x] PR #122 추가 P2 회귀로 `1e-07`을 포함한 숫자 표기 12종에서 전체 프레임 16 MiB는 허용하고 1바이트 초과는 거부하도록 앱과 PC 판정을 맞췄다.
- [ ] 계약 2 후속으로 PC 호환 검증 후 실제 백업 파일 복사·일괄 교체와 모델 재로딩을 검증한다.
- [ ] 계약 3의 실제 전송에서 finishPending 전 협상, capture·base·pending 보존, 3자 병합, 유실 응답 재전송과 원자 적용을 검증한다.
- [ ] 양쪽 백업·전환·복구와 서버의 v1 차단을 검증하고 Android 계측으로 파일 교체 실패와 재시작 시 무변경을 확인한다.
- [ ] 계약 1 통과 후 2·3의 저장·백업·PC 왕복과 구버전 차단을 함께 검증한 뒤 편집을 개방한다.

현재 적용 범위: `docs/주 4일 홈트레이닝 운동 루틴.md`의 4개 운동 세션. 휴대폰 걸음 수는 생활 관리 화면에서만 조회하며 루틴에 자동 기록하지 않는다.
