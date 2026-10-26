# 식사 사진 등록 흐름 v1

이번 단계는 디자인 시안이다. 앱 기능을 새로 구현하거나 에뮬레이터에 적용한 결과가 아니다.

1. [사진 등록](01-photo-entry.png)
2. [음식·양 확인](02-review.png)
3. [저장된 식사 기록](03-saved-diary.png)

[흐름·중간 상태·필요 에셋 명세](FLOW_SPEC.md) · [생성 프롬프트](PROMPTS.json) · [파일 명세](manifest.json)

기존 Loop 생활 관리 화면을 참조해 built-in image_gen으로 각각 생성했다. 음식 사진과 중량·470 kcal는 예시이며 실제 사용자 기록이나 실측 값이 아니다. 검토 화면과 기록 화면의 생성 예시 사진에는 구도 차이가 있으나, 실제 구현에서는 같은 사용자 사진을 그대로 유지한다.

다음 단계: 접시·카메라 투명 일러스트 1종을 독립 생성. 이후 기존 MealActivity에 화면 흐름을 적용한다. 음식별 생성 썸네일과 예시 식사 사진은 생산용 데이터나 필수 에셋으로 쓰지 않는다.

에셋 제작 완료: [접시·카메라 원본과 최적화 명세](../assets/meal-photo-v1/README.md). 다음 단계는 기존 MealActivity 화면 구현이다.

2026-10-26 구현 완료: 기존 MealActivity에 민트 테마·빈 상태 에셋·사진 등록/검토/저장 후 화면을 적용했다. 실제 캡처는 `outputs/showcase-meal-photo/`, 검증 범위는 `docs/SHOWCASE_MEAL_PHOTO_RESULT.md`를 참고한다.
