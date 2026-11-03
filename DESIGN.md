---
name: Loop YBH
description: 승인 A안의 차가운 밝은 면과 영역별 강조를 사용하는 네이티브 Android 루틴 도구
colors:
  primary: "#4266E8"
  background: "#F7F9FD"
  surface: "#FFFFFF"
  text: "#192538"
  muted: "#637086"
  outline: "#E3E8F0"
  field-outline: "#CDD6E3"
  completed: "#EDF2FF"
  history-outline: "#75839B"
  exercise: "#AC461F"
  exercise-label: "#A64720"
  exercise-surface: "#FFF1E9"
  life: "#087C69"
  life-surface: "#EAF7F4"
  project: "#6650BF"
  project-surface: "#F0EDFF"
  error: "#9C3E2C"
  error-surface: "#FFF0EC"
  dark-primary: "#A7B9FF"
  dark-on-primary: "#15265D"
  dark-background: "#141C29"
  dark-surface: "#202B3C"
  dark-text: "#EDF2FA"
  dark-muted: "#B4C0D1"
  dark-outline: "#38485D"
  dark-completed: "#2B3B5A"
  dark-history-outline: "#94A4BF"
  black-background: "#000000"
  dark-exercise: "#FFB38D"
  dark-on-exercise: "#3A1C0C"
  dark-exercise-surface: "#352B2B"
  dark-life: "#78DCC8"
  dark-on-life: "#103B32"
  dark-life-surface: "#203E3D"
  dark-project: "#C3B5FF"
  dark-on-project: "#2A1D50"
  dark-project-surface: "#352F4B"
  dark-error: "#FFB7A8"
  dark-error-surface: "#492A29"
typography:
  wordmark:
    fontFamily: Noto Sans KR
    fontSize: 25sp
    fontWeight: 800
  headline:
    fontFamily: Noto Sans KR
    fontSize: 25sp
    fontWeight: 730
    letterSpacing: -0.028em
    lineHeight: 1.3
  section:
    fontFamily: Noto Sans KR
    fontSize: 19sp
    fontWeight: 700
  toolbar:
    fontFamily: Noto Sans KR
    fontSize: 18sp
    fontWeight: 650
  popup-title:
    fontFamily: Noto Sans KR
    fontSize: 22sp
    fontWeight: 670
    letterSpacing: -0.022727em
    lineHeight: 1.4
  title:
    fontFamily: Noto Sans KR
    fontSize: 16sp
    fontWeight: 700
    lineHeight: 1.55
  body:
    fontFamily: Noto Sans KR
    fontSize: 15sp
    fontWeight: 400
    lineHeight: 1.85
  action:
    fontFamily: Noto Sans KR
    fontSize: 15sp
    fontWeight: 600
  label:
    fontFamily: Noto Sans KR
    fontSize: 13sp
    fontWeight: 400
  caption:
    fontFamily: Noto Sans KR
    fontSize: 12sp
    fontWeight: 400
    lineHeight: 1.6
  metric:
    fontFamily: Noto Sans KR
    fontSize: 36sp
    fontWeight: 720
rounded:
  surface: 16dp
  button: 12dp
  field: 10dp
  sheet-top: 24dp
  record-mark: 4dp
spacing:
  small: 4dp
  rhythm: 8dp
  action-gap: 10dp
  field-horizontal: 14dp
  section: 16dp
  form-group: 18dp
  gutter: 24dp
components:
  button-primary:
    backgroundColor: "{colors.primary}"
    textColor: "{colors.surface}"
    rounded: "{rounded.button}"
    height: "50dp"
    padding: "0dp 12dp"
  button-secondary:
    backgroundColor: "{colors.completed}"
    textColor: "{colors.primary}"
    rounded: "{rounded.button}"
    height: "50dp"
    padding: "0dp 12dp"
  button-project:
    backgroundColor: "{colors.project}"
    textColor: "{colors.surface}"
    rounded: "{rounded.button}"
    height: "50dp"
  field:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text}"
    rounded: "{rounded.field}"
    padding: "12dp 14dp"
    height: "52dp"
  area-card:
    rounded: "{rounded.surface}"
  nav:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.muted}"
    padding: "8dp 0dp"
  filter-selected:
    textColor: "{colors.primary}"
    height: "48dp"
  popup:
    backgroundColor: "{colors.surface}"
    textColor: "{colors.text}"
    rounded: "{rounded.sheet-top}"
    padding: "0dp 24dp"
