"""Attach verified, scoped completion evidence to the existing 389-screen local review.

Usage: python tools/annotate_design_remediation.py REVIEW_DIRECTORY EVIDENCE_DIRECTORY
Run only after test-results.json records a successful final result. Original scores/images stay intact.
"""
import html
import json
import pathlib
import re
import shutil
import sys

review, evidence = map(lambda p: pathlib.Path(p).resolve(), sys.argv[1:3])
result = json.loads((evidence / "test-results.json").read_text(encoding="utf-8"))
assert result["failed"] == 0 and result["passed"] >= 47, "Unverified changes must not be marked complete"
page = review / "index.html"
source = page.read_text(encoding="utf-8")
match = re.search(r'(<script id="data" type="application/json">)(.*?)(</script>)', source, re.S)
data = json.loads(match.group(2))
by_id = {x["id"]: x for x in data}
changes = []


def annotate(ids, title, description, image, steps, issue_ids=(), status="complete"):
    screenshot = evidence / "design-remediation" / f"{image}.png"
    assert screenshot.is_file(), screenshot
    relative = pathlib.Path(__import__("os").path.relpath(screenshot, review)).as_posix()
    for id_ in ids:
        assert id_ in by_id, id_
        if by_id[id_].get("fix", {}).get("design_revision") in ("unified-input-015", "workout-concepts-v1", "popup-unification-v1", "screen-redesign-v2"):
            continue
        by_id[id_]["fix"] = {
            "date": "2026-10-28", "status": status, "title": title,
            "description": description, "image": relative, "steps": steps,
            "evidence": "../ui-remediation-20261028/index.html", "issue_ids": list(issue_ids),
            "scope": "동일 공통 컴포넌트의 대표 실행 검증입니다. 원본 캡처와 데이터·테마·날짜·펼침 상태가 다를 수 있습니다.",
        }
    changes.append({"title": title, "capture_ids": list(ids), "issue_ids": list(issue_ids), "image": relative, "status": status})


annotate(["118n-day-number", "118n-day-number-no-keyboard"], "기존 달력 수치 입력의 문맥",
         "루틴명·기록 날짜·단위를 추가했습니다. 기존 상태 선택과 메모 닫기 동작, 소수 정밀도는 유지합니다.",
         "23-legacy-number-context", "전체 기록 → 수치형 루틴 → 기록 달력 → 날짜 → 수치 입력", ["A01"])
annotate(["008-project-task-add", "009-project-task-validation", "012-focus-add", "013-focus-validation"],
         "프로젝트 입력 오류 안내", "작업 이름과 집중 목표 오류를 필드 아래에 지속 표시합니다. 값을 수정하면 해당 오류가 해제되며, 잘못된 입력은 저장하지 않습니다.",
         "02-focus-validation", "홈 → 프로젝트 → 매일 작업 추가 또는 집중 루틴 추가 → 빈 값/0 입력 → 추가", ["B02"])
annotate(["059-meal-title-editor", "060-meal-title-validation", "073b-food-grams-validation", "073c-food-density-validation"],
         "식사 입력 오류 안내", "식사 이름·음식 양·칼로리 오류를 필드 아래에 표시합니다. 다음 필드를 가리는 오류 말풍선을 제거하고 재생성 후 오류·입력값 복원을 검증했습니다.",
         "05-food-grams-validation", "식사 기록 → 식사 열기 → 음식 수정 → 허용 범위를 벗어난 양/칼로리 → 반영", ["B02"])
annotate(["166-meal-conflict"], "식사 동기화 충돌 비교",
         "앱·PC의 날짜·제목·저장 상태·음식·양·칼로리·메모·사진 포함 여부를 비교합니다. 버전 선택 전 적용을 비활성화하고, 보류 시 두 기록을 유지합니다. 삭제 상태도 표시합니다.",
         "09-meal-conflict-comparison", "식사 관리 → PC 동기화 → 동일 식사 충돌 → 앱/PC 비교 → 버전 선택 → 선택한 식사 적용 (또는 나중에 결정)", ["A09"])
annotate(["075-meal-review", "082-meal-saved-edit", "169-meal-analysis-review", "169-analysis-review-page-02"],
         "음식 검토 우선 배치", "음식이 있는 검토 단계에서 사진을 기본으로 접어 첫 음식과 수정 동작을 먼저 보여줍니다. 사진 보기·바꾸기와 전체 FIT_CENTER 표시, 고정 합계·저장은 유지합니다.",
         "03-meal-review", "식사 기록 → 분석 또는 직접 입력한 식사 열기 → 음식 검토 (사진은 식사 사진 보기)", ["A08"])
error_ids = [x["id"] for x in data if x["id"].startswith("170-analysis-error-")]
annotate(error_ids + ["071-meal-analysis-unconfigured"], "분석 실패와 이전 결과 구분",
         "처리 중과 실패를 문구·색으로 구별합니다. 실패한 재분석에 기존 음식이 남아 있으면 합계 가까이에 이전 결과임을 표시합니다. PC 설정·직접 입력·확인 후 재시도를 제공하며 사진·기존 결과·요청 ID를 보존합니다. 유료 요청을 자동 재시도하지 않습니다.",
         "07-analysis-error-previous-result", "음식이 있는 식사 → 새 분석 요청 → 전송 확인 → 실패 → 이전 합계 안내 / 분석 다시 시도·전송 확인", ["A06", "A13"])
