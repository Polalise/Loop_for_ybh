"""Create native vector/state resources for the approved interaction concepts.

All PNGs are deterministic exports of the newly authored vector geometry.
App sources and existing assets are never overwritten.
"""
from pathlib import Path
import json, re, shutil, zipfile, subprocess
import xml.etree.ElementTree as ET
from PIL import Image, ImageDraw, ImageFont

ROOT=Path(__file__).resolve().parents[1]
OUT=ROOT/'design/assets/interaction-v1'
RES=OUT/'android/res'
for folder in ['svg/light','svg/dark','png/light','png/dark','android/res/drawable','android/res/color','android/res/values']:
    (OUT/folder).mkdir(parents=True,exist_ok=True)
def write(path,text):
    path.parent.mkdir(parents=True,exist_ok=True)
    path.write_text(text,encoding='utf-8')
def savejson(path,obj):write(path,json.dumps(obj,ensure_ascii=False,indent=2))
NS='http://schemas.android.com/apk/res/android'
HEADER='<?xml version="1.0" encoding="utf-8"?>\n'
themes={
 'light':dict(Primary='#4266E8',OnPrimary='#FFFFFF',Background='#F7F9FD',Surface='#FFFFFF',Text='#17264A',Muted='#60708A',Outline='#D9E1EF',Selected='#EDF2FF',Disabled='#DFE5EF',OnDisabled='#66758D',Error='#B4233C',OnError='#FFFFFF',ErrorContainer='#FFF0F2',OnErrorContainer='#762235',InfoContainer='#EDF2FF',OnInfoContainer='#233E86',Ripple='#244266E8'),
 'dark':dict(Primary='#A7B9FF',OnPrimary='#15265D',Background='#121824',Surface='#1C2535',Text='#EDF2FF',Muted='#B0BED4',Outline='#4E607C',Selected='#283754',Disabled='#354155',OnDisabled='#A3B1C6',Error='#FFB3C0',OnError='#5B0B20',ErrorContainer='#3B202B',OnErrorContainer='#FFD9DF',InfoContainer='#283754',OnInfoContainer='#D9E2FF',Ripple='#33A7B9FF')}
attr=lambda name:'?attr/loopInteraction'+name
# Close/check reuse Apache-2.0 AOSP geometry already shipped in this repository.
reused={}
for name,original in [('close','ic_action_cancel.xml'),('check','ic_action_check.xml')]:
    file=ROOT/'uhabits-android/src/main/res/drawable'/original
    reused[name]=ET.parse(file).find('path').get('{'+NS+'}pathData')
circle='M12,2 A10,10 0,1 1,12,22 A10,10 0,1 1,12,2 Z'
dot='M12,15.5 A1.25,1.25 0,1 1,12,18 A1.25,1.25 0,1 1,12,15.5 Z'
info_dot='M12,6 A1.25,1.25 0,1 1,12,8.5 A1.25,1.25 0,1 1,12,6 Z'
geometries={
 'error':[(circle,'Error'),('M11,6 H13 V13.5 H11 Z '+dot,'OnError')],
 'info':[(circle,'Primary'),(info_dot+' M11,10 H13 V18 H11 Z','OnPrimary')],
 'close':[(reused['close'],'Muted')],
 'check':[(reused['check'],'Primary')]}
copyright='''<!-- Close/check path geometry reused from this repository's AOSP icons.
Copyright (C) 2013 The Android Open Source Project. Licensed under Apache 2.0.
https://www.apache.org/licenses/LICENSE-2.0 -->\n'''
for key,paths in geometries.items():
    content=HEADER+(copyright if key in reused else '')
    content+=f'<vector xmlns:android="{NS}" android:width="24dp" android:height="24dp" android:viewportWidth="24" android:viewportHeight="24">\n'
    content+=''.join(f'    <path android:fillColor="{attr(role)}" android:pathData="{d}" />\n' for d,role in paths)+'</vector>\n'
    write(RES/'drawable'/f'ic_li_{key}.xml',content)

def shape(fill,stroke=None,radius=12,width=None):
    text='<shape android:shape="rectangle"><solid android:color="'+fill+'"/>'
    text+=f'<corners android:radius="{radius}dp"/>'
    if stroke:text+=f'<stroke android:width="{width or 1}dp" android:color="{stroke}"/>'
    return text+'</shape>'
