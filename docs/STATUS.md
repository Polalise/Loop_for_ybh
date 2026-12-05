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
- [ ] `lint-baseline.xml`·`design/` 문서의 삭제된 drawable 경로 정리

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

`origin/dev` `0459181e`에 `tools/interaction-quality.init.gradle`을 적용해 `.quality` 쌍을 빌드했다. `adb devices`로 격리 `Loop_UI_API28`(`emulator-5558`) 한 대를 확인했다. API 28, 1080×1920, 420 dpi, en-US, 글꼴 1.0에서 비행기 모드를 사용했고 기본 네트워크 경로와 adb reverse는 없었다. `BaseAndroidTest`는 독립 렌더에 en-US, 밀도·글꼴 배율 2.0의 리소스 설정, 기준일 2015-01-25를 적용한다. 빌드·설치본의 SHA-256은 각각 일치했고 [PR #35](https://github.com/Polalise/Loop_for_ybh/pull/35)의 기준 쌍과도 같았다. 앱은 `9e514ae18a589a60f1914af376fdfee670175983868ad33a5f87e56bc6956dd2`, 테스트는 `4d2dd00ea3d48ea1eb464fcac0a4f8d49f9498a26a400eeaccffa749e84525d4`다.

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
- **HistoryWidget** — 현행 APK는 `PendingIntentFactory.kt:87`의 `TaskStackBuilder.addNextIntentWithParentStack`에서 시작해 `NavUtils`의 부모 조회가 실패한다. 두 케이스가 `HistoryWidgetTest.kt:41`의 `setUp`에서 멈췄다. 현행 병합 manifest의 `.activities.habits.list.ListHabitsActivity`가 `.quality` 아래 클래스로 해석되며, 등록된 클래스는 `org.isoron.uhabits.activities.habits.list.ListHabitsActivity`다. 11/26 APK는 부모 이름에 등록된 전체 클래스명을 넣었다. 해당 보관 PNG 쌍에서는 같은 날짜·셀 배열이 보이고 400×400 중 7,269픽셀이 달랐다. 이 중 6,974픽셀은 차트 영역이다. 기존 무작위 표본식의 기댓값 `0.000200381`은 기준 `0.00018`을 넘고 ±2 px 이동 비교에서도 이동 0이 최소였다. 현행 이미지 생성은 부모 조회 해결 뒤 재개한다.
- **Canvas** — 현행 1000×800 PNG의 차이 678,545픽셀 중 649,371픽셀에서 알파가 달랐다. 배경 표본 실제 RGBA `(26,26,26,128)`, 기대 `(48,48,48,255)`, 실행 거리 `0.010399`, 기준 `0.0005`다. `Canvas.drawTestImage()`가 새 ARGB 비트맵에 반투명 배경을 칠하는 코드가 배경 차이를 설명한다. 빨간 선·노란 도형은 양쪽에서 식별되며 글리프 차이와 기존 불투명 PNG 생성 방식은 미확인이다.
- **HabitCard Ripple** — 11/26의 `testChangeModel`, `testRender`, `testRender_numerical`은 모두 `RippleDrawable.drawContent(RippleDrawable.java:818)`에서 non-mask 자식 drawable의 `draw()` 호출이 NPE로 끝났다. 미선택 분기는 `ripple.xml`의 `?attr/cardBgColor`를 내용 레이어에 쓰고, 선택 대조군은 `selected_box`를 써 이미지 단언까지 도달한다. 내용 레이어가 비어 있던 예외 위치는 확인됐고, 당시 테마가 레이어를 채우지 못한 구체적인 로딩 경로는 남아 있다. 현행에서는 세 케이스와 선택 대조군 모두 `BaseViewTest.kt:59`의 이미지 단언까지 도달했다. `testRender`와 `testChangeModel`의 실제 PNG가 동일해 모델 변경의 화면 반영 여부도 별도 검증이 필요하다. [Android 9 RippleDrawable 소스](https://github.com/aosp-mirror/platform_frameworks_base/blob/android-9.0.0_r1/graphics/java/android/graphics/drawable/RippleDrawable.java)

필수 Gradle 명령은 성공했다. `jvmTest`·`testDebugUnitTest`는 `FROM-CACHE`, `assembleDebug`는 실행됐다. `work/p2-render-ripple/`에 APK 쌍과 설치 해시, 러너·logcat, 실제/기대 PNG, 픽셀 집계, manifest 비교와 Streak 모델 출력을 보관했다. 현행 위젯 렌더가 준비 단계에 막혀 5번 체크를 보류한다. 이미지와 비교 기준의 변경은 각 렌더 계약 확인 이후에 판단한다.