annotate(["001-home", "142-home-dark", "147-home-black", "150-home-future", "172-home-empty"],
         "홈 바로 체크 이동", "영역 카드·배너 앞에 루틴 바로 체크 버튼을 추가해 현재 날짜의 루틴 목록으로 이동합니다. 승인된 카드·배너와 날짜별 기록 의미는 유지합니다.",
         "24-home-quick-check", "홈 → 루틴 바로 체크", ["A03"])
annotate([x["id"] for x in data if x["family"] == "workout"], "공통 운동 상세의 정보 위계",
         "스크롤 중에도 고정 제목에 실제 루틴명을 유지합니다. 수행 방법을 문단으로 나누고 휴식·수행 방법을 구분했으며 펼침 제목의 크기·굵기·간격을 보강했습니다. 원문과 기록·메모는 보존합니다.",
         "11-workout-guidance", "홈 → 루틴 바로 체크 → 운동 루틴 → 운동 안내 → 동작/안내 제목 펼치기", ["A07"])
annotate(["019-project-row-menu", "027-record-status", "181-save-retry-menu"], "기록·관리·복구 메뉴 구분",
         "기록 상태는 2열로 줄이고 루틴 관리와 제목으로 구분합니다. 저장 실패가 있을 때만 복구 행동을 맨 위에 배치합니다. 대표 검증은 일반 기록 메뉴이며 실패 복구는 동일 렌더러를 공유합니다.",
         "12-grouped-record-menu", "홈/프로젝트 → 루틴의 기록과 분류 메뉴 → 기록 상태 또는 루틴 관리", ["A17"])
annotate([x["id"] for x in data if x["family"] == "report"], "리포트 기간 이동·상태 범례",
         "이전/다음 기간 화살표와 가까운 범례의 기존 반영을 확인했습니다. 날짜 범위를 누르면 달력에서 원하는 날짜의 기간으로 바로 이동합니다. 기록 집계와 보관 포함 의미는 유지합니다.",
         "15-report-legend", "기록 → 주간/월간/전체 → 날짜 범위를 눌러 달력 이동 또는 이전/다음 기간", ["A04", "A05", "A11"])
annotate(["022-task-records", "026-record-legend", "154-project-state-1", "154-project-state-2", "154-project-state-3"],
         "기록 표 가까이에 상태 설명", "최근 7일 기록 표 바로 아래에 완료·미완료·건너뜀·미기록·미래의 기호 설명을 상시 표시합니다. 원래의 자세한 범례도 유지합니다.",
         "28-record-state-key", "루틴 상세 → 기록·메모 → 최근 기록 표", ["A11"])
annotate([x["id"] for x in data if x["family"] == "life"] + ["017-project-focus-saved"],
         "추이의 실제 값 표시", "생활 걸음 수 막대에 실제 값을 표시하고 미기록을 대시로 구별합니다. 프로젝트의 날짜별 분 단위 값은 최신 구현에서 표시됨을 확인했습니다. 통계나 목표 판정은 바꾸지 않습니다.",
         "25-lifestyle-exact-values", "홈 → 생활 관리 → 최근 7일 걸음 수 / 프로젝트 → 집중 시간의 최근 7일", ["A10"])
annotate(["111-habit-statistics", "118n-numeric-statistics"], "긴 설명 접기·점수 차트 가독성",
         "긴 원문을 5줄로 접고 전체 보기·접기를 제공해 통계 접근을 단축합니다. 점수 차트 축 라벨은 최대 12sp와 높은 대비로 보강했습니다. 다른 차트·설정의 모든 밀도 문제를 해결한 것은 아닙니다.",
         "29-legacy-statistics-labels", "전체 기록 → 루틴 상세 → 설명 전체 보기/접기 → 점수 차트", ["A12"], status="partial")
annotate(["163-pc-configured"], "연결 직후 기본 행동 확인", "최신 구현에 이미 반영된 동일 Activity의 버튼 갱신을 검증했습니다. 연결 후 지금 동기화를 강조하고 연결 파일 다시 열기는 보조 동작으로 전환합니다.",
         "27-pc-configured-primary-action", "PC 연결 → 연결 파일 열기 → 가져오기 완료 후 현재 화면에서 지금 동기화 확인", ["A14"])
annotate([x["id"] for x in data if x["family"] == "frequency"], "반복 주기 입력 터치 크기 확인",
         "최신 구현의 숫자 입력란 48dp 높이와 잘못된 값 저장 차단을 에뮬레이터에서 확인했습니다. 기본 오류 말풍선의 형태는 이번 수정 범위에 포함하지 않습니다.",
         "16-frequency-48dp", "루틴 반복 설정 → 반복 주기 → 숫자 입력", ["B03"])
