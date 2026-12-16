function pageAt(index){
 document.body.dataset.page=String(index)
 Array.from($('pages').children).forEach((b,i)=>b.classList.toggle('on',i===index))
 window.scrollTo(0,0)
 if(index===0&&clipBuffer)requestAnimationFrame(()=>paintClip())
 if(index===2)requestAnimationFrame(()=>window.dispatchEvent(new Event('resize')))
}
function serviceStatus(ready){
 $('service').textContent=ready?'服务已开启':'服务未开启'
 $('enable').textContent=ready?'系统设置':'开启服务'
}
async function choosePack(i){
 if(busy||analyzing||extracting)return
 if(dirty()&&!confirm('当前有未保存的修改，切换曲目吗？'))return
 await task(async()=>{
  const m=catalog[i]
  $('notice').textContent='正在载入 '+m.title
  endPreview();stopClip();audio.pause()
  await loadAudio(null)
  activePack=i
  scores.splice(0,4,...m.solo)
  $('flowSolo').checked=true
  ensemble=false;solo=current=tab=0;group=[0,1,2,3]
  $('multiKeys').checked=$('followWords').checked=$('legato').checked=$('sevenMode').checked=true
  $('focusMode').value='auto'
  $('division').value=priorSettings.division='4';$('bpm').value=priorSettings.bpm=String(m.bpm)
  opened=null;draftName=m.title;baseline=JSON.stringify(snapshot())
  render();$('notice').textContent='已载入独奏谱 · 竖笛已缩短空白，合奏按原曲时长。'
  $('analysis').textContent='已载入 '+m.title+'，可试听或演奏。重新转谱请导入音频。'
  pageAt(2)
 })
}
// Swap only unmodified presets. Never replace a saved or edited track.
function switchPackMode(toBand){
 const m=catalog[activePack]
 if(!m||opened||Number($('bpm').value)!==m.bpm||Number($('division').value)!==4)return
 const from=toBand?m.solo:m.s,to=toBand?m.s:m.solo
 let kept=false
 for(let k=0;k<4;k++){
  if(scores[k]===from[k])scores[k]=to[k]
  else if(scores[k]!==to[k])kept=true
 }
 $('notice').textContent=kept?'已保留编辑过的声部。需要各轨对齐时，请另存后重新生成。':
    toBand?'已切换为合奏谱，保留原曲时长。':'已切回独奏谱，竖笛使用旋律优先。'
}
$('liveSong').onclick=async()=>{
 if(busy||analyzing||extracting)return
 if(dirty()&&!confirm('当前有未保存的修改，打开实奏接续版吗？'))return
 endPreview();stopClip();audio.pause()
 await loadAudio(null)
 opened=null;draftName='昔链 · 实奏接续'
 scores.splice(0,4,liveScore,'','','')
 ensemble=false;solo=current=tab=0;group=[0,1,2,3]
 $('multiKeys').checked=false
 $('legato').checked=$('flowSolo').checked=true
 $('division').value=priorSettings.division='4';$('bpm').value=priorSettings.bpm='120'
 baseline=JSON.stringify(snapshot())
 render();pageAt(2)
 $('notice').textContent='昔链 · 实奏接续 · 竖笛单键 · 2 分 44 秒'
}
function phoneModel(result){
 result.nnActive=null;result.joined=null;result.nnInfo='';result.nnUsed=false
 result.parts={};result.referenceIds=[];result.vocalEvents=null
 result.filtered=0;result.key=0;result.seven=null;result.articulation=null
}
async function exportPhone(anchor){
 try{
  const blob=await (await fetch(anchor.href)).blob()
  if(!Phone.begin())throw Error('正在导出，请稍后重试')
  for(let i=0;i<blob.size;i+=196608){
   const bytes=new Uint8Array(await blob.slice(i,i+196608).arrayBuffer())
   let s=''
   for(let n=0;n<bytes.length;n+=8192)s+=String.fromCharCode(...bytes.subarray(n,n+8192))
   if(!Phone.write(btoa(s)))throw Error('导出失败，请检查空间或缩短选段')
  }
  Phone.save(anchor.download,(blob.type||'text/plain').split(';')[0])
 }catch(e){alert(e.message)}
}
for(const [i,b] of [...$('pages').children].entries())b.onclick=()=>pageAt(i)
for(const [i,m] of catalog.entries()){
 const b=document.createElement('button'),s=document.createElement('small')
 b.textContent=m.title;s.textContent=m.bpm+' BPM'
 b.append(s);b.onclick=()=>choosePack(i);$('albums').append(b)
}
// Mirror just the saved score data. Neither media nor WebView references
// are needed by the overlay after the activity leaves the foreground.
function syncShelf(items){
 const saved=items.slice().sort((a,b)=>b.updated-a.updated).map(item=>{
  const ids=item.ensemble?item.group:[item.solo]
  return {id:item.id,name:item.name,bpm:Number(item.bpm),div:Number(item.division||1),
   legato:item.legato!==false,ensemble:!!item.ensemble,updated:item.updated,
   scores:[0,1,2,3].map(i=>ids.includes(i)?item.scores[i]:'')}
 })
 const built=[{id:'live-flute',name:'昔链 · 实奏接续',bpm:120,div:4,legato:true,ensemble:false,builtin:true,scores:[liveScore,'','','']}]
 for(const band of [false,true])catalog.forEach((song,i)=>built.push({
  id:(band?'band-':'builtin-')+i,name:song.title+(band?' · 合奏':' · 独奏'),bpm:song.bpm,div:4,
  legato:true,ensemble:band,builtin:true,scores:band?song.s:song.solo
 }))
 Phone.syncLibrary(JSON.stringify(saved.concat(built)))
}
const storedRelease=localStorage.getItem('tingpu.keyRelease')
if(['24','48','72'].includes(storedRelease))$('release').value=storedRelease
$('release').onchange=()=>localStorage.setItem('tingpu.keyRelease',$('release').value)
$('enable').onclick=()=>Phone.enable()
$('arm').onclick=()=>{
 try{
  if(busy||analyzing)throw Error('请等待转谱完成')
  ensureTracks([current])
  const raw=parse(scores[current],current)
  if(!raw||raw.some(n=>n.octave))throw Error('请使用七键谱，手机无法点按高低八度标记')
  if(!$('times').reportValidity())return
  endPreview();audio.pause();stopClip()
  syncShelf(JSON.parse(localStorage.getItem('tingpu.scoreonly.v1')||'[]'))
  let activeId=dirty()?'':opened?.id||''
  if(!opened&&Number($('division').value)===4){
   const stock=catalog[activePack]
   if(stock&&scores[current]===(ensemble?stock.s:stock.solo)[current]&&Number($('bpm').value)===stock.bpm)
    activeId=(ensemble?'band-':'builtin-')+activePack
   else if(current===0&&scores[0]===liveScore&&Number($('bpm').value)===120)activeId='live-flute'
  }
  Phone.arm(JSON.stringify({title:songName(),activeId,instrument:current,bpm:Number($('bpm').value),div:Number($('division').value),repeat:Number($('times').value),release:Number($('release').value),legato:$('legato').checked,notes:raw.map(n=>[n.keys?n.keys.join(''):String(n.n),n.length])}))
 }catch(e){alert(e.message)}
}
pageAt(0)
