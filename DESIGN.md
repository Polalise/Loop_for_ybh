---
name: Loop YBH
description: 친근한 한국어로 빠르게 체크하고 작은 기록을 쌓는 네이티브 Android 루틴 도구
colors:
  sage-primary: "#4F7A60"
  sage-background: "#F7F9F4"
  sage-surface: "#FFFFFF"
  sage-text: "#263C2F"
  sage-muted: "#59685E"
  sage-on-primary: "#FFFFFF"
  sage-completed: "#EAF1E9"
  sage-outline: "#BCC9BE"
  sage-history-outline: "#778779"
  sage-exercise: "#596E8A"
  sage-food: "#826337"
  sage-life: "#766485"
  mint-primary: "#8ABCA4"
  mint-background: "#131518"
  mint-surface: "#1D2324"
  mint-text: "#E9EDF2"
  mint-muted: "#B1BCB6"
  mint-on-primary: "#152B20"
  mint-completed: "#293E33"
  mint-outline: "#586B60"
  mint-history-outline: "#8A9F91"
  mint-exercise: "#AEC2DE"
  mint-food: "#E6B778"
  mint-life: "#CFBADC"
typography:
  headline:
    fontFamily: Android system sans-serif
    fontSize: 26sp
    fontWeight: 700
  title:
    fontFamily: Android system sans-serif
    fontSize: 16sp
    fontWeight: 700
  body:
    fontFamily: Android system sans-serif
    fontSize: 14sp
  label:
    fontFamily: Android system sans-serif
    fontSize: 12sp
rounded:
  surface: 12dp
  check: 8dp
  history: 2dp
spacing:
  small: 4dp
  control-horizontal: 12dp
  content-horizontal: 16dp
  header-horizontal: 20dp
  sheet: 24dp
components:
  button-primary-light:
    backgroundColor: "{colors.sage-primary}"
    textColor: "{colors.sage-on-primary}"
    rounded: "{rounded.surface}"
    padding: 8dp 12dp
  button-primary-dark:
    backgroundColor: "{colors.mint-primary}"
    textColor: "{colors.mint-on-primary}"
    rounded: "{rounded.surface}"
    padding: 8dp 12dp
  routine-row-light:
    backgroundColor: "{colors.sage-surface}"
    textColor: "{colors.sage-text}"
    rounded: "{rounded.surface}"
    padding: 10dp 4dp
  routine-completed-light:
    backgroundColor: "{colors.sage-completed}"
    textColor: "{colors.sage-text}"
    rounded: "{rounded.surface}"
    padding: 10dp 4dp
---

# Design System: Loop YBH

## Overview

**Creative North Star: "작은 실천의 체크리스트"**

Things의 간결한 체크리스트 위계, HabitKit의 작은 누적 기록, 친근한 한국어를 네이티브 Android Views로 구현한다. 밝은 Sage Calm과 어두운 Dark Mint를 사용하며 브랜드 자산을 복제하지 않는다. 승인된 이미지 시안 대신 사용자가 지정한 네이티브 레이아웃 계약과 실제 코드가 이번 구현의 기준이다. 래스터 이미지 자산은 사용하지 않는다.

**Key Characteristics:**
- 빠른 체크와 상세 기록 진입을 분리한 한 열 목록.
- 색과 함께 체크·기호·문구로 전달하는 기록 상태.
- 장식보다 읽기 쉬운 이름, 상태, 짧은 누적 기록.

현재 문서는 `TodayActivity.kt`, `RoutineViews.kt`, `PcConnectionActivity.kt`와 `res/values/attrs.xml`, `styles.xml`의 구현 범위를 기록한다. 기존 상세 월간 차트의 시각 체계를 새 홈 체계로 바꿨다는 뜻은 아니다.

## Colors

### Primary

세이지와 민트는 선택한 날짜·분류, 주요 동작, 완료 체크에 사용한다. 전경은 각 테마의 on-primary 역할을 사용한다. 코드에서는 `routinePrimary`와 `routineOnPrimary`로 대응한다.

