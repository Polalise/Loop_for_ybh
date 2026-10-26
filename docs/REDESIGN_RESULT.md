# Showcase 생활 관리 · 2026-10-26

- 메인 생활 카드 → 민트색 생활 상세 시트 → 기존 식사 사진·칼로리 화면/수치 입력으로 연결했다. 식단의 매일 루틴 요약, 실제 걸음 수·목표·최근 7일 추이, 체중·수면과 식단·생활 루틴을 배치했다. 미기록·건너뜀·미래는 0으로 바꾸지 않는다.
- 걸음·체중·수면 원본 에셋을 128px WebP로 통합했다. 등록된 실제 수치형 루틴을 연결하며, 없을 때는 미연결 상태와 관리 동작을 제공한다. 식사 기능의 서버·분석·저장 코드는 수정하지 않았다.
- 독립 빌드 출력 `work/lifestyle-isolated`와 전용 AVD `Loop_UI_API28` / emulator-5558을 사용했다. 공유 emulator-5554에는 설치·종료·복원·UI 입력을 하지 않았다.
- 앱/테스트 APK 빌드 통과. `LifestyleDashboardTest` 3개가 26.8초에 통과했다. 실제 걸음 수·체중·수면 표시, 식사 화면 왕복, 체크 저장 시 메모 보존, 밝음/어두움, 큰 글꼴의 관리 버튼 접근, 운동 완료 저장 후 상세 재열기를 검증했다. 테스트는 기존 습관을 지우지 않고 자신이 만든 임시 습관만 정리한다.
- 1080×1920·360dp·font_scale 1.0/1.3에서 캡처를 확인했다. 결과는 `outputs/showcase-lifestyle/`. `light.png`, `dark.png`, `additional.png`는 명시적 테스트 수치이며, `main.png`, `main-additional.png`는 원본 루틴 복원 후의 실제 화면이다. `Loop-YBH-lifestyle-debug.apk`도 같은 폴더에 보관했다.
- 테스트 후 전용 기기의 루틴 DB와 설정을 `work/showcase-workout-before.tar`의 원본으로 복원하고 두 파일의 바이트 일치를 확인했다(`work/showcase-lifestyle-restore.json`). 공유 기기의 별도 식사 데이터·설정은 덮어쓰지 않았다. 최종 검증 로그는 `work/showcase-lifestyle-isolated-build.log`, `work/showcase-lifestyle-isolated-tests.log`다. 실제 기기·TalkBack·센서 수집은 이번 검증 범위가 아니다.

---

# Showcase 운동 상세 · 2026-10-26

