# Loop · Continuous Loop

사용자가 2026-10-26 선택한 1번 로고를 Android 벡터로 정리했다.

- 시안: `outputs/logo-concepts-20261026/01-continuous-loop.png` (내장 image_gen 생성, 로컬 보관).
- 편집 가능한 심벌: `loop-symbol.svg`, 400 × 240 viewBox. 시안 왼쪽 파란 심벌의 실루엣을 벡터화했다.
- 공통색: 파랑 `#5275FF`, 네이비 `#14254A`, 시작 배경 `#F8FAFF`, 보조 글자 `#60708A`.
- Android: `drawable/ic_loop_symbol.xml`, `ic_loop_splash.xml`, `ic_loop_launcher_foreground.xml`은 같은 pathData를 사용한다.
- 런처: 108dp adaptive icon, 심벌은 중앙 안전 영역에 배치. 파란 명암 배경과 흰 심벌을 분리하고 단색 테마용 레이어도 제공한다. 외곽 모양은 런처가 결정한다.
- 시작: Android 12 이상은 시스템 SplashScreen 속성, Android 9–11은 starting window를 사용한다. 별도 Splash Activity나 의도적인 최소 대기 시간을 추가하지 않는다.
- 첫 데이터 로딩 동안만 앱 내부 시작 화면을 표시한다. 700ms 이후 준비 안내를 표시하고 로딩 성공·실패 시 해제한다. 오류 시 기존 홈의 재시도 Snackbar로 연결한다. 복원·설정 변경·단순 복귀에서는 내부 시작 화면을 반복하지 않는다.
- 심벌은 420ms의 은은한 나타남, 종료는 140ms 페이드로 표현한다. 시스템 애니메이션이 꺼지면 즉시 표시·전환한다. 루프를 따라 선을 그리는 애니메이션은 포함하지 않는다.

이미지 시안은 형태·색감 참고 자료이며, 앱에는 PNG 시안의 글자나 그림자를 잘라 붙이지 않는다. `Loop`와 보조 문구는 크기 조절과 접근성을 지원하는 네이티브 TextView다.
