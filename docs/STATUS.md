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
