# Loop 앱 아이콘·시작 화면

2026-10-26. 사용자가 선택한 1번 연속 루프 로고를 적용했다.

## 구현

- 공통 벡터 실루엣: `design/assets/logo-v1/loop-symbol.svg`와 Android symbol/splash/launcher foreground의 pathData가 동일하다. PNG 시안을 앱 화면에 붙이지 않는다.
- 파란 명암 배경·흰 루프의 adaptive launcher icon, roundIcon, 단색 테마 레이어.
- 시작 화면: 밝은 배경, 파란 루프, 네이비 `Loop`, 한국어 보조 문구. 700ms 이상 준비 중일 때만 하단 안내를 표시한다.
- 첫 데이터 로딩 성공·실패 모두 시작 화면을 해제한다. 오류는 기존 홈 재시도로 이어지며 복원·단순 앱 복귀에는 내부 시작 화면을 반복하지 않는다. 알림 권한 요청은 시작 화면 종료 뒤로 미룬다.
- 420ms 심벌 나타남·140ms 화면 전환. 시스템 애니메이션 끄기를 존중하며 최소 표시 시간을 강제하지 않는다. 선을 따라 그리는 효과는 포함하지 않는다.
- Android 12 이상 시스템 SplashScreen 속성, Android 9–11 starting window를 설정했다.

## 산출물

- 설치용 debug APK: `outputs/loop-branding-20261026/Loop-YBH-branding-debug.apk`
- 아이콘 렌더링: `outputs/loop-branding-20261026/launcher-icon.png`
- 시작 화면 컴포넌트: `outputs/loop-branding-20261026/startup-phone.png`
- 글꼴 1.3배·애니메이션 끄기: `outputs/loop-branding-20261026/startup-large-text.png`

시작 화면 캡처는 테스트에서 화면을 잠시 유지해 얻은 컴포넌트 미리보기다. 실제 실행 시간을 측정한 캡처는 아니다. 앱에는 캡처를 위한 대기를 추가하지 않았다.

## 검증

- PR은 `origin/dev` 기준 별도 작업 트리에서 아이콘·시작 화면 변경만 분리했다.
- 코어 JVM 테스트 278개, Android JVM 테스트 9개, 앱·테스트 APK 빌드가 통과했다. 실패·오류·건너뜀은 0개다.
- 앱 복원·복귀 시 알림 권한 준비 확인은 resume dispatch 뒤에 실행하도록 main queue에 게시한다. 첫 로딩 종료 콜백과 RESUMED 상태 검사를 유지한다.
- `LoopBrandingTest`: 2개 통과. 첫 로딩 해제, Activity 재생성·복귀, adaptive icon 렌더링, 문구 실제 표시·잘림을 확인했다. `work/loop-brand-reviewed-tests.log`.
- 동일 컴포넌트 테스트를 글꼴 1.3배·애니메이션 0으로 재실행해 1회 통과. `work/loop-brand-reviewed-large-tests.log`.
- API 28 에뮬레이터, 1080×1920, density 480. 글꼴·애니메이션 설정은 실행 전 값으로 복원했다. DB를 초기화하거나 테스트용 루틴으로 교체하지 않았다.
- PR 분리본은 새 API 28 기기(1080×1920, density 420)에서도 실행 테스트 2개와 글꼴 1.3배·애니메이션 0 검사를 통과했다. 런처 alias의 cold start는 `Status: ok`였으며 Activity가 RESUMED 상태이고 AndroidRuntime 충돌 로그가 없음을 확인했다.
- 벡터 pathData 일치 확인, `git diff --check` 통과.
- Android 12 이상 설정은 컴파일 검증만 수행했다. 해당 OS의 시스템 스플래시·Android 13 이상 알림 권한 대화상자·실물 기기·TalkBack 검증은 포함하지 않는다.

## 빌드 재현

JDK 17과 Android SDK 경로를 설정한 PowerShell에서 저장소 루트를 기준으로 실행한다.

```powershell
& .\gradlew.bat :uhabits-core:jvmTest :uhabits-android:testDebugUnitTest :uhabits-android:assembleDebug :uhabits-android:assembleDebugAndroidTest --max-workers=2 --console=plain
```

`work`와 `outputs`는 기존 .gitignore 대상이며, 편집 가능한 로고와 앱 리소스·소스·테스트·이 문서는 프로젝트 파일이다.