---
# Design System: Loop YBH

## Overview

**Creative North Star: "작은 실천의 체크리스트"**

친근한 한국어와 작은 누적 기록을 밝고 차가운 배경 위에 정돈한다. 공통 파랑과 운동·생활/식사·프로젝트의 영역 강조, 넉넉한 기준선, 읽기 쉬운 본문으로 빠른 체크와 상세 기록을 연결한다. 래스터 입체 아이콘과 풍경은 분위기를 만들고 문구·수치·버튼·차트는 네이티브 뷰로 유지한다.

사용자가 승인한 A안은 홈뿐 아니라 기록·루틴 편집·상세 통계·설정·정보·PC 연결·식사·자동화와 앱 소유 팝업/선택/입력 상태까지 적용하는 현재 시각 기준이다. 이전 Sage Calm / Dark Mint와 일부 Showcase 화면만 바꾸던 경계는 대체되었다. Android 소유 권한·카메라·파일 선택기·시스템 설정·키보드는 실제 OS가 표시한다.

**Key Characteristics:**

- 빠른 체크와 상세 기록 진입을 구분하는 한 열 구성.
- 색·기호·문구·접근성 상태를 함께 사용하는 실제 기록 표현.
- 전체 앱에 이어지는 영역 강조와 24dp 기준선.

이 문서는 2026-11-03 현재 구현을 추출한 시각 시스템이다. 토큰은 위 frontmatter가 기준이며 dp는 Android 배치, sp는 글자 크기다. `components`의 높이는 기본/최소 높이를 요약하며 큰 글꼴의 고정 상한이 아니다. 근거는 `activities/common/views/LoopA.kt`, `LoopAPopup.kt`, `activities/today/TodayActivity.kt` 및 `res/values/loop_a*.xml`, `showcase.xml`, `drawable/bg_loop_a_field.xml`이다. 방향은 `outputs/design-review-A-full-20261102/BRIEF.md`, 구현 순서·범위는 `docs/LOOP_A_IMPLEMENTATION_PLAN.md`, 실제 의미 보완은 `docs/design-a-implementation/NATIVE_PRESENTATION_NOTES.md`를 따른다.

이 문서는 구현·검증 완료표를 대체하지 않는다. 최신 G1/G2의 해결 판정은 `work/a-implementation/replay-gap-fixes-verdict.md`의 해당 수정 범위에 한정된다. API28 비교 환경은 390×844dp/780×1688px, density320이며 라이트·다크·글꼴 1.3 검사는 각 증빙의 범위로 읽는다. 최신 Android·실기기·TalkBack·성능 검증을 추가 수행했다는 뜻이 아니다.

## Colors

차가운 종이색 바탕과 선명한 파랑을 공통축으로 쓰며, 영역별 따뜻함과 녹색·보라색을 기능 맥락에 연결한다.

### Primary

`primary`는 날짜·공통 주요 동작·탐색의 파랑이다. `dark-primary`와 `dark-on-primary`를 한 쌍으로 사용한다. 밝음의 on-primary는 `surface`다. Android `colorPrimary`는 창 배경 역할에도 쓰이므로 실제 행동 강조는 `routinePrimary`를 읽는다.

### Secondary

`exercise`는 운동 상세/행동의 진한 주황, `life`는 생활과 식사, `project`는 프로젝트 작업·집중 시간·폼의 강조다. 각 영역의 `*-surface`와 `dark-on-*` 역할을 함께 사용한다. 홈 분류의 운동 글자에는 기존 `exercise-label` 역할이 따로 있다. 사용자가 지정한 루틴 색상/전체 색상 선택 팔레트는 영역 브랜드색으로 덮어쓰지 않는다.

### Neutral

