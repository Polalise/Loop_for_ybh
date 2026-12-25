# Loop YBH

[Loop Habit Tracker](https://github.com/iSoron/uhabits)를 기반으로 만든 개인용 Android 루틴 관리 앱입니다. 운동·식단·생활 습관을 빠르게 체크하고, 날짜별 기록과 메모를 관리합니다. 이 저장소는 공식 Loop와 별도로 개발하는 커스터마이징 프로젝트입니다.

## 주요 기능

- **오늘 루틴**: 분류별 필터, 빠른 완료 체크, 루틴 상세 화면과 날짜별 메모
- **주 4일 운동 프로그램**: 월·화·목·토의 상체/하체 프로그램과 회복일 안내
- **기존 습관 기록**: 반복 주기, 수치형 목표, 점수·통계, 알림과 위젯
- **백업·복원**: 습관 DB 백업과 CSV 내보내기, 식사·사진 JSON 백업과 복원
- **PC 양방향 동기화**: HTTPS API, 오프라인 기록, 변경 이력, 충돌 시 앱/PC 내용 선택
- **네이티브 UI**: Kotlin Android Views와 Material Components 기반이며, 앱 화면과 앱이 제공하는 팝업·선택·입력 화면은 [사용자 승인 A안](DESIGN.md)을 현재 시각 기준으로 따릅니다.

식사 사진 분석·칼로리 기록은 [식사 기능 안내](docs/MEAL_ANALYSIS.md)를 참고하세요. 생활 관리에서 동의 후 [Health Connect 걸음 수](docs/HEALTH_CONNECT_STEPS.md)를 확인할 수 있습니다. 식단·생활 루틴 추가는 후속 계획입니다. 자세한 범위는 [TODO](TODO.md)를 확인하세요.

## 개발 환경

| 항목 | 설정 |
| --- | --- |
| JDK | 17 |
| Android SDK | compile / target 36, 최소 API 28 (Android 9) |
| Gradle | 저장소의 Wrapper 사용 |
| PC 서버 | Python 3.10 이상, `server/requirements.txt` |
| 앱 ID | debug·localRelease: `org.isoron.uhabits.ybh` |

YBH 앱은 debug 빌드와 같은 앱 ID·서명을 쓰는 **localRelease 빌드**(R8·리소스 축소, 약 11MB)로 설치하는 것을 권장합니다. debug 빌드로 설치한 앱 위에 데이터를 유지한 채 업데이트됩니다. release 빌드의 앱 ID는 원본 `org.isoron.uhabits`이므로 공식 앱과 함께 사용할 때는 쓰지 마세요.

**서명 키.** 휴대폰 앱은 이 PC의 `~/.android/debug.keystore`로 서명되어 있습니다. 다른 키로 서명한 APK는 업데이트로 설치되지 않고, 앱을 지우고 다시 설치하면 앱 기록이 사라집니다.
- debug·localRelease 빌드는 `ANDROID_USER_HOME`과 상관없이 이 파일로 서명합니다. 다른 위치의 키는 `LOOP_YBH_KEYSTORE` 환경변수로 지정합니다.
- `assembleLocalRelease`는 키 파일이 없거나, 인증서가 설치된 앱의 지문(`gradle.properties`의 `loop.ybh.signerSha256`)과 다르면 빌드를 멈춥니다.
- 이 키 파일은 앱의 신원입니다. 다른 디스크에 따로 백업해 두세요. 다른 PC에서 빌드할 때는 이 파일을 복사해 씁니다.

## 앱 빌드

```powershell
git clone https://github.com/Polalise/Loop_for_ybh.git
cd Loop_for_ybh
.\gradlew.bat :uhabits-android:assembleDebug
```

Android Studio에서 저장소 루트를 열어 JDK 17과 SDK 경로를 설정할 수 있습니다. 로컬 SDK 경로가 담긴 `local.properties`는 Git에 포함하지 않습니다.

빌드 결과: `uhabits-android/build/outputs/apk/debug/uhabits-android-debug.apk`

설치용 축소 빌드는 `.\gradlew.bat :uhabits-android:assembleLocalRelease`로 만들고, 결과는 `uhabits-android/build/outputs/apk/localRelease/uhabits-android-localRelease.apk`입니다.

Linux/macOS에서는 `./gradlew :uhabits-android:assembleDebug`를 사용합니다. 자세한 환경 설정은 [빌드 안내](docs/BUILD.md)를 참고하세요.

## PC 없이 식사·사진 백업과 복원

휴대폰에서 **생활 관리 → 식사 사진·칼로리 기록 → 상단 더보기(식사 관리)**를 엽니다.

1. **식사·사진 백업 내보내기**를 누르고 저장 위치를 선택합니다. JSON 파일에는 앱에 저장된 식사 기록과 첨부 사진이 포함됩니다.
2. **식사 백업 복원**을 누른 뒤 **백업 파일 선택**에서 내보낸 JSON 파일을 엽니다. 백업에만 있는 식사는 추가하고, 같은 식사 ID의 내용은 백업 내용으로 교체합니다. 백업에 없는 식사와 기존 습관은 그대로 유지합니다.

앱의 SQLite 내보내기는 습관 DB용이며, Android 자동 백업도 식사 DB를 제외합니다. PC 서버를 이용하는 경우 중앙 SQLite 백업에는 PC에 동기화된 식사와 사진이 포함됩니다. [식사 저장·동기화·백업 상세 안내](docs/MEAL_ANALYSIS.md#저장동기화백업)

## PC 동기화 서버

저장소 루트의 PowerShell에서 실행합니다.

```powershell
python -m pip install -r server/requirements.txt
.\server\start.ps1
```

같은 네트워크의 휴대폰에서 연결하려면 `-Lan` 옵션으로 시작합니다. 연결 파일 가져오기, 방화벽 설정, 백업과 중지는 [서버 안내](server/README.md)에 정리했습니다. 앱을 단독으로 사용할 때는 서버가 필요하지 않습니다.

PC로 못 간 식사는 오늘 화면이 동기화할 때마다 다시 보냅니다.

`server/data/`의 실제 DB·백업·연결 파일·서버 개인키는 Git에 올리지 않습니다. `work/`, `outputs/`, 로컬 설정과 빌드 결과물도 제외합니다. 테스트용 DB fixture는 소스에 포함됩니다.

## 검증

서버 테스트:

```powershell
python -m unittest discover -s server -v
```

Android JVM 테스트:

```powershell
.\gradlew.bat :uhabits-android:testDebugUnitTest :uhabits-core:jvmTest
```

에뮬레이터를 연결한 Android 계측 테스트(테스트 전용 `.quality` 앱 ID):

```powershell
.\gradlew.bat -I tools/interaction-quality.init.gradle :uhabits-android:connectedDebugAndroidTest
```

GitHub Actions(`.github/workflows/ci.yml`)는 `dev` 대상 PR과 `dev` push마다 서버 테스트, 위 JVM 테스트, `assembleDebug`를 실행합니다. 에뮬레이터 계측 테스트는 CI에서 돌리지 않으므로 로컬에서 실행합니다.

계측 테스트는 끝나면 대상 앱을 제거하고 일부 테스트는 PC 연결을 해제합니다. 실사용 `.ybh` 앱이 대상이면 Gradle이 실행을 막습니다. 실사용 앱이 설치된 휴대폰이 아니라 격리 에뮬레이터에서 실행하세요.

기존 개발 문서에는 API 28 에뮬레이터 검증 결과가 기록되어 있습니다. 실제 휴대폰의 PC 연결 검증과 건강 데이터 연동은 남아 있습니다. 개발 기록과 현재 상태는 아래 문서를 참고하세요.

## 프로젝트 구조와 문서

| 경로 | 내용 |
| --- | --- |
| `uhabits-android/` | Android 화면, 알림, 위젯과 PC 동기화 클라이언트 |
| `uhabits-core/` | 습관 모델, 통계, DB와 마이그레이션 |
| `server/` | Python HTTPS 서버, 중앙 SQLite와 관리 도구 |
| [PRODUCT.md](PRODUCT.md) | 제품 목적과 제약 |
| [DESIGN.md](DESIGN.md) | UI 디자인 기준 |
| [ROADMAP.md](ROADMAP.md) | 구현 단계와 검증 기록 |
| [TODO.md](TODO.md) | 후속 작업 |
| [운동 루틴](docs/주%204일%20홈트레이닝%20운동%20루틴.md) | 주 4일 운동 프로그램 |

## 원본 프로젝트와 라이선스

원본: [iSoron/uhabits](https://github.com/iSoron/uhabits) — Loop Habit Tracker

Copyright (C) 2016–2025 Álinson Santos Xavier 및 원본 프로젝트 기여자.

원본의 Git 이력과 저작권 고지를 보존합니다. 이 프로젝트는 GNU GPL v3 또는 이후 버전 조건으로 배포됩니다. 상세 조건은 [LICENSE.txt](LICENSE.txt), 포함된 라이브러리의 고지는 [NOTICE.md](NOTICE.md)를 확인하세요. 공식 Loop의 스토어 배포본과 이 커스텀 앱의 기능·배포 상태는 다를 수 있습니다.

### Showcase 프로젝트 화면
홈의 프로젝트 카드에서 매일 작업을 추가하거나 기존 루틴을 연결할 수 있다. 집중 루틴의 하루 목표를 정한 뒤 실제 집중한 시간을 분 단위로 기록한다. 기존 PC 서버 설치본은 `project` 분류를 허용하는 이번 서버 코드로 업데이트해야 새 프로젝트 루틴을 동기화할 수 있다.

### Showcase 리포트
홈 하단 기록 탭에서 주간·월간·전체 리포트를 확인한다. 직접 남긴 루틴 기록의 목표 달성률, 요일별 상태와 개별 루틴 상세 기록을 제공하며 보관한 루틴을 포함해 볼 수 있다. 사진 분석 결과는 이 루틴 통계에 포함하지 않는다.

### Showcase 식사 사진 등록
생활 관리에서 식사 기록을 열고 사진을 촬영하거나 앨범에서 선택한다. 메뉴와 양을 확인·수정한 후 저장하며 확인 전 초안은 합계에서 제외된다. 사진 없이 직접 입력할 수도 있다. 백업·PC 동기화 등 관리는 상단 더보기에서 접근한다. 구현·검증 결과는 [식사 사진 등록 UI](docs/SHOWCASE_MEAL_PHOTO_RESULT.md)에 정리했다.
