from pathlib import Path
import json
here=Path(__file__).resolve().parent
assets=here/'build'/'assets'
assets.mkdir(parents=True,exist_ok=True)
data=json.loads((here/'scores.json').read_text('utf8'))
catalog=data['catalog']
live=data['live']
html=(here/'scoreOnly.html').read_text('utf8')
def sub(a,b):
 global html
 assert a in html,a
 html=html.replace(a,b)
sub('<title>听谱 · 自动转谱版 2.0.0</title>','''<meta http-equiv="Content-Security-Policy" content="default-src 'none'; script-src 'unsafe-inline'; style-src 'unsafe-inline'; connect-src 'self' blob:; media-src blob:; img-src data: blob:; base-uri 'none'; form-action 'none'"><title>听谱 · 手机演奏 2.0.0</title>''')
sub('</style>',(here/'mobile.css').read_text('utf8')+'</style>')
html=html[:html.index('<header>')]+'''<header><strong>♫ 听谱</strong><span class="tag">手机演奏 2.0.0</span><small class="push">离线曲库 · 七键编配</small></header>
<main>
<div id="pages"><button class="on">曲库</button><button>转谱</button><button>乐谱与演奏</button></div>
<div id="now" class="row" style="margin-bottom:16px">'''+html[html.index('<b id="currentName">'):]
sub('<section id="drop">','''<section id="builtin"><div class="row"><b>内置曲目</b><small class="push">乐器试听 · 独奏 · 合奏</small></div><div id="albums"></div>
<p>内置曲谱可直接试听和演奏，不含原曲录音。转谱请导入自己的音频或视频。</p><button id="liveSong">昔链 · 实奏接续版　竖笛独奏</button><p>前 68 个音来自实奏，后半段接自动谱，时长 2 分 44 秒。</p></section><section id="drop">''')
sub('拖入音频或视频，或选择本地文件','从手机导入音频或视频')
sub('<nav id="tabs">','''<div id="player"><div class="row"><b id="perform">自动演奏</b><span class="push" id="service">服务未开启</span></div>
<small>进入乐器界面后，点浮窗「校准」依次触碰音键中心。点「切谱」可选已保存的乐谱和声部。切谱后点「开始」演奏。</small>
<label class="row" id="touchRow">换键间隔<select id="release" class="push"><option value="24">连贯 · 24 毫秒</option><option value="48" selected>标准 · 48 毫秒</option><option value="72">防漏按 · 72 毫秒</option></select></label>
<small>误触打断按键后会自动续奏。要停下请点「停止」。如遇漏音可选防漏按，再重新打开浮窗。</small>
<div class="row"><label>循环 <input id="times" type="number" min="1" max="99" value="1" step="1"> 次</label><button id="enable">开启服务</button><button id="arm">打开浮窗</button></div></div>
<nav id="tabs">''')
sub('</main>','<footer id="credit">工具作者星空码MG7XQFMI支持作者请为作者的岛点赞谢谢</footer></main>')
sub('const priorSettings={}',"const catalog="+json.dumps(catalog,ensure_ascii=False,separators=(',',':'))+"\nconst liveScore="+json.dumps(live,ensure_ascii=False)+"\nlet activePack=null\nconst priorSettings={}")
sub('localStorage.setItem(key,JSON.stringify(items))','localStorage.setItem(key,JSON.stringify(items))'+chr(10)+'  syncShelf(items)')
sub('ensemble=!!i;current=selected()[0];render()', 'switchPackMode(!!i);ensemble=!!i;current=selected()[0];render()')
sub('function render(){' ,"""function render(){
 $('perform').textContent=name(current)+' · 自动演奏'
 Array.from($('albums').children).forEach((b,i)=>b.classList.toggle('on',activePack===i))""")
sub("clearClip();extracting=false;audioKey='';","""activePack=null
 $('useModel').checked=false
 Array.from($('albums').children).forEach((b,i)=>b.classList.toggle('on',activePack===i))
 clearClip();extracting=false;audioKey='';""")
sub('return {wordTimes,key:audioKey','return {pack:activePack,wordTimes,key:audioKey')
sub("const key=item.id+'-'+meta.key","if(Number.isInteger(meta.pack)&&catalog[meta.pack])return null\n const key=item.id+'-'+meta.key")
sub("if(action==='removeScore'&&record.media)","if(action==='removeScore'&&record.media&&record.media.pack==null)")
sub("if(!restored&&(busy||analyzing))return","if(!restored&&(busy||analyzing))return")
sub('function updateWords(){',"""function updateWords(){
 $('useModel').checked=false; $('useModel').disabled=true; $('useModel').parentElement.hidden=true
 $('engineNote').textContent='导入的音频使用手机本地快速转谱。'""")
sub('本地人声模型 · ROSVOT','使用内置人声分析')
sub('当前使用快速算法。开启本地模型可参考人声分句编配。','当前使用手机快速转谱。')
sub('ROSVOT / RWBD / RMVPE','内置人声分析')
sub('本地模型已完成','已使用预先分析的音高')
sub('使用浏览器本地存储。','乐谱保存在本机。卸载前请导出谱码。')
html=html[:html.index('// Use the existing authenticated loopback connection')]+"""function modelNotes(result){return phoneModel(result)}
"""+html[html.index('// Only newly transcribed vocal passages'):]
sub('a.click();setTimeout','exportPhone(a);setTimeout')
sub('link.click()','exportPhone(link)')
sub('await navigator.clipboard.writeText','Phone.copy')
sub("if(!opened)draftName=sourceFile.name.replace", "if(!opened)draftName=sourceFile.name.replace")
sub("if(result.nnInfo)$('analysis').textContent+=' '+result.nnInfo","if(result.nnInfo)$('analysis').textContent+=' '+result.nnInfo\n  $('notice').textContent=compact?'旋律优先 · 乐谱 '+compact.seconds.toFixed(1)+' 秒 · '+stacks+' 处多键':'已生成 '+tracks.length+' 轨 · '+stacks+' 处多键';pageAt(2)")
sub("stopClip();audio.pause();render();$('library').close();","stopClip();audio.pause();render();pageAt(item?2:0);$('library').close();")
sub("$('codeBox').close();render();","$('codeBox').close();render();pageAt(2);")
sub('\nbaseline=JSON.stringify(snapshot())\n','\n'+(here/'mobile.js').read_text('utf8')+'\nbaseline=JSON.stringify(snapshot())\n')
(assets/'index.html').write_text(html,'utf8')