def drawable(name,body):write(RES/'drawable'/f'{name}.xml',HEADER+body+'\n')
def root_shape(name,fill,stroke=None,radius=12):
    body=shape(fill,stroke,radius).replace('<shape ',f'<shape xmlns:android="{NS}" ',1)
    drawable(name,body)
def selector(items):return '<selector>'+''.join(f'<item {state}>{body}</item>' for state,body in items)+'</selector>'
def ripple(name,body,radius=12):
    drawable(name,f'<ripple xmlns:android="{NS}" android:color="{attr("Ripple")}"><item>{body}</item><item android:id="@android:id/mask">{shape("#FFFFFFFF",radius=radius)}</item></ripple>')
for name,fill in [('primary','Primary'),('secondary','Selected')]:
    ripple('bg_li_button_'+name,selector([('android:state_enabled="false"',shape(attr('Disabled'))),('',shape(attr(fill)))]))
drawable('bg_li_input',f'<selector xmlns:android="{NS}">'+
 f'<item android:state_enabled="false">{shape(attr("Disabled"),attr("Outline"))}</item>'+
 f'<item android:state_focused="true">{shape(attr("Surface"),attr("Primary"),width=2)}</item>'+
 f'<item android:state_activated="true">{shape(attr("Surface"),attr("Primary"),width=2)}</item>'+
 f'<item>{shape(attr("Surface"),attr("Outline"))}</item></selector>')
root_shape('bg_li_input_error',attr('Surface'),attr('Error'))
root_shape('bg_li_memo',attr('Surface'),attr('Outline'))
root_shape('bg_li_error_panel',attr('ErrorContainer'),radius=16)
root_shape('bg_li_info_panel',attr('InfoContainer'),radius=16)
version=selector([('android:state_enabled="false"',shape(attr('Disabled'),attr('Outline'),16)),('android:state_checked="true"',shape(attr('Selected'),attr('Primary'),16,2)),('android:state_selected="true"',shape(attr('Selected'),attr('Primary'),16,2)),('',shape(attr('Surface'),attr('Outline'),16))])
ripple('bg_li_version_option',version,radius=16)
drawable('bg_li_sheet',f'<shape xmlns:android="{NS}" android:shape="rectangle"><solid android:color="{attr("Surface")}"/><corners android:topLeftRadius="24dp" android:topRightRadius="24dp"/></shape>')
drawable('bg_li_sheet_handle',f'<shape xmlns:android="{NS}" android:shape="rectangle"><size android:width="32dp" android:height="4dp"/><solid android:color="{attr("Outline")}"/><corners android:radius="2dp"/></shape>')
for name,role in [('error','ErrorContainer'),('info','InfoContainer')]:
    drawable('badge_li_'+name,f'<layer-list xmlns:android="{NS}"><item><shape android:shape="oval"><size android:width="48dp" android:height="48dp"/><solid android:color="{attr(role)}"/></shape></item><item android:width="24dp" android:height="24dp" android:gravity="center" android:drawable="@drawable/ic_li_{name}"/></layer-list>')

for name,normal in [('primary_text','OnPrimary'),('secondary_text','Text'),('radio_tint','Muted')]:
    items=[f'<item android:state_enabled="false" android:color="{attr("OnDisabled")}"/>']
    if name=='radio_tint':items.append(f'<item android:state_checked="true" android:color="{attr("Primary")}"/>')
    items.append(f'<item android:color="{attr(normal)}"/>')
    write(RES/'color'/f'li_{name}.xml',HEADER+f'<selector xmlns:android="{NS}">'+''.join(items)+'</selector>\n')
attrs='<resources>\n'+''.join(f'    <attr name="loopInteraction{k}" format="color"/>\n' for k in themes['light'])+'</resources>\n'
write(RES/'values/li_attrs.xml',HEADER+attrs)
styles='<resources>\n'
for theme,colors in themes.items():
    styles+=f'    <style name="LoopInteraction{theme.title()}" parent="">\n'
    styles+=''.join(f'        <item name="loopInteraction{k}">{v}</item>\n' for k,v in colors.items())+'    </style>\n'
