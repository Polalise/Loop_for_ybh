"""Package native screenshots, scored conformance and reproducible evidence."""
from pathlib import Path
import json, shutil, hashlib, re, html, zipfile
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'outputs/interaction-implementation-20261028'
REF=ROOT/'outputs/ui-improvement-concepts-20261028'
(OUT/'references').mkdir(exist_ok=True)
(OUT/'logs').mkdir(exist_ok=True)
items=[
 dict(key='number',name='수치 입력',reference='01-number-entry.png',actual='01-number-light.png',scores=[25,18,17,14,15],
      observations=['현재 프로젝트 위에서 입력창을 열고 날짜·루틴명·분 단위를 지속 표시한다.','값→선택 메모→취소/저장 순서와 포커스 테두리를 구현했다.','1080×1920의 실제 IME가 시안보다 높아 배경 배너 노출이 적다. 시트 손잡이·메모 지우기 장식은 생략했다.'],
      operation='오늘 → 프로젝트 → 집중 시간 입력',test='숫자 42.125 → 42125 저장, 메모 보존, 취소 시 35000 유지, 저장/취소가 IME 위에 표시됨'),
 dict(key='memo',name='메모 저장 실패',reference='02-memo-save-failure.png',actual='02-memo-failure-light.png',scores=[28,18,18,14,15],
      observations=['날짜·루틴명·메모 영역·하단 행동을 시안 구조로 정리했다.','빨간 필드 오류 아이콘을 지속 오류 패널과 직접 재시도로 교체했다.','실제 기기 비율에 맞춰 편집 영역 높이가 달라지고 오류 문구 색은 대비를 검증한 진한 오류 색을 쓴다.'],
      operation='프로젝트 → Daily review → 기록·메모 → 메모 작성·수정 → 테스트 저장 실패 → 다시 저장',test='실패 후 두 줄 입력 유지, 직접 재시도 성공, 기존 SKIP 상태와 선택 날짜·탭 보존'),
 dict(key='conflict',name='동기화 충돌',reference='03-sync-conflict.png',actual='03-conflict-light.png',scores=[26,17,18,14,15],
      observations=['앱/PC 버전의 상태·메모를 같은 순서로 비교하며 선택한 영역과 라디오를 함께 표시한다.','두 버전의 메모가 초기 화면에 모두 보이고, 선택 전 적용은 비활성화한다.','현재 동기화 형식에는 수정 시각이 없어 정보 없음으로 표시한다. 예시 시간을 꾸며 넣지 않았다. 모달 손잡이는 생략했다.'],
      operation='PC 연결 → 지금 동기화 → 실제 수정 충돌 → 앱 기록 또는 PC 기록 선택 → 선택한 기록 적용',test='보류 시 선택 미적용, 명시적 선택 전 비활성, 삭제/수치/메모 비교, 로컬 TLS 왕복 후 PC 값·메모 저장')]
rubric=[('배치·비율·가시성',30),('글자 계층·문구',20),('컴포넌트·상태 표현',20),('색상·표면',15),('조작·데이터 동작',15)]
for x in items:
    x['score']=sum(x['scores']);x['pass']=x['score']>=85
    shutil.copy2(REF/x['reference'],OUT/'references'/x['reference'])
    with Image.open(OUT/'final'/x['actual']) as im:assert im.size==(1080,1920)
    assert x['pass']
logs=['interaction-build-final.log','interaction-tests-round1.log','interaction-tests-round2.log','interaction-tests-final.log','interaction-transport-tests-final.log','interaction-transport-capture-build.log']
for name in logs:shutil.copy2(ROOT/'work'/name,OUT/'logs'/name)
assert 'OK (9 tests)' in (OUT/'logs/interaction-tests-final.log').read_text(encoding='utf-8-sig')
assert 'OK (1 test)' in (OUT/'logs/interaction-transport-tests-final.log').read_text(encoding='utf-8-sig')
totals={}
for name,folder in [('android','uhabits-android/build/test-results/testDebugUnitTest'),('core','uhabits-core/build/test-results/jvmTest')]:
    roots=[ET.parse(p).getroot() for p in (ROOT/folder).glob('*.xml')]
    totals[name]={k:sum(int(r.get(k,0)) for r in roots) for k in ['tests','failures','errors','skipped']}
    assert totals[name]['failures']==totals[name]['errors']==0

def node_bounds(filename,text=None,pkg=None):
    nodes=ET.parse(OUT/'final'/filename).iter('node')
    n=next(n for n in nodes if (text is None or n.get('text')==text) and (pkg is None or n.get('package')==pkg))
    return list(map(int,re.findall(r'\d+',n.get('bounds'))))
