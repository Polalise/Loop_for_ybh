# Loop UI Showcase · 구현용 이미지 에셋 v1

기준: [00-loop-ui-showcase.png](../../../outputs/visual-concepts-gpt-20261025/00-loop-ui-showcase.png)  
생성일: 2026-10-25  
도구: built-in image_gen  
상태: **고해상도 원본 에셋 제작 완료 / 메인·운동·생활 화면에 8종 Android 통합**

사용자가 00 UI Showcase를 구현 방향으로 선택한 요청에 따라 만든 별도 에셋이다. 에셋 제작 당시에는 앱 코드·DB·기록·런처 아이콘을 변경하지 않았다. 2026-10-26 메인·운동·생활 화면 구현에서 8개 에셋을 최적화한 WebP로 통합했으며, 실제 적용 범위는 `DESIGN.md`와 `docs/REDESIGN_RESULT.md`에 기록한다. 나머지 에셋은 후속 화면용 원본이다.

[전체 에셋 미리보기](preview.html) · [기계 판독 명세](manifest.json) · [생성 프롬프트](PROMPTS.md) · [파일 검사 결과](inspection.json)

## 에셋 목록

| [ic_showcase_exercise](icons/ic_showcase_exercise.png) | 운동 | 투명 PNG · 1254×1254 |
| [ic_showcase_lifestyle](icons/ic_showcase_lifestyle.png) | 생활 관리 | 투명 PNG · 1254×1254 |
| [ic_showcase_project](icons/ic_showcase_project.png) | 프로젝트 | 투명 PNG · 1254×1254 |
| [ic_showcase_steps](icons/ic_showcase_steps.png) | 걷기 | 투명 PNG · 1254×1254 |
| [ic_showcase_weight](icons/ic_showcase_weight.png) | 체중 | 투명 PNG · 1254×1254 |
| [ic_showcase_sleep](icons/ic_showcase_sleep.png) | 수면 | 투명 PNG · 1254×1254 |
| [ic_showcase_goal](icons/ic_showcase_goal.png) | 프로젝트 목표 | 투명 PNG · 1254×1254 |
| [bg_showcase_home](banners/bg_showcase_home.png) | 홈 풍경 배너 | 배너 PNG · 2172×724 |
| [bg_showcase_workout](banners/bg_showcase_workout.png) | 운동 상세 배너 | 배너 PNG · 2172×724 |
| [bg_showcase_project](banners/bg_showcase_project.png) | 프로젝트 목표 배너 | 배너 PNG · 2172×724 |

## 사용 규칙

- 카테고리 아이콘은 40~56dp, 보조 아이콘은 24~32dp에서 시작해 기기에서 확인한다. 이미지 자체에 내부 투명 여백이 있으므로 동일한 ImageView 크기라도 시각 크기는 항목별로 조정할 수 있다.
- 아이콘은 fitCenter로 표시한다. 사각 배경 타일·색상 면·터치 영역은 앱에서 별도로 만든다. 아이콘의 광택·음영이 있으므로 UI에 그림자를 중복해서 얹지 않는다.
- 배너는 3:1 구도를 기준으로 만든 원본이다. 홈 카드가 더 높으면 이미지를 카드 하단 장식으로 놓고 위쪽 본문 영역은 별도 레이아웃으로 만든다. 다른 비율에 무조건 centerCrop하면 오른쪽 피사체와 문구 안전 영역이 잘릴 수 있다.
- 배너 문구는 왼쪽 상단 55% 너비 안에서 Android TextView로 표시한다. 실제 글자 크기 확대·번역·가독성은 화면 구현 때 확인한다.
- 진행률·퍼센트·체크·차트·배지·버튼·탭·하단 탐색은 이미지에 포함하지 않았다. 실제 상태와 상호작용은 네이티브 UI로 구현한다.
- 테마는 아이콘의 배경 타일과 텍스트에서 처리한다. 밝은 배너를 다크 테마에도 그대로 사용할지는 별도 화면 검증 후 결정한다.
- 고해상도 원본을 drawable-nodpi에 그대로 넣는 것은 최종 배포 구성이 아니다. 실제 화면 크기를 정한 뒤 밀도별 PNG/WebP 내보내기·크기 최적화가 필요하다.

## 이번 묶음에서 만들지 않은 것

- 식단의 아침·점심·저녁 사진: 사용자 기록·데이터에 속한다. 동일한 샘플 사진을 실제 식사처럼 노출하지 않는다.
- 운동 세트·영양소·걸음 수·프로젝트·집중 시간 등의 기능과 데이터: 에셋 제작은 기능 구현을 뜻하지 않는다.
- 하단 탐색·닫기·더보기·날짜·체크 등의 조작 아이콘: 기존 벡터/Canvas/Material 자산을 우선한다.
- 앱 로고·런처 아이콘: 이번 범위에서 기존 앱 아이콘을 교체하지 않는다.

## 확인한 범위

- 생성된 10개 원본을 직접 시각 확인했다. 이미지에 글자·진행률·폰 목업이 포함되지 않았다.
- 아이콘 7개는 RGBA이며 alpha 최솟값 0·최댓값 255를 확인했다. 배너 3개는 RGB다.
- 배너 3개는 모두 2172×724, 정확히 3:1이다. 아이콘은 모두 1254×1254다.
- 작은 크기와 밝은/어두운 배경을 비교할 HTML을 제공한다. Android 실제 화면에 넣은 검증·다크 테마 최종 검증은 아직 하지 않았다.
- 한도 조회 결과 모델별 적용 범위가 불명확해 이 작업의 한도 자동 재개 heartbeat는 등록하지 않았다. 실제 한도 오류는 관측하지 않았다.


## 프로젝트 통합 · 2026-10-26
`bg_showcase_project`는 1080×360, `ic_showcase_goal`은 128×128 WebP로 앱에 연결했다. 배너·목표 장식은 원본 에셋을 사용하며 제목·완료 수·집중 시간·버튼은 실제 Android Views다. 다크 테마에서는 배너에 multiply 필터를 적용한다.