styles+='</resources>\n';write(RES/'values/li_themes.xml',HEADER+styles)
dims={'li_touch_min':48,'li_action_height':52,'li_content_padding':20,'li_sheet_padding':20,'li_field_padding':16,'li_icon_size':24,'li_badge_size':48,'li_group_gap':16,'li_field_gap':12,'li_label_gap':8,'li_error_padding':16}
write(RES/'values/li_dimens.xml',HEADER+'<resources>\n'+''.join(f'    <dimen name="{k}">{v}dp</dimen>\n' for k,v in dims.items())+'</resources>\n')

densities={'mdpi':1,'hdpi':1.5,'xhdpi':2,'xxhdpi':3,'xxxhdpi':4}
def polygon_points(path):
    tokens=re.findall(r'[MmLlZz]|-?\d*\.?\d+',path)
    points=[];index=0;mode='M';current=(0.,0.)
    while index<len(tokens):
        if tokens[index].isalpha():
            mode=tokens[index];index+=1
            if mode.lower()=='z':break
        x,y=float(tokens[index]),float(tokens[index+1]);index+=2
        if mode.islower():x,y=x+current[0],y+current[1]
        current=(x,y);points.append(current)
        if mode=='M':mode='L'
        elif mode=='m':mode='l'
    assert all(0<=v<=24 for point in points for v in point)
    return points
def draw_icon(name,theme,badge=False,scale=1):
    """Rasterize the same circle/line geometry at 4x then downsample."""
    colors=themes[theme]; logical=48 if badge else 24; factor=scale*4
    im=Image.new('RGBA',(round(logical*factor),round(logical*factor)),(0,0,0,0));draw=ImageDraw.Draw(im)
    offset=12 if badge else 0
    def box(coords):return tuple(round((v+(offset if j%2==0 else offset))*factor) for j,v in enumerate(coords))
    if badge:
        role='ErrorContainer' if name=='error' else 'InfoContainer'
        draw.ellipse((0,0,im.width-1,im.height-1),fill=colors[role])
    if name in ['error','info']:
        draw.ellipse(box((2,2,22,22)),fill=colors['Error' if name=='error' else 'Primary'])
        fg=colors['OnError' if name=='error' else 'OnPrimary']
        if name=='error':
            draw.rectangle(box((11,6,13,13.5)),fill=fg);draw.ellipse(box((10.75,15.5,13.25,18)),fill=fg)
        else:
            draw.ellipse(box((10.75,6,13.25,8.5)),fill=fg);draw.rectangle(box((11,10,13,18)),fill=fg)
    else:
        # The existing AOSP paths contain only M/L/implicit-coordinate pairs/z.
        points=[((x+offset)*factor,(y+offset)*factor) for x,y in polygon_points(reused[name])]
        draw.polygon(points,fill=colors['Muted' if name=='close' else 'Primary'])
    return im.resize((round(logical*scale),round(logical*scale)),Image.Resampling.LANCZOS)

inventory=[]
for theme,colors in themes.items():
    for name in geometries:
        for badge in ([False,True] if name in ['error','info'] else [False]):
            base=('badge_li_' if badge else 'ic_li_')+name;size=48 if badge else 24
            paths=''.join(f'<path fill="{colors[role]}" d="{d}"/>' for d,role in geometries[name])
            if badge:
                bg=colors['ErrorContainer' if name=='error' else 'InfoContainer']
                paths=f'<circle cx="24" cy="24" r="24" fill="{bg}"/><g transform="translate(12 12)">{paths}</g>'
            svg=f'<svg xmlns="http://www.w3.org/2000/svg" width="{size}" height="{size}" viewBox="0 0 {size} {size}"><title>{base} {theme}</title>{paths}</svg>\n'
            if name in reused:svg=copyright+svg
            write(OUT/'svg'/theme/(base+'.svg'),svg)
            for density,scale in densities.items():
                target=OUT/'png'/theme/density/(base+'.png');target.parent.mkdir(parents=True,exist_ok=True)
                image=draw_icon(name,theme,badge,scale);image.save(target)
                inventory.append(dict(file=target.relative_to(OUT).as_posix(),kind='transparent vector export',logical_dp=size,pixels=list(image.size),theme=theme,density=density))