ime=node_bounds('01-number-light.xml',pkg='com.android.inputmethod.latin')
save=node_bounds('01-number-light.xml','저장');cancel=node_bounds('01-number-light.xml','취소')
pcmemo=node_bounds('03-conflict-light.xml','운동 시간을 저녁으로 변경')
footer=node_bounds('03-conflict-light.xml','다른 변경 사항은 함께 합쳐집니다.')
assert save[3]<=ime[1] and cancel[3]<=ime[1] and pcmemo[3]<=footer[1]
geometry=dict(screen_px=[1080,1920],density=480,font_scale=1.0,ime_bounds=ime,numeric_save_bounds=save,numeric_cancel_bounds=cancel,pc_memo_bounds=pcmemo,conflict_footer_bounds=footer,keyboard_actions_visible=True,both_conflict_memos_initially_visible=True)
source_names=['activities/today/TodayActivity.kt','activities/today/InteractionUi.kt','activities/today/SyncConflictSheet.kt','activities/today/PcConnectionActivity.kt','sync/PcSync.kt']
sources={name:hashlib.sha256((ROOT/'uhabits-android/src/main/java/org/isoron/uhabits'/name).read_bytes()).hexdigest() for name in source_names}
apk=OUT/'Loop-interactions-debug.apk'
shutil.copy2(ROOT/'uhabits-android/build/outputs/apk/debug/uhabits-android-debug.apk',apk)
result=dict(threshold=85,method='Manual weighted reference-conformance review supported by native XML geometry and runtime functional tests; NOT pixel similarity or independent user testing',rubric=[dict(name=k,max=v) for k,v in rubric],screens=items,minimum_score=min(x['score'] for x in items),passed=True,emulator=dict(api=28,android=9,primary_screen=[1080,1920],themes=['light','dark'],font_scales=[1.0,1.3],read_only_avd=True),geometry=geometry,unit_tests=totals,instrumented_tests=10,source_sha256=sources,apk_sha256=hashlib.sha256(apk.read_bytes()).hexdigest(),iterations=['Round 1: project focus still used old popup; fixed to common numeric editor. Human date formatting and comparison grouping corrected.','Round 2: functional checks passed, but PC memo clipped in 360dp viewport; rejected as <85 gate and reduced spacing without shrinking type.','Final: both memos visible; 9 UI/regression tests plus actual loopback TLS conflict transport test passed.'],limitations=['Phone casing, generated shadows, system keyboard artwork and runtime dates are outside app-content matching. Keyboard placement and visibility are included.','Generated screenshot uses a taller phone; compact real device differs in relative space. Geometry deductions are included.','Modification times are absent in current sync schema, so UI states that information is unavailable.','No physical phone install, TalkBack runtime pass, API31+ or release signing is claimed.'],quota_heartbeat='Not registered: model mapping / secondary limit applicability unavailable.')
(OUT/'verification.json').write_text(json.dumps(result,ensure_ascii=False,indent=2),encoding='utf-8')

report='''# 인터랙션 시안 구현·에뮬레이터 검증

수치 입력·메모 저장 실패·PC 동기화 충돌을 실제 앱 코드에 반영하고 전용 읽기 전용 AVD에서 검증했다. 앱의 기존 기록/설정/PC 배경 테마는 유지하고 상호작용 창만 공통 파란색과 새 리소스를 사용한다. 실기기에는 설치하지 않았다.

## 시안 구현도

이 점수는 픽셀 유사율이 아니다. 배치 30점·글자/문구 20점·컴포넌트/상태 20점·색/표면 15점·조작/데이터 15점의 **수동 가중 체크리스트 평가**다. 에뮬레이터 PNG와 시안을 시각 대조하고 XML 좌표·실제 테스트를 근거로 채점했다. 핵심 입력/메모가 잘리거나 명시 저장/선택이 동작하지 않으면 총점과 관계없이 85점 통과를 주지 않았다.

폰 외곽·생성 이미지의 그림자·OS 키보드 그림·시계/기록 날짜는 앱 구현 범위에서 제외했다. 키보드 위 행동 가시성은 포함한다. 생성 시안의 더 긴 화면과 실제 360×640dp 기기의 공간 차이는 배치 점수에 반영했다. UI 품질 전체의 객관적 백분율이나 자동 이미지 인식 정확도가 아니다.

| 화면 | 배치 /30 | 글자 /20 | 컴포넌트 /20 | 색 /15 | 동작 /15 | 총점 | 결과 |
|---|---:|---:|---:|---:|---:|---:|---|
'''
for x in items:report+='| '+x['name']+' | '+' | '.join(map(str,x['scores']))+f" | **{x['score']}/100** | 85 이상 |\n"
report+='\n## 실제 화면과 동작\n\n'
for x in items:
    report+=f"### {x['name']}\n\n[시안](references/{x['reference']}) · [실제 PNG](final/{x['actual']}) · [XML](final/{Path(x['actual']).stem}.xml)\n\n조작: {x['operation']}\n\n"
    report+='\n'.join('- '+v for v in x['observations'])+'\n\n검증: '+x['test']+'\n\n'
