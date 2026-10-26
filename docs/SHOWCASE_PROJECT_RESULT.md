# Showcase 프로젝트 화면 · 2026-10-26

홈 프로젝트 카드에서 보라색 프로젝트 화면을 연다. 승인된 `00-loop-ui-showcase.png`와 제공된 프로젝트 배너·목표 아이콘을 사용했다.

## 실제 동작

- 매일 작업 추가: 이름·설명 입력, 이름 필수 검증, 기존 Habit 모델에 DAILY 루틴으로 저장.
- 기존 루틴 연결: 분류만 프로젝트로 바꾸며 기존 기록·메모·주기를 유지.
- 날짜별 완료 체크·취소와 기존 상세·기록 메뉴 유지. 체크 저장 후 같은 행을 갱신.
- 집중 루틴: 1~1440분 범위의 하루 목표, 실제 집중 시간과 메모 직접 입력. 기존 NumberDialog를 프로젝트 화면에서 바로 열어 기존 목록의 첫 실행 안내가 입력을 가로막는 문제를 해결.
- 최근 7일은 원본 분 단위 기록만 표시. 미기록·건너뜀·미래는 – 표시. 타이머는 구현하지 않음.
- `project` 분류는 첫 추가/연결/동기화 수신 때 기존 테이블에 데이터로 생성. DB 스키마 변경 없음. 서버도 해당 분류를 허용하도록 변경했으며 기존 서버 설치본은 업데이트가 필요.

## 검증

- Android debug / instrumentation APK 빌드 성공: `work/showcase-project-numeric-build.log`.
- ProjectDashboardTest 3개 통과, 39.239초: `work/showcase-project-final-device-tests.log`. 생성 입력 검증과 실제 저장, 완료·재열기·메모 보존·날짜 격리, 집중 루틴 생성 및 실제 숫자/메모 입력, 라이트·다크·130% 글씨에서 버튼 접근을 확인.
- RoutineRepositoryTest 5개 통과. 분류 멱등 생성 및 기존 메모 보존 포함.
- 서버 8개 통과: `work/showcase-project-server-tests.log`. 프로젝트 수치 기록 왕복/재시작 보존 포함. Windows 기본 테스트 실행은 기존 SQLite 연결 GC 지연으로 임시 폴더 정리에 실패했으며, tearDown 직전 gc.collect()를 수행한 실행에서 모든 검증이 통과. 서버 동작을 우회하지 않았음.
- API28 전용 `Loop_UI_API28` / emulator-5558 사용. 다른 채팅의 emulator-5554는 변경하지 않음.
- 테스트 스크린샷은 `outputs/showcase-project/`에 저장. light/dark/large/focus/created/numeric-saved는 명시적 검증용 데이터. 원본 기록 복원 결과와 최종 설치본은 별도 로그/파일로 보존.
- 큰 글씨에서 배너 문구가 어절 중간에서 줄바꿈되어 최종 문구를 ‘목표에 한 걸음’으로 축약. 마지막 변경은 문구와 홈 프로젝트 요약만 포함하며 전달 APK 빌드 및 원본 데이터 화면에서 확인.

## 다음 순서

기존 쇼케이스의 기록·리포트 화면이 남아 있다. 이후 사용자의 반복 요청 규칙에 따라 식사 사진 등록 흐름 시안 → 필요한 에셋 → 화면 구현을 진행한다. 이 단계에서 전체 작업 완료를 선언하지 않는다.

전달 APK: `outputs/showcase-project/Loop-YBH-project-debug.apk`. 최종 빌드: `work/showcase-project-delivery-build.log`. `main.png` / `main-additional.png`는 원본 데이터 복원 후 최종 APK의 빈 프로젝트 상태이며, `work/showcase-project-restore.json`에서 기존 DB·설정 바이트 일치를 확인했다.
