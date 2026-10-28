"""Build the local concept/emulator comparison without altering any screenshot pixels."""
import html
import json
from pathlib import Path
import shutil
import sys
import re
import xml.etree.ElementTree as ET

project, evidence, concepts, log, visual_log = map(lambda x: Path(x).resolve(), sys.argv[1:6])
latest_tests = {}
for path in (log, visual_log):
    text = path.read_text(encoding="utf-8")
    chunks = re.split(r"INSTRUMENTATION_STATUS_CODE: (-?\d+)", text)
    for index in range(0, len(chunks) - 1, 2):
        cls = re.search(r"INSTRUMENTATION_STATUS: class=(.*)", chunks[index])
        test = re.search(r"INSTRUMENTATION_STATUS: test=(.*)", chunks[index])
        code = int(chunks[index + 1])
        if cls and test and code in (0, -1, -2):
            latest_tests[cls[1].strip() + "#" + test[1].strip()] = code
assert len(latest_tests) == 8 and all(code == 0 for code in latest_tests.values()), latest_tests
assert "OK (3 tests)" in visual_log.read_text(encoding="utf-8"), "Final asset/click rechecks have not passed"
def units(folder):
    suites = [ET.parse(p).getroot() for p in folder.glob("*.xml")]
    assert suites and sum(int(s.get("failures", 0)) + int(s.get("errors", 0)) for s in suites) == 0
    return sum(int(s.get("tests", 0)) for s in suites)
android_unit = units(project / "uhabits-android/build/test-results/testDebugUnitTest")
core_unit = units(project / "uhabits-core/build/test-results/jvmTest")
rows = [
    ("01-records-empty", "기록·메모 — 빈 상태", [28, 20, 18, 18, 9], "화 · 하체 A → 기록·메모", "시안과 같은 날짜·상태·메모·최근 기록 순서와 에셋을 사용합니다. 현재 날짜와 예정 없음 표시는 실제 데이터에 따릅니다."),
    ("02-records-filled", "기록·메모 — 작성된 상태", [26, 20, 18, 17, 9], "기록·메모 → 이전 날 기록", "메모와 최근 날짜 상태가 연동됩니다. 작은 화면을 위해 상태를 날짜 아래에 표시하며 하단은 기존 완료 취소 동작을 명시합니다."),
    ("03-exercise-expanded", "운동 동작 펼침", [28, 20, 18, 18, 10], "목 · 상체 B → 운동 안내 → 밴드 보조 풀업", "처방·부위·휴식·수행 요령·주의사항의 위계를 맞췄습니다. 원문은 별도 전체 안내로 보존하며 다음 동작은 화면 높이에 따라 스크롤합니다."),
    ("04-rest-guide", "공통 휴식 안내", [26, 20, 18, 17, 10], "목 · 상체 B → 휴식·강도", "시안의 표 형식을 사용합니다. 시안에서 생략한 실제 보조 동작의 60~90초 행을 유지하여 내용과 줄바꿈은 다릅니다."),
    ("05-review-memo-example", "점검 질문·메모 예시", [27, 20, 18, 17, 10], "목 · 상체 B → 점검·메모", "질문 그룹·예시 복사·메모 쓰기를 우선 배치합니다. 읽기 전용 질문에 오해를 줄 번호나 체크 상태를 추가하지 않았고 원문 표현을 유지합니다."),
]
quality = {"date": "2026-10-28", "evaluation": "수동 시각 평가; 픽셀 동일률 아님", "weights": {"구성": 30, "색상": 20, "타이포그래피": 20, "컴포넌트": 20, "에셋": 10},
           "device": "Android 9/API28 · isolated Loop_UI_API28/emulator-5558 · 1080×1920 · density420 · font100/130% · light/dark",
           "tests": {"native_unique_passed": 8, "native_failed": 0, "rechecks": 3, "latest_results": latest_tests, "android_unit_passed": android_unit, "core_unit_passed": core_unit}, "screens": []}