### Secondary

운동의 차분한 청색, 식단의 황갈색, 생활의 보라색은 분류·상태 보조 문구에 사용한다. 분류 이름도 함께 표시한다.

### Neutral

배경은 화면 전체, surface는 행·하단 탐색, completed는 완료된 행의 부드러운 면에 대응한다. text는 제목, muted는 날짜·보조 설명, outline은 버튼 리플에 사용한다. 작은 기록의 외곽선은 별도 `routineHistoryOutline`을 사용한다.

**The History Contrast Rule.** 작은 기록에 일반 outline을 재사용하지 않는다. 전용 history-outline은 두 테마에서 기록 외곽선과 행 배경 사이 최소 3:1 대비를 확보하도록 분리했다.

## Typography

Android 시스템 산세리프와 시스템 한국어 폴백을 따른다. 크기는 sp이며 화면 너비에 맞추려고 글자를 줄이지 않는다. 홈 제목은 headline, 루틴 이름은 title, 요약·버튼은 body, 날짜·분류·기록 안내는 label 역할이다. 이름은 여러 줄로 늘어날 수 있다. 상세 시트 제목은 굵은 20sp, 설명은 15sp를 사용한다. PC 연결 제목은 26sp 기본 굵기이며 안내는 16sp다.

## Layout

상단은 제목·날짜·달력·관리 메뉴, 일일 요약·PC 상태, 가로 날짜 선택, 가로 분류 필터 순서다. 가운데 목록만 세로로 스크롤하고 아래에는 오늘·기록·설정 탐색을 둔다. 시스템 바와 화면 잘림 영역의 inset을 반영한다.

본문 좌우 여백은 content-horizontal, 헤더 왼쪽은 header-horizontal, 상세 시트는 sheet를 따른다. 행 사이는 6dp다. 체크는 48×56dp, 메뉴는 48×48dp이며 날짜 선택은 최소 너비 48dp를 유지하고 가로 스크롤한다. 좁은 화면에서도 7개 날짜를 억지로 축소하지 않는다. PC 연결 화면은 세로 스크롤과 최소 56dp 버튼을 사용한다.

## Elevation & Depth

홈은 명시적 그림자 없이 배경·행·완료 면의 톤 차이로 위계를 만든다. 상세는 Material BottomSheetDialog, 날짜·선택·확인은 Android/Material 대화상자를 따른다. 상세 시트는 가용 높이의 94%로 확장하고 제목·날짜·상태·닫기를 상단에, 기록 동작을 하단에 유지한다. 가운데 NestedScrollView만 스크롤한다. 체크 후 행 배경만 160ms로 전환하며 시스템 animator가 꺼져 있으면 즉시 바뀐다.

## Shapes

행과 홈 버튼은 surface 모서리, 체크 외곽은 check 모서리, 기록 칸은 history 모서리를 따른다. 체크와 달력·더보기 및 작은 기록은 Canvas 선으로 그린다. 홈 버튼은 별도 외곽선 없이 색과 리플로 동작을 표현한다.

## Components

### Loop launcher and startup · 2026-10-26

사용자가 선택한 `outputs/logo-concepts-20261026/01-continuous-loop.png`의 연속 루프를 `design/assets/logo-v1/loop-symbol.svg`로 정리했다. 런처·시스템 스플래시·앱 시작 화면은 같은 벡터 실루엣을 사용한다. 런처는 파란 명암 배경 위 흰 심벌이며 adaptive icon의 안전 영역과 단색 레이어를 제공한다. 외곽 마스크는 런처가 결정한다.

