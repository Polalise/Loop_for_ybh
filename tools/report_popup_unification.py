"""Publish actual emulator evidence and scoped common-component completion for popup states."""
import html
import json
import os
from pathlib import Path
import re
import shutil
import sys
import xml.etree.ElementTree as ET

project, review, evidence, backlog = map(lambda value: Path(value).resolve(), sys.argv[1:5])
logs = [Path(value).resolve() for value in sys.argv[5:]]
latest = {}
for log in logs:
    chunks = re.split(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", log.read_text(encoding="utf-8"))
    for i in range(0, len(chunks) - 1, 2):
        cls = re.search(r"INSTRUMENTATION_STATUS: class=(.*)", chunks[i])
        test = re.search(r"INSTRUMENTATION_STATUS: test=(.*)", chunks[i])
        code = int(chunks[i + 1])
        if cls and test and code in (0, -1, -2):
            latest[cls[1].strip() + "#" + test[1].strip()] = code
assert len(latest) == 11 and all(value == 0 for value in latest.values()), latest
inventory = json.loads((backlog / "inventory.json").read_text(encoding="utf-8"))
targets = {row["id"] for group in inventory["groups"].values() for row in group}
shared = {row["id"] for row in inventory["shared_design_but_no_fix_badge"]}
assert len(targets) == 41 and len(shared) == 6
page = review / "index.html"
source = page.read_text(encoding="utf-8")
m = re.search(r'<script id="data" type="application/json">(.*?)</script>', source, re.S)
data = json.loads(m[1])
direct = {
    "002-home-date": "002-home-date", "069-meal-photo-change": "069-photo-change",
    "070-meal-analysis-consent": "070-analysis-consent", "080-meal-delete-confirm": "080-delete-confirm",
    "083-meal-new-analysis-confirm": "083-reanalysis-consent", "167-meal-reanalysis-consent": "083-reanalysis-consent",
    "054-meal-restore-confirm": "054-restore-confirm", "091-habit-type": "091-habit-type",
    "114-habit-delete-confirm": "114-delete-confirm", "120-legacy-overflow": "120-legacy-overflow",
    "126-widget-opacity": "126-widget-opacity", "127-first-weekday": "127-first-weekday",
    "141-developer-edit-1": "141-developer-1", "141-developer-edit-2": "141-developer-2", "141-developer-edit-3": "141-developer-3",
    "158-automation-actions": "158-automation-actions", "159-snooze": "159-snooze", "159b-snooze-custom": "159b-snooze-custom",
    "003-management": "003-management", "095-color-picker": "095-color-picker", "100-reminder-weekdays": "100-reminder-weekdays", "098-reminder-time": "098-reminder-time",
}
def classify(row):
    id_ = row["id"]
    if id_ in shared: return "기존 공통 메뉴 · 완료 표시 보완", "003-management", "ShowcaseActionSheet.kt"
    if id_ in ("095-color-picker", "119e-selection-color"): return "색상 팔레트 · 창 테마", "095-color-picker", "com/android/colorpicker/ColorPickerDialog.java"
    if id_ in ("098-reminder-time", "099-reminder-minutes", "159b-snooze-custom"): return "시계 선택 · 표면과 행동", "159b-snooze-custom", "com/android/datetimepicker/time/TimePickerDialog.java"
    if id_ == "100-reminder-weekdays": return "알림 요일 · 다중 선택", "100-reminder-weekdays", "WeekdayPickerDialog.kt"
    if row["family"] == "date": return "날짜 · 네이티브 선택 유지", "002-home-date", "ShowcaseDatePickerDialog.kt"
    if id_.startswith("141-developer"): return "설정 입력 · 15번 공통 입력창", direct[id_], "ShowcasePreferenceDialog.kt"
    if id_ in ("126-widget-opacity", "127-first-weekday"): return "설정 · 현재 선택 표시", direct[id_], "ShowcasePreferenceDialog.kt"
    if id_ in ("115-score-period", "116-boolean-history-period", "118n-history-period", "158-automation-actions", "158c-automation-numeric-actions"):
        return "집계·자동화 드롭다운", "158-automation-actions", "showcase_popups.xml / ShowcaseSpinnerItem"
    if id_ in ("113-habit-detail-menu", "119c-selection-menu", "119f-unarchive-menu", "120-legacy-overflow", "121-legacy-filter", "122-legacy-sort"):
        return "관리·필터·정렬 메뉴", "120-legacy-overflow", "showcase_popups.xml / ShowcasePopupOverlay"
    if id_ in ("114-habit-delete-confirm", "119d-bulk-delete-confirm"): return "습관 삭제 · 명시적 삭제 행동", "114-delete-confirm", "ConfirmDeleteDialog.kt"
    if id_ == "091-habit-type": return "습관 종류 · 설명을 포함한 선택", "091-habit-type", "HabitTypeDialog.kt"
    return "확인·선택 · 공통 제목과 행동", "070-analysis-consent", "ShowcaseDialogBuilder.kt"

changes = []
for row in data:
    if row["id"] not in targets | shared: continue
    title, stem, component = classify(row)
    stem = direct.get(row["id"], stem)
    png = evidence / "popup-design" / f"{stem}.png"
    xml = png.with_suffix(".xml")
    assert png.is_file(), png
    relative = Path(os.path.relpath(png, review)).as_posix()
    fix = {
        "date": "2026-10-28", "status": "complete", "design_revision": "popup-unification-v1",
        "title": title, "description": "기존 공통 디자인의 색상·글자 위계·선택 표시·확인/취소 행동을 적용했습니다. 사진 선택은 촬영/앨범 아이콘, 삭제는 명시적 삭제 버튼, 설정 입력은 공통 입력창을 사용합니다.",
        "image": relative, "steps": row["steps"], "evidence": "../popup-ui-implementation-20261028/index.html",
        "scope": "공통 컴포넌트의 구현과 대표 실행 검증입니다. 같은 창의 여러 진입·선택 상태를 포함한 41개 항목을 각각 전수 재촬영한 것은 아닙니다. 대표 캡처의 데이터·언어·테마·선택 상태는 원본과 다를 수 있습니다.",
    }
    exact = row["id"] in direct and xml.is_file()
    if exact:
        fix.update(current_image=relative, current_xml=Path(os.path.relpath(xml, review)).as_posix())
    row["fix"] = fix
    changes.append({"id": row["id"], "title": row["title"], "component": component, "capture": png.name, "xml": xml.name if xml.is_file() else None, "same_screen_role": exact, "already_applied": row["id"] in shared})

def units(folder):
    roots = [ET.parse(p).getroot() for p in folder.glob("*.xml")]
    assert roots and all(int(r.get("failures", 0)) + int(r.get("errors", 0)) == 0 for r in roots)
    return sum(int(r.get("tests", 0)) for r in roots)
quality = {"date": "2026-10-28", "native_unique_passed": len(latest), "native_failed": 0, "latest_results": latest,
    "android_unit_passed": units(project / "uhabits-android/build/test-results/testDebugUnitTest"),
    "core_unit_passed": units(project / "uhabits-core/build/test-results/jvmTest"),
    "device": "isolated emulator-5558 · Android 9/API28 · 1080×1920 · density420 · light/dark · font100/130%",
    "implementation_states": 41, "already_shared_design_states": 6, "mapping": changes,
    "limits": "대표 상태 검증. 전수 재촬영·실제 휴대폰·TalkBack·API31+ 검증 아님. 시스템 파일/권한/공유 화면과 별도 본 화면 12개는 제외."}
(project / "docs/quality/popup-unification-20261028.json").write_text(json.dumps(quality, ensure_ascii=False, indent=2), encoding="utf-8")
(evidence / "test-results.json").write_text(json.dumps(quality, ensure_ascii=False, indent=2), encoding="utf-8")
for index, log in enumerate(logs): shutil.copy2(log, evidence / f"native-run-{index+1}.txt")
source = source[:m.start(1)] + json.dumps(data, ensure_ascii=False) + source[m.end(1):]
complete = sum(bool(x.get("fix")) and x["fix"].get("status") != "partial" for x in data)
partial = sum((x.get("fix") or {}).get("status") == "partial" for x in data)
source = re.sub(r"수정 완료 \d+개 · 부분 개선 \d+개", f"수정 완료 {complete}개 · 부분 개선 {partial}개", source)
if "data-popup-unification" not in source:
    source = source.replace('<script id="data"', '<p data-popup-unification>팝업 41개 상태의 공통 구현을 통일하고, 기존 공통 메뉴 6개는 완료 표시를 보완했습니다. <a href="../popup-ui-implementation-20261028/index.html">실제 캡처·조작·검증 결과</a>. 전수 재촬영이 아닌 대표 검증입니다.</p><script id="data"', 1)
backup = review / "index.before-popup-unification.html"
if not backup.exists(): shutil.copy2(page, backup)
page.write_text(source, encoding="utf-8")
screens = sorted((evidence / "popup-design").glob("*.png"))
cards = []
for png in screens:
    xml = png.with_suffix(".xml")
    xml_link = f'<a href="popup-design/{xml.name}">현재 XML</a>' if xml.exists() else "회귀 검사 PNG · 현재 XML 별도 캡처 없음"
    cards.append(f'<figure><a href="popup-design/{png.name}"><img src="popup-design/{png.name}" loading="lazy"></a><figcaption>{html.escape(png.stem)} · {xml_link}</figcaption></figure>')
rows = ''.join(f'<tr><td><a href="../ui-design-review-20261028/index.html#{x["id"]}">{html.escape(x["id"])}</a><br>{html.escape(x["title"])}</td><td>{html.escape(x["component"])}</td><td><a href="popup-design/{x["capture"]}">대표 PNG</a></td></tr>' for x in changes)
report = '<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Loop 팝업 디자인 통일</title><style>body{margin:0;background:#f7f9fd;color:#17264a;font:15px/1.7 system-ui}main{max-width:1400px;margin:auto;padding:32px 24px}h1{font-size:28px}p{color:#60708a}a{color:#3558c9}.grid{display:grid;grid-template-columns:repeat(auto-fit,minmax(260px,1fr));gap:20px}figure{margin:0}img{width:100%;border-radius:14px}figcaption{margin:8px 0 24px}table{width:100%;border-collapse:collapse;background:white}td,th{padding:12px;text-align:left;border-bottom:1px solid #d9e1ef}</style><main><h1>Loop 팝업 디자인 통일</h1><p>미적용 후보 41개 캡처 상태를 공통 디자인으로 통일했습니다. 기존 공통 메뉴 6개는 완료 표시를 보완했습니다. 각각 다른 팝업 47종이나 47개 상태의 전수 재촬영을 의미하지 않습니다. 시스템 화면과 별도 본 화면 12개는 제외했습니다.</p><p>네이티브 고유 검사 11개, Android 단위 9개·코어 283개 최신 결과 성공. 밝음·어두움·글꼴130%, 설정 초안 재생성·저장·취소, 날짜 적용, 시간/요일/색상 선택 복원을 확인했습니다. 분석 확인·삭제는 취소 시 무쓰기와 기존 콜백을 검증했으며 유료 요청은 실행하지 않았습니다. <a href="test-results.json">검증·적용 매핑</a></p><div class="grid">'+''.join(cards)+'</div><h2>원본 리뷰에 적용된 공통 컴포넌트</h2><table><tr><th>원본 ID·화면</th><th>구현</th><th>실행 근거</th></tr>'+rows+'</table></main></html>'
(evidence / "index.html").write_text(report, encoding="utf-8")
for stem in ("069-photo-change", "080-delete-confirm", "141-developer-1", "002-home-date", "120-legacy-overflow", "159b-snooze-custom"):
    target = project / "docs/images/popup-unification"; target.mkdir(parents=True, exist_ok=True)
    shutil.copy2(evidence / "popup-design" / f"{stem}.png", target / f"{stem}.png")
old_page = backlog / "index.html"
old = old_page.read_text(encoding="utf-8")
if "data-implemented" not in old:
    old = old.replace('<h1>', '<p data-implemented><strong>후속 반영:</strong> 아래 41개 상태의 공통 디자인 구현 완료. <a href="../popup-ui-implementation-20261028/index.html">현재 캡처와 검증 결과</a>. 이 페이지의 나머지 목록은 개선 전 분류입니다.</p><h1>', 1)
old_page.write_text(old, encoding="utf-8")
print(json.dumps({"native_unique_passed": len(latest), "screenshots": len(screens), "new_states": 41, "shared_badges": 6, "complete_total": complete}))
