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

**2026-12-05 · [계측 후속 4번](../TODO.md#p2--계측-테스트--후속-작업) 실행 기록**

`origin/dev` `0459181e`를 기준으로 `tools/interaction-quality.init.gradle`의 `.quality` 앱만 사용했다. 격리 `Loop_UI_API28`(`emulator-5558`, API 28, en-US, 1080×1920, 시작 밀도 420·글꼴 1.0)에서 외부 네트워크와 adb reverse 없이 실행했다. 계측 호출 전 `.quality` 앱 데이터를 초기화하고 테스트가 합성 데이터를 만들도록 했다. 각 실행의 APK 쌍, 설치본과 대조한 해시, 러너 시작·종료 로그는 로컬 `work/p2-behavior-runtime/`에 있다.

| 기록 경로 | 테스트 APK SHA-256 | 실행 결과 |
|---|---|---|
| `attempt-01/` | `4d2dd00ea3d48ea1eb464fcac0a4f8d49f9498a26a400eeaccffa749e84525d4` | 단독 16건과 11/26 상대 순서의 집중 16건이 각각 8건 통과·8건 실패. |
| `attempt-02/` | `ae97d50d6ca7cdeda5f6e3aa2497b41c88614a431b37d6f4ef8a1d33e02dce84` | 수동 백업 수정 후보의 단독 1건을 중단했다. `BackupSteps.kt:77`에서 `UiDevice.executeShellCommand`의 파일 디스크립터 읽기가 막힌 것을 확인했다. 1건 미완료, 예정된 후속 단독 3건과 집중 15건 미실행. 후보 변경은 되돌렸고 진단 로그와 패치를 보관했다. |
| `attempt-02-retained/` | `f5549ab34880b46474534b3a071e938c126bd1daf34a88811ba5be56bc6b687d` | 남긴 수치·자동 백업 수정의 단독 3건은 2건 통과·1건 실패. 기존 대상 11건의 상대 순서와 수치 대조군 2건을 포함한 집중 13건은 12건 통과·1건 실패. 수동 백업 2건과 알람 3건의 반복 실행은 제외했다. |

세 쌍의 앱 APK SHA-256은 모두 `9e514ae18a589a60f1914af376fdfee670175983868ad33a5f87e56bc6956dd2`다. 정상 종료한 호출의 크래시·assumption·ignore·미완료·요청 후 미실행은 모두 0건이다. 필수 Gradle 명령은 성공했다. 코어 `jvmTest`와 Android `testDebugUnitTest`는 `FROM-CACHE`였고 `assembleDebug`는 실행됐다(`build-required.log`). 전체 스위트와 별도 렌더·PC 검증은 후속 범위다.

- **정렬·선택·통계·루틴** — 11/25에서 통과했던 이름 오름차순, 통계 기간 설정값, 루틴 반복 확인은 11/26에서 각각 순서 역전, `expected 0 / actual 2`, `ActivityScenario.close()`의 75초 제한으로 실패했다. 두 보관 실행에서는 선택 버튼 탐색도 실패했다. 현행 단독과 집중 실행에서 이 실패들은 재현되지 않았고, 집중 실행에서 실제 정렬 순서와 선택 UUID, 통계·달력의 원본 행, 루틴 반복 전후의 DB 스냅샷 대조를 통과했다.
- **수치 기록** — 기준 APK 두 건은 `ActivityScenario.launch()`의 `STARTED` 상태에서 시간 초과했다. 수정 APK의 밀도 540·글꼴 1.3에서는 초기 화면에서 `skipBtnNumber`와 `unknownBtnNumber`의 완전 표시 단언이 단독과 집중 실행에서 모두 실패했다. 두 실행에서 저장 전 값과 전날 기록을 캡처했고, 해당 크기의 IME·오류·저장 단계에는 도달하지 못했다. 기본 크기에서는 Skip과 Unknown의 예약값, 소수 셋째 자리·메모, 입력 충돌 방어와 동일 날짜·UUID를 확인했다.
- **백업** — `shouldExportAndImportBackup`은 `BackupTest.kt:52`의 `Yes` 조회에서 먼저 실패했다. 실제 삭제 대화상자에는 `Delete`가 있어 가져오기 검증에는 도달하지 못했다. `shouldExportBackupToPublicFolder`는 `file://`를 주입한 Downloads에서 `DatabaseUtils.kt:82`의 파일 생성 `IOException` 뒤 파일 확인에 실패했다. 합성 DB로 실행한 루틴 내보내기와 복원 대조군은 통과했다. 자동 백업의 고정 `1970-02-10` 기대값은 이름에 실제 시스템 시각을 쓰는 동작에 맞췄고, 최신 5개 보존과 새 백업 파일 확인은 단독·집중에서 통과했다.
- **알람** — 단독·집중 모두 `testSetSystemTime`에서 요청한 연도 2020 대신 기기 연도 2026을 읽었다. 리마인더와 위젯 알람은 예약 단계의 `OK` 기대값에서 `IGNORED`로 실패했다. 로그의 예약값 `1591155900000`은 실제 기기 시각보다 이전이었고, 수신 검증에는 도달하지 못했다.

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