`background`, `surface`, `text`, `muted`, `outline`, `completed`가 기본 바탕·내용·선택 면을 나눈다. 작은 기록의 윤곽은 `history-outline`이다. `field-outline`은 평상시 필드의 선이며 일반 구분선과 구별한다. 오류는 `error`와 오류 설명, 오류 면을 함께 쓴다. 다크는 `dark-*` 역할을 사용한다. 검정 배경 옵션은 `black-background`로 화면 바탕만 실제 검정으로 바꾸며 다크의 표면·글자·영역 역할은 유지한다.

**The Context Accent Rule.** 팝업과 폼은 진입 영역의 primary/on-primary를 따른다. 프로젝트 입력·선택·오류 화면을 공통 파랑으로 되돌리지 않는다.

## Typography

**Display / Body Font:** 번들 Noto Sans KR. `loop_a_regular`, `loop_a_semibold`, `loop_a_bold`는 각각 400·600·700이다. 홈 Loop는 `loop_a_wordmark`의 800 굵기와 `paint.textSkewX = -0.20f`를 사용한다. 시스템 폴백은 리소스 로딩 실패 시에만 사용하며, private-use 문자를 쓰는 기존 아이콘 폰트는 보존한다.

한국어의 또렷한 획과 부담 없는 밀도를 유지한다. 공통 TextView는 font padding 없이 배치한다. 승인된 홈730/-0.028em·시트670/-0.022727em·툴바650·지표720 역할은 번들 전체 한국어 가변 폰트와 역할 태그로 유지하며, 나머지 본문의 자간은0이다. 제목의 무게와 본문의 여유 있는 행간으로 위계를 만들며 단위는 큰 숫자와 구별한다.

- **Headline / section:** 홈 인사와 주요 섹션. 개별 크기는 frontmatter의 역할을 따른다.
- **Toolbar / popup title:** 중앙 화면 제목과 왼쪽 정렬 팝업 제목을 구별한다. 팝업 제목은 최소 48dp 읽기 영역을 갖는다.
- **Title / body:** 운동명과 일반 본문. 긴 설명은 1.85–1.9 행간, 운동명·수행 방법은 1.55, 처방 설명은 1.7을 사용한다. 모든 본문에 하나의 행간을 강제하지 않는다.
- **Label / caption:** 폼 라벨은 19sp 줄높이와 필드 앞 8dp 간격. 오류 설명은 caption 역할과 1.6 행간, 필드 뒤4dp 간격이며 오류의 높이·여백·테두리는180ms로 함께 전환한다.
- **Metric:** 값은 큰 역할, 단위는 16sp 상당의 별도 span으로 줄인다. 미연결/미기록 문구는 숫자처럼 확대하지 않는다.

**The Full Prose Rule.** 긴 안내·정보·운동 원문은 한 번 이어지는 본문으로 유지한다. 시안의 가시 영역에 맞추려고 내용을 생략하거나 스크롤마다 다시 시작하지 않는다.

## Layout

공통 본문·제목·폼·팝업 행동은 좌우 gutter에 맞춘다. 기본 리듬은 8dp이며 실제 구현의 4·10·14·16·18dp 보조 간격을 사용한다. 상단 기본 높이는 56dp, 조작 영역은 최소 48dp다. 필드는 내용에 따라 늘어나고 주간 날짜는 최소 터치 너비를 유지하며 가로 스크롤한다. 별도의 웹 breakpoint를 Android에 이식하지 않는다.

홈은 Loop/달력/관리, 인사·날짜·주간 선택, 운동·생활·프로젝트, 풍경, 바로 체크와 분류/루틴 순서다. 스크롤 시 실제 날짜/분류 컨트롤을 고정 맥락으로 재사용한다. PC 상태 행과 오늘·기록·설정 하단 탐색은 본문과 분리한다. 하단 탐색은 최소 66dp, 아이콘은 24dp, 조작은 최소 48dp다. 전체 기록 표는 행/날짜 셀 62dp, 다른 A 문맥의 날짜 셀은 56dp이며 위젯/기존 통계 셀에 표 규격을 일괄 강제하지 않는다.

