# dev 통합 및 병합 전 검증 (2026-11-03)

`dev` 4a1f48d5의 21개 추가 커밋을 PR 작업 브랜치에 통합했습니다. 충돌 75개는 승인 A안의 시각 체계와 원격의 동작 보호를 대조해 처리했습니다. 파일별 판단은 [conflict-decisions.json](integration-20261103/conflict-decisions.json)에 있습니다.

## 반영한 동작 보호

- PR 리뷰 P1/P2 네 건(스트리밍 사진 백업, 숫자 원본 정밀도, 분석 ID, 식사 편집 초안) 유지.
- 숫자 팝업의 locale 기반 전체 문자열 파싱, 범위·예약 상태값 검증, 날짜/UUID 대상 복원. 홈 A 입력창은 기존 저장 실패/재시도 동작과 모션을 유지하면서 DialogFragment로 초안을 복원합니다.
- 습관 편집의 삭제된 대상·잘못된 유형 처리, 목표값 검증, 색/빈도/시간/요일 picker listener와 목표 유형 복원.
- 반복 주기 입력 오류는 대화상자를 닫지 않으며, 가로 입력 행 아래에 표시해 그리드를 유지합니다.
- PC 연결 오류·진행 상태의 lifecycle 처리, 서버 DB 식별자 계약, 식사 사진 교체 전 확인과 충돌 데이터 비교 유지.
- 자동화 대상의 보관 필터·대상/동작 복원, 위젯 ID/대상 검증·검색 복원·취소 결과 유지.
- 리포트 직접 날짜 이동과 기록 달력 callback/offset 복원 유지. 이전 Showcase 표현과 충돌한 부분은 A안으로 통일했습니다.
- 원격의 식사 분석 시각 근거 schema/프롬프트 및 원문 생성 프롬프트 provenance 유지.

## 검증 결과

- Android: 단계별 실행에서 **58개 고유 테스트의 최종 결과 모두 통과**. [메서드별 최신 결과](integration-20261103/native-latest-results.json)를 확인할 수 있습니다. 모두 한 APK의 단일 실행 결과라는 뜻은 아닙니다.
- 최신 주요 회귀 실행: 29/29 통과, 131.144초. 이후 주기 오류 그리드·자동화 복원 수정에 영향을 받는 범위를 8/8 재검증, 81.73초.
- core JVM: 284개, 56개 suite, 실패 0.
- 서버: 25개 실행, 24개 통과, 1개 조건부 skip. 실제 유료 분석 호출 없음.
- 기본 debug APK 빌드 및 lint task 실행 성공. lint 보고서에는 **142 Error / 972 Warning**가 남아 있으므로 lint clean으로 표시하지 않습니다. 통합된 레거시 helper의 RestrictedApi 사용 및 AppCompat custom-view 문제는 public API로 수정했습니다.
- 변경된 Kotlin/Java/XML/Python 소스의 whitespace 검사 통과. 원격의 원시 검증 로그와 원문 프롬프트는 byte-exact 지침에 따라 보존했습니다.

초기 실패는 로그에 그대로 남겼습니다. 격리 패키지 guard/구형 시안 선택자와 비동기 OnShow/IME 테스트 동기화를 조정했고, 실제 팝업 테마 오류 및 DialogFragment hierarchy 복원 이후 오류 캡션이 사라지는 회귀를 수정했습니다. 실패를 skip 처리해 통과시키지 않았습니다.

## 검증 격리 및 APK

기존 앱 `org.isoron.uhabits.ybh` 대신 `org.isoron.uhabits.ybh.pr20review` 및 해당 test package를 사용했습니다. 기존 앱 APK/DB는 교체하거나 초기화하지 않았습니다. 테스트 데이터·앱은 검증 후 제거합니다. 기록된 검증 APK와 최종 기본 debug APK의 해시는 [summary.json](integration-20261103/summary.json)에 별도로 기록했습니다. 마지막 빌드에는 A 화면에서 사용하지 않는 레거시 helper 3곳의 public API 정리도 포함되며, 이 변경은 빌드와 lint로 검증했습니다.

주기 오류, 숫자 입력/메모/키보드, 기록 편집의 실제 native 캡처를 함께 확인했습니다. 전체 389개 상태를 새 통합 APK에서 재촬영하거나 픽셀 100% 일치를 재인증한 것은 아닙니다. 이전 373개 앱 캡처와 16개 OS 참조는 과거 APK 이력으로 유지합니다.

## 기존 검증 한계

글리프 2–3px 잔차, SwiftShader 측정 성능 기준 미달, 실기기 60/120Hz·일부 OS/접근성 검증 미완료는 이 통합으로 해결됐다고 주장하지 않습니다. 이번 완료 범위는 코드 리뷰 수정과 dev 충돌 통합 및 위 회귀 검증입니다.
