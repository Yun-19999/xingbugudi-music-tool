package com.xingbumusic.tingpu;

import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.JSONObject;

/** Converts a public recorder sheet to the same integer grid as bgParse/bgExpand. */
final class BuguSong {
 private static final Pattern BEAT=Pattern.compile("[^\\s\\p{Z}\\uFEFF|]+");
 private static final Pattern ID=Pattern.compile("[a-z0-9]{8}");
 private static final Pattern UNSAFE_TEXT=Pattern.compile("[\\p{Cc}\\p{Cf}\\p{Z}]+");
 private static final int MAX_DIV=840,MAX_CELLS=100000;

 private static int lcm(int a,int b){
  int x=a,y=b;
  while(y!=0){int r=x%y;x=y;y=r;}
  return a/x*b;
 }

 static Song parse(JSONObject row){
  if(row==null||!(row.opt("id") instanceof String)||!ID.matcher(row.optString("id")).matches())
   throw new IllegalArgumentException("曲谱编号无效");
  if(!row.isNull("instrument")){
   String instrument=row.optString("instrument").trim();
   if(!instrument.isEmpty()&&!instrument.equals("recorder"))
    throw new IllegalArgumentException("布谷小调目前仅支持竖笛");
  }
  if(!(row.opt("title") instanceof String)||row.optString("title").length()>512)
   throw new IllegalArgumentException("曲名无效");
  String title=UNSAFE_TEXT.matcher(row.optString("title")).replaceAll(" ").trim();
  if(title.isEmpty())throw new IllegalArgumentException("曲名为空");
  if(title.codePointCount(0,title.length())>64)title=title.substring(0,title.offsetByCodePoints(0,63))+"…";
  Object speed=row.opt("bpm");
  if(!(speed instanceof Number))throw new IllegalArgumentException("曲谱缺少有效速度");
  int bpm=((Number)speed).intValue();
  if(bpm<20||bpm>400||bpm!=((Number)speed).doubleValue())
   throw new IllegalArgumentException("仅支持 20–400 的整数 BPM");
  Object raw=row.opt("sheet");
  if(!(raw instanceof String)||((String)raw).length()>500000)
   throw new IllegalArgumentException("曲谱内容无效或过长");
  String sheet=(String)raw;

  // Find a common grid before expanding. A later triplet can change the
  // width of every earlier beat. The size bound applies to the whole sheet.
  Matcher token=BEAT.matcher(sheet);
  int div=1,beats=0;
  while(token.find()){
   int start=token.start(),end=token.end(),width=end-start;
   if(width!=1){
    if(width<3||sheet.charAt(start)!='['||sheet.charAt(end-1)!=']')
     throw new IllegalArgumentException("第 "+(beats+1)+" 拍格式有误");
    width-=2;
   }
   if(width>MAX_DIV||(div=lcm(div,width))>MAX_DIV)
    throw new IllegalArgumentException("合并后的每拍格数超过 840");
   if(++beats*div>MAX_CELLS)throw new IllegalArgumentException("曲谱展开后超过 10 万格");
  }
  if(beats>60*bpm)throw new IllegalArgumentException("单曲超过一小时");
  StringBuilder line=new StringBuilder(beats*div);
  boolean playing=false,hasNotes=false;
  token.reset();
  while(token.find()){
   int start=token.start(),end=token.end();
   if(end-start>1){start++;end--;}
   int cells=div/(end-start);
   for(int i=start;i<end;i++){
    char c=sheet.charAt(i);
    int index="ASDFJKLasdfjkl".indexOf(c);
    if(index>=0)c=(char)('1'+index%7);
    if(c=='0')playing=false;
    else if(c!='-'){
     if(c<'1'||c>'7')throw new IllegalArgumentException("曲谱含有无法识别的音符");
     hasNotes=playing=true;
    }
    // A leading '-' or one following a rest stays silent, even across bars.
    char continuation=playing?'—':'_';
    line.append(playing&&c!='-'?c:continuation);
    for(int j=1;j<cells;j++)line.append(continuation);
   }
  }
  if(!hasNotes)throw new IllegalArgumentException("曲谱没有可演奏的音符");
  return new Song("bugu:"+row.optString("id"),title,bpm,div,true,false,false,0,
                  new String[]{line.toString(),"","",""});
 }
}
