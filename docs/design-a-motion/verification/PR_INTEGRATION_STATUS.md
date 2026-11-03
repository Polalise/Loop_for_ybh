# PR 통합 상태 (2026-11-03)

현재 원격 dev 4a1f48d5를 작업 브랜치에 통합했고, 이번 통합의 충돌 75개를 처리했습니다. 코드 리뷰 P1/P2 네 건 및 추가 통합 회귀를 수정했습니다. [통합 검증 결과](INTEGRATION_20261103.md)와 [리뷰 수정 기록](PR20_REVIEW_FIXES.md)을 참고합니다.

아래는 최초 PR 작성 시점의 기록입니다. 현재도 충돌이 남아 있다는 의미가 아닙니다.

<details><summary>최초 통합 시도 이력</summary>

# PR 통합 상태 (2026-11-03)

작업 브랜치는 기존 dev f4d589fb를 기준으로 지금까지의 변경을 보존했습니다. 원격 dev 4a1f48d5에는 이후 21개 커밋이 포함되어 있습니다.

3-way merge를 시도했으나 아래 파일에서 충돌하여 `git merge --abort`로 통합 시도만 취소했습니다. 구현 스냅샷 커밋은 유지되며 기존 원격 브랜치는 수정하지 않았습니다. 이 PR은 병합 준비가 끝나지 않은 초안입니다.

충돌 해결 시 원격의 식사 초안·정밀도·중복 방지·동기화·입력 복원 및 유틸리티 수정과 작업 브랜치의 A안·모션을 개별 대조해야 합니다. 전체 파일에 ours/theirs를 일괄 적용하면 안 됩니다. 통합 후 Android 빌드, core/server 테스트와 영향받은 native 플로우 재검증이 필요합니다.

기존 검증은 README 및 원본 검증 문서를 따르며 통합 후 결과로 간주하지 않습니다. 성능 기준 미달, 글리프 차이와 실기기 미검증은 남아 있습니다.

## 충돌 파일 (76)

- `.impeccable/design.json`
- `DESIGN.md`
- `PRODUCT.md`
- `design/assets/interaction-v1/README.md`
- `design/assets/interaction-v1/manifest.json`
- `design/assets/showcase-v1/PROMPTS.md`
- `design/assets/showcase-v1/README.md`
- `docs/MEAL_ANALYSIS.md`
- `docs/MEAL_IMAGE_TEST_RESULTS.md`
- `docs/REDESIGN_RESULT.md`
- `server/meals.py`
- `server/test_meals.py`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/InteractionConceptTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/InteractionSyncTransportTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/LifestyleDashboardTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/MealFeatureTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/MealShowcaseTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/ProjectDashboardTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/ReportDashboardTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/RoutineDetailTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/ShowcaseHomeTest.kt`
- `uhabits-android/src/androidTest/java/org/isoron/uhabits/acceptance/TodayFlowTest.kt`
- `uhabits-android/src/main/java/com/android/datetimepicker/time/TimePickerDialog.java`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/AndroidThemeSwitcher.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/about/AboutView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/common/dialogs/CheckmarkDialog.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/common/dialogs/FrequencyPickerDialog.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/common/dialogs/HistoryEditorDialog.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/common/dialogs/NumberDialog.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/common/dialogs/WeekdayPickerDialog.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/edit/EditHabitActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/edit/HabitTypeDialog.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/list/ListHabitsActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/list/ListHabitsRootView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/list/ListHabitsScreen.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/list/ListHabitsSelectionMenu.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/list/views/HabitCardView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/list/views/HeaderView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/list/views/NumberButtonView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/show/ShowHabitActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/show/views/BarCardView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/habits/show/views/HistoryCardView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/intro/IntroActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/settings/SettingsFragment.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/InteractionUi.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/LifestyleDashboardView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/LoopStartupView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/PcConnectionActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/ProjectDashboardView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/ReportActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/ReportDashboardView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/RoutineDetailView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/RoutineViews.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/ShowcaseHomeViews.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/SyncConflictSheet.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/activities/today/TodayActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/automation/EditSettingActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/automation/EditSettingRootView.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/meals/MealActionIcon.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/meals/MealActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/meals/MealStore.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/notifications/SnoozeDelayPickerActivity.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/sync/PcSync.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/utils/ViewExtensions.kt`
- `uhabits-android/src/main/java/org/isoron/uhabits/widgets/activities/HabitPickerDialog.kt`
- `uhabits-android/src/main/res/color/li_secondary_text.xml`
- `uhabits-android/src/main/res/drawable/bg_li_input.xml`
- `uhabits-android/src/main/res/drawable/bg_li_input_error.xml`
- `uhabits-android/src/main/res/layout/activity_edit_habit.xml`
- `uhabits-android/src/main/res/layout/checkmark_popup.xml`
- `uhabits-android/src/main/res/layout/frequency_picker_dialog.xml`
- `uhabits-android/src/main/res/layout/show_habit_bar.xml`
- `uhabits-android/src/main/res/layout/show_habit_score.xml`
- `uhabits-android/src/main/res/values/li_dimens.xml`
- `uhabits-android/src/main/res/values/li_themes.xml`
- `uhabits-android/src/main/res/values/showcase.xml`

## 리뷰 후 수정

P1/P2 네 건은 [PR20_REVIEW_FIXES.md](PR20_REVIEW_FIXES.md)에 기록한 대로 수정·검증했습니다. 아래 충돌 목록은 최초 통합 시도 시점의 이력이며, 전체 dev 통합 완료를 의미하지 않습니다.

</details>
