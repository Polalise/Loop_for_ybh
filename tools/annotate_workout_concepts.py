"""Publish verified representative workout UI evidence; never relabel mockups as screenshots."""
import json
import os
from pathlib import Path
import re
import shutil
import sys

review, evidence = (Path(x).resolve() for x in sys.argv[1:3])
result = json.loads((evidence / "test-results.json").read_text(encoding="utf-8"))
assert result["failed"] == 0 and result["passed"] >= 8
source_file = review / "index.html"
source = source_file.read_text(encoding="utf-8")
m = re.search(r'<script id="data" type="application/json">(.*?)</script>', source, re.S)
assert m
data = json.loads(m.group(1))
steps = "홈 → 루틴 바로 체크 → 운동 루틴 → 운동 안내의 동작/휴식·강도/점검·메모 또는 기록·메모 → 날짜 선택"
changed = []
for item in data:
    if not re.match(r"^w[1-4]-", item["id"]) or item["id"].endswith("-00-guide"):
        continue
    stem = "01-records-empty" if item["id"].endswith("-records") else "03-exercise-expanded"
    png = evidence / "workout-concepts" / f"{stem}.png"
    xml = png.with_suffix(".xml")
    assert png.is_file() and xml.is_file()
    previous = dict(item.get("fix") or {})
    previous.update({
        "date": "2026-10-28", "status": "complete", "design_revision": "workout-concepts-v1",
        "title": "운동 시안 기반 상세·기록 화면 개선",
        "description": "메모 우선 배치·날짜별 상태와 메모 동시 선택·동작 처방과 휴식 구분·섹션 탐색·점검 질문과 메모 예시를 반영했습니다. 승인 시안 5종의 수동 시각 평가와 실제 날짜별 저장·취소를 확인했습니다.",
        "scope": "4개 루틴에 적용되는 공통 구현의 대표 검증입니다. 원본 102개 펼침·스크롤 상태를 각각 재촬영했다는 뜻이 아닙니다. 원본 평가 점수는 수정 전 기준이며, 시안 일치도는 별도 수동 평가입니다.",
        "image": Path(os.path.relpath(png, review)).as_posix(),
        "evidence": "../workout-ui-implementation-20261028/index.html", "steps": steps,
    })
    # Only identical routine/screen roles receive a current-image replacement.
    if item["id"] in ("w2-records", "w3-expand-01"):
        previous["current_image"] = Path(os.path.relpath(png, review)).as_posix()
        previous["current_xml"] = Path(os.path.relpath(xml, review)).as_posix()
    item["fix"] = previous
    changed.append(item["id"])
assert len(changed) == 102, len(changed)
source = source[:m.start(1)] + json.dumps(data, ensure_ascii=False) + source[m.end(1):]
complete = sum(bool(x.get("fix")) and x["fix"].get("status") != "partial" for x in data)
partial = sum((x.get("fix") or {}).get("status") == "partial" for x in data)
source = re.sub(r"수정 완료 \d+개 · 부분 개선 \d+개", f"수정 완료 {complete}개 · 부분 개선 {partial}개", source)
if "data-workout-concepts" not in source:
    source = source.replace('<script id="data"', '<p data-workout-concepts>운동 102개 상태는 공통 시안 구현을 반영했습니다. 원본 guide 4개는 이번 표시 변경에서 제외했습니다. <a href="../workout-ui-implementation-20261028/index.html">시안·실제 캡처 비교 및 동작 검증</a>. 개별 원본 상태의 전수 재촬영이 아닌 대표 실행 근거입니다.</p>\n<script id="data"', 1)
backup = review / "index.before-workout-concepts.html"
if not backup.exists():
    shutil.copy2(source_file, backup)
source_file.write_text(source, encoding="utf-8")
(evidence / "review-mapping.json").write_text(json.dumps({"capture_ids": changed, "complete_total": complete, "partial_total": partial}, ensure_ascii=False, indent=2), encoding="utf-8")
print(json.dumps({"updated": len(changed), "complete_total": complete, "partial_total": partial}))