- 메인 운동 카드에서 예정된 프로그램으로 바로 진입하며, 예정 프로그램이 하나로 정해지지 않으면 운동 선택 목록을 제공한다. 일반 운동 습관의 기존 바로 체크 경로도 유지한다.
- 완성된 운동 배너를 1080×360 WebP(11,416바이트)로 통합했다. 실제 루틴 이름·동작 수·기록 상태를 네이티브 글자로 표시한다. 동작 목록은 순서 번호·실제 세트/횟수·펼칠 수 있는 수행 방법과 휴식을 보여준다.
- 운동 상세에만 주황색 선택 탭·완료 버튼을 적용했다. 메인 화면의 파란 강조, 기존 메모·날짜별 상태·수치 입력의 저장 모델은 유지한다. 종목별 완료율이나 새 타이머는 추가하지 않았다.
- 앱 및 테스트 APK 빌드 통과. `RoutineDetailTest` 6개 중 수치형·미래 날짜 차단, 다크·글꼴 1.3배, 운동 카드 진입, 점검표·메모 예시 복귀, 과거 날짜 메모 저장 후 상세 유지의 5개가 통과했다. 종합 기록 테스트는 수행 방법 노출·완료 저장·메모/원문 보존까지 확인했으나, 저장 후 상세 재열기 단계에서 실패했다. 전체 6개 통과로 해석하지 않는다.
- 배너가 설명을 밀어내는 문제를 수정해 수행 방법을 펼치면 첫 부분으로 자동 스크롤한다. 시스템 하단 탐색 바는 상세 표면색과 테마별 아이콘 대비를 적용했다.
- 검증 로그: `work/showcase-workout-tests.log`, `work/showcase-workout-final-tests.log`, `work/showcase-workout-repair-tests.log`. 공유 기기 앱 재설치에 의한 중단 로그는 `work/showcase-workout-remaining-tests.log`다. 앱 데이터 원본: `work/showcase-workout-before.tar`(SQLite 무결성 검사 통과). 테스트 후 원본 DB·설정을 복원한다.
- 당시 인계 상태: 운동 코드·빌드·5개 테스트 뒤 상세 재열기 확인과 원본 복원이 남았다. 후속 생활 관리 작업에서 전용 기기 emulator-5558에 원본 DB·설정을 복원하고, `LifestyleDashboardTest.recordedRoutineReopensWithoutAmbiguousBannerText`로 완료 저장 후 재열기를 확인했다. 기존의 긴 종합 테스트 전체를 다시 통과했다는 뜻은 아니다. 운동 캡처는 `outputs/showcase-workout/`, 추가 검증 캡처는 `outputs/showcase-lifestyle/workout-reopen.png`다.
- 아이콘 채팅과의 기기 사용 조정은 사용자 승인으로 수행했고 해당 작업은 종료했다. 이후 식사 기능 채팅(`01a173c8-b7fc-7b20-a4c6-e5529d734ddf`)이 같은 기기에서 테스트를 실행해 수동 확인 중 앱이 종료됐다(`work/meal-device-tests.log`, `meal-https-device-retry.log`, `meal-https-chunks-test.log`의 실행 시각과 ActivityManager start/finished instrumentation 기록 확인). 이 새 대상에 대한 순서 조정 메시지는 사용자 승인 질문을 제시했으며 아직 전송하지 않았다. 재개 시 새 식사 기능의 DB·설정·파일도 먼저 별도 보존한 뒤 기존 루틴 데이터 복원 범위를 확인한다. 다른 작업 실행 중 기기를 종료하거나 원본 tar로 덮어쓰지 않는다.

---

# Showcase 메인 화면 · 2026-10-26

사용자가 선택한 `outputs/visual-concepts-gpt-20261025/00-loop-ui-showcase.png`를 기준으로 메인 화면을 실제 Android Views에 구현했다. 아래의 이전 Sage Calm 리디자인 기록과 구분한다.

- 파란 공통 강조, 주황 운동·민트 생활·보라 프로젝트 요약 카드, 완성된 입체 아이콘 3종, 3:1 홈 풍경 배너, 아이콘+라벨 하단 탐색을 적용했다. 새 색상은 TodayActivity에만 적용한다.
- 운동·생활 카드에서 실제 분류 목록으로 이동해 기존 체크·메모·수치 입력·최근 7일 기록을 사용할 수 있다. 집계는 실제 루틴과 선택 날짜에 기반한다. 프로젝트 기능은 준비 중으로 명시한다.
- 기록·설정·백업·PC 연결의 기존 진입 경로를 유지한다. DB 스키마·원본 기록·동기화 모델은 변경하지 않았다. 상세 화면 재구성·집중 타이머·건강 데이터 자동 수집은 이번 범위 밖이다.
- APK용 에셋은 `res/drawable-nodpi/*showcase*.webp` 4개, 합계 27,014바이트다. 고해상도 원본은 `design/assets/showcase-v1`에 유지한다.
- Android 9/API 28 에뮬레이터 1080×1920, density 480(360dp)에서 `ShowcaseHomeTest` 3개가 통과했다. 실제 저장·메모 보존·행 재사용·카드 집계 갱신·분류 이동 후 체크 노출·네이티브 달력·미래 기록 차단·관리 메뉴를 확인했다. 별도로 font_scale 1.3의 캡처 테스트 1개가 통과했다.
- 밝음·어두움·빈 상태·긴 이름과 큰 글꼴을 시각 확인했다. 작은 화면에서는 본문을 스크롤하며 글자나 터치 영역을 줄이지 않는다. 실제 기기·TalkBack·동기화 서버 회귀 시험은 이번에 수행하지 않았다.
- 결과 캡처: `outputs/showcase-home/`. 테스트 로그: `work/showcase-home-tests.log`, `work/showcase-home-large-font-test.log`, 최종 빌드/테스트는 `work/showcase-home-delivery-*.log`. 테스트 전 에뮬레이터 앱 데이터는 `work/showcase-home-before.tar`로 보존했고, 테스트 후 DB·설정 원본 바이트 일치 검증을 거쳐 복원했다. 최종 `main.png`는 복원된 기존 데이터·density 420·font_scale 1.0·Asia/Seoul 환경의 실제 앱 캡처다.

