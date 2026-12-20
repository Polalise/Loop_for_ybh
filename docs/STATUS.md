# 프로젝트 상태

마지막 갱신: 2026-11-10

## 인프라
| 항목 | 값 |
|---|---|
| 저장소 | Polalise/Loop_for_ybh (기본 브랜치 `dev`, `upstream` = iSoron/uhabits) |
| 빌드 | JDK 17 · AGP 8.9.2 · Kotlin 2.3.20 · compile/target 36 · min 28 |
| 설치용 빌드 | `assembleLocalRelease` → `org.isoron.uhabits.ybh`, `~/.android/debug.keystore`(SHA-256 `aca5761f…`)로 고정 서명. 다른 키면 `verifyYbhSigner`가 빌드 중단, 다른 위치는 `LOOP_YBH_KEYSTORE` |
| 로컬 도구 | `work/`(JDK·SDK·Gradle 캐시·AVD), Git 제외 |
| CI | GitHub Actions `ci.yml`(PR·`dev` push): 서버 unittest · core `jvmTest` · `testDebugUnitTest` · `assembleDebug`. 계측 테스트는 로컬 |
| PC 서버 백업 | 시작 백업 `central-*.db` 최근 14개 유지, `manual-*`·`pre-restore-*`는 보존, `LOOP_BACKUP_COPY`로 다른 위치 복사 |

## 마지막 머지 PR
- #30 리뷰 P2 8건 (이슈 #29) — 요청 캐시 revision만 저장(1년 397.8MB → 0.93MB), 시작 백업 14개 로테이션, 식사 업로드 응답 사진 제외·실패분 재시도, Repository 호출별 statement, 동기화 변경분만 반영, `.ybh` 서명 키 고정, CI 추가, 음식 연속 삭제 버그·깨진 계측 테스트 9건 수정
- #28 리뷰 P1 6건 (이슈 #27) — 동기화 잠금 범위 축소·저장 보존, 서버 TLS 핸드셰이크 스레드 분리, `meals.db` v2 날짜 열, 가져오기 롤백, 400 거부 pending 폐기, `.ybh` 대상 계측 차단
- #26 동기화 대량 삭제·PC 복원 역전파 차단 (이슈 #24, 리뷰 P0-1) — 앱 DB 교체·PC revision 역행·대량 삭제 시 정지 후 선택, 서버 409 거부, `manage.py history/restore`
- #25 localRelease 빌드·R8 축소·미사용 의존성 제거 (이슈 #22) — APK 36.0MB(debug) → 10.7MB
- #23 폰트 서브셋·noCompress·assets 제외 (이슈 #21) — 홈 화면 PSS 97MB → 44MB

## 다음 작업
### P1
- [ ] 실기기에서 debug 설치본 위에 localRelease 업데이트 설치 확인(데이터 유지)
- [ ] PC 서버를 #30 코드로 재시작한 뒤 앱 업데이트(이전 서버는 `confirm_bulk_delete`를 400으로 거부). 업데이트 후 `meals.db`가 v2가 되어 이전 APK로 되돌릴 수 없음
- [ ] 재시작 전 `server/data/backups/` 복사 여부 결정: 새 서버는 첫 시작에 시작 백업을 최근 14개만 남기고 요청 캐시를 줄인 뒤 VACUUM
- [ ] `~/.android/debug.keystore`를 다른 디스크에 백업(앱 업데이트에 필요한 유일한 키)
### P2
- [ ] 리디자인 전 화면을 가정한 계측 테스트 134건 정리·갱신(영어 문구·툴바 메뉴·렌더 비교 이미지·리플렉션 필드), `NativeARecordsTest` 프로세스 크래시 수정
- [ ] 식사 화면 조회를 백그라운드 스레드로 이동 — 사진 열 분리(`meals.db` v3)와 함께(지금은 그날 식사만 UI 스레드에서 읽음)
- [ ] #26 보안 리뷰 P3 후속: 커밋 응답 검증 · 응답 revision 형식 검증 · DB 파일 복사본의 식별자 복제 · revision 숫자만으로 하는 복원 감지 · APPLY 시 이전 충돌 선택 재사용
- [ ] 언어 en/ko 제한 여부 결정(약 0.9MB, `locales_config.xml` 함께 수정)
- [ ] `org.isoron.**` keep 축소·난독화 검토(약 2MB, `LoopAPopup` 이름 기반 id 조회 주의)
- [ ] AGP/R8 업그레이드(Kotlin 2.3.20 메타데이터 경고 15건)
### P3
- [x] 삭제된 drawable 경로 4건을 `lint-baseline.xml`에서 제거하고 [WebP 경로와 원본 보존 내역](../design/RESOURCE_PATHS.md)을 정리했다(항목 185).

## 알려진 이슈
| 항목 | 내용 |
|---|---|
| 로케일 폰트 | 일본어·중국어 문자열과 입력된 한자·가나는 시스템 폰트로 표시 |
| `gh` 기본 저장소 | upstream으로 잡혀 있어 `--repo Polalise/Loop_for_ybh` 지정 필요 |
| 계측 테스트 실행 | `-I tools/interaction-quality.init.gradle`(앱 ID `.quality`)과 격리 에뮬레이터에서만 실행 |
| 계측 전체 실행 중단 | `NativeARecordsTest.completeSkipNoUnknownCycleAndMultiSelectionPreserveRecords`에서 프로세스가 죽어 136번째 이후가 실행되지 않음(dev에서도 동일). 뒤쪽 51개 클래스는 클래스 목록으로 따로 실행 |
| 기존 계측 실패 134건 | #30 기준 dev와 테스트별로 같은 실패. 리디자인 전 화면을 가정한 테스트 |
| `work/env.ps1` 서명 키 | `ANDROID_USER_HOME=work/android-user`의 debug 키(`7C40E6AB…`)는 휴대폰 앱 키와 다름. #30부터 빌드는 `~/.android` 키로 고정되어 영향 없음 |

## 계측 후속 5번 렌더와 Ripple 진단

### 5번 완료 판정

`origin/dev` `eccd8fb4`에서 아래 PR의 병합 근거를 대조했다. 위젯의 기준 이미지 처리가 병합돼 P2 후속 5번의 진단·처리 기록을 완료했다. P2 전체 계측은 TODO의 2~5번을 완료한 뒤 같은 `.quality` APK 쌍으로 단일 전체 실행을 해야 하며, 크래시·미완료·미실행과 남은 실패, assumption·ignore의 확인이 남아 있다.

