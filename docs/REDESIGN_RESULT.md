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