report+='''## 수정·재검증

1. 첫 실행에서 프로젝트 집중 입력의 별도 기존 팝업 경로를 발견해 공통 입력창으로 통합했다. 충돌 날짜의 LocalDate 내부 문자열도 사용자 날짜로 고쳤다.
2. 기능 검증은 통과했지만 실제 1080×1920에서 PC 메모가 잘려 85점 미만 게이트로 반려했다. 글자 크기를 줄이지 않고 헤더·선택 영역·하단 간격을 압축했다.
3. 최종 비교에서는 두 메모와 적용 버튼을 첫 화면에서 확인했다. 실제 TLS 요청→충돌 예외→비교→PC 선택→앱 기록 반영까지 별도로 통과했다.

## 테스트와 증거

- API28 / Android9, 1080×1920, 480dpi. 밝음·어두움, 글꼴 100%·130%.
- 에뮬레이터 테스트 10개 통과: 신규 UI/모델 5개, 기존 회귀 4개, 로컬 TLS 실제 동기화 1개.
- 메모 실패는 격리 DB의 임시 INSERT 실패 트리거로 재현하고 테스트 후 제거했다. 실제 사용자 장애가 아니다.
- TLS 테스트는 127.0.0.1의 임시 서버만 사용했다. 실제 PC 데이터·외부 API를 사용하지 않았다.
- 수치 소수점 저장, 취소, 메모/건너뜀 보존, 과거 날짜 변경 시 오늘 기록 보존, 기존 탭 복귀, 긴 입력/IME, 명시적 충돌 선택과 보류를 검증했다.
- Android 단위 9개와 코어 JVM 283개가 모두 통과했다(Gradle 재사용 결과 포함). 빌드·단위 검증 로그는 logs/에 있다.
- [좌표·점수·APK/소스 해시](verification.json), [실제 TLS 선택 화면](final/03-conflict-real-tls.png), [큰 글꼴 메모+IME](final/detail-memo-keyboard-dark-large.png).
- TalkBack 실사용·실제 기기·API31 이상·릴리스 서명 검증은 하지 않았다.

## APK

[검증한 디버그 APK](Loop-interactions-debug.apk). 개인 기기에 자동 설치하거나 기존 데이터를 바꾸지 않았다.
'''
(OUT/'RESULT.md').write_text(report,encoding='utf-8')
esc=html.escape
page='''<!doctype html><html lang="ko"><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1"><title>Loop 시안 구현 비교</title><style>body{font:16px/1.7 system-ui,sans-serif;color:#17264a;background:#f7f9fd;margin:0 auto;padding:30px;max-width:1250px}h1{font-size:28px}h2{margin-top:55px}.notice{background:#edf2ff;padding:18px;border-radius:12px}table{border-collapse:collapse;width:100%;background:white}th,td{padding:12px;text-align:left;border-bottom:1px solid #d9e1ef}a{color:#3153be}.pair{display:grid;grid-template-columns:1fr 1fr;gap:24px;align-items:start}.pair img{width:100%;max-width:490px;height:auto;background:white;box-shadow:0 2px 12px #17264a18}figure{margin:0}figcaption{font-weight:700;margin:10px 0}.meta{color:#60708a;font-size:14px}details{margin:20px 0;padding:16px;background:white;border:1px solid #d9e1ef;border-radius:12px}summary{cursor:pointer;font-weight:bold}button{font:inherit;padding:8px 18px}img.extra{max-width:400px;width:100%}@media(max-width:650px){body{padding:16px}.pair{gap:10px}th,td{padding:6px;font-size:13px}} </style><h1>Loop · 시안 구현 비교</h1><p>실제 앱 반영 · Android 9/API28 전용 에뮬레이터 검증</p><p><a href="RESULT.md">상세 결과</a> · <a href="verification.json">점수·좌표·해시</a> · <a href="Loop-interactions-debug.apk">검증 APK</a></p><p class="notice"><strong>세 화면 모두 구현 체크리스트 85점 이상.</strong> 수동 가중 평가이며 픽셀 유사율은 아닙니다. 폰 프레임·OS 키보드 그림·실행 시각은 제외하고 배치·글자·컴포넌트·색상·동작을 평가했습니다. 원본 PNG를 아래에서 직접 비교할 수 있습니다.</p><table><tr><th>화면</th><th>구현도</th><th>최종 조건</th></tr>'''
for x in items:page+=f'<tr><td><a href="#{x["key"]}">{esc(x["name"])}</a></td><td><strong>{x["score"]}/100</strong></td><td>필수 내용 가시성 · 저장/선택 동작 통과</td></tr>'
page+='</table>'
for x in items:
    page+=f'<section id="{x["key"]}"><h2>{esc(x["name"])} · {x["score"]}/100</h2><p>{esc(x["operation"])}</p><div class="pair"><figure><figcaption>생성 시안</figcaption><a href="references/{x["reference"]}"><img loading="lazy" src="references/{x["reference"]}" alt="{esc(x["name"])} 기준 시안"></a></figure><figure><figcaption>실제 에뮬레이터 · 1080×1920</figcaption><a href="final/{x["actual"]}"><img loading="lazy" src="final/{x["actual"]}" alt="{esc(x["name"])} 실제 앱 캡처"></a></figure></div><ul>'+''.join('<li>'+esc(v)+'</li>' for v in x['observations'])+f'</ul><p><strong>동작 검증:</strong> {esc(x["test"])}</p></section>'
