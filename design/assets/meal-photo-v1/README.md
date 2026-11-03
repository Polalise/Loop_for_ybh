# 식사 사진 등록용 에셋 v1

2026-10-26 · built-in image_gen · [사진 등록 시안](../../meal-photo-flow-v1/01-photo-entry.png)의 접시·카메라 그림을 참고해 독립 생성했다. 시안 화면을 잘라 만든 파일이 아니다.

## 파일

- `ill_meal_photo_empty.png`: 1254×1254 RGBA 고해상도 투명 원본.
- `exports/ill_showcase_meal_photo_768.webp`: 768×768 무손실 WebP, 240,828바이트.
- `exports/ill_showcase_meal_photo_512.webp`: 512×512 무손실 WebP, 116,336바이트.
- 앱 준비 리소스: `uhabits-android/src/main/res/drawable-nodpi/ill_showcase_meal_photo.webp`(768px와 동일).
- 생성 프롬프트: [PROMPT.txt](PROMPT.txt), 실제 크기·투명도·해시: [manifest.json](manifest.json).

## 사용

식사 사진을 아직 고르지 않은 등록 화면에 장식으로 표시한다. 너비 약 192dp, FIT_CENTER로 원본 비율과 여백을 유지한다. 글자나 버튼이 이미지에 포함되어 있지 않으므로 제목과 동작은 네이티브 Views로 별도 배치한다. 큰 글씨에서는 장식보다 본문·버튼 공간을 우선한다. 다크 모드에서도 임의 반전하지 않고 기존 생활 관리 표면 위에 표시한 뒤 실제 화면에서 확인한다.

사진을 고른 뒤에는 사용자 사진으로 전환한다. 이 에셋을 실제 식사 사진이나 음식 분석 결과로 쓰지 않는다. 카메라/앨범/수정 등 조작 아이콘은 별도 네이티브 벡터를 사용한다.

## 확인 범위

생성 결과의 색·구성·문자 없음·물체 잘림 여부를 시각 확인했다. RGBA alpha 0~255와 네 모서리의 투명 픽셀을 검사했다. WebP는 크기 내보내기 후 픽셀/alpha 왕복 일치를 확인했다. 원본에는 경계의 아주 옅은 alpha 픽셀이 있을 수 있어 실제 보이는 영역(alpha 16 이상)도 명세에 기록했다.

이번 단계는 리소스 준비까지다. 화면 연결·Android 빌드·에뮬레이터 시각 검증은 다음 구현 단계에서 수행한다.

2026-10-26 통합 완료: MealActivity의 빈 식사 기록 및 사진 등록 화면에 연결했다. API28 에뮬레이터에서 밝은 화면과 다크·글자 130% 화면을 확인했다. 구현 결과는 `docs/SHOWCASE_MEAL_PHOTO_RESULT.md`에 기록한다.
