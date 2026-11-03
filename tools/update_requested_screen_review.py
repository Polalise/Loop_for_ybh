"""Publish emulator evidence for the user's selected review IDs without overwriting completed items."""
import argparse
import html
import json
import os
from pathlib import Path
import re
import shutil
import xml.etree.ElementTree as ET

parser = argparse.ArgumentParser()
parser.add_argument("project", type=Path)
parser.add_argument("review", type=Path)
parser.add_argument("evidence", type=Path)
parser.add_argument("selection", type=Path)
parser.add_argument("logs", nargs="+", type=Path)
args = parser.parse_args()
project, review, evidence = (p.resolve() for p in (args.project, args.review, args.evidence))
selected = json.loads(args.selection.read_text(encoding="utf-8"))
latest = {}
for log in args.logs:
    pieces = re.split(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", log.read_text(encoding="utf-8"))
    for i in range(0, len(pieces) - 1, 2):
        cls = re.search(r"INSTRUMENTATION_STATUS: class=([^\r\n]+)", pieces[i])
        test = re.search(r"INSTRUMENTATION_STATUS: test=([^\r\n]+)", pieces[i])
        if cls and test and int(pieces[i + 1]) in (0, -1, -2):
            latest[cls[1] + "#" + test[1]] = int(pieces[i + 1])
assert len(latest) >= 24 and all(code == 0 for code in latest.values()), latest

def unit_count(folder):
    total = 0
    for file in folder.glob("TEST-*.xml"):
        root = ET.parse(file).getroot()
        assert int(root.get("failures", 0)) + int(root.get("errors", 0)) == 0, file
        total += int(root.get("tests", 0)) - int(root.get("skipped", 0))
    return total

units = {"android": unit_count(project / "uhabits-android/build/test-results/testDebugUnitTest"),
         "core": unit_count(project / "uhabits-core/build/test-results/jvmTest")}
assert units["android"] and units["core"]
review_file = project / "docs/quality/screen-redesign-review-20261029.md"
assert review_file.exists()
# Only publish completion after the independent review closes its material findings.
assert re.search(r"(?im)^disposition:\s*ship\s*$", review_file.read_text(encoding="utf-8")), "Independent visual review remains open"
page = review / "index.html"
source = page.read_text(encoding="utf-8")
match = re.search(r'<script id="data" type="application/json">(.*?)</script>', source, re.S)
rows = json.loads(match[1])
by_id = {row["id"]: row for row in rows}
excluded = {row["id"] for row in selected if (row.get("fix") or {}).get("status") == "complete"}
assert len(excluded) == 8
original_excluded = {id_: json.dumps(by_id[id_], sort_keys=True, ensure_ascii=False) for id_ in excluded}

def mapping(id_):
    if id_ == "032-workout-memo-saved":
        return "workout-concepts/02-records-filled", "기존 운동 기록 개선 유지·재확인", "workout-records", True
    if id_ in ("085-camera-review", "118-habit-export"):
        return "screen-redesign/" + ("085-camera-review-app" if id_.startswith("085") else "118-habit-export-app"), "앱 복귀/공유 전 화면 개선 · 시스템 UI 유지", ("meal-photo" if id_.startswith("085") else "record-popup"), False
    png = evidence / "screen-redesign" / f"{id_}.png"
    if png.exists():
        if id_.startswith(("007", "010", "011")): comp = "routine-detail"
        elif id_.startswith(("021", "025")): comp = "routine-detail"
        elif id_.startswith(("068", "084")): comp = "meal-photo"
        elif id_.startswith("081"): comp = "meal-diary"
        elif id_.startswith(("078", "082")): comp = "meal-food-review"
        elif id_.startswith(("090", "107")): comp = "legacy-list"
        elif id_.startswith(("119",)): comp = "selection-list"
        elif id_.startswith(("108", "109", "110", "117b")): comp = "record-popup"
        elif id_.endswith("history-editor"): comp = "history-calendar"
        elif id_.startswith(("111",)): comp = "habit-statistics"
        elif id_.startswith(("118n",)): comp = "numeric-statistics"
        elif id_.startswith(("103", "106")): comp = "habit-numeric"
        else: comp = "habit-form"
        return "screen-redesign/" + id_, "해당 경로의 실제 화면 확인", comp, False
    if id_.startswith(("111b", "118nb")):
        prefix = "111-habit-statistics" if id_.startswith("111") else "118n-numeric-statistics"
        index = min(int(id_.rsplit("-", 1)[1]), 5)
        return "screen-redesign/" + prefix + (f"-page-0{index}" if index else ""), "통계 구조 개편 · 이전 스크롤 위치 통합", ("habit-statistics" if id_.startswith("111") else "numeric-statistics"), False
    raise ValueError("No captured replacement for " + id_)

changes = []
for old in selected:
    id_ = old["id"]
    if id_ in excluded:
        continue
    row = by_id[id_]
    stem, title, comp, prior = mapping(id_)
    png, xml = evidence / (stem + ".png"), evidence / (stem + ".xml")
    assert png.exists(), png
    relative = Path(os.path.relpath(png, review)).as_posix()
    external = id_ in ("085-camera-review", "118-habit-export")
    scope = "에뮬레이터의 실제 앱 화면입니다. 검증용 합성 기록·사진과 기기 날짜를 사용했습니다."
    if "full-statistics" in id_:
        scope += " 요약·차트가 설명 앞에 오도록 바뀌어 이전 스크롤 번호는 현재 위치와 일치하지 않습니다. 원문은 펼쳐 볼 수 있고 새 전체 흐름은 검증 페이지에 있습니다."
    if external:
        scope += " 원본 캡처는 외부 카메라/Android 공유·블루투스 UI이므로 직접 수정하지 않았습니다. 앱 소유 화면만 개선했으며 시스템 화면까지 완료라고 판단하지 않습니다."
    if prior:
        scope += " 이전 PR #16의 운동 기록 디자인을 유지한 재확인입니다. 새 리디자인 수에는 포함하지 않습니다."
    fix = {"date": "2026-10-29", "status": "partial" if external else "complete",
           "design_revision": "screen-redesign-v2", "title": title,
           "description": "기존 Showcase 시안의 색·위계·간격과 네이티브 조작을 기준으로 개선했습니다. " + scope,
           "scope": scope, "steps": row["steps"], "image": relative, "current_image": relative,
           "evidence": "../screen-redesign-20261029/index.html", "already_applied": prior}
    if xml.exists(): fix["current_xml"] = Path(os.path.relpath(xml, review)).as_posix()
    if prior: fix["pr"] = "https://github.com/Polalise/Loop_for_ybh/pull/16"
    if id_ == "085-camera-review": fix["steps"] = "식사 편집 → 사진 촬영/앨범 → Loop의 사진 확인 → 다시 촬영/다른 사진/이 사진 사용/취소"
    if id_ == "118-habit-export": fix["steps"] = "전체 기록 → 습관 → 더보기 → 내보내기 → 기록 내보내기 안내 → 공유 앱 선택"
    row["fix"] = fix
    changes.append({"id": id_, "title": row["title"], "capture": stem + ".png", "xml": stem + ".xml" if xml.exists() else None,
                    "status": fix["status"], "steps": fix["steps"], "scope": scope, "comp": comp, "already_applied": prior})

for id_, original in original_excluded.items():
    assert original == json.dumps(by_id[id_], sort_keys=True, ensure_ascii=False)
quality = {"date": "2026-10-29", "requested_capture_states": len(selected), "preserved_completed_states": sorted(excluded),
           "native_unique_passed": len(latest), "latest_results": latest, "unit_passed": units,
           "device": "isolated emulator-5558 · Android9/API28 · 1080×1920 · light/dark/font130%",
           "new_complete_states": sum(x["status"] == "complete" and not x["already_applied"] for x in changes),
           "prior_design_verified": 1, "system_boundary_partial": 2, "mapping": changes,
           "visual_review": "screen-redesign-review-20261029.md", "fidelity": "독립 전문 검토. 픽셀 일치율 측정 아님."}
(evidence / "test-results.json").write_text(json.dumps(quality, ensure_ascii=False, indent=2), encoding="utf-8")
(project / "docs/quality/screen-redesign-20261029.json").write_text(json.dumps(quality, ensure_ascii=False, indent=2), encoding="utf-8")
for index, log in enumerate(args.logs): shutil.copy2(log, evidence / f"native-run-{index + 1}.txt")
for document in (project / "docs/quality").glob("screen-redesign-*-20261029.md"):
    shutil.copy2(document, evidence / document.name)
concepts = evidence / "concepts"; concepts.mkdir(exist_ok=True)
shutil.copy2(project / "design/workout-detail-v1/02-records-filled.png", concepts / "workout-records.png")
shutil.copy2(project / "design/meal-photo-flow-v1/02-review.png", concepts / "meal-food-review.png")
for png in (project / "design/screen-redesign-v2").glob("*.png"): shutil.copy2(png, concepts / png.name)
backup = review / "index.before-requested-redesign.html"
if not backup.exists(): shutil.copy2(page, backup)
source = source[:match.start(1)] + json.dumps(rows, ensure_ascii=False) + source[match.end(1):]
complete = sum(bool(x.get("fix")) and x["fix"].get("status") != "partial" for x in rows)
partial = sum((x.get("fix") or {}).get("status") == "partial" for x in rows)
source = re.sub(r"수정 완료 \d+개 · 부분 개선 \d+개", f"수정 완료 {complete}개 · 부분 개선 {partial}개", source)
if "data-requested-redesign" not in source:
    source = source.replace('<script id="data"', '<p data-requested-redesign>10/29 지적 화면 개선: <a href="../screen-redesign-20261029/index.html">시안·실제 화면·조작·독립 검토</a>. 기존 완료 8개는 유지했고 시스템 카메라/공유 화면은 부분 개선으로 구분했습니다.</p><script id="data"', 1)
page.write_text(source, encoding="utf-8")

cards = []
for item in changes:
    comp_path = "concepts/" + item["comp"] + ".png"
    caption = "구조/스타일 시안 · 예시 데이터"
    if item["id"].startswith(("007", "010", "011")):
        original = by_id[item["id"]]
        original_image = original.get("image") or original.get("screenshot")
        if original_image:
            comp_path = Path(os.path.relpath(review / original_image, evidence)).as_posix()
            caption = "간격 개선 전 · 기존 프로젝트 디자인 유지"
    if item["status"] == "partial": caption += " · 앱 소유 단계의 참고 시안"
    cards.append(f'<article id="{item["id"]}"><h2>{html.escape(item["id"])} · {html.escape(item["title"])}</h2>'
                 f'<p>{html.escape(item["steps"])}</p><p>{html.escape(item["scope"])}</p>'
                 f'<div class="pair"><figure><a href="{comp_path}"><img src="{comp_path}" loading="lazy"></a><figcaption>{html.escape(caption)}</figcaption></figure>'
                 f'<figure><a href="{item["capture"]}"><img src="{item["capture"]}" loading="lazy"></a><figcaption>실제 Android 캡처 · {"시스템 UI 제외" if item["status"] == "partial" else "경로 확인"}</figcaption></figure></div></article>')
extras = []
for stem in ("111-habit-statistics-score-earlier", "111-habit-statistics-secondary", "111-habit-statistics-calendar-navigation", "118n-numeric-statistics-score-earlier", "118n-numeric-statistics-secondary", "118n-numeric-statistics-calendar-navigation", "dark-large-library", "dark-large-form", "dark-large-form-keyboard"):
    extras.append(f'<figure><a href="screen-redesign/{stem}.png"><img src="screen-redesign/{stem}.png" loading="lazy"></a><figcaption>{html.escape(stem)}</figcaption></figure>')
report = '<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Loop 지적 화면 개선</title><style>body{margin:0;background:#f7f9fd;color:#17264a;font:15px/1.6 system-ui}main{max-width:1200px;margin:auto;padding:32px 24px}h1{font-size:28px}h2{font-size:20px}p{color:#60708a}a{color:#3558c9}article{padding:24px 0;border-top:1px solid #d9e1ef}.pair{display:grid;grid-template-columns:1fr 1fr;gap:24px;max-width:900px}figure{margin:0}img{width:100%;height:auto;border-radius:12px}figcaption{margin:8px 0}@media(max-width:600px){.pair{grid-template-columns:1fr}}</style><main><h1>지적 화면 개선 · 10월 29일</h1><p>기존 완료 8개를 보존했습니다. 새로 개선한 앱 상태 55개, 기존 운동 기록 디자인 재확인 1개, 앱 영역만 개선한 시스템 경계 2개입니다. 긴 통계의 이전 스크롤 위치는 새 구조에 통합되어 전후 번호가 일대일 대응하지 않습니다.</p><p><a href="test-results.json">적용·검증 매핑</a> · <a href="screen-redesign-review-20261029.md">독립 디자인 검토</a>. 네이티브 고유 검사 '+str(len(latest))+'개, 단위 검사 '+str(sum(units.values()))+'개 통과. 시안 일치에 대한 전문 검토이며 픽셀 일치율을 측정한 것은 아닙니다.</p>'+''.join(cards)+'<article><h2>보조 통계·달력 탐색·큰 글씨/다크 검증</h2><div class="pair">'+''.join(extras)+'</div></article></main></html>'
(evidence / "index.html").write_text(report, encoding="utf-8")
print(json.dumps({"updated": len(changes), "preserved": len(excluded), "complete_total": complete, "partial_total": partial, "native_passed": len(latest)}))
