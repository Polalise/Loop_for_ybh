# 수치 입력·메모 복구·충돌 비교

기준 시안은 [수치 입력](../design/interaction-concepts-v1/01-number-entry.png), [메모 실패](../design/interaction-concepts-v1/02-memo-save-failure.png), [동기화 충돌](../design/interaction-concepts-v1/03-sync-conflict.png)이다. 세 창에만 [새 인터랙션 리소스](../design/assets/interaction-v1/README.md)를 적용한다.

## 동작

- Today의 프로젝트 집중 시간·생활 수치·상세 수치 입력은 이름·날짜·단위·선택 메모와 저장/취소를 제공한다. `NumberDialog`의 기존 소수 셋째 자리, 잘못된 값/예약값 검증, UUID/날짜 대상, 언어별 소수 구분자 및 재생성 후 복원 로직을 재사용한다. 새 외형은 `interactionStyle`을 지정한 Today 경로에만 적용한다. 이 경로에서 취소는 값을 저장하지 않는다. 기존 목록·위젯의 메모 닫기 의미와 특수값 버튼은 유지한다.
- 메모 실패는 입력을 보존하고 저장 버튼 가까이에 지속 오류 설명과 `다시 저장`을 표시한다. 기존 날짜·건너뜀 상태·메모와 상세 탭을 유지한다.
- PC 충돌은 실제 합치기 단계의 앱/PC 레코드를 복사해 비교한다. 상태·메모·삭제 및 변경한 습관 필드를 표시한다. 선택 전 적용은 비활성화하고 보류할 수 있다. 프로토콜에 수정 시각이 없으므로 시각을 만들어 넣지 않는다. 합치기 선택의 범위·서버 신원 검증·프로토콜·DB 스키마는 유지한다.
- 48dp 이상 행동 영역, 테마별 리소스, IME 인셋과 본문 스크롤을 사용한다. 기존 홈·프로젝트 배치, 식사 기능, 런처 변경은 포함하지 않는다.

## 실제 화면

| 수치 입력 | 메모 저장 실패 | 충돌 비교 |
|---|---|---|
| ![수치 입력](images/interaction-ui/number.png) | ![메모 실패](images/interaction-ui/memo.png) | ![충돌 비교](images/interaction-ui/conflict.png) |

API28, 1080×1920, density 480에서 캡처했다. 예시 데이터는 격리된 테스트 데이터다. 시안 구현 체크리스트는 배치 30·글자/문구 20·컴포넌트/상태 20·색/표면 15·동작 15점으로 평가했다. 수치 89·메모 93·충돌 90점이며 픽셀 유사율이 아니다. 폰 외곽·OS 키보드 그림·실행 날짜를 제외하고 실제 화면 비율에 따른 공간 차이를 감점했다. 입력/버전 내용 잘림과 조작 실패는 통과시키지 않았다.

## 검증

- `assembleDebug`, `assembleDebugAndroidTest`, Android 단위 9개, 코어 JVM 283개 통과.
- 별도 `org.isoron.uhabits.quality` 앱에서 네이티브 검증 24개 통과: 새 컴포넌트 5개, 기존 수치 정밀도 14개, 재생성/대상 복원 2개, 프로젝트 생성·저장 및 과거 날짜 메모 회귀 각 1개, 실제 로컬 TLS 충돌 왕복 1개.
- 메모 저장 실패는 임시 DB 트리거로 재현하고 제거했다. 선택한 PC 값/메모가 앱에 적용되는 것까지 실제 요청 경로로 검증했다. 테스트 픽스처는 끝나면 자체 기록과 연결을 정리한다.
- 어두운 테마·글자 130%의 충돌 행동 가시성을 확인했다. 실제 폰, TalkBack 실사용, API31 이상 및 릴리스 서명은 검증하지 않았다.

검증 앱은 `./gradlew -I tools/interaction-quality.init.gradle :uhabits-android:assembleDebug :uhabits-android:assembleDebugAndroidTest`로 만든다. 계측 테스트는 일반 `.ybh` 앱에서 실행하지 않는다. TLS 테스트는 `python tools/interaction_sync_fixture.py`와 `adb reverse tcp:18766 tcp:18766`, 생성된 `work/interaction-sync-fixture/connection.json`을 `/data/local/tmp/loop-interaction-connection.json`으로 전달한 격리 에뮬레이터에서 실행한다. 이 서버는 loopback에만 바인딩하고 외부 모델 API를 호출하지 않는다. 인증서는 로컬에서 생성되며 저장소에 포함하지 않는다.