# Asset-only contact sheet. UI state specimens are native-resource previews,
# not additional app mockups or screenshots.
fontpath=Path('C:/Windows/Fonts/malgun.ttf')
font=lambda size:ImageFont.truetype(str(fontpath),size)
board=Image.new('RGB',(1440,1000),'#EDF0F5');d=ImageDraw.Draw(board)
d.text((45,30),'Loop · 인터랙션 에셋 v1',font=font(34),fill='#17264A')
d.text((45,88),'시안 기반 벡터 · 투명 PNG · Android 상태별 리소스',font=font(20),fill='#60708A')
for n,theme in enumerate(themes):
    c=themes[theme];left=40+n*710;top=145
    d.rounded_rectangle((left,top,left+690,top+805),radius=20,fill=c['Background'])
    d.text((left+24,top+20),'LIGHT' if theme=='light' else 'DARK',font=font(23),fill=c['Text'])
    for j,(name,title) in enumerate([('error','오류'),('info','정보'),('close','닫기 · 기존 경로'),('check','체크 · 기존 경로')]):
        x=left+28+j*163;y=top+80
        icon=draw_icon(name,theme,False,2);board.paste(icon,(x+30,y),icon)
        d.text((x+4,y+65),title,font=font(15),fill=c['Muted'])
    for j,name in enumerate(['error','info']):
        x=left+30+j*180;y=top+207
        icon=draw_icon(name,theme,True,1.5);board.paste(icon,(x,y),icon)
        d.text((x,y+84),'오류 배지 48dp' if name=='error' else '정보 배지 48dp',font=font(17),fill=c['Muted'])
    y=top+365
    for j,(label,fill,fg) in enumerate([('기본',c['Primary'],c['OnPrimary']),('보조',c['Selected'],c['Text']),('비활성',c['Disabled'],c['OnDisabled'])]):
        x=left+24+j*215
        d.rounded_rectangle((x,y,x+200,y+68),radius=12,fill=fill)
        d.text((x+68,y+18),label,font=font(20),fill=fg)
    y+=100
    d.rounded_rectangle((left+24,y,left+665,y+80),radius=12,fill=c['Surface'],outline=c['Primary'],width=2)
    d.text((left+46,y+22),'포커스 입력 테두리 · 2dp',font=font(20),fill=c['Text'])
    y+=108
    d.rounded_rectangle((left+24,y,left+665,y+100),radius=16,fill=c['ErrorContainer'])
    d.text((left+46,y+18),'오류 안내 영역',font=font(22),fill=c['OnErrorContainer'])
    d.text((left+46,y+53),'문구는 실제 화면에서 표시합니다.',font=font(18),fill=c['OnErrorContainer'])
    y+=125
    d.rounded_rectangle((left+24,y,left+665,y+95),radius=16,fill=c['Selected'],outline=c['Primary'],width=2)
    d.text((left+46,y+25),'충돌 버전 선택 영역',font=font(22),fill=c['Text'])