상세·폼·시트는 제목/본문/하단 행동을 분리하고 본문이 먼저 스크롤·축소될 수 있게 한다. 실제 systemBars/displayCutout/IME inset과 adjustResize를 적용한다. 비교 API28의 상태 바는 24dp, 3버튼 탐색 바는 48dp이며 개념 시안의 30dp 상태 바·24dp 제스처 바와 다르다. 이는 환경 기록이며 다른 OS의 고정 규격이 아니다. 큰 글꼴에서는 내용·행 높이·버튼 배치를 늘리고 실제 IME 위에서 저장/취소에 접근한다.

**The Native Boundary Rule.** 시스템 바·IME·시스템 화면은 실제 OS 영역으로 유지한다. 앱 본문을 압축하거나 가짜 OS 그림을 넣어 시안과의 차이를 감추지 않는다.

## Elevation & Depth

기본 화면·버튼·툴바는 평평하게 두고 바탕/표면/선택 면·구분선으로 위계를 만든다. 과한 그림자·유리 효과·중첩 카드를 추가하지 않는다. 공통 팝업의 창/Decor elevation은 0이며 API28 접근성 좌표와 실제 뷰 좌표가 어긋나지 않게 한다. 하단 시트는 라이트 scrim `#66172135`, 다크 `#99000000`과 밝기별 표면으로 뒤 화면과 분리한다. 웹 box-shadow를 Android 토큰으로 만들지 않는다.

모션은 기존 네이티브 전환과 상태 리플을 유지한다. 시작 심벌은 420ms DecelerateInterpolator로 나타나고 시작 화면은 140ms로 사라진다. 준비 문구는 로딩이 700ms 이상 계속될 때만 표시한다. 시작 로딩은 완료/실패 시 해제하고 최소 대기를 만들지 않으며 시스템 애니메이션 비활성화를 존중한다.

## Shapes

표면은 부드러운 surface 모서리, 행동은 더 작은 button 모서리, 필드는 field 모서리를 쓴다. 시트는 위쪽만 sheet-top 모서리로 처리한다. 작은 원형/사각형 상태는 기록 의미를 위한 형태다. A 기록 표의 16dp 표시는 record-mark 모서리를 사용한다. 날짜 달력은 48dp 이상 바깥 타깃 안에 43dp 선택 면을 그린다. 외형과 조작 면적을 혼동하지 않는다.

## Components

### Buttons

단색의 명확한 행동. 기본 주 버튼은 action 서체와 button 모서리, 최소 50dp 높이이며 대문자 변환·추가 elevation이 없다. 보조는 완료/선택 면과 해당 영역 강조색을 쓴다. 짧은 두 행동은 같은 폭과 action-gap으로 나란히 두며 긴 문구는 실측 폭(최소 78dp)을 확보하고 필요하면 세로로 배치한다. 비활성은 outline/muted 역할로 구분한다. 삭제는 별도 파괴적 강조(라이트 `#B33D32`, 다크 `#FFAAA0`)와 명시적 문구를 쓴다. 웹 sidecar의 hover/focus는 미리보기용이며 Android에 hover 동작을 새로 요구하지 않는다.

### Inputs / Fields

라벨과 입력을 분리한 표면. 기본 최소 높이는 52dp, 메모는 92dp이며 좌우 14dp·상하 12dp 패딩을 둔다. 평상시 1dp field-outline, focus는 2dp의 현재 영역 primary다. 실제 유효성 오류는 1dp error 외곽과 전체 설명을 표시하고 입력을 유지한다. 수정 시 설명을 숨기고 기본 focus selector로 복귀한다. 라벨·힌트·오류를 색만으로 구별하지 않는다. 저장 중/실패/재시도는 실제 상태를 표시한다.

### Cards / Containers and imagery

운동·생활·프로젝트 카드는 공통 정렬과 surface 형태를 공유하고 실제 요약·분모·연결 상태를 표시한다. 영역 래스터 입체 아이콘과 풍경을 재사용한다. 홈 풍경은 `bg_loop_a_landscape.webp`, 96dp 높이의 가로 면이며 다크는 곱셈 필터를 사용한다. 전체 화면 스크린샷으로 인터랙티브 UI를 대체하지 않는다. 식사 사진은 실제 선택본을 유지하며 검토 FIT_CENTER/목록 CENTER_CROP을 구분하고, 빈 상태에만 카메라/접시 일러스트를 사용한다.