| 완료 조건 | 근거와 처리 |
|---|---|
| 1번 기준과 동일 조건의 집중 비교 | 후속 1번의 현행 `dev`·격리 `.quality`·APK 쌍 식별 기준을 사용했다. [PR #32](https://github.com/Polalise/Loop_for_ybh/pull/32)의 집중 3건에는 렌더 대상이 없어 케이스별 첫 실패는 11/25 통합과 11/26 보관 기록을 기준으로 삼았다. [PR #36](https://github.com/Polalise/Loop_for_ybh/pull/36)과 후속 집중 실행은 API 28·420 dpi·기기 en-US에서 비교했다. 독립 fixture는 en-US와 리소스 배율 2.0, #42의 실제 A 상세 호출은 앱 로캘 `ko`와 라이트 테마를 사용했다. |
| 독립 카드 7종·실제 화면 테마·Streak | [PR #42](https://github.com/Polalise/Loop_for_ybh/pull/42)의 카드별 대조가 독립 fixture의 `AppBaseTheme`·`LightTheme()`와 실제 `ShowHabitActivity`의 `LoopAScreen`·`LoopAChartTheme`, 데이터 공급 경로를 확인했다. 직접 완료 44개인 Streak fixture에서 원본 `UNKNOWN` 세 날짜가 파생 `YES_AUTO`로 포함돼 두 행의 시작일과 기간이 기존 기준 이미지 대비 `29 → 31`, `50 → 51`일로 달라졌다. 이전 기준 이미지의 계산 경로, 실제 화면 전체 카드의 픽셀 및 다른 테마는 미확인이다. |
| 4번과 통계 의미 대조 | [PR #35](https://github.com/Polalise/Loop_for_ybh/pull/35)의 4번 단독·집중 비교와 같은 기준 APK 쌍을 쓴 #36, 이후 #42에서 점수 기간 변경과 달력 재생성 뒤 논리형·수치형 원본 행이 보존됐다. 11/26 전체 실행의 기간 설정 실패(`expected 0 / actual 2`)는 현행 집중 호출에서 재현되지 않았다. 원본 행 보존, 상세의 파생 Streak, Overview 직접 완료 수, [리포트 달성률](../PRODUCT.md)의 자동 완료 제외는 각각 별도 단언·계산이다. |
| 위젯 실제·기대 이미지와 처리 | [PR #37](https://github.com/Polalise/Loop_for_ybh/pull/37)이 `.quality` 부모 Activity 조회를 복구해 기존 이미지 차이를 재현했다. [PR #46](https://github.com/Polalise/Loop_for_ybh/pull/46)은 실제 PNG를 바이트 단위로 재현했고, 1×2 지원에서 요일 7개가 3px 이동한 점과 날짜·셀 상태·채움 경계 일치를 확인했다. 별도 승인에 따라 400×400 불투명 HistoryWidget 기준 PNG 한 개가 갱신됐고 기존 임계값 `0.00018`로 설치·렌더가 두 호출에서 통과했다. |
| Canvas 이미지와 카드 기준 처리 | #42에서 Canvas 배경 알파 차이와 배경 합성 후에도 임계값을 넘는 글리프 차이를 확인했다. 기존 캡처의 서체·래스터 설정은 미확인이다. 사용자 승인에 따른 [PR #44](https://github.com/Polalise/Loop_for_ybh/pull/44) 결정으로 통계 카드 7종과 Canvas 기준 이미지를 유지했다. #42에서 카드 7종과 Canvas의 기존 이미지 실패 8건, #46 근접 계측에서 `HistoryCardViewTest#testRender`와 `AndroidCanvasTest#testDrawTestImage`의 기존 실패 2건을 기록했다. |
| HabitCard의 Ripple 예외 3건과 처리 | #36에서는 11/26의 Ripple NPE 3건이 집중·단독 호출 모두 기존 이미지 단언으로 이동했고 선택 대조군까지 이미지 실패 4건이었다. [PR #41](https://github.com/Polalise/Loop_for_ybh/pull/41)은 테마 없는 로딩에서 같은 NPE를 재현하고 실제 테마의 미선택·선택 카드 그리기와 탭 경로를 검증했다. [PR #43](https://github.com/Polalise/Loop_for_ybh/pull/43)은 습관 ID 단언이 실패해도 상세 화면이 종료됨을 확인했다. 보관 APK에서 테마 해석이 누락된 시점과 동일 PNG를 낸 모델 변경의 화면 반영은 미확인으로 기록한다. |

기존 이미지 실패는 기준 이미지 변경이 승인되거나 같은 조건에서 새 렌더 차이가 확인될 때 해당 케이스만 다시 비교한다. Ripple NPE가 재현되면 당시 테마와 내용 레이어 상태를 캡처한다. HabitCard 모델 변경의 화면 반영은 실제 PNG가 계속 동일한 경우 변경 뒤 카드 상태 단언으로 확인한다.

### PR #36 진단 기록

PR #36에서는 `origin/dev` `0459181e`에 `tools/interaction-quality.init.gradle`을 적용해 `.quality` 쌍을 빌드했다. `adb devices`로 격리 `Loop_UI_API28`(`emulator-5558`) 한 대를 확인했다. API 28, 1080×1920, 420 dpi, en-US, 글꼴 1.0에서 비행기 모드를 사용했고 기본 네트워크 경로와 adb reverse는 없었다. `BaseAndroidTest`는 독립 렌더에 en-US, 밀도·글꼴 배율 2.0의 리소스 설정, 기준일 2015-01-25를 적용한다. 빌드·설치본의 SHA-256은 각각 일치했고 [PR #35](https://github.com/Polalise/Loop_for_ybh/pull/35)의 기준 쌍과도 같았다. 앱은 `9e514ae18a589a60f1914af376fdfee670175983868ad33a5f87e56bc6956dd2`, 테스트는 `4d2dd00ea3d48ea1eb464fcac0a4f8d49f9498a26a400eeaccffa749e84525d4`다.

| 호출 | 결과 |
|---|---|
| 독립 렌더·위젯 14건 | 이미지 비교 실패 12건, 위젯 준비 실패 2건 |
| 실제 통계·달력 1건 | `ScreenRedesignTest#statisticsAndCalendarKeepOriginalEntries` 통과 |
| HabitCard 클래스만 다시 실행한 4건 | 4건 모두 이미지 비교 실패. Ripple 예외는 두 호출 모두 0건 |

세 호출 모두 러너가 정상 종료했다. 크래시·미완료·요청 후 미실행·assumption·ignore는 각각 0건이다. 후속 1번(PR #32)의 집중 3건에는 이번 렌더 대상이 없으므로, 케이스별 기준은 TODO에 명시한 11/25 통합 및 11/26 보관 결과에서 가져왔다. 두 보관 실행과 비교해 새 실패는 `HistoryWidgetTest#testIsInstalled` 1건이다. `HistoryWidgetTest#testRender`의 첫 실패는 이미지 단언에서 준비 단계로, HabitCard 3건은 Ripple NPE에서 이미지 단언으로 이동했다. 전체 계측 이후의 미실행 범위는 이번 집중 호출로 판정하지 않았다.

| 독립 카드 | fixture가 주입한 값과 이미지에서 확인한 차이 |
|---|---|
| Subtitle | 질문·빈도·알림을 고정한다. 문구는 유지됐고 표면색과 여백이 달라졌다. |
| Overview | 고정 점수·반복 횟수를 넣는다. `74%`, `+23%`, `+74%`, `44`는 유지됐고 배경·배치가 달라졌다. |
| Notes | 고정 설명을 넣는다. 같은 문장에 배경·글자 배치가 달라졌다. |
| Score | 합성 습관의 점수 시계열을 그린다. 차트 높이와 축 배치가 달라졌으며 이미지로 각 점의 동등성을 판정하기 어렵다. |
| Frequency | 합성 습관의 요일별 빈도를 그린다. 표면과 차트 배치가 달라졌다. |
| History | 합성 습관의 달력 상태를 그린다. 셀 배치와 `Edit` 버튼 스타일이 달라졌다. |
| Streak | `getBest(10)`의 날짜와 기간을 그린다. 표면과 막대뿐 아니라 아래 두 행의 시작일과 기간이 달라졌다. |

7종은 `AppBaseTheme`의 테스트 컨텍스트에서 `show_habit`을 펼쳐 개별 View에 상태를 넣고, 테마를 받는 상태는 `LightTheme()`를 쓴다. 7종의 실제 PNG는 각각 11/26 보관본과 SHA-256이 같았다. 실제 `ShowHabitActivity`는 `LoopAScreen`에서 사용자 테마와 차트 테마를 적용한다. `ShowHabitView`는 카드의 배경과 elevation을 제거하고 화면 여백·제목·표면을 다시 적용하며 수치형 여부에 따라 Overview·Target 표시를 결정한다. PR #35의 단독·집중 실행과 이번 별도 호출 모두 논리형·수치형 습관에서 점수 기간 변경과 달력 대화상자 재생성 후 원본 행의 동등성을 확인했다. 원본 행 보존 단언은 파생 Streak 값이나 고정 크기 카드 이미지를 검증하지 않는다.

- **Streak 데이터** — 실제/기대 PNG의 4행 중 두 시작일이 `2014-12-28 → 2014-12-26`, `2014-10-22 → 2014-10-21`로 바뀌고 기간은 `29 → 31`, `50 → 51`일이 됐다. 종료일과 나머지 두 행의 `8`, `1`일은 같다. 동일한 3회/7일 fixture와 44개 직접 입력을 현행 JVM 모델로 계산하니 추가된 12/26·12/27·10/21은 원본에서 `UNKNOWN`, 계산 결과에서 `YES_AUTO`였다. `StreakList`는 연속된 완료 계산 행을 묶고 양 끝 날짜를 포함해 기간을 표시한다. 세 날짜 차이는 현재 계산값으로 설명되며 이전 golden 생성 당시의 계산 경로는 미확인이다.
- **HistoryWidget** — PR #36의 APK에서는 `PendingIntentFactory.kt:87`의 `TaskStackBuilder.addNextIntentWithParentStack` 호출 중 `NavUtils`의 부모 조회가 실패했다. 두 케이스가 `HistoryWidgetTest.kt:41`의 `setUp`에서 멈췄다. 당시 병합 매니페스트의 `.activities.habits.list.ListHabitsActivity`는 `.quality` 아래 클래스로 해석됐으며, 등록된 클래스는 `org.isoron.uhabits.activities.habits.list.ListHabitsActivity`였다. 11/26 APK는 부모 이름에 등록된 전체 클래스명을 넣었다. 해당 보관 PNG 쌍에서는 같은 날짜·셀 배열이 보이고 400×400 중 7,269픽셀이 달랐다. 이 중 6,974픽셀은 차트 영역이다. 기존 무작위 표본식의 기댓값 `0.000200381`은 기준 `0.00018`을 넘고 ±2 px 이동 비교에서도 이동 0이 최소였다. PR #36에서는 해당 빌드의 위젯 PNG를 확보하지 못했다.
- **Canvas** — 현행 1000×800 PNG의 차이 678,545픽셀 중 649,371픽셀에서 알파가 달랐다. 배경 표본 실제 RGBA `(26,26,26,128)`, 기대 `(48,48,48,255)`, 실행 거리 `0.010399`, 기준 `0.0005`다. `Canvas.drawTestImage()`가 새 ARGB 비트맵에 반투명 배경을 칠하는 코드가 배경 차이를 설명한다. 빨간 선·노란 도형은 양쪽에서 식별되며 글리프 차이와 기존 불투명 PNG 생성 방식은 미확인이다.
- **HabitCard Ripple** — 11/26의 `testChangeModel`, `testRender`, `testRender_numerical`은 모두 `RippleDrawable.drawContent(RippleDrawable.java:818)`에서 non-mask 자식 drawable의 `draw()` 호출이 NPE로 끝났다. 미선택 분기는 `ripple.xml`의 `?attr/cardBgColor`를 내용 레이어에 쓰고, 선택 대조군은 `selected_box`를 써 이미지 단언까지 도달한다. 내용 레이어가 비어 있던 예외 위치는 확인됐고, 당시 테마가 레이어를 채우지 못한 구체적인 로딩 경로는 남아 있다. 현행에서는 세 케이스와 선택 대조군 모두 `BaseViewTest.kt:59`의 이미지 단언까지 도달했다. `testRender`와 `testChangeModel`의 실제 PNG가 동일해 모델 변경의 화면 반영 여부도 별도 검증이 필요하다. [Android 9 RippleDrawable 소스](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-9.0.0_r1/graphics/java/android/graphics/drawable/RippleDrawable.java)

필수 Gradle 명령은 성공했다. `jvmTest`·`testDebugUnitTest`는 `FROM-CACHE`, `assembleDebug`는 실행됐다. `work/p2-render-ripple/`에 APK 쌍과 설치 해시, 러너·logcat, 실제/기대 PNG, 픽셀 집계, manifest 비교와 Streak 모델 출력을 보관했다. PR #36 당시에는 위젯 렌더가 준비 단계에서 막혀 5번 체크를 보류했다. 이미지와 비교 기준의 변경은 각 렌더 계약 확인 이후에 판단한다.

### 후속 후보 1 통계 카드와 Canvas 렌더 계약

`origin/dev`의 배정 기준 `5d7793b7bfdc93c68af0023b6f7424a61f1f47df`에서 [PR #36](https://github.com/Polalise/Loop_for_ybh/pull/36)과 11/25·11/26 보관 로그를 대조했다. `adb devices -l`에서 읽기 전용 `Loop_UI_API28`(`emulator-5558`) 한 대를 확인했다. API 28, 1080×1920, 420 dpi, 기기 en-US, GMT, 글꼴 1.0에서 네트워크 제한 및 비행기 모드를 적용했다. IPv4·IPv6 기본 경로와 adb reverse는 없었다. 독립 렌더는 `BaseAndroidTest`의 en-US·리소스 밀도와 scaled density 2.0·기준일 2015-01-25를 사용했다. 실제 화면 테스트는 같은 기기에서 앱 로캘 `ko`와 라이트 테마를 설정했다.

`-I tools/interaction-quality.init.gradle :uhabits-android:assembleDebug :uhabits-android:assembleDebugAndroidTest`로 빌드했다. `adb -s emulator-5558 shell am instrument -w -r -e class … org.isoron.uhabits.quality.test/androidx.test.runner.AndroidJUnitRunner`로 독립 렌더·Streak 모델 확인과 실제 화면을 두 번의 별도 호출에 실행했다. 각 호출 전 `.quality` 앱 데이터를 초기화했다. 빌드와 설치본의 SHA-256이 각각 일치했다.

| APK | SHA-256 |
|---|---|
| `org.isoron.uhabits.quality` | `1ae0fda0c7eb6022694997c5d07ad35c9f760aecd63ee8c7f013bf6af2d82cc5` |
| `org.isoron.uhabits.quality.test` | `7b71ce7997a74f4de649f4ded288e13f4e745470315dfedfe261d4c8da86a992` |

#### 독립 카드와 A 상세 화면

독립 테스트는 `AppBaseTheme` 대상 컨텍스트에서 `show_habit` XML을 펼쳐 카드 한 개를 고정 픽셀 크기로 그린다. 테마를 받는 상태는 모두 `LightTheme()`를 받는다. XML과 카드 자체의 스타일은 이 경로에도 적용된다. 실제 `ShowHabitActivity`는 `LoopAScreen`이며 `AndroidThemeSwitcher`가 뷰 생성 전에 사용자 테마와 A 토큰을 적용한다. `ShowHabitPresenter`는 습관·설정과 `LoopAChartTheme`을 각 상태에 전달한다. 이 테마는 차트 배경·글자·윤곽·이력 대비를 제공하고 습관 팔레트 색상은 원래 테마에 위임한다. `ShowHabitView.setState`는 카드 배경·elevation·기존 마진을 제거하고 화면 여백·절 제목·바탕을 적용한다.

| 카드 | 독립 fixture와 실제/기대 PNG 차이 | 실제 A 화면의 데이터·테마 책임 | 실행 거리 |
|---|---|---|---:|
| Subtitle | 800×200, 논리형 질문·3회/7일·08:30 알림. 문구가 같고 표면·여백이 다르다. | `SubtitleCardPresenter`가 실제 반복·알림·질문을 전달한다. 수치형은 목표·단위를 표시하며 Activity 테마와 화면 여백을 사용한다. | 0.002991 |
| Overview | 800×300, `74%`, `+23%`, `+74%`, `44`를 직접 주입한다. 값은 같고 배경·배치가 다르다. | `OverviewCardPresenter`가 점수와 원본 `YES_MANUAL` 횟수를 계산한다. 논리형에만 노출되고 수치형에서는 Target이 표시된다. | 0.001995 |
| Notes | 800×200, 고정 설명. 같은 문장이 다른 배경·배치에 그려진다. | 상태에는 습관 설명만 들어간다. `NotesCardView`가 글꼴·행간과 빈 설명 숨김을 맡고 화면이 바탕·여백을 맡는다. | 0.002093 |
| Score | 800×600, 합성 습관·기간 선택 0·요일 값 7. 축·차트 높이가 다르다. | `ScoreCardPresenter`가 실제 점수와 사용자 기간·주 시작일로 집계한다. 차트의 색·대비는 전달받은 테마를 사용한다. | 0.001968 |
| Frequency | 800×600, 합성 습관에서 토요일 시작 요일 빈도를 계산한다. 표면·차트 배치가 다르다. | `FrequencyCardPresenter`가 원본 기록의 요일 빈도와 사용자 시작 요일을 전달한다. 빈도 차트의 색은 상태 테마에서 가져온다. | 0.001451 |
| History | 800×600, 합성 습관에서 일요일 시작 이력을 계산한다. 셀 배치·편집 버튼 스타일이 다르다. | `HistoryCardPresenter`가 계산 기록·메모와 사용자 주 시작일을 전달한다. A 차트 테마가 이력 대비를, `HistoryCardView`가 편집 버튼·Activity 문맥을 맡는다. | 0.003913 |
| Streak | 800×600, 합성 습관의 `getBest(10)`. 표면·막대 모서리와 두 행의 시작일·일수가 다르다. | `StreakCartPresenter`가 동일한 모델 호출을 사용한다. 차트가 날짜·기간을 그리며 상태 테마와 실제 화면 구성이 색·표면·제목을 맡는다. | 0.001281 |

별도 실제 화면 호출에서 논리형의 Overview(직접 완료 7회)와 수치형의 Target(9.0k 걸음), 양쪽 Score의 표시를 PNG·뷰 계층으로 확인했다. `ScreenRedesignTest#statisticsAndCalendarKeepOriginalEntries`는 점수 기간 변경과 달력 대화상자 재생성·닫기 후 두 습관의 원본 행이 각각 그대로임을 단언했다. 나머지 카드의 A 화면 책임은 소스에서 대조했으며 각 실제 카드의 픽셀 동등성이나 다크·순수 검정 변형은 실행 범위에 없었다.

#### Streak의 날짜와 일수

3회/7일, 직접 완료 44개인 기존 Android fixture에 임시 계측 메서드를 추가해 날짜·일수, 원본/계산 상태, `StreakCartPresenter`가 전달한 목록의 동등성을 단언했다. 기존 이미지 단언과 함께 같은 APK에서 실행했고 진단 메서드는 소스에서 복원했다. `StreakList`는 오늘까지의 계산 기록 중 `completed`가 참인 날을 연속 구간으로 묶는다. `Streak.length`는 양 끝 날짜를 포함한다.

| 기대 PNG 기간 | 실제 PNG 및 모델 기간 | 실제 직접/자동 |
|---|---|---:|
| 2014-12-28 ~ 2015-01-25, 29일 | 2014-12-26 ~ 2015-01-25, 31일 | 17 / 14 |
| 2014-10-22 ~ 2014-12-10, 50일 | 2014-10-21 ~ 2014-12-10, 51일 | 22 / 29 |
| 2014-10-08 ~ 2014-10-15, 8일 | 2014-10-08 ~ 2014-10-15, 8일 | 4 / 4 |
| 2014-09-27 ~ 2014-09-27, 1일 | 2014-09-27 ~ 2014-09-27, 1일 | 1 / 0 |

2014-12-26·12-27·10-21 세 날짜의 원본은 `UNKNOWN`, 계산 결과는 `YES_AUTO`와 `completed=true`였다. 현재 계산 결과에서 세 날짜가 들어가는 이유를 확인했다. 이전 golden 생성 시의 계산 경로는 미확인이다. `PRODUCT.md`의 리포트 달성률은 판정 가능한 원본 기록을 세며 자동 완료를 분모에서 제외한다. 상세의 연속 기간과 Overview 직접 완료 수에는 각각 다른 계산 경로가 있다.

#### Canvas의 알파와 글리프

`AndroidCanvasTest`는 1000×800의 새 `ARGB_8888` 비트맵과 고정 배율 2.0을 사용한다. `Canvas.drawTestImage()`의 회색 배경 알파는 0.5다. 배경 표본 (800,50)의 실제 RGBA는 `(26,26,26,128)`, 기대는 `(48,48,48,255)`였다. 678,545개 차이 픽셀 중 649,371개에서 알파가 달랐다. 알파 항의 절대차 합은 전체 ARGB 차이 합의 60.4%다. 기존 무작위 표본식으로 실행 거리는 `0.010367`, 전체 픽셀로 계산한 표본식 기댓값은 `0.010392`, 기준은 `0.0005`다.

테스트 컨텍스트의 굵은 `HELLO`는 `Typeface.DEFAULT_BOLD`를 사용하고, A 화면 컨텍스트에서 같은 글꼴 선택 분기는 번들 서체 600을 사용한다. 체크는 번들 FontAwesome의 `U+F00C`를 사용한다. 녹색 채널 값이 적색·청색 중 큰 값보다 15를 초과해 높은 픽셀로 글리프 범위를 비교했다. 세 정렬의 `HELLO` 폭은 실제 291px, 기대 311px이고, 실제 상단이 각각 7px 위에 있다. 체크의 경계는 실제 `(500,557)–(599,631)`, 기대 `(506,568)–(593,634)`이며 녹색 마스크가 859픽셀에서 다르다. golden 생성 시의 정확한 서체·래스터 설정은 미확인이다.

배경 표본을 맞추는 회색 `(70,70,70)` 위에 실제 PNG를 합성한 오프라인 대조에서도 기댓값은 `0.000954`로 기존 기준을 초과했다. 그중 실제·기대 녹색 마스크 합집합의 기여는 `0.000821`이었다. 이 합성은 배경 차이를 줄여 글리프 비교 영향을 측정하기 위한 것으로 golden의 생성 방식을 확인한 결과와 구별한다.

#### 보관 대조와 검증 결과

두 호출에서 요청 10건 중 Streak 모델과 실제 화면 2건이 통과했다. 카드 7건과 Canvas 1건은 기존 이미지 단언에서 실패했다. 새 실패·크래시·미완료·요청 후 미실행·assumption·ignore는 각각 0건이다. 카드 7건은 11/25에 테마 속성 해석으로 inflate에서 멈췄고 11/26 및 PR #36에는 이미지 단언에서 실패했다. Canvas는 세 기준 실행 모두 동일한 이미지 단언 실패다. 이번 실제 PNG 8개는 PR #36의 실제 PNG와 각각 SHA-256이 같고, 실행에서 저장된 기대 PNG의 디코딩 픽셀은 저장소 golden과 같다. 무작위 표본 때문에 같은 픽셀 쌍의 실행 거리는 소폭 달라진다. 실제 화면 케이스는 11/26 전체 실행에서 점수 기간 값 `expected 0 / actual 2`로 먼저 실패했고, 11/25 및 PR #36 별도 호출과 이번 집중 실행에서 통과했다.

`NotesCardViewTest#testRenderEmptyDescription`, 실제 화면의 다른 테마·전체 카드 이미지, HistoryWidget, HabitCard Ripple 및 전체 계측은 이번 집중 호출에서 미실행이다. `./gradlew :uhabits-core:jvmTest :uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug --console=plain`은 성공했다. 첫 실행의 두 JVM 작업은 캐시 복원, 증거 로그를 남긴 재호출에서는 최신 상태였으며 debug APK는 두 번 모두 빌드했다. 작업 트리의 `work/p2-stat-card-canvas-contract/`에 APK 쌍, 기기 설정, 러너·logcat, 임시 진단 diff, 실제·기대 PNG, A 화면, 픽셀 집계와 보관 대조를 보존했다. 후보 1의 검증을 완료했다. PR #42 당시 카드·Canvas 이미지 변경 승인은 후속 후보에 뒀고 상위 5번과 HistoryWidget 처리는 PARK 상태를 유지했다.

### 후속 후보 2 위젯 부모 Activity와 이미지 비교

`Polalise/Loop_for_ybh`의 `origin/dev`와 작업 시작점에서 PR #36 병합 커밋 `2e79eeea2729d3d1e77284f88c659522e7a0c1cf`를 확인했다. `tools/interaction-quality.init.gradle`로 `.quality` 디버그 빌드에 `src/quality/AndroidManifest.xml`을 추가했다. 병합 매니페스트와 APK의 `aapt dump xmltree`에서 `org.isoron.uhabits.activities.habits.show.ShowHabitActivity`의 `android.support.PARENT_ACTIVITY` 값이 `org.isoron.uhabits.activities.habits.list.ListHabitsActivity`이며 같은 전체 클래스명으로 등록된 Activity가 있음이 확인됐다.

`adb devices -l`에서 일회용 `Loop_History_Widget_P2_API28`(`emulator-5570`)을 확인하고 해당 serial을 지정했다. API 28, 1080×1920, 420 dpi, en-US, 글꼴 1.0과 비행기 모드를 확인했다. IPv4 라우트와 adb reverse는 없었다. `HistoryWidgetTest`의 기존 합성 장기 습관 fixture를 사용했다. 빌드 APK와 설치 APK의 SHA-256은 패키지별로 일치했다.

| 패키지 | SHA-256 |
|---|---|
| `org.isoron.uhabits.quality` | `33222c9e80ea451efec1aea902d22b78e6f94b8f789395efe3e7c62ff7908037` |
| `org.isoron.uhabits.quality.test` | `1caec3f9a5ff69d7b0dadd1fe80dd3eba9c3ae71fb6f5802f5d5399e5c9d6cb1` |

`org.isoron.uhabits.widgets.HistoryWidgetTest`의 두 메서드가 모두 `setUp`의 부모 Activity 조회를 통과했다. `testIsInstalled`는 위젯 등록 검사를 통과했다. `testRender`는 `HistoryWidgetTest.kt:52`에서 이미지 비교를 호출했고 `BaseViewTest.kt:59`의 이미지 단언에서 처음 실패했다. 실행 거리 `0.000209`가 기존 기준 `0.00018`을 넘었다. 러너는 2건을 완료했으며 통과 1건, 실패 1건, 크래시·미완료·미실행은 각각 0건이다.

400×400 실제 `render.png`와 Android에서 저장한 기대 `render.expected.png`의 SHA-256은 각각 `8b040ad2ab76f0a7cdad6e379843a7cef2878b247015dd4f3261e7d37e297c76`, `e868a3a662bd713abef6b43fb2c8ac4bdc7e098b95938289e6242d3a47ab6836`으로 두 PNG 모두 11/26 보관본과 일치했다. 테스트 APK에 포함된 golden은 저장소의 `views/widgets/HistoryWidget/render.png`와 바이트가 일치했다. 날짜와 셀 배치는 같았고, 차이 7,269픽셀 중 6,974픽셀이 차트의 월·요일과 둥근 셀 경계·숫자 글리프에 있었다. 기존 표본식의 기댓값은 `0.000200381`이며 ±2 px 이동 비교에서 이동 0이 최소였다. 두 APK, 매니페스트, 실행 로그, PNG 쌍과 비교 수치는 로컬 `F:/tmp/loop-p2-history-widget-task82c59/quality/`에 보관했다.

`./gradlew :uhabits-core:jvmTest :uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug --console=plain`과 `git diff --check`가 통과했다. 코어 JVM 285건과 Android 단위 테스트 29건을 실행했다. 기본 `.ybh` 병합 매니페스트와 APK에서는 `ShowHabitActivity`의 기존 상대 부모 값이 확인됐다.

후속 후보 2는 완료했다. PR #37 당시 P2 후속 5번은 재현된 위젯 셀 경계·글리프 차이의 처리와 남은 렌더 계약의 검증을 위해 보류했다.

### 후속 후보 6 HistoryWidget 기준 이미지 갱신

2026-12-07 사용자 결정에 따라 Orca 61에서 [PR #37](https://github.com/Polalise/Loop_for_ybh/pull/37)의 비교를 origin/dev `b091c100225a30335104c6c38d31a593128f3d72`에서 검증했다. 전용 일회용 AVD `Loop_History_Verified_61_API28` (`emulator-5570`)은 Android 9 `PSR1.180720.012/4923214`, x86_64, 1080×1920, 420 dpi, en-US, 주간 모드, 글꼴 배율 1.0이었다. 비행기 모드에서 IPv4·IPv6 경로와 adb reverse가 없었다. Android 기본 Roboto 파일의 SHA-256을 기록했다. 계측 fixture는 별도로 density와 scaledDensity를 2.0으로 고정하고, 날짜를 2015-01-25로 고정한다. 대상은 `WidgetTheme`, 불투명도 255, 장기 습관 fixture, 400×400 크기의 단일 위젯이다.

기존 기준에서 앱 데이터를 비우고 계측 프로세스를 새로 시작해 두 번 캡처했다. `testIsInstalled`는 두 번 통과했고, `testRender`는 0.000196과 0.000203으로 기존 임계값 0.00018을 초과했다. PR #37 당시 관측값은 0.000209였다. 세 실행의 실제 PNG는 서로 바이트 단위로 일치했고, Android가 저장한 기대 PNG도 각각 일치했다. 7,269픽셀 차이의 전체 표본식 기댓값은 0.000200381이다. `BaseViewTest`가 픽셀의 1/4을 무작위로 표본 추출하므로 PNG가 같아도 실행 거리에는 차이가 난다.

- 기존 기준은 2025년 패딩 변경 커밋 0e432fb3에서 기록했다. 이후 [1×2 위젯 지원 커밋 458fa720](https://github.com/Polalise/Loop_for_ybh/commit/458fa720125b31bacc4c70c5279a56aae33e2d6d)은 요일 x 좌표의 여백을 셀 크기의 15%에서 1.5dp로 변경했다. 이 fixture의 셀 간격 40px (20dp)에서 6px가 3px로 줄어들며, 실제로 7개 요일 글리프가 모두 왼쪽으로 3px 이동했다. 이 영역은 전체 채널 차이 합의 92.3%를 차지한다. 글리프를 3px 보정하면 같은 요일 비교 영역의 채널 차이 합이 482,073에서 3,627로 내려간다. 이 변경 이후 upstream 갱신본 3fa27a62에서도 같은 요일 위치를 확인했다.
- 날짜·셀 상태·채움색이 일치하며, 그려진 43개 셀의 단색 채움 경계 상자도 일치한다. 남은 셀 차이는 `HistoryChart`의 둥근 모서리와 날짜 글리프 주변 `AndroidCanvas` 안티앨리어싱 픽셀에 있으며 제목·월 표기에도 글리프 차이가 있다. `WidgetTheme`는 날짜 텍스트 색의 기본 분기를 사용하며 이 컨텍스트의 `AndroidCanvas`에는 A 화면 글꼴이 적용되지 않는다. 2025년 PNG의 캡처 환경은 확인되지 않았다. 동일 API 28 환경의 11/26·PR #37·현재 두 캡처에서 차이가 그대로이며 셀 배치와 상태 변화가 없음을 확인했다.

| 이미지 | SHA-256 |
|---|---|
| 기존 테스트 APK 기준 PNG | `a1acf49b42b792c250876a9d6cba745f949008201d342811c47f27691cbe41fa` |
| PR #37 및 현재 2회 Android 기대 PNG | `e868a3a662bd713abef6b43fb2c8ac4bdc7e098b95938289e6242d3a47ab6836` |
| PR #37 및 현재 2회 실제 PNG, 새 테스트 APK 기준 PNG | `8b040ad2ab76f0a7cdad6e379843a7cef2878b247015dd4f3261e7d37e297c76` |
| 기존 기대 대비 현재 실제 픽셀 마스크 | `7c747fcc3355d9b70db1c4d4eb5ad5ed8a619550d546157a6f0102b7a7fd8d2a` |
| PR #37 실제 대비 현재 실제, 현재 반복 캡처 간 픽셀 마스크 (양쪽 모두 0픽셀) | `093f92b0c092ce7bedfd3e451f4ced6499673b43ac54a068bf1b867817f3a37f` |

`tools/interaction-quality.init.gradle`로 만든 `org.isoron.uhabits.quality` 앱·테스트 APK를 사용했다. 아래 SHA-256은 빌드 파일과 설치본이 각각 일치한다.

| 실행 | 앱 APK SHA-256 | 테스트 APK SHA-256 |
|---|---|---|
| 기존 PNG | `1a25a02f09ba0578f774f5d9c10e09eda6d63136fcde7a1c24da68fc822669cb` | `9ee5f15d5eba81931725f5af161f3f9966118ba2ef1aa889c633df6802a355e2` |
| 새 PNG | `1a25a02f09ba0578f774f5d9c10e09eda6d63136fcde7a1c24da68fc822669cb` | `d23116311c822473e70c5a8b746c83f14153e32807af3998d65a4fe852e6e642` |

새 PNG를 넣은 테스트 APK에서 `testIsInstalled`와 `testRender`는 각각 두 번 통과했다. 근접 계측은 변경 전후 각각 13건 중 11건 통과, 기존 실패 2건, 새 실패 0건이었다. 기존 실패는 `HistoryCardViewTest#testRender`와 `AndroidCanvasTest#testDrawTestImage`의 이미지 단언이며 두 케이스 모두 11/26 보관 실행에서 동일 단언에 실패했다. 각 호출에서 크래시·미완료·요청 후 미실행은 0건이었다. 통계 카드·Canvas 기준 처리 결정은 [PR #44](https://github.com/Polalise/Loop_for_ybh/pull/44)를 따른다. 이번 실행 범위는 위젯 결정과 근접 계측까지다.

최종 `:uhabits-core:jvmTest :uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug --console=plain` 및 `git diff --check`가 성공했다. 표준 Gradle 명령은 로컬 캐시를 사용했고 최종 두 JVM 작업은 `UP-TO-DATE`였다. 로컬 증빙 경로 `F:/DevSpace/Loop_for_ybh/work/historywidget-verified-golden-61/b091c100-ctx_875737436d76/`에 APK 쌍, `device-config.txt`, `build-required-final.log`, `image-metrics.json`, `geometry.txt`, `baseline/`, `repeat/`, `pr37/`, `pr37-vs-dev/`, `candidate/`와 실행 로그를 보관했다.

## 후속 후보 3 HabitCard Ripple과 선택 상태

`origin/dev` `1b85c636`에서 [PR #36](https://github.com/Polalise/Loop_for_ybh/pull/36)의 비교를 이어갔다. 11/26 보관 APK 쌍과 현행 `.quality` 쌍의 DEX 및 컴파일된 리소스를 대조했다. 두 독립 fixture 모두 테스트의 대상 컨텍스트에 `AppBaseTheme`를 설정하고, 그 컨텍스트를 `HabitsActivityTestComponent`와 `HabitCardViewFactory`에 전달한다. 두 앱의 미선택 분기는 `innerFrame.setBackgroundResource(R.drawable.ripple)`을 호출한다. 두 APK의 `ripple.xml`은 내용 레이어에 `?attr/cardBgColor`를 쓰며 `AppBaseTheme`은 이를 `@color/grey_50`으로 정의한다.

현행 독립 fixture의 `ContextImpl` 경로에서는 내용 레이어가 `ColorDrawable`로 로드됐고 색상은 `#FFFAFAFA`였다. 같은 리소스를 `Resources.getDrawable(R.drawable.ripple, null)`로 불러오면 내용 레이어가 null이 되고 11/26과 같은 `RippleDrawable.drawContent:818`에서 NPE가 발생했다. Android 9의 `View.setBackgroundResource`는 View 컨텍스트의 `getDrawable`을 사용한다. `LayerDrawable`은 미해결 레이어 속성을 보존하고 테마 적용 중 다시 해석하며, `RippleDrawable.drawContent`는 mask 이외의 레이어에 바로 `draw`를 호출한다. 보관 조합의 실패 순간에 어느 리소스 상태에서 테마 해석이 건너뛰어졌는지는 보관 로그와 DEX로 특정할 수 없었다. [Android 9 View](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-9.0.0_r1/core/java/android/view/View.java), [LayerDrawable](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-9.0.0_r1/graphics/java/android/graphics/drawable/LayerDrawable.java), [RippleDrawable](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-9.0.0_r1/graphics/java/android/graphics/drawable/RippleDrawable.java)

이미지 비교는 이전 결과를 사용했다. 11/26 보관 실행에서 미선택 3건은 NPE로 이미지 비교에 도달하지 못했고, 선택 대조군은 거리 `0.051473`으로 이미지 단언에 실패했다. PR #36에서는 4건 모두 이미지 단언까지 도달했다. 800×100 PNG의 차이는 일반·모델 변경 각 12,586픽셀, 수치형 13,941픽셀, 선택 15,137픽셀이며 표본식 기댓값은 각각 `0.005206`, `0.005206`, `0.004745`, `0.005081`이다. 기존 기준은 `0.00018`이다. 이번 실행의 Activity PNG는 상태별 draw 증거로 저장했고 기존 이미지 비교는 재호출하지 않았다.

`ListHabitsActivity`에 합성 습관을 띄우고 실제 화면 어댑터가 연결한 카드를 그렸다. Activity는 `AppBaseTheme` 위에 `LoopAScreenLight`를 적용했다. 미선택 카드의 `RippleDrawable`에는 `#FFF7F9FD` 내용 레이어가 있었고, 탭한 뒤 같은 습관 ID로 `ShowHabitActivity`가 재개됐다. 길게 눌러 선택한 카드의 배경은 `routineCompleted`의 `#FFEDF2FF` `ColorDrawable`이었고, 선택 상태에서 탭하자 어댑터의 선택 목록과 카드의 선택 표시가 해제됐다. 두 PNG는 각각 1018×162이며 확인한 배경 픽셀은 위 색상과 일치했다.

`adb devices -l`에서 식별한 읽기 전용 `Loop_UI_API28`(`emulator-5558`)에서 `tools/interaction-quality.init.gradle`로 빌드한 앱과 테스트 APK를 설치했다. API 28·420 dpi·en-US·글꼴 1.0과 비행기 모드, 기본 경로와 adb reverse가 없는 상태를 확인했다. 첫 실행의 Activity 2건은 Activity가 실행 중 인텐트를 비워 `ActivityScenario`가 재개를 인식하지 못했다. 기존 계측과 같은 `startActivitySync`로 바꾼 뒤 집중 3건 모두 통과했다. 최종 실행에서 크래시·실패·미완료·미실행은 각각 0건이다. 전체 계측은 이번 범위에서 실행하지 않았다.

빌드본과 설치본의 SHA-256은 앱 `1ae0fda0c7eb6022694997c5d07ad35c9f760aecd63ee8c7f013bf6af2d82cc5`, 테스트 `8f1d6ffe52b58f2147b639c0153c3bacfaf041900686dcb115319dec79cb5775`로 각각 일치했다. 필수 Gradle 명령과 `git diff --check`는 통과했다. `jvmTest`와 `testDebugUnitTest`는 `FROM-CACHE`였고 `assembleDebug`는 실행됐다. APK 쌍, DEX·리소스 비교, 두 실행 로그와 PNG는 작업 트리의 `work/p2-ripple-theme/`에 보관했다.

## 후속 3번 후보 3 설정의 PC 연결과 미연결 상태

[PR #34](https://github.com/Polalise/Loop_for_ybh/pull/34)는 About 버전 표시에서 멈췄다. [PR #39](https://github.com/Polalise/Loop_for_ybh/pull/39)는 About 진입과 설정 복귀를 복구했으며, `onPreferenceTreeClick`을 직접 호출한 기존 계측에서는 PC 화면 시작 없이 미연결 문구 조회가 실패했다.

`origin/dev` `d6833caf`의 앱과 실제 항목을 누르는 새 테스트를 먼저 실행했다. About에서 돌아와 `SettingsActivity`가 재개된 뒤 Espresso가 설정 목록에서 `PC 연결` 제목으로 행을 찾아 클릭했다. 기준 APK의 `pcConnection` 항목에는 XML 인텐트가 없었고 `SettingsFragment.onPreferenceTreeClick`에도 처리 분기가 없었다. `PcConnectionActivity`는 매니페스트에 등록돼 있었지만 클릭 후 시작 기록이 없었다. 설정 클릭 처리에 기존 `PcConnectionActivity`를 대상으로 하는 명시적 인텐트를 연결했다. 같은 테스트 APK에서 행 클릭 직후 설치 패키지로 향한 인텐트와 `PcConnectionActivity` 시작·재개가 기록됐다. 앱 화면의 `아직 연결하지 않았어요`와 Back 이후 같은 `SettingsActivity`의 재개를 확인했다.

`tools/interaction-quality.init.gradle`로 빌드한 APK 쌍만 `adb devices -l`에서 확인한 일회용 `Loop_Settings_PC_P2_API28`(`emulator-5572`)에 설치했다. API 28, 1080×1920, 420 dpi에서 테스트는 앱 로캘을 `ko-KR`로 설정했다. 비행기 모드에서 기본 네트워크와 IPv4·IPv6 경로, adb reverse가 없었다. 각 실행은 `.quality` 앱 데이터를 비운 미연결 fixture에서 서버 호출 없이 진행했다. 빌드본과 설치본의 SHA-256은 각각 일치했다.

| 실행 | 앱 APK SHA-256 | 테스트 APK SHA-256 |
|---|---|---|
| 수정 전 | `14b178aead8e70deface07829d61676de321f44036bb0eeba0a7047e79c3234a` | `45808bf56be97c7b93dfe1fa36f3ebbeaaaba3041dbc5b27cd211f093687ad52` |
| 수정 후 | `1ae0fda0c7eb6022694997c5d07ad35c9f760aecd63ee8c7f013bf6af2d82cc5` | `45808bf56be97c7b93dfe1fa36f3ebbeaaaba3041dbc5b27cd211f093687ad52` |

| `CommonSurfaceInteractionTest` 메서드 | 수정 전 | 수정 후 |
|---|---|---|
| `settingsInternalLinksUseInstalledPackage` | 기존 PC 미연결 문구 조회 실패 1건 | About 표시·복귀, PC 화면·미연결 문구·복귀 통과 |
| `settingsAboutOpensInstalledActivityAndReturns` | 통과 | 통과 |

새 실패, 크래시, 미완료, 지정 메서드 미실행은 두 실행 모두 0건이다. 전체 계측, 연결 파일 선택·취소 및 실제 동기화는 이번 실행 범위 밖이다. `./gradlew :uhabits-core:jvmTest :uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug --console=plain`과 `git diff --check`가 통과했다. 코어 JVM 테스트는 캐시를 사용했고 Android 단위 테스트와 debug 빌드는 실행됐다. APK 쌍, `route-trace.txt`, 계측 로그, 화면 캡처와 Gradle 로그는 작업 트리의 `work/p2-settings-pc-disconnected/`에 보관했다.
