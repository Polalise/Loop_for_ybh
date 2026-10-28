"""Show verified #015-style inputs by default; preserve original capture/assessment behind a toggle."""
import json
import os
from pathlib import Path
import re
import shutil
import sys

review, evidence = (Path(x).resolve() for x in sys.argv[1:3])
result = json.loads((evidence / "test-results.json").read_text(encoding="utf-8"))
assert result["failed"] == 0 and result["passed"] >= 46
page = review / "index.html"
source = page.read_text(encoding="utf-8")
m = re.search(r'<script id="data" type="application/json">(.*?)</script>', source, re.S)
data = json.loads(m.group(1))
mapping = {
    "014-focus-number": "14-focus-value", "015-focus-notes-keyboard": "15-focus-memo-keyboard",
    "016-focus-number-filled": "24-focus-filled", "036-life-number-1": "01-steps",
    "036-life-number-2": "02-weight", "036-life-number-3": "03-sleep",
    "118n-day-number": "05-legacy-record-keyboard", "118n-day-number-no-keyboard": "23-legacy-record-no-keyboard",
    "144-number-dark": "18-focus-dark", "008-project-task-add": "16-task-name",
    "009-project-task-validation": "20-task-name-error", "012-focus-add": "06-focus-goal-keyboard",
    "013-focus-validation": "21-focus-goal-error", "059-meal-title-editor": "17-meal-title",
    "060-meal-title-validation": "19-meal-title-error", "072-food-add": "25-food-add",
    "073-food-name-validation": "26-food-name-error", "073b-food-grams-validation": "09-food-inline-error",
    "073c-food-density-validation": "22-food-density-error", "074-food-input-keyboard": "08-food-keyboard",
    "076-food-edit": "07-food-values", "077-food-edit-keyboard": "08-food-keyboard",
}
for x in data:
    if x["family"] == "frequency":
        mapping[x["id"]] = "10-frequency"
ids = {x["id"] for x in data}
assert set(mapping) <= ids
for x in data:
    if x["id"] not in mapping:
        continue
    stem = mapping[x["id"]]
    image, xml = (evidence / "unified-input" / (stem + extension) for extension in (".png", ".xml"))
    assert image.is_file() and xml.is_file(), stem
    f = dict(x.get("fix", {}))
    if "pr" in f:
        f["previous_pr"] = f.pop("pr")
    f.update({
        "date": "2026-10-28", "status": "complete", "design_revision": "unified-input-015",
        "title": "15번 개선안 기반 공통 입력창",
        "description": "제목·문맥, 레이블과 단위, 같은 입력 테두리·글자 위계, 하단 취소/저장 계열 버튼을 공통화했습니다. 실제 키보드 위 버튼 접근과 기존 검증·정밀도·복원을 확인했습니다. 식사 입력은 반영/삭제, 반복 설정은 라디오 선택 등 본래 기능을 유지합니다.",
        "scope": "현재 이미지는 실제 에뮬레이터의 수정 후 대표 상태입니다. 원본과 데이터·날짜·오류 입력·진입 경로가 다를 수 있습니다. 수정 전 버튼으로 기존 캡처를 볼 수 있으며 점수·평가는 수정 전 기준입니다.",
        "image": Path(os.path.relpath(image, review)).as_posix(),
        "current_image": Path(os.path.relpath(image, review)).as_posix(),
        "current_xml": Path(os.path.relpath(xml, review)).as_posix(),
        "evidence": "../unified-value-input-20261028/index.html",
        "steps": x["steps"],
    })
    x["fix"] = f

backup = review / "index.before-unified-inputs-20261028.html"
if not backup.exists():
    shutil.copy2(page, backup)