board.save(OUT/'preview.png')
savejson(OUT/'tokens.json',dict(themes=themes,dimensions_dp=dims,icon_glyph_dp=24,icon_touch_min_dp=48,button_states=['default','pressed ripple','disabled'],input_states=['default','focused','activated','disabled','explicit error'],option_states=['default','selected or checked','disabled']))
savejson(OUT/'manifest.json',dict(version=1,reference_concepts=['../../../outputs/ui-improvement-concepts-20261028/01-number-entry.png','../../../outputs/ui-improvement-concepts-20261028/02-memo-save-failure.png','../../../outputs/ui-improvement-concepts-20261028/03-sync-conflict.png'],new_icon_glyphs=['error','info'],reused_icon_paths=['close','check'],png_exports=inventory,android_files=[p.relative_to(OUT).as_posix() for p in RES.rglob('*.xml')],status='Asset package only; not integrated into the app',quota_heartbeat='Not registered: model mapping / secondary limit availability is unknown'))
readme='''# Loop 인터랙션 에셋 v1

수치 입력·메모 저장 실패·동기화 충돌 시안에서 필요한 리소스다. 앱 코드·기존 에셋은 수정하지 않았다.

[전체 미리보기](preview.png) · [색상/치수](tokens.json) · [파일 명세](manifest.json)

## 구성

- 새 오류/정보 아이콘 각 1종, 기존 AOSP 닫기/체크 경로 재사용 각 1종. 24dp glyph.
- 오류/정보 배지 각 1종. 48dp 원형 배경 안에 24dp glyph.
- SVG 밝음/어두움 12개, 투명 PNG 60개(mdpi~xxxhdpi). PNG는 벡터 도형의 결정적 내보내기다.
- Android 벡터·배지·입력·버튼·시트·오류/정보 영역·버전 선택 배경, 색 상태 목록, 테마와 치수.

## 화면별 연결

| 화면 | 리소스 |
|---|---|
| 수치 입력 | bg_li_sheet, bg_li_input, bg_li_input_error, bg_li_button_primary/secondary, ic_li_close |
| 메모 실패 | bg_li_memo, bg_li_error_panel, badge_li_error, bg_li_button_primary/secondary |
| 충돌 비교 | bg_li_sheet, bg_li_version_option, badge_li_info, bg_li_button_primary, li_radio_tint |

## 적용 계약

1. `android/res`는 통합용 준비 폴더다. 아직 앱의 res에 복사하거나 Activity에 적용하지 않았다. 파일명에 li_ 접두사를 사용했다.
2. 대상 화면의 전용 Context/Theme에 `LoopInteractionLight` 또는 `LoopInteractionDark` 테마 항목을 먼저 적용한다. 기존 앱은 사용자 지정 테마를 사용하므로 values-night에 의존하지 않는다. 화면 전체에 전역 적용하지 않는다.
3. 공통 파랑은 기존 Showcase 토큰 #4266E8을 따른다. 프로젝트/운동/생활/PC 화면의 기존 영역별 primary 계약은 유지하며, 통합 시 `loopInteractionPrimary`와 `loopInteractionOnPrimary`를 해당 화면의 실제 색 역할로 함께 설정한다.
4. Android 벡터를 우선 사용한다. SVG와 PNG는 디자인 도구·미리보기용 대안이며 세 형식을 앱에 중복 탑재할 필요가 없다. SVG에는 구체적인 light/dark 색이 들어 있고 Android XML은 테마 역할을 사용한다.
5. 아이콘은 24dp로 그려도 클릭 영역은 최소 48dp다. 배지는 정보 전달용이면 클릭 대상으로 만들지 않는다. 의미는 문구와 함께 전달한다.
6. 버튼은 minHeight 52dp, 입력은 minHeight 56dp(최소 터치 48dp), 본문은 sp로 표시하고 글꼴 확대 시 높이를 늘린다. 배경 drawable 자체가 터치 크기나 여백을 강제하지 않으므로 layout에서 지정한다.
7. 문구·날짜·수치·단위·메모·선택 상태는 이미지에 포함하지 않는다. 키보드는 Android IME, 버전 선택은 네이티브 RadioButton과 buttonTint를 사용한다. 옵션 선택 시 선택 컨테이너의 isSelected/isChecked도 같은 데이터에서 갱신한다.
8. bg_li_input_error는 명시 오류 배경이다. 별도 오류 문구를 입력 아래 지속 표시한다. 포커스 선택자가 오류를 덮지 않도록 오류 상태 해제 때만 일반 bg_li_input으로 복귀시킨다.
9. bg_li_version_option은 checked/selected/default/disabled를 제공한다. 실제 선택 전 적용 버튼을 활성화하지 않는다. 시안의 선택 표시는 사용자가 한 항목을 선택한 뒤의 예시이며 자동 추천이 아니다.
10. 시트 핸들은 32×4dp 장식이다. Android 표준 시트 컴포넌트가 이미 핸들을 제공하면 추가하지 않는다. 최종 IME 인셋·Back·포커스·TalkBack·리플과 확대 글꼴은 화면 통합 후 확인해야 한다.

큰 사진/배너/새 3D 그림은 세 시안에 새로 필요하지 않다. 프로젝트 배경의 기존 `bg_showcase_project.webp`와 승인된 아이콘을 그대로 재사용한다. 새 글자 수 제한이나 기능은 추가하지 않는다.

## 검증

PNG/SVG/XML 무결성·투명도·밀도별 크기·색상 대비와 Android AAPT2 리소스 compile/link를 확인한다. 결과는 inspection.json이다. Android 실제 화면에 적용한 검증을 의미하지 않는다.
'''
write(OUT/'README.md',readme)
write(OUT/'NOTICE.md','''# 출처

오류·정보 도형과 배경/테마는 이번 시안용으로 작성했다.

닫기·체크 pathData는 저장소의 `uhabits-android/src/main/res/drawable/ic_action_cancel.xml`, `ic_action_check.xml`을 재사용했으며 크기(24dp)와 테마 색만 바꿨다. 원 저작권: Copyright (C) 2013 The Android Open Source Project. Apache License 2.0: https://www.apache.org/licenses/LICENSE-2.0

벡터 XML과 파생 SVG에 원 출처 표기를 보존했다. 기존 브랜드 에셋은 복제하지 않았으며 해당 에셋의 기존 출처를 따른다.
''')

