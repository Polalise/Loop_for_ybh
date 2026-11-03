# 승인 A안·최종 구현 PR 검증 자료

앱373개 상태는 같은 최종 APK에서 수집했으며 OS16개는 별도 참조입니다. 전체 원시 캡처·동영상·APK는 Git에서 제외되는 outputs/design-a-motion-correction-20261103/에 보관하고, 여기에는 주요 비교 이미지와 검증 결과를 포함합니다. coverage.json의 경로는 원래 로컬 아티팩트 기준입니다.

이 자료는 원격 dev 통합 전 APK47de2c8c…의 검증 이력입니다. 원격 dev 통합은 충돌로 중단하고 원상 복구했습니다. 통합 후 빌드·테스트는 실행하지 않았으며, 아래 결과는 현재 작업 브랜치의 기존 검증 이력입니다. 통합 상태는 [PR_INTEGRATION_STATUS.md](PR_INTEGRATION_STATUS.md)를 참고합니다.

주요33개 좌표는 OS 보정 목표1px 이내입니다. 글리프2–3px 차이, 에뮬레이터 프레임 성능 기준 미달, 실기기60/120Hz 미검증은 해결 완료로 표시하지 않았습니다.

| 상태 | 승인 시안 | 실제 native |
|---|---|---|
| 001-home | ![승인](approved/001-home.png) | ![구현](native/001-home.png) |
| 008-project-task-add | ![승인](approved/008-project-task-add.png) | ![구현](native/008-project-task-add.png) |
| 009-project-task-validation | ![승인](approved/009-project-task-validation.png) | ![구현](native/009-project-task-validation.png) |
| 020-category-picker | ![승인](approved/020-category-picker.png) | ![구현](native/020-category-picker.png) |
| 029-workout-memo-empty | ![승인](approved/029-workout-memo-empty.png) | ![구현](native/029-workout-memo-empty.png) |
| 095-color-picker | ![승인](approved/095-color-picker.png) | ![구현](native/095-color-picker.png) |
| 098-reminder-time | ![승인](approved/098-reminder-time.png) | ![구현](native/098-reminder-time.png) |
| 142-home-dark | ![승인](approved/142-home-dark.png) | ![구현](native/142-home-dark.png) |
