# Android drawable 경로와 원본

`origin/dev` `3532355e`의 소스 트리 기준이다. [2026-10-27 출처 기록](../docs/quality/ASSET_PROVENANCE_20261027.json)의 PNG 원본 13개는 모두 남아 있다. 앱의 WebP 7개는 유지됐고 6개는 `660cf2dc`에서 삭제됐다. 삭제된 파일의 크기와 SHA-256은 삭제 직전 버전과 일치한다.

| 원본 PNG (`design/assets/` 기준) | 앱 파일 (`uhabits-android/src/main/res/drawable-nodpi/` 기준) | 상태 |
|---|---|---|
| `showcase-v1/icons/ic_showcase_exercise.png` | `ic_showcase_exercise.webp` | 유지 |
| `showcase-v1/icons/ic_showcase_lifestyle.png` | `ic_showcase_lifestyle.webp` | 유지 |
| `showcase-v1/icons/ic_showcase_project.png` | `ic_showcase_project.webp` | 유지 |
| `showcase-v1/icons/ic_showcase_goal.png` | `ic_showcase_goal.webp` | 유지 |
| `showcase-v1/banners/bg_showcase_workout.png` | `bg_showcase_workout.webp` | 유지 |
| `showcase-v1/banners/bg_showcase_project.png` | `bg_showcase_project.webp` | 유지 |
| `meal-photo-v1/ill_meal_photo_empty.png` | `ill_showcase_meal_photo.webp` | 유지 |
| `showcase-v1/icons/ic_showcase_steps.png` | `ic_showcase_steps.webp` | 삭제 |
| `showcase-v1/icons/ic_showcase_weight.png` | `ic_showcase_weight.webp` | 삭제 |
| `showcase-v1/icons/ic_showcase_sleep.png` | `ic_showcase_sleep.webp` | 삭제 |
| `showcase-v1/banners/bg_showcase_home.png` | `bg_showcase_home.webp` | 삭제 |
| `quality-v1/ill_pc_pair.png` | `ill_showcase_pc_pair.webp` | 삭제 |
| `quality-v1/ill_routines_empty.png` | `ill_showcase_routines_empty.webp` | 삭제 |

[시안 프롬프트](backlog-ui-v1/prompts.json)의 절대 경로와 [quality-v1 내보내기 기록](assets/quality-v1/manifest.json)의 `runtime`은 생성 당시 경로다. 출처 기록의 `basis`인 `00-loop-ui-showcase.png`는 저장소에서 추적하지 않는 로컬 참조 이미지다.

## 운동 메모

위 13건과 별개로 `660cf2dc`에서 `drawable-nodpi/ill_workout_memo.png`를 [ill_workout_memo.webp](../uhabits-android/src/main/res/drawable-nodpi/ill_workout_memo.webp)로 교체했다. [원본 memo-empty.png](assets/workout-detail-v1/memo-empty.png)는 보존했고 `WorkoutDetailViews.kt`의 리소스 ID는 `R.drawable.ill_workout_memo`다.

## Lint 기준선

[lint-baseline.xml](../uhabits-android/lint-baseline.xml)에서 아래 경로를 가리키던 4건만 제거했다. 나머지 742건에 기록된 757개 위치는 모두 `uhabits-android/`에 존재한다.

- `ObsoleteSdkInt` 1건. `e42d41ef`에서 `src/main/res/drawable-v21/` 폴더를 제거했다.
- `IconLocation` 3건. `660cf2dc`에서 `src/main/res/drawable/`의 `intro_icon_1.png`, `intro_icon_2.png`, `intro_icon_4.png`를 삭제했다.

`lint-baseline.xml`은 lint 8.1.4 당시의 기록이다. [앱 빌드 설정](../uhabits-android/build.gradle.kts)과 AGP 8.9.2의 debug lint 모델에는 이 기준선이 지정돼 있지 않다.