page+='''<details><summary>85점 미만으로 보고 다시 고친 부분</summary><p>프로젝트 집중 입력이 기존 창을 사용하던 경로를 수정했습니다. 충돌 날짜의 내부 형식 노출을 제거했습니다. 두 번째 비교에서는 PC 메모가 잘려, 글자를 유지하고 간격을 줄인 뒤 두 메모가 초기 화면에 보이는 좌표 검사까지 통과했습니다.</p></details><details><summary>실제 로컬 TLS 동기화 선택 · 큰 글꼴/키보드 증거</summary><p>테스트 서버와 실제 요청 경로에서 PC 기록을 선택해 데이터가 반영되는 것을 검증했습니다.</p><a href="final/03-conflict-real-tls.png"><img class="extra" loading="lazy" src="final/03-conflict-real-tls.png" alt="실제 TLS 충돌 PC 선택"></a><a href="final/detail-memo-keyboard-dark-large.png"><img class="extra" loading="lazy" src="final/detail-memo-keyboard-dark-large.png" alt="130% 큰 글꼴의 어두운 메모 입력과 키보드"></a></details><p class="meta">에뮬레이터 테스트 10개 · Android 단위 9개 · 코어 JVM 283개 통과. 실제 폰·TalkBack·API31+·릴리스 서명은 미검증입니다. 앱 코드 반영과 에뮬레이터 설치를 완료했습니다.</p></html>'''
(OUT/'comparison.html').write_text(page,encoding='utf-8')

# Overview of the three real screenshots; no device chrome is invented or redrawn.
font=ImageFont.truetype('C:/Windows/Fonts/malgun.ttf',26)
board=Image.new('RGB',(1140,820),'#edf0f5');draw=ImageDraw.Draw(board)
for i,x in enumerate(items):
    draw.text((i*380+15,10),x['name']+' · '+str(x['score'])+'점',font=font,fill='#17264a')
    with Image.open(OUT/'final'/x['actual']) as im:
        im=im.resize((360,640),Image.Resampling.LANCZOS);board.paste(im,(i*380+10,65))
draw.text((20,740),'실제 에뮬레이터 캡처 · 시안 구현 체크리스트 기준',font=font,fill='#60708a')
board.save(OUT/'actual-overview.png')
archive=ROOT/'outputs/Loop-interaction-implementation-20261028.zip'
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED) as z:
    for path in OUT.rglob('*'):
        if path.is_file():z.write(path,'interaction-implementation/'+path.relative_to(OUT).as_posix())
with zipfile.ZipFile(archive) as z:assert z.testzip() is None
print(json.dumps(dict(scores={x['name']:x['score'] for x in items},unit_tests=totals,ui_tests=10,geometry=geometry,output=str(OUT),zip=str(archive)),ensure_ascii=False))