시작 화면 전용 색은 `res/values/loop_brand.xml`의 파랑(`#5275FF`), 차가운 흰 배경(`#F8FAFF`), 네이비 제목(`#14254A`), 보조 글자(`#60708A`)다. `LoopStartupView.kt`는 가운데 심벌(144×86dp), 둥근 시스템 서체의 굵은 Loop(34sp), “좋은 루틴이 좋은 하루를 만듭니다.”(14sp)를 네이티브 뷰로 표시한다. 글자 확대·스크롤·시스템 바와 화면 잘림 inset을 반영한다.

Android 12 이상은 시스템 SplashScreen 속성, 이전 버전은 starting window를 사용한다. 앱 내부 화면은 새 Activity의 첫 데이터 로딩 동안만 표시하고 성공·실패 모두 해제한다. 복원·단순 복귀에 반복하거나 최소 대기 시간을 강제하지 않는다. 준비 문구(13sp)는 700ms 이후에만 표시하며 알림 권한 요청은 시작 화면이 닫힌 뒤로 미룬다. 심벌은 420ms로 은은하게 나타나고 화면은 140ms로 사라진다. 시스템 애니메이션이 꺼지면 즉시 전환하며 선을 따라 그리는 효과는 사용하지 않는다.

검증 범위는 API 28 에뮬레이터의 컴포넌트·기능 확인이다. 컴포넌트 스크린샷은 실제 cold start의 표시 시간 검증이 아니며 API 31 이상 시스템 스플래시는 런타임 검증 전이다.

### Buttons

홈 MaterialButton은 최소 48dp 높이, 대문자 변환 없음, body 크기다. 선택·주요 동작은 primary/on-primary, 일반 동작은 background/text 조합이다. 날짜와 분류는 선택 상태와 한국어 접근성 설명을 제공한다. 체크는 CheckBox 의미와 checked 상태, 수치 입력·달력·더보기는 Button 의미를 제공한다.

### Routine rows

왼쪽 체크, 가운데 이름·분류·상태, 오른쪽 기록 메뉴를 둔다. 이름 영역은 상세 시트를 연다. 체크는 완료와 미기록 사이 전환하며 수치형은 기존 입력 화면을 연다. 길게 누르기와 더보기에서 미완료·건너뜀·분류 등을 선택한다. 미래 날짜의 기록 동작은 비활성화한다. 저장 중·저장 실패는 문구로 표시하고 실패 시 재시도 동작을 제공한다.

수치형 건너뜀은 원본 값·메모와 코어 목표 계산을 유지하되, 홈 완료 집계·체크 채움에서 제외하고 −로 표시해 부분 입력·목표 달성과 구별한다.

### Routine detail

운동 설명에 순서·세트·횟수가 있으면 운동 목록을 먼저 표시한다. 수행 방법이 있는 운동은 행 전체를 눌러 펼치고 접는다. 주간 계획·공통 운동 지침·휴식·점검표·메모 작성 예시는 별도 접기 영역으로 제공하며 기존 원문과 DB는 변경하지 않는다. 표·인용·점검표의 원문 표식을 읽기 쉬운 텍스트로 표시한다. 자유 형식 설명은 원래 순서로 제공하고, 빈 설명에는 불필요한 안내 영역을 추가하지 않는다.

상단 더보기는 루틴 분류·설정, 하단은 선택한 날짜의 기록에 사용한다. 완료 기록·취소 버튼과 상태 더보기를 한 줄에 두며 수치형은 기존 입력 화면으로 연결한다. 미래 날짜에는 기록 버튼 대신 안내를 표시한다. 고정된 안내 / 기록·메모 전환으로 최근 7일과 선택 날짜의 메모에 바로 접근한다. 두 영역의 스크롤 위치는 각각 유지한다.

설정된 운동 요일과 보충 기록 가능 여부를 안내 첫 줄에 표시하고 반복된 루틴 이름은 생략한다. 수행 방법은 문장별로 분리한다. 설명의 `[x]`와 `[ ]`는 각각 완료·미완료 문구로 표시해 의미를 보존한다. 메모 예시에는 선택 날짜의 메모 작성 바로가기를 제공한다. 메모는 명시적 저장/취소를 사용하는 편집 창에서 작성하며, 저장 시 해당 날짜의 기존 기록 값을 유지한다. 상태와 메모를 함께 대기열에 보관해 연속 변경과 저장 재시도에도 메모가 누락되지 않도록 한다.