---

# Loop YBH 리디자인 결과

2026-10-21 · Kotlin Android Views / Material Components 유지

## 변경 내용

- 오늘 → 짧은 날짜와 요약 → 주간 날짜 → 분류 → 체크 목록 순서. 기존 1080×1920 화면에서 목록 시작이 약 43%에서 34%로 올라왔다.
- 반복 설명과 분류 수정 버튼은 상세 시트·더보기로 이동. 제목 영역으로 최근 기록/설명을 열고 기존 전체 기록·월간 차트·메모·반복 편집으로 이동한다.
- 하단 오늘/기록/설정. 관리 메뉴에 기본 루틴, 백업, PC 연결, 앱 설정·복원 경로를 모았다.
- Sage Calm / Dark Mint 역할을 기존 테마의 공통 속성으로 정의했다. 카테고리 보조색과 완료 체크색을 분리했다.
- 체크 직후 항목만 반응하며 기존 행 View를 재사용한다. 항목+날짜별 마지막 입력을 순서대로 저장하고, 메모를 유지한다. 동기화는 로컬 저장과 같은 모델 잠금으로 직렬화한다.
- 저장 중/저장 확인 실패 상태와 재시도 버튼·행 메뉴 경로를 제공한다. 실패 시 실제 모델을 다시 읽는다.
- 전체 비보관 루틴이 8개 이하일 때만 홈 최근 7일 격자를 표시한다. 상세에서 기간·범례·완료 일수를 제공한다. 예정 없음은 기존 computed YES_AUTO일 때만 표시한다. 미래·미기록·건너뜀·미완료를 구분한다.
- 매일 루틴만 상단 집계에 포함한다. 주기 목표는 기존 최근 N일의 직접 수행 횟수/목표를 표시하며 임의로 이번 주 계산으로 바꾸지 않는다.
- 수치형은 기존 완료 계산 결과를 사용하되 SKIP은 홈 완료 집계/체크 채움에서 제외한다. 원래 값·메모·주기 목표·점수 계산은 수정하지 않았다.
- 체크 접근성 역할/상태, 최소 48dp 날짜·체크·메뉴, 여러 줄 이름, 시스템 애니메이션 끄기를 지원한다.

## 주요 파일

- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/TodayActivity.kt`: 화면 구성, 행 갱신, 날짜/분류, 저장·동기화 조정, 상세·관리 시트
- 같은 폴더 `RoutineViews.kt`: 체크/메뉴/달력 및 실제 기록 격자, 접근성 역할
- 같은 폴더 `PcConnectionActivity.kt`: 공통 색 역할, 주 동작 강조와 세로 스크롤
- `uhabits-android/src/main/res/values/attrs.xml`, `styles.xml`: 공통 역할 토큰
- `TodayFlowTest.kt`: 새 화면의 상태·날짜·연속 입력·메모·스크롤·큰 글자·접근성·수치 상태 회귀 테스트
- `PcSyncTest.kt`: 즉시 화면 반응과 실제 저장 완료를 구별하도록 오프라인 테스트 대기 조건 조정
- `PRODUCT.md`, `DESIGN.md`, `.impeccable/design.json`: 제품 제약과 구현된 디자인 시스템

시작 시 있던 사용자 변경을 보존했다. 기록 모델·DB 스키마·백업·알림·동기화 엔진의 구현은 변경하지 않았다. 기존 상세/설정 전체의 시각 체계를 전면 교체한 작업은 아니다.

## 검증

| 검증 | 결과 | 근거 |
|---|---|---|
| 최종 debug / Android test APK 빌드 | 통과 | work/redesign-final-numeric-build.log |
| 코어 JVM | 277개 통과 | Gradle JVM test reports, redesign-final-build.log |
| Android JVM | 5개 통과 | redesign-accessibility-build.log / unit reports |
| PC 서버 | 7개 통과 | work/redesign-server-tests.log |
| Android 기능 | 15개 통과 | work/redesign-tests-final.log |
| 추가 수치형 상태 | 1개 통과: 건너뜀·미달·달성, 원본값/메모, Button 역할 | work/redesign-numeric-state-test.log |
| 360dp · 글자 130% · 애니메이션 끔 | 5개 통과 | work/redesign-compact-accessibility-tests.log |
| 최종 APK 실행 캡처 | 통과 | work/redesign-delivery-smoke.log 및 최종 실제 기록 화면 |
| 수정한 화면 3개와 TodayFlowTest의 ktlint 범위 검사/포맷 | 통과 | work/redesign-final-numeric-build.log의 formatRedesign 작업 |
| 저장소 전체 ktlintCheck | 미통과 | 기존 PcSyncTest 등 테스트 파일 형식 위반; work/redesign-ktlint.log |

기능 15개는 완료/취소, 미완료/건너뜀/미기록 메뉴, 날짜·필터·분류, 9회 연속 입력, 동일 View·스크롤·메모 유지, 빈 목록·21개 목록, 테마 복귀, DB 백업/복원과 실패 폴더, PC HTTPS 왕복/오프라인/충돌/저널 복구, 기존 수치 입력을 포함한다. 전체 기능 실행 뒤 접근성 수정은 360dp/130%의 TodayFlowTest 5개로 다시 검증했고, 수치 SKIP 수정은 전용 테스트로 검증했다.

주요/보조/버튼 텍스트의 계산 대비는 모두 4.5:1 이상이다. 밝은 주 버튼 흰 글자는 4.90:1, 어두운 주 버튼의 짙은 글자는 7.02:1. 기록 격자 외곽선은 기본/완료 면에서 밝음 3.80/3.30:1, 어두움 5.65/4.07:1이다. 7개 날짜 타깃의 실제 너비와 체크박스 역할·checkable/checked 노드를 테스트에서 확인했다.

검증 기기는 Android 9 API28 에뮬레이터다. 기본 1080×1920/density420 및 360dp(density480)에서 검사했다. 연결된 휴대폰은 변경하지 않았다. 테스트 전 에뮬레이터 DB·설정·PC 저널을 보존했고, 테스트 후 원본과 바이트 단위 일치를 확인해 복원했다. 이후 기존 기록으로 실행·PC 연결 화면을 확인했다.

## 화면

- [변경 전 · 기존 기록](../outputs/redesign-before.png)
- [변경 후 · 복원한 기존 기록](../outputs/redesign-current-light.png)
- [최종 작은 화면 · 라이트 · 글자 130%](../outputs/redesign-compact-light.png)
- [최종 작은 화면 · 다크 · 글자 130%](../outputs/redesign-compact-dark.png)
- [긴 이름 · 글자 130%](../outputs/redesign-compact-long-name.png)
- [빈 목록](../outputs/redesign-compact-empty.png)
- [많은 항목](../outputs/redesign-many.png)
- [PC 연결](../outputs/redesign-pc-connection.png)

변경 전/후 기존 기록은 같은 에뮬레이터의 보존 데이터다. 나머지 예외 상태 캡처는 테스트용 데이터다. 작은 화면의 최종 캡처는 수정 후 원본 네이티브 캡처이며 이미지 합성이나 시안이 아니다. 기기 비율을 흉내 내기 위한 임시 해상도 변경에서는 레터박스가 생겨 레이아웃 근거에서 제외했다.

## 남은 확인 범위

- 실제 휴대폰의 터치·성능·진동, TalkBack의 실제 음성 출력은 미검증. 접근성 노드와 에뮬레이터 동작까지 확인했다.
- 로컬 DB 저장 실패 강제 주입은 하지 않았다. 복구·재시도 구현은 코드 검토했고 백업 실패 및 PC 연결 실패는 실제 테스트했다.
- 태블릿과 극단적인 200% 이상 글자 크기는 이번 검증 범위가 아니다.
- 기존 Kotlin/AGP/D8 경고와 저장소 전체의 테스트 코드 형식 위반은 남아 있다. 프레임워크 업그레이드나 관련 없는 사용자 파일 재포맷은 하지 않았다.

결과물: `outputs/Loop-YBH-redesign-debug.apk` (기존 debug applicationId 유지). 폰 범위 디자인 검토 결과 SHIP, 세 개선 지적 사항 해결. 저장소 커밋·외부 게시·실기기 설치는 하지 않았다.

## Showcase 프로젝트 추가
2026-10-26 프로젝트 화면에 배너·매일 작업·집중 시간 기록을 연결했다. 실제 기능과 검증 범위는 [프로젝트 화면 결과](SHOWCASE_PROJECT_RESULT.md)를 참고한다.

## Showcase 리포트 추가
2026-10-26 홈 기록 탭에 리포트 화면을 연결했다. 기간별 원형 요약·요일별 기록·루틴 상세 이동과 집계 정의는 [리포트 결과](SHOWCASE_REPORT_RESULT.md)를 참고한다.


## 운동 메모 키보드 대응 개선 · 2026-10-26

키보드가 메모 창의 저장·취소 버튼을 덮던 문제를 개선했다. 네이티브 버튼 영역은 본문 밖에 두고 루틴명·입력란을 NestedScrollView에 넣었으며, 메모 창에 ADJUST_RESIZE를 명시했다. 버튼 색은 활성/비활성 테마 토큰을 사용한다. 날짜·메모·기록 상태·저장 실패 재시도 경로는 유지한다.

RoutineDetailTest는 키보드를 닫지 않은 상태에서 두 버튼의 실제 bounds가 IME 위에 있는지 검사하고 저장·취소를 수행한다. 휴식 안내는 해당 문구가 접근성 트리에 나타날 때까지 기다린다. 짧은 Snackbar는 그리기 직전의 실제 표시를 관찰하고, 저장 성공은 원본 메모·기록 상태·취소 후 값 보존으로 별도 확인한다. 시간만 늘리거나 실패 단언을 삭제하지 않았다.

전용 API28 emulator-5558에서 라이트 운동 상세 전체 흐름, 다크·글자 130%의 버튼 접근·취소, 과거 날짜 메모 보존 3개를 재검증해 통과했다(128.188초). `work/workout-ime-confirm-native-tests.log`. 테스트 후 원본 내부 파일 11개를 복원하고 바이트 일치를 확인했다. 실제 사용자 휴대폰은 이번 수정에서 조작하지 않았다. 이번 변경을 실제 휴대폰에 설치·검증한 결과로 해석하지 않는다.

최종 debug/Android test APK 및 Android JVM 검증 로그는 `work/workout-ime-theme-build.log`이다. 전체 저장소 형식 검사·전체 22개 화면 테스트를 다시 실행한 것은 아니다. 기존 결과는 이전 항목의 해당 버전 근거로 유지한다.

최종 테마색 반영 후 다크·글자 130%·키보드 접근 검사를 별도로 확인해 1개 통과했다(40.439초). `work/workout-ime-theme-native-tests.log`. `work/workout-ime-theme-restore.json`에서 원본 내부 파일 11개 일치를 확인했다.
