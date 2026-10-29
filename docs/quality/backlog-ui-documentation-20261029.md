# 승인 후속 시안 최종 문서화 · 2026-10-29

승인된 `design/backlog-ui-v1` 10개 시안에 대한 설정·PC 연결·자동화·루틴 선택·식사 상태 구현을 현재 코드와 마지막 검토에 맞춰 문서화했다. `DESIGN.md`의 기존 토큰·컴포넌트·날짜별 기록은 보존하고 후속 구현 내용을 Components 안에 병합했다. `.impeccable/design.json`은 오래된 별도 설정/PC 경계와 Overview를 바로잡고 네이티브 동작·증거·정적 미리보기를 추가했다. `PRODUCT.md`는 이미 승인 범위와 보존 계약이 정확해 수정하지 않았다. UI/소스 코드, 리뷰 상태 원본과 이전 332개 수정 기록은 변경하지 않았다.

## 구현 기준

Android Views / Material Components와 기존 Showcase를 유지한다. 공통 배경 `#F7F9FD`, 네이비 `#17264A`, 파랑 `#4266E8`, 식사 민트 `#087C69` / `#F2FBF9`는 기존 frontmatter 역할을 사용한다. 새 팔레트나 DB 스키마를 만들지 않았다.

- 공통 소개: 실제 그려진 에셋 영역을 matrix로 맞추고 설명은 전체 폭으로 제목/그림 아래에 둔다. 한국어 단어 ReplacementSpan은 원문 문자열·font metrics·sp를 보존한다.
- 설정: 실제 Preference를 둥근 그룹·구분선·의미별 아이콘·방향 표시로 구성한다. 경로마다 새 트리를 연결하고 키·다이얼로그·권한·RESULT_* 계약을 보존한다. 시안의 새 알림 기능이나 넓은 CSV 범위를 기능으로 추가하지 않는다.
- 자동화: 실제 대상 ID, 보관 제외, 기존 완료/미완료/전환/증가/감소 동작과 회전 초안을 유지한다. 실행 요약은 내용 스크롤 밖에서 단일 저장 바로 위에 고정한다.
- 루틴 선택: 허용 종류의 활성 루틴만 검색/필터한다. 임시 선택 ID는 명시적 확인 때만 저장하고 취소는 원 설정을 유지한다. 전체 대상 없음과 검색 결과 없음을 구별한다. 분류는 실제 데이터에서 읽는다.
- PC: 파일 설정과 실제 연결 성공을 구별하며 실제 주소·실패·진단·재시도·해제를 제공한다. 로컬 연결 거부는 실제 실패 검증이고 원격 성공의 증거가 아니다.
- 식사: 실제 저장 사진과 전송 동의를 유지한다. 분석과 다른 busy 작업을 구별하고 busy 중 직접 입력을 비활성으로 둔다. no-food는 완료된 빈 분석 결과에만 해당하며 직접 편집/새 사진 사용 시 해제한다. 테스트가 주입한 표시 상태는 서비스 결과로 취급하지 않는다.
- 분석 링: 1400ms 선형 불확정 회전, 105도 둥근 호, 6dp 획과 별도 민트 그릇을 사용한다. 실제 음식 사진을 링 중앙에 복제하거나 가짜 백분율을 만들지 않는다. 코드에서 시스템 animator 비활성 시 시작을 생략한다. 정적 PNG는 모션 검증이 아니다.

확인한 구현 원본은 `BacklogUi`, `SettingsFragment`, `BacklogHeaderPreference`, `SettingsGroupDecoration`, `PcConnectionActivity`, `EditSettingRootView`, `RoutineSelectionView`, `HabitPickerDialog`, `MealActivity`, `MealAnalysisRing`이다. `src/main/res/drawable-nodpi/ill_backlog_*.webp`의 실제 파일 수는 9개다. 합성 음식 사진은 `src/androidTest` 전용이며 기본 제품 데이터가 아니다. 최신 packet은 디자인 래스터 29개 provenance 점검과 누락 0개를 보고한다. 이전 검토의 16/27개 수치는 당시 스냅샷으로 보존한다.

## 검토와 검증의 실제 범위

1. [최초 전체 검토](backlog-ui-initial-review-20261029.md): `rebuild`.
2. [재구성 후 전체 검토](backlog-ui-rebuild-review-20261029.md): `fix`, 남은 중요한 수정 4개 제시.
3. [최종 제한 검토](backlog-ui-review-20261029.md): 4개 모두 `resolved`, `ship`. 그림의 보이는 크기/한국어 줄바꿈, 링/그릇, 의미별 데이터 아이콘, 자동화 요약만 점수화했다. 25개 정식 캡처를 다시 열었어도 이 판정은 새 전체 화면 승인이나 픽셀 일치율 측정이 아니다.

증거는 [packet](../../.impeccable/review/backlog-ui-v1/packet.json)의 25개 정식 native PNG/XML과 추가 위치별 캡처다. `hero-repro.png`는 887×1774 비교용 확대/여백 파생 이미지이고, 원본 장치 캡처는 1080×1920이다.

보고된 최신 고유 native 테스트는 11개 통과다. `backlog-ui-fix1b-native.log`의 10개와 비동기 좌표 클릭을 Espresso 다이얼로그 버튼 클릭으로 교체한 뒤의 `backlog-ui-fix1-meal-native.log` 1개를 사용한다. 같은 식사 테스트의 이전 결과를 중복 합산하지 않는다. Android 9/core 283개 unit 테스트 통과가 보고됐다. 이 문서화 작업에서는 테스트를 재실행하지 않았다.

장치는 공유 기기와 분리한 Android 9/API28 `emulator-5558`, 1080×1920, density420 휴대폰이다. 대표 dark/font130/IME 상태를 포함한다. 태블릿·실기기·TalkBack·OS 카메라/공유·유료 실시간 분석·원격 PC 동기화 성공은 검증 범위가 아니다. 분석 진행/빈 결과와 음식 사진은 주입된 테스트 상태이며 실제 직접 입력 복구·전송 취소와 로컬 HTTPS 연결 거부 증거와 구별한다.

리뷰 상태 24개 계획 중 22개 완료, 2개 부분 완료다. 134/135 보고·DB 복구는 진입 화면/결과 반환 계약만 확인했으며 실제 실행 결과를 재검증하지 않았다. 이전 완료 상태와 OS/외부 UI 및 이전 332개 기록은 재판정하지 않는다. 측정한 90% 픽셀 일치율을 주장하지 않는다.

## 문서 검증

PyYAML로 DESIGN frontmatter를 파싱하고 sidecar JSON을 파싱했다. 최상위 8개 canonical 섹션 순서, 기존 토큰/컴포넌트/검증 이력 보존과 sidecar Overview 일치를 확인했다. `git diff --check`를 통과했다. 변경은 커밋하지 않았다.