메모 편집은 상세 시트를 유지한 채 그 위에서 진행한다. 저장과 취소 뒤 원래 탭·펼침·스크롤을 유지하고, 실제 저장 성공 시 표시된 메모를 갱신하고 하단 동작 위에 저장 확인을 표시한다. 저장 중에는 편집·중복 저장·취소를 잠시 막으며, 실패 시 입력을 유지하고 편집 창 안에서 재시도를 안내한다. 하단 보조 동작에는 점 아이콘 대신 `상태` 문구를 표시한다. 최근 7일의 각 칸에는 날짜와 요일을 붙이고 접근성 설명에도 날짜와 상태를 함께 제공한다. 운동별 휴식 안내는 설명의 휴식 표에 명시된 값만 재사용하며, 일치하는 기준이 없으면 새 값을 만들지 않는다.

### Tiny history

보관되지 않은 전체 루틴이 8개 이하일 때만 홈 행에 최근 7일 기록을 표시한다. 필터 후 보이는 개수 기준이 아니다. 선택일을 오른쪽 끝으로 오래된 날짜부터 배열한다. 상세 시트에서는 개수와 관계없이 기록·범례를 제공하고 기존 전체 기록·월간 히트맵으로 연결한다.

완료는 채움과 체크, 미완료는 ×, 건너뜀은 −, 미기록은 빈 외곽, 예정 없음은 점, 미래는 사선이다. 홈의 작은 칸에는 크기상 완료 체크가 생략될 수 있으며 행 상태 문구와 접근성 설명을 함께 제공한다. 미기록을 실패로 변환하지 않는다.

### Summary and navigation

상단 완료 분모는 **매일 루틴만** 센다. N일 주기 루틴은 행에서 `최근 N일 n회 · 목표 m회`로 설명하며 지정 요일 일정으로 해석하지 않는다. 오늘은 현재 날짜, 기록은 기존 목록·상세 기록, 설정은 관리 시트를 연다.

### Empty and PC connection

전체 빈 상태는 “작은 실천부터 시작해요”와 기본 루틴 추가, 분류 빈 상태는 전체 보기를 제공한다. PC 상태는 앱 저장과 PC 전송 대기·충돌을 구분한다. 연결 화면은 파일 열기·동기화·해제와 충돌 선택을 제공한다. 기록 모델, 반복·점수·메모·백업·복원·PC 동기화·알림의 기존 기능을 디자인 목적으로 재정의하지 않는다.

## Do's and Don'ts

### Do:
- **Do** 한국어 이름과 상태를 읽을 공간을 우선하고 sp 확대를 유지한다.
- **Do** 색 외에 기호·문구·접근성 상태를 함께 제공한다.
- **Do** 기존 전체 기록과 월간 차트의 진입 경로를 유지한다.

### Don't:
- **Don't** 날짜 터치 영역을 줄여 한 화면에 맞추지 않는다.
- **Don't** 일일 요약에 N일 주기 목표를 일일 실패처럼 합산하지 않는다.
- **Don't** 검증 범위를 실제 기기·TalkBack·장애 주입 시험까지 확대해 설명하지 않는다.

검증 기록: Android 9/API 28 에뮬레이터, 1080×1920, density 480(360dp), font_scale 1.3, 애니메이션 0에서 `outputs/redesign-compact-{light,dark,empty,long-name}.png`를 확인했다. 기능 15개와 소형 화면 5개 테스트가 통과했다. 리뷰의 SHIP 판정은 이 전화기 범위에 한하며 실제 기기·TalkBack·장애 주입 시험은 수행하지 않았다.
