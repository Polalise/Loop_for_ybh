# 프로젝트 상태

마지막 갱신: 2026-11-09

## 인프라
| 항목 | 값 |
|---|---|
| 저장소 | Polalise/Loop_for_ybh (기본 브랜치 `dev`, `upstream` = iSoron/uhabits) |
| 빌드 | JDK 17 · AGP 8.9.2 · Kotlin 2.3.20 · compile/target 36 · min 28 |
| 설치용 빌드 | `assembleLocalRelease` → `org.isoron.uhabits.ybh`, `~/.android/debug.keystore` 서명 |
| 로컬 도구 | `work/`(JDK·SDK·Gradle 캐시·AVD), Git 제외 |
| CI | 없음 |

## 마지막 머지 PR
- #26 동기화 대량 삭제·PC 복원 역전파 차단 (이슈 #24, 리뷰 P0-1) — 앱 DB 교체·PC revision 역행·대량 삭제 시 정지 후 선택, 서버 409 거부, `manage.py history/restore`
- #25 localRelease 빌드·R8 축소·미사용 의존성 제거 (이슈 #22) — APK 36.0MB(debug) → 10.7MB
- #23 폰트 서브셋·noCompress·assets 제외 (이슈 #21) — 홈 화면 PSS 97MB → 44MB

## 다음 작업
### P1
- [ ] 실기기에서 debug 설치본 위에 localRelease 업데이트 설치 확인(데이터 유지)
- [ ] PC 서버를 #26 코드로 재시작한 뒤 앱 업데이트(이전 서버는 `confirm_bulk_delete`를 400으로 거부)
- [ ] 전체 리뷰 P1 잔여: 동기화 중 `modelLock` 보유로 저장 유실(P1-1) · TLS 핸드셰이크가 accept 스레드에서 서버 전체 정지(P1-2) · 식사 `all()` 전체 사진 로딩 OOM(P1-3) · 복원 실패도 커밋(P1-4) · 400 응답 pending 고착(P1-5) · README 계측 명령이 실사용 `.ybh` 대상(P1-6)
### P2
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
| `PcSyncTest.todayCheckRemainsUsableWhenPcIsOffline` | #26 이전부터 실패. 홈 화면 변경 뒤 테스트 선택자가 체크 버튼을 찾지 못함 |
| 계측 테스트 실행 | `-I tools/interaction-quality.init.gradle`(앱 ID `.quality`)과 격리 에뮬레이터에서만 실행 |