annotate(["087-intro-1", "088-intro-2", "089-intro-3"], "현재 Loop 온보딩",
         "현재 Loop 심벌과 승인된 운동·프로젝트 에셋, 날짜별 기록·리포트 흐름으로 안내를 갱신했습니다. 모든 페이지의 건너뛰기·이전·다음과 재생성 후 단계 복원을 제공합니다.",
         "17-intro-first", "첫 실행 안내 → 다음 → 다음 → 시작하기 (각 단계에서 건너뛰기 가능)", ["A15"])
annotate([x["id"] for x in data if x["family"] == "credits"], "현재 로고·접는 크레딧",
         "정보 화면의 심벌을 현재 Loop로 바꿨습니다. 개발자·번역자 목록은 펼쳐 볼 수 있게 정리하고 이름·기존 링크·버전 및 개발자 모드 동작을 보존합니다.",
         "21-about-expanded-credits", "앱 정보 → 개발자 또는 번역자 · 펼치기 → 기존 기여자 목록", ["A15", "A18"])

backup = review / "index.before-remediation-20261028.html"
if not backup.exists():
    shutil.copy2(page, backup)
source = source[:match.start(2)] + json.dumps(data, ensure_ascii=False) + source[match.end(2):]
if "function renderFix(x)" not in source:
    function = r'''function fixLabel(x){return x.fix?.status==='partial'?'부분 개선':'수정 완료'}
function renderFix(x){if(!x.fix)return '';let f=x.fix;return `<section class="panel fixed-panel"><h3>${esc(fixLabel(x))} · ${esc(f.date)}</h3><p><strong>${esc(f.title||'인터랙션 개선')}</strong></p><p>${esc(f.description)}</p><p>${f.pr?`<a href="${esc(f.pr)}" target="_blank" rel="noopener">PR #15 · dev 머지 완료</a>`:`<a href="${esc(f.evidence)}" target="_blank" rel="noopener">로컬 구현·에뮬레이터 검증 결과</a>`} · <a href="${esc(f.image)}" target="_blank" rel="noopener">수정 후 대표 캡처 확대</a></p>${f.steps?`<p><strong>수정 후 여는 조작</strong> · ${esc(f.steps)}</p>`:''}<p class="meta">아래 기존 캡처와 점수는 수정 전 평가입니다. ${esc(f.scope||'수정 후 이미지는 동일 컴포넌트의 대표 검증 화면입니다.')} 모든 개선 제안이 해결되었다는 뜻은 아닙니다.</p><a href="${esc(f.image)}" target="_blank" rel="noopener"><img class="fixed-preview" src="${esc(f.image)}" alt="수정 후 대표 에뮬레이터 캡처"></a></section>`}
'''
    source = source.replace("function show(id,hash=true)", function + "function show(id,hash=true)")
    source = re.sub(r'\$\{x\.fix\?`<section class="panel fixed-panel">.*?</section>`:\'\'\}', '${renderFix(x)}', source, flags=re.S)
    source = source.replace("수정 완료 · PR #15</span>'", "'+esc(fixLabel(x))+' · '+(x.fix.pr?'PR #15':'에뮬레이터 확인')+'</span>'")
    source = source.replace("수정 완료</span>'", "'+esc(fixLabel(x))+'</span>'")
    source = source.replace('<option value="fixed">수정 완료 화면</option>', '<option value="fixed">수정·부분 개선 화면</option><option value="pending">미수정 화면</option><option value="partial">부분 개선 화면</option>')
    source = source.replace("s==='fixed'?!!x.fix:", "s==='pending'?!x.fix:s==='partial'?x.fix?.status==='partial':s==='fixed'?!!x.fix:")
complete = sum(bool(x.get("fix")) and x["fix"].get("status") != "partial" for x in data)
partial = sum(x.get("fix", {}).get("status") == "partial" for x in data)
summary = f'<p data-completion-summary><span class="badge fixed-badge">수정 완료 {complete}개 · 부분 개선 {partial}개</span> 기존 PR #15와 이번 로컬 개선을 구분해 표시했습니다. 대표 실행 캡처 {len(list((evidence / "design-remediation").glob("*.png")))}장으로 공통 컴포넌트를 검증했으며, 원본 389개 상태를 전부 재촬영한 것은 아닙니다. <a href="../ui-remediation-20261028/index.html">수정·검증 전체 결과</a> · 왼쪽 평가 범위에서 수정/부분 개선/미수정을 모아 볼 수 있습니다. 기존 이미지와 점수는 수정 전 기록입니다.</p>'
source = re.sub(r'<p(?: data-completion-summary)?>\s*<span class="badge fixed-badge">수정 완료 .*?</p>', summary, source, count=1, flags=re.S)
page.write_text(source, encoding="utf-8")
(review / "completion-status.json").write_text(json.dumps({"date": "2026-10-28", "complete": complete, "partial": partial, "new_changes": changes, "captures": {x["id"]: x["fix"] for x in data if x.get("fix")}}, ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps({"complete": complete, "partial": partial, "unmarked": len(data)-complete-partial, "changes": len(changes)}, ensure_ascii=False))
