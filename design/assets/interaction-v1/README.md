# Loop 인터랙션 에셋 v1

수치 입력·메모 저장 실패·동기화 충돌 시안에서 필요한 리소스다. 에셋 생성 단계에서는 앱 코드·기존 에셋을 수정하지 않았다. **2026-10-28 후속 구현에서 Android 리소스 22개를 앱에 연결했다.** 적용 범위와 검증은 저장소 `DESIGN.md`의 인터랙션 시안 반영 절 및 [구현 검증](../../../docs/INTERACTION_UI_RESULT.md)를 따른다.

[전체 미리보기](preview.png) · [색상/치수](tokens.json) · [파일 명세](manifest.json)

## 구성

- 새 오류/정보 아이콘 각 1종, 기존 AOSP 닫기/체크 경로 재사용 각 1종. 24dp glyph.
- 오류/정보 배지 각 1종. 48dp 원형 배경 안에 24dp glyph.
- SVG 밝음/어두움 12개, 투명 PNG 60개(mdpi~xxxhdpi). PNG는 벡터 도형의 결정적 내보내기다.
- Android 벡터·배지·입력·버튼·시트·오류/정보 영역·버전 선택 배경, 색 상태 목록, 테마와 치수.

## 화면별 연결

| 화면 | 리소스 |
|---|---|
| 수치 입력 | bg_li_sheet, bg_li_input, bg_li_input_error, bg_li_button_primary/secondary, ic_li_close |
| 메모 실패 | bg_li_memo, bg_li_error_panel, badge_li_error, bg_li_button_primary/secondary |
| 충돌 비교 | bg_li_sheet, bg_li_version_option, badge_li_info, bg_li_button_primary, li_radio_tint |

## 적용 계약

1. `android/res`는 원본 통합용 묶음이다. 같은 파일을 앱 res에 복사했고 `InteractionUi`·`SyncConflictSheet`·`TodayActivity`에서 사용한다. 파일명에 li_ 접두사를 사용했다.
2. 대상 화면의 전용 Context/Theme에 `LoopInteractionLight` 또는 `LoopInteractionDark` 테마 항목을 먼저 적용한다. 기존 앱은 사용자 지정 테마를 사용하므로 values-night에 의존하지 않는다. 화면 전체에 전역 적용하지 않는다.
3. 공통 파랑은 기존 Showcase 토큰 #4266E8을 따른다. 프로젝트/운동/생활/PC 화면의 기존 영역별 primary 계약은 유지하며, 통합 시 `loopInteractionPrimary`와 `loopInteractionOnPrimary`를 해당 화면의 실제 색 역할로 함께 설정한다.
4. Android 벡터를 우선 사용한다. SVG와 PNG는 디자인 도구·미리보기용 대안이며 세 형식을 앱에 중복 탑재할 필요가 없다. SVG에는 구체적인 light/dark 색이 들어 있고 Android XML은 테마 역할을 사용한다.
5. 아이콘은 24dp로 그려도 클릭 영역은 최소 48dp다. 배지는 정보 전달용이면 클릭 대상으로 만들지 않는다. 의미는 문구와 함께 전달한다.
6. 버튼은 minHeight 52dp, 입력은 minHeight 56dp(최소 터치 48dp), 본문은 sp로 표시하고 글꼴 확대 시 높이를 늘린다. 배경 drawable 자체가 터치 크기나 여백을 강제하지 않으므로 layout에서 지정한다.
7. 문구·날짜·수치·단위·메모·선택 상태는 이미지에 포함하지 않는다. 키보드는 Android IME, 버전 선택은 네이티브 RadioButton과 buttonTint를 사용한다. 옵션 선택 시 선택 컨테이너의 isSelected/isChecked도 같은 데이터에서 갱신한다.
8. bg_li_input_error는 명시 오류 배경이다. 별도 오류 문구를 입력 아래 지속 표시한다. 포커스 선택자가 오류를 덮지 않도록 오류 상태 해제 때만 일반 bg_li_input으로 복귀시킨다.
9. bg_li_version_option은 checked/selected/default/disabled를 제공한다. 실제 선택 전 적용 버튼을 활성화하지 않는다. 시안의 선택 표시는 사용자가 한 항목을 선택한 뒤의 예시이며 자동 추천이 아니다.
10. 시트 핸들은 32×4dp 장식이다. Android 표준 시트 컴포넌트가 이미 핸들을 제공하면 추가하지 않는다. 최종 IME 인셋·Back·포커스·TalkBack·리플과 확대 글꼴은 화면 통합 후 확인해야 한다.

큰 사진/배너/새 3D 그림은 세 시안에 새로 필요하지 않다. 프로젝트 배경의 기존 `bg_showcase_project.webp`와 승인된 아이콘을 그대로 재사용한다. 새 글자 수 제한이나 기능은 추가하지 않는다.

## 검증

PNG/SVG/XML 무결성·투명도·밀도별 크기·색상 대비와 Android AAPT2 리소스 compile/link를 확인한다. 에셋 생성 단계의 검사와 앱 통합 검증은 구분하며, 현재 검증 범위는 [구현 검증](../../../docs/INTERACTION_UI_RESULT.md)에 기록한다.
