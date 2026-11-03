"""Publish only independently reviewed app states; preserve every existing completion record."""
import argparse
import html
import json
import os
from pathlib import Path
import re
import shutil
import xml.etree.ElementTree as ET

p = argparse.ArgumentParser()
p.add_argument("review", type=Path)
p.add_argument("evidence", type=Path)
p.add_argument("logs", nargs="+", type=Path)
a = p.parse_args()
project = Path.cwd()
review, evidence = a.review.resolve(), a.evidence.resolve()
verdict = project / "docs/quality/backlog-ui-review-20261029.md"
assert re.search(r"(?im)^disposition:\s*ship\s*$", verdict.read_text(encoding="utf-8")), "Visual review remains open"
latest = {}
for log in a.logs:
    pieces = re.split(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", log.read_text(encoding="utf-8"))
    for i in range(0, len(pieces)-1, 2):
        cls = re.search(r"INSTRUMENTATION_STATUS: class=([^\r\n]+)", pieces[i])
        test = re.search(r"INSTRUMENTATION_STATUS: test=([^\r\n]+)", pieces[i])
        code = int(pieces[i+1])
        if cls and test and code in (0, -1, -2): latest[cls[1]+"#"+test[1]] = code
assert len(latest) >= 11 and all(v == 0 for v in latest.values()), latest
unit_results = {}
for name, directory in {"android": "uhabits-android/build/test-results/testDebugUnitTest", "core": "uhabits-core/build/test-results/jvmTest"}.items():
    suites = [ET.parse(path).getroot() for path in (project / directory).glob("TEST-*.xml")]
    counts = {key: sum(int(suite.get(key, "0")) for suite in suites) for key in ("tests", "failures", "errors")}
    assert counts["tests"] > 0 and counts["failures"] == counts["errors"] == 0, counts
    unit_results[name] = counts
page = review / "index.html"
source = page.read_text(encoding="utf-8")
match = re.search(r'<script id="data" type="application/json">(.*?)</script>', source, re.S)
rows = json.loads(match[1])
old_fixed = {r["id"]: json.dumps(r, ensure_ascii=False, sort_keys=True) for r in rows if r.get("fix")}
mapping = {
    "047-pc-connection": "01-pc-unconfigured", "050-pc-unconfigured-sync": "01-pc-unconfigured",
    "165-pc-server-error": "02-pc-error", "165b-pc-unreachable": "02-pc-error", "165c-pc-malformed-response": "02-pc-error",
    "174-pc-disconnected": "174-pc-disconnected", "125-settings-top": "03-settings-main",
    "129-settings-middle": "04-settings-data", "134-database-repair-result": "settings-data-bottom",
    "135-bug-report-chooser": "settings-data-bottom", "136-settings-bottom": "settings-advanced", "140-developer-settings": "settings-developer",
    "156-automation": "automation-boolean", "158b-automation-numeric": "05-automation",
    "155-widget-picker-1": "06-routine-picker", "155-widget-picker-2": "155-boolean-picker", "155-widget-picker-3": "155-numeric-picker",
    "157-automation-habits": "automation-target-picker", "160-widget-empty-1": "07-routine-picker-empty",
    "160-widget-empty-2": "07-routine-picker-empty", "160-widget-empty-3": "07-routine-picker-empty",
    "057-meal-sync-unconfigured": "10-meal-pc-unconfigured", "168-meal-analysis-progress": "08-meal-analysis-progress", "171-analysis-no-food": "09-meal-no-food"
}
assert len(mapping) == 24
changes = []
for row in rows:
    id_ = row["id"]
    if id_ not in mapping: continue
    assert id_ not in old_fixed, "Already modified state must be preserved: " + id_
    stem = mapping[id_]
    png = evidence / "backlog-ui" / (stem+".png")
    xml = png.with_suffix(".xml")
    assert png.is_file() and xml.is_file(), stem
    partial = id_ in ("134-database-repair-result", "135-bug-report-chooser")
    scope = "시안의 구성·색·에셋·조작 위계를 네이티브로 반영한 대표 상태입니다. 기존 캡처/점수는 수정 전 평가입니다."
    if id_.startswith(("165", "050", "047", "174")):
        scope += " PC 실패의 대표 실행은 로컬 연결 거부이며, 다른 오류 종류별 장애 주입을 모두 수행한 것은 아닙니다. 실제 예외는 진단 상세에 유지합니다."
    if id_.startswith(("155", "157", "160")):
        scope += " 허용 종류/보관 제외, 선택 확인 전 미저장, 취소, 빈 상태를 검사했습니다. 같은 선택 컴포넌트의 대표 캡처를 연결했습니다."
    if id_.startswith(("168", "171")):
        scope += " 분석 진행/빈 응답은 합성 UI 상태입니다. 실제 사진/입력 보존과 수동 복구·전송 확인을 검사했으며 유료 API/실서버 응답 성공 검증은 아닙니다."
    if partial:
        scope += " 진입 행 디자인과 부모 결과 반환 계약을 유지했습니다. 복구 실행/오류보고서 최종 결과 자체는 재검증하지 않아 부분 개선입니다."
    image = Path(os.path.relpath(png, review)).as_posix()
    row["fix"] = {"date": "2026-10-29", "status": "partial" if partial else "complete", "design_revision": "backlog-ui-v1",
        "title": "승인 시안 기반 화면 개선", "description": scope, "scope": scope,
        "image": image, "current_image": image, "current_xml": Path(os.path.relpath(xml, review)).as_posix(),
        "evidence": "../backlog-ui-implementation-20261029/index.html", "steps": row["steps"]}
    changes.append({"id": id_, "title": row["title"], "capture": "backlog-ui/"+stem+".png", "status": row["fix"]["status"], "scope": scope, "steps": row["steps"]})
for row in rows:
    if row["id"] in old_fixed: assert old_fixed[row["id"]] == json.dumps(row, ensure_ascii=False, sort_keys=True)
complete = sum(bool(r.get("fix")) and r["fix"].get("status") != "partial" for r in rows)
partial = sum((r.get("fix") or {}).get("status") == "partial" for r in rows)
source = source[:match.start(1)]+json.dumps(rows, ensure_ascii=False)+source[match.end(1):]
source = re.sub(r"수정 완료 \d+개 · 부분 개선 \d+개", f"수정 완료 {complete}개 · 부분 개선 {partial}개", source)
backup = review / "index.before-backlog-ui.html"
if not backup.exists(): shutil.copy2(page, backup)
page.write_text(source, encoding="utf-8")
result = {"date": "2026-10-29", "changed": changes, "preserved_prior_fix_records": len(old_fixed), "new_complete": 22, "new_partial": 2,
    "native_unique_passed": len(latest), "latest_native_results": latest, "unit_results": unit_results, "device": "isolated API28 Android9 emulator-5558 1080x1920 density420; representative dark/font130/IME",
    "visual_review": verdict.name, "fidelity": "expert visual review; not measured pixel percentage"}
(evidence / "results.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
(project / "docs/quality/backlog-ui-results-20261029.json").write_text(json.dumps(result, ensure_ascii=False, indent=2), encoding="utf-8")
for doc in (project / "docs/quality").glob("backlog-ui-*-20261029.md"): shutil.copy2(doc, evidence / doc.name)
concepts = evidence / "concepts"; concepts.mkdir(exist_ok=True)
manifest = json.loads((project / "design/backlog-ui-v1/prompts.json").read_text(encoding="utf-8"))
for screen in manifest["screens"]: shutil.copy2(project / "design/backlog-ui-v1" / (screen["id"]+".png"), concepts / (screen["id"]+".png"))
cards = []
for screen in manifest["screens"]:
    stem = screen["id"]
    assert (evidence / "backlog-ui" / (stem+".png")).exists()
    cards.append(f'<article><h2>{html.escape(screen["title"])}</h2><div class="pair"><figure><img src="concepts/{stem}.png" loading="lazy"><figcaption>승인 생성 시안</figcaption></figure><figure><img src="backlog-ui/{stem}.png" loading="lazy"><figcaption>실제 Android 앱 · 합성 검증 데이터</figcaption></figure></div></article>')
links = ''.join(f'<li><a href="../ui-design-review-20261028/index.html#{x["id"]}">{html.escape(x["id"]+" · "+x["title"])}</a> · {html.escape(x["status"])}<p>{html.escape(x["scope"])}</p></li>' for x in changes)
gallery = '<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Loop 시안 반영 검증</title><style>body{font:16px/1.7 system-ui;margin:0;background:#f7f9fd;color:#17264a}main{max-width:1100px;margin:auto;padding:32px 24px}p,figcaption{color:#60708a}a{color:#3558c9}article{padding:24px 0;border-top:1px solid #d9e1ef}.pair{display:grid;grid-template-columns:1fr 1fr;gap:24px}figure{margin:0}img{width:100%;height:auto}@media(max-width:650px){.pair{grid-template-columns:1fr}}</style><main><h1>승인 시안 반영 · 2026-10-29</h1><p>10개 시안과 네이티브 화면을 비교합니다. 실제 폰 프레임은 앱에서 그리지 않습니다. 생성 예시 수치·미지원 설정을 추가하지 않았습니다. 기존 완료/부분 개선 기록은 보존했습니다.</p><p><a href="results.json">적용·검증 범위</a> · <a href="backlog-ui-review-20261029.md">독립 검토</a></p>'+''.join(cards)+'<article><h2>리뷰 페이지 반영 항목</h2><ul>'+links+'</ul></article></main></html>'
(evidence / "index.html").write_text(gallery, encoding="utf-8")
proof_links = ''.join(f'<li><a href="backlog-ui/{html.escape(path.name)}">{html.escape(path.stem)}</a> · <a href="backlog-ui/{html.escape(path.stem)}.xml">UI XML</a></li>' for path in sorted((evidence / "backlog-ui").glob("*.png")))
gallery = gallery.replace('</main>', '<article><h2>전체 네이티브 캡처</h2><ul>'+proof_links+'</ul></article></main>')
(evidence / "index.html").write_text(gallery, encoding="utf-8")
print(json.dumps({"updated": len(changes), "preserved": len(old_fixed), "complete_total": complete, "partial_total": partial}))
