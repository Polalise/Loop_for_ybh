# Showcase 리포트 · 2026-10-26

기준 이미지의 05 리포트를 Kotlin Android Views/Canvas로 구현했다. 홈 하단 기록 탭에서 리포트 Activity를 열며 기존 루틴 상세·전체 기록·설정으로 이동하는 경로를 유지한다.

## 실제 동작과 집계

- 주간: 월요일~일요일. 월간: 달력 월. 전체: 가장 오래된 원본 기록부터 오늘까지.
- 이전/다음 기간 이동, 미래 기간 이동 제한, 보관 루틴 포함 옵션(기본 켬), 빈 기간과 불러오기 실패/재시도 처리.
- 운동·생활·프로젝트 원형 요약. 생활은 nutrition/life 루틴을 합산한다. 미분류는 전체 합계와 표·개별 기록에서 확인한다.
- 달성률 = 직접 남긴 판정 가능한 기록 중 목표 달성 기록 / 판정 가능한 기록. YES/NO와 실제 수치 기록이 분모에 들어간다. SKIP은 별도 건수로 남기고 UNKNOWN·자동 값·미래는 집계하지 않는다. 분모가 없으면 –를 표시한다.
- 수치형은 원래 Habit.isCompletedOn 판정을 사용해 AT_LEAST/AT_MOST와 반복 목표를 유지한다. 기록률이나 주기 이행률로 표시하지 않는다.
- 요일별 상태는 체크/반원/×/대시/빈 원/사선과 날짜별 실제 건수의 접근성 설명을 사용한다. 주간은 해당 주, 월간·전체는 기간 내 최근 7일을 표시한다. 월 전체 기록은 루틴별 상세의 기존 달력·히트맵으로 확인한다.
- 루틴별 기록을 누르면 기존 상세로 이동한다. 사진 분석 결과는 이 루틴 통계에 포함하지 않으며 화면에서 설명한다.
- 원본 기록·메모·반복 목표·점수·알림·동기화·DB 스키마를 변경하지 않는다. 화면용 새 이미지 생성은 필요하지 않았으며 원과 표, 화살표는 네이티브 도형과 벡터다.

## 검증

- Core RoutineReportTest 4개 통과: 월요일/윤년 월 경계, 전체 범위, 건너뜀/미기록/미래 제외, 빈 진행률, 수치형 AT_MOST 목표와 메모 보존. `work/showcase-report-tests-build.log`, JVM test XML.
- ReportDashboardTest 2개 통과(최종 확인 33.395초): 홈 탭 연결, 빈 기간/재생성, 실제 검증 데이터의 기간·보관 전환, 기존 상세 이동, 메모·NO·SKIP·수치 원본 보존, 라이트/다크/130% 글씨, 하단 관리 버튼 접근. `work/showcase-report-confirm-device-tests.log`.
- 요일별 표 캡처는 범례까지 스크롤해 확인했다. 제목만 보이는 스크롤 위치는 표 검증 캡처로 사용하지 않는다. `work/showcase-report-grid-capture-tests.log`.
- 전용 Loop_UI_API28 / emulator-5558, Android 9/API28에서 확인했다. 공유 emulator-5554는 조작하지 않았다. 실제 폰·TalkBack 음성·태블릿·저장 실패 주입은 미검증.
- 테스트 전에 이 전용 기기의 DB/설정/files를 `work/showcase-report-before.tar`로 보존했다. 복원 검증은 `work/showcase-report-restore.json`에 남긴다.

## 산출물

`outputs/showcase-report/Loop-YBH-report-debug.apk`와 화면 캡처를 제공한다. main/main-grid/large-original은 복원한 원본 데이터의 최종 화면이다. light/dark/month/grid/large-grid/routines/empty 캡처는 이름이 ‘검증용’인 일시적인 루틴을 사용한 테스트 결과이며 사용자 실적이 아니다.

## 다음 순서

기준 이미지의 메인·운동·생활·프로젝트·리포트 5개 화면을 구현했다. 다음 ‘다음 화면’ 요청은 식사 사진 등록 흐름의 시안 제작 단계다. 기존 MealActivity/서버 분석 기능의 구현 상태를 먼저 확인해 중복 기능을 만들지 않고, 시안 → 필요 에셋 → 화면 구현 순서로 연결한다. 전체 작업이 남아 있으므로 ‘더이상 남은 작업이 없습니다’는 아직 답하지 않는다.

최종 확인: `work/showcase-report-confirm-build.log` 빌드 성공. 표 캡처 전용 기능 실행 1개도 통과(23.004초)했다. `work/showcase-report-restore.json`에서 테스트 전 DB·설정 바이트 일치를 확인했다. 큰 글씨 파일 `large-original.png`는 복원 데이터로 별도 캡처했고 시스템 글자 크기를 원래 값으로 되돌렸다.