### Filters / tabs / navigation

선택 탭은 현재 primary·600 굵기·2dp 밑줄, 나머지는 muted·400이다. 홈 분류는 가로 스크롤과 48dp 이상 조작 면을 유지한다. 오늘은 오늘 날짜·전체 분류·맨 위로, 기록은 선택 날짜의 리포트로, 설정은 기존 관리 경로로 연결한다. 아이콘과 한국어 라벨 및 selected 상태를 함께 제공한다.

### Popup / select

같은 표면과 gutter를 쓰는 하단 창. 손잡이 시각 요소는 접근성에서 제외하고, 상단26dp 영역에서만 직접 끌기를 허용한다. 목록·시계·입력 영역의 제스처는 기존 컨트롤이 소유하며 닫기 버튼과 Back을 계속 제공한다. 내용과 행동을 분리하고 실제 배경 화면·선택값·날짜를 유지한다. 단일 radio와 다중 check를 구별한다. 프로젝트 분류 행은 왼쪽 radio와 정렬된 라벨, 실제 checked 색/상태를 표시한다. 색상은 실제 전체 팔레트의 5열 견본과 선택 HEX를 사용하며 누르면 즉시 반영한다. 루틴 종류·위젯 대상도 기존 선택 즉시 반환을 유지한다. 선택 즉시 적용되는 화면에 임의의 저장 단계를 추가하지 않는다. 기록 상태는 즉시 반영, 해당 기록 팝업의 메모는 닫기/Back 시 반영이라는 기존 계약을 안내한다. 명시적 저장/취소 메모 편집과 구별한다.

### Routine / record marks / chart

루틴 이름·분류·상태·기록 메뉴와 날짜별 실제 기록을 보존한다. 수동 완료는 강조 채움+체크, 자동 반영은 옅은 면+가느다란 체크, 건너뜀은 옅은 면+대시, 미완료는 ×다. A 기록 표의 미기록 대시는 미완료와 구별하고 메모는 별도 점으로 표시한다. 홈 소형 기록과 리포트/달력은 각자의 범례·접근성 설명을 함께 유지하며 하나의 Canvas glyph를 모든 화면에 강제하지 않는다. 실제 0·미기록·미래·예정 없음·수치 목표 달성을 원본 모델대로 구분한다. 차트는 기존 모델·범례·날짜·점수를 유지한 네이티브 Canvas다. 매일 루틴과 주기 목표의 분모를 섞지 않는다.

### Memo / PC / meal / startup

전체 화면 메모는 원래 날짜·기록 상태·탭·펼침·스크롤을 보존한다. IME 위 행동, 저장 중 비활성, 실패 시 입력 유지와 다시 저장을 제공한다. PC는 앱 저장·전송 대기·충돌·실제 적용 범위를 구분하고 수정 시각이 없으면 만들어내지 않는다. 식사 분석은 기존 전송 확인 뒤 요청하며 확인 저장·PC 대기를 구별한다. DB·반복·수치·점수·알림·백업/복원·동기화 정의는 PRODUCT.md와 기존 모델이 기준이다.

연속 루프 심벌은 기존 승인 벡터와 adaptive/monochrome 런처 자산을 유지한다. 시작 화면은 실제 첫 데이터 로딩 동안만 표시하며 단순 복귀·복원에 강제 반복하지 않는다. 시스템 SplashScreen 영역은 OS가 소유한다.

## Do's and Don'ts

### Do:

- **Do** 한국어 이름·설명 전체와 sp 확대를 유지하고 긴 내용은 스크롤한다.
- **Do** 색 외에 기호·문구·checked/selected 접근성 상태를 함께 제공한다.
- **Do** 실제 날짜·원본 값·메모·사진·PC 상태와 기존 저장/닫기 의미를 유지한다.

### Don't:

- **Don't** 미기록·실제 0·건너뜀·자동 반영·미완료·미래를 같은 상태로 그리지 않는다.
- **Don't** 작은 날짜 타깃이나 글자 축소로 고정 시안 크기에 억지로 맞추지 않는다.
- **Don't** 예시 기록·샘플 칼로리·타이머·센서·AI 배지를 디자인 변경으로 추가하지 않는다.
- **Don't** 전체 389개 픽셀 일치·최신 Android·실기기 검증을 이 문서 생성의 성과로 주장하지 않는다.


## Native motion

A안의 정지 그리드와 실제 선택값을 기준으로 Android Views 모션을 적용한다. 눌림은 고정된 조작 영역 안의 기존 그림만80ms/0.985배, 복귀는 SpringAnimation(stiffness900,damping0.9)이다. 상태180ms, 내용220ms, 펼침260ms, 화면 진입320ms/24dp, 전체 화면 퇴장240ms를 사용한다. 진입곡선은(0.16,1,0.3,1), 일반 상태는(0.2,0,0,1)이다. 동일 상태 재바인딩에는 전환을 반복하지 않는다.

펼침은 바뀌는 패널의 실제 높이만 측정하며 종료 후WRAP_CONTENT로 복구한다. 시트 몸체는 실제 높이에서 임계감쇠 스프링(500/1)으로 진입하고, 배경 dim은180ms로 독립 전환한다. 작은 드래그는 현재 위치에서 복귀한다. 보이는 앱 창이 있으면 표준Dialog는 실제 선택·닫기 콜백을 즉시 처리하고, 비대화형 마지막 표시 프레임만 앱 decor에서 본문260ms/딤160ms로 퇴장한다. 뒤에 앱 창이 없는 외부 진입 Activity는 native Window160ms를 유지한다. IME가 보이면 손잡이 드래그를 막는다. API30+에서는 기존 edge-to-edge 입력 루트만 실제 플랫폼 IME 진행 inset을 따른다. API34+ Activity 복귀는 시스템 Predictive Back 소유로 남긴다.

성취 강조는 실제 DB 저장 성공 후, 오늘 같은 영역의 마지막 예정 루틴이 미완료에서 완료로 바뀐 경우에만 기존 그림에140ms 후80ms의 작은 반응과 SpringForce280/0.86 복귀를 적용한다. 최대1.025배·4dp를 유지하고 실제 완료 수치를 지연하거나 거짓으로 되돌리지 않는다. 새 오버레이·보상 문구·가상 진행률은 없다. 하루·영역당 프로세스 내 한 번만 허용하며 조회·필터·과거 기록·실패 저장에는 발동하지 않는다. 햅틱은 OS 설정을 따른다.

시스템 animator 비활성화에서는 공간 이동과 눌림 확대를 생략하고 실제 상태를 즉시 표시한다. 뷰 분리/Activity 중지에서 모션을 정리하고, 재조작은 현재 값에서 대체한다. 저장·선택·네트워크 요청은 애니메이션 완료 시점에 매달지 않는다. 동작 검증과 성능 승인은 별개다. 현재 API28 에뮬레이터의 켬/끔 프레임 계측은 모두 목표 미달이며 최신Android·실기기60/120Hz·실제 햅틱은 아직 승인 근거가 없다. 실제 결과는 docs/design-a-motion/IMPLEMENTATION.md와 별도 네이티브 비교 자료에 기록한다.

이전 검증에는 앱373개 켬/끔 쌍이 있으며, 이번에는 같은 최종 APK의 앱373개 상태를 새로 수집했다. 최신 전체 켬/끔 쌍으로 혼동하지 않는다. 주요33개 좌표는 OS 보정 목표1px 이내이며 전체 픽셀100% 인증은 아니다. 글자2배 배너 잘림이라는 이전 판정은 팝업이 가린 부분을 오판한 것으로 철회했으며, 회전 요청 후 실제 화면은 세로로 남아 가로 검증으로 인정하지 않았다. 정확한 자료·제약은 docs/design-a-motion/IMPLEMENTATION.md와 outputs/design-a-motion-native-20261103/layout-review.json에 기록한다.