source = source[:m.start(1)] + json.dumps(data, ensure_ascii=False) + source[m.end(1):]
if "function displayedImage(x)" not in source:
    source = source.replace("function fixLabel(x)", "function displayedImage(x){return x.fix?.current_image||x.image}\nfunction displayedXml(x){return x.fix?.current_xml||x.xml}\nfunction fixLabel(x)")
    old = '<div class="shotwrap"><a href="${esc(x.image)}" target="_blank" rel="noopener"><img class="shot" src="${esc(x.image)}"'
    new = '''<div class="shotwrap">${x.fix?.current_image?'<div class="nav"><button id="currentShot">수정 후</button><button id="originalShot">수정 전</button></div><p id="shotCaption" class="meta">수정 후 실제 캡처 · 점수는 수정 전 기준</p>':''}<a id="reviewShotLink" href="${esc(displayedImage(x))}" target="_blank" rel="noopener"><img id="reviewShotImage" class="shot" src="${esc(displayedImage(x))}"'''
    assert old in source
    source = source.replace(old, new, 1)
    source = source.replace('<a href="${esc(x.image)}">PNG 원본</a> · <a href="${esc(x.xml)}">XML 구조</a>', '<a id="reviewPng" href="${esc(displayedImage(x))}">${x.fix?.current_image?"수정 후 PNG":"PNG 원본"}</a> · <a id="reviewXml" href="${esc(displayedXml(x))}">XML 구조</a>', 1)
    hook = "updateNav();$('prev').onclick=()=>move(-1);"
    replacement = '''updateNav();if(x.fix?.current_image){const swap=after=>{const src=after?x.fix.current_image:x.image;$('reviewShotImage').src=src;$('reviewShotLink').href=src;$('reviewPng').href=src;$('reviewPng').textContent=after?'수정 후 PNG':'수정 전 PNG';$('reviewXml').href=after?x.fix.current_xml:x.xml;$('shotCaption').textContent=after?'수정 후 실제 캡처 · 점수는 수정 전 기준':'수정 전 원본 캡처';$('currentShot').disabled=after;$('originalShot').disabled=!after};$('currentShot').onclick=()=>swap(true);$('originalShot').onclick=()=>swap(false);swap(true)};$('prev').onclick=()=>move(-1);'''
    assert hook in source
    source = source.replace(hook, replacement, 1)
    preview = '<a href="${esc(f.image)}" target="_blank" rel="noopener"><img class="fixed-preview" src="${esc(f.image)}" alt="수정 후 대표 에뮬레이터 캡처"></a>'
    assert preview in source
    source = source.replace(preview, "${f.current_image?'':`" + preview + "`}", 1)

complete = sum(bool(x.get("fix")) and x["fix"].get("status") != "partial" for x in data)
partial = sum(x.get("fix", {}).get("status") == "partial" for x in data)
summary = f'<p data-completion-summary><span class="badge fixed-badge">수정 완료 {complete}개 · 부분 개선 {partial}개</span> 값 입력 {len(mapping)}개 항목은 15번 개선안으로 통일한 실제 캡처를 기본 표시합니다. 수정 전/후 버튼으로 비교할 수 있습니다. 공통 컴포넌트의 대표 실행 검증이며 원본 389개 상태를 모두 재촬영한 것은 아닙니다. <a href="../unified-value-input-20261028/index.html">입력창 통일 검증</a> · <a href="../ui-remediation-20261028/index.html">이전 우선 개선 결과</a>. 점수와 평가는 수정 전 기록입니다.</p>'
source = re.sub(r'<p data-completion-summary>.*?</p>', summary, source, count=1, flags=re.S)
source = source.replace("수정 후 실제 캡처 · 점수는 수정 전 기준", "수정 후 실제 대표 캡처 · 점수는 수정 전 기준")
page.write_text(source, encoding="utf-8")
status_file = review / "completion-status.json"
status = json.loads(status_file.read_text(encoding="utf-8"))
status.update({"complete": complete, "partial": partial, "unified_inputs": mapping, "captures": {x["id"]: x["fix"] for x in data if x.get("fix")}})
status_file.write_text(json.dumps(status, ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps({"unified_inputs": len(mapping), "complete": complete, "partial": partial}))