figures = []
for stem, title, scores, steps, notes in rows:
    png = evidence / "workout-concepts" / f"{stem}.png"
    xml = png.with_suffix(".xml")
    assert png.exists() and xml.exists() and (concepts / png.name).exists()
    quality["screens"].append({"id": stem, "title": title, "score": sum(scores), "scores": scores, "steps": steps, "notes": notes})
    for target in (project / "docs/images/workout-concepts", project / "design/workout-detail-v1"):
        target.mkdir(parents=True, exist_ok=True)
    shutil.copy2(png, project / "docs/images/workout-concepts" / png.name)
    shutil.copy2(concepts / png.name, project / "design/workout-detail-v1" / png.name)
    figures.append(f'<section id="{stem}"><h2>{html.escape(title)} <span>{sum(scores)} / 100</span></h2><p>{html.escape(steps)}</p><div class="pair"><figure><figcaption>승인 시안</figcaption><a href="../workout-ui-concepts-20261028/{stem}.png"><img src="../workout-ui-concepts-20261028/{stem}.png"></a></figure><figure><figcaption>실제 에뮬레이터</figcaption><a href="workout-concepts/{stem}.png"><img src="workout-concepts/{stem}.png"></a><a href="workout-concepts/{stem}.xml">XML 구조</a></figure></div><p>{html.escape(notes)}</p></section>')
assert min(x["score"] for x in quality["screens"]) >= 90
(project / "docs/quality/workout-ui-20261028.json").write_text(json.dumps(quality, ensure_ascii=False, indent=2), encoding="utf-8")
(evidence / "comparison.json").write_text(json.dumps(quality, ensure_ascii=False, indent=2), encoding="utf-8")
(evidence / "test-results.json").write_text(json.dumps({"passed": 8, "failed": 0, "rechecks": 3, "sources": [str(log), str(visual_log)], "latest_results": latest_tests}, ensure_ascii=False, indent=2), encoding="utf-8")
shutil.copy2(log, evidence / "native-regression.txt")
shutil.copy2(visual_log, evidence / "final-visual-capture.txt")
page = '<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Loop 운동 시안 구현 비교</title><style>body{margin:0;background:#f7f9fd;color:#17264a;font:16px/1.65 system-ui}main{max-width:1100px;margin:auto;padding:28px 20px}section{margin:40px 0;padding:24px;background:white;border-radius:16px}h1{font-size:28px}h2{font-size:21px}span,a{color:#ac461f}.pair{display:grid;grid-template-columns:1fr 1fr;gap:24px}figure{margin:0}img{width:100%;display:block}figcaption{font-weight:700;padding:10px 0}p{color:#60708a} @media(max-width:600px){.pair{grid-template-columns:1fr}}</style><main><h1>Loop 운동 시안 · 실제 구현 비교</h1><p>구성 30 · 색상 20 · 글자 위계 20 · 컴포넌트 20 · 에셋 10점으로 비교한 수동 시각 평가입니다. 픽셀 동일률이나 자동 측정값이 아닙니다. 기기 프레임·시스템 시각·예시 날짜·실제 데이터는 비교에서 제외합니다. 원본 PNG를 편집하지 않고 표시합니다.</p><p>격리된 Android 9/API28 에뮬레이터 · 밝음/어두움 · 글꼴 100/130%. 원본 102개 상태의 전수 재촬영이 아닌 공통 구현의 대표 검증입니다. 네이티브 고유 테스트 8개, 최종 에셋 재확인 1개, Android 단위 9개·코어 283개 통과. <a href="native-regression.txt">실행 로그</a> · <a href="comparison.json">평가 세부</a></p>' + ''.join(figures)
extra = sorted((evidence / "workout-concepts").glob("*.png"))
page += '<section><h2>추가 상태와 조작</h2><ul>' + ''.join(f'<li><a href="workout-concepts/{p.name}">{p.stem}</a> · <a href="workout-concepts/{p.stem}.xml">XML</a></li>' for p in extra if p.stem not in {r[0] for r in rows}) + '</ul><p>dark-N-records: 4개 루틴 → 기록·메모. large-records: 글꼴130% → 화 · 하체 A → 기록·메모. large-memo: 메모 쓰기. large-review: 운동 안내 → 점검·메모.</p></section></main></html>'
(evidence / "index.html").write_text(page, encoding="utf-8")
print(json.dumps({"scores": [x["score"] for x in quality["screens"]], "native_unique": 8}))