def luminance(color):
    rgb=[int(color[i:i+2],16)/255 for i in (1,3,5)]
    rgb=[v/12.92 if v<=.04045 else ((v+.055)/1.055)**2.4 for v in rgb]
    return sum(a*b for a,b in zip(rgb,[.2126,.7152,.0722]))
contrasts={}
for theme,c in themes.items():
    contrasts[theme]={}
    for fg,bg in [('Text','Background'),('Text','Surface'),('Muted','Surface'),('OnPrimary','Primary'),('OnError','Error'),('OnErrorContainer','ErrorContainer'),('OnInfoContainer','InfoContainer')]:
        l1,l2=sorted([luminance(c[fg]),luminance(c[bg])]);ratio=(l2+.05)/(l1+.05)
        assert ratio>=4.5,(theme,fg,bg,ratio)
        contrasts[theme][fg+'/'+bg]=round(ratio,2)
for p in list(RES.rglob('*.xml'))+list((OUT/'svg').rglob('*.svg')):ET.parse(p)
for x in inventory:
    with Image.open(OUT/x['file']) as im:
        assert im.mode=='RGBA' and list(im.size)==x['pixels']
        assert im.getchannel('A').getextrema()==(0,255)

sdk=ROOT/'work/tools/android-sdk';aapt=sdk/'build-tools/35.0.0/aapt2.exe';jar=sdk/'platforms/android-36/android.jar'
work=ROOT/'work/interaction-assets-check';work.mkdir(parents=True,exist_ok=True)
write(work/'AndroidManifest.xml','<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.loop.assetcheck"><uses-sdk android:minSdkVersion="23" android:targetSdkVersion="28"/><application android:theme="@style/LoopInteractionLight"/></manifest>')
checks=[]
for command in [[str(aapt),'compile','--dir',str(RES),'-o',str(work/'compiled.zip')],[str(aapt),'link','-o',str(work/'assetcheck.apk'),'--manifest',str(work/'AndroidManifest.xml'),'-I',str(jar),str(work/'compiled.zip')]]:
    r=subprocess.run(command,capture_output=True,text=True)
    checks.append(dict(command=command,status=r.returncode,stdout=r.stdout,stderr=r.stderr))
    if r.returncode:break
inspection=dict(svg_count=len(list((OUT/'svg').rglob('*.svg'))),png_count=len(inventory),android_xml_count=len(list(RES.rglob('*.xml'))),xml_svg_parse='passed',rgba_dimensions_alpha='passed',contrast_ratios=contrasts,aapt2=checks,app_integration=False)
savejson(OUT/'inspection.json',inspection)
if not all(c['status']==0 for c in checks):raise SystemExit(json.dumps(checks,ensure_ascii=False))
archive=ROOT/'outputs/Loop-interaction-assets-v1.zip'
with zipfile.ZipFile(archive,'w',zipfile.ZIP_DEFLATED) as z:
    for path in OUT.rglob('*'):
        if path.is_file():z.write(path,'interaction-v1/'+path.relative_to(OUT).as_posix())
with zipfile.ZipFile(archive) as z:assert z.testzip() is None
print(json.dumps(dict(output=str(OUT),archive=str(archive),svg=inspection['svg_count'],png=inspection['png_count'],android_xml=inspection['android_xml_count'],aapt2='compile/link passed',contrast='all tested text pairs >=4.5'),ensure_ascii=False))
