package com.xingbumusic.tingpu;

import android.graphics.Color;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import static android.view.ViewGroup.LayoutParams.*;

final class Picker extends BaseAdapter {
 final Player host;
 final Song[] songs;
 final SimpleDateFormat date=new SimpleDateFormat("MM/dd HH:mm",Locale.CHINA);
 Picker(Player h){host=h;songs=h.library;}
 int dp(int i){return host.dp(i);}
 TextView label(String value,int size,int color){
  TextView t=new TextView(host);
  t.setText(value);t.setTextColor(color);t.setTextSize(size);return t;
 }
 FrameLayout view(){
  FrameLayout shade=new FrameLayout(host);
  shade.setBackgroundColor(0x63001519);
  shade.setOnClickListener(v->host.closeMap());
  LinearLayout box=new LinearLayout(host);
  box.setOrientation(LinearLayout.VERTICAL);box.setClickable(true);
  box.setPadding(dp(12),dp(8),dp(12),dp(10));box.setBackground(host.bg(0xfc113b3e));
  int width=Math.min(dp(430),host.size().x-dp(32)),height=Math.min(dp(512),host.size().y-dp(64));
  shade.addView(box,new FrameLayout.LayoutParams(width,height,Gravity.CENTER));
  LinearLayout header=new LinearLayout(host);
  header.setGravity(Gravity.CENTER_VERTICAL);
  header.addView(label("切换乐谱",18,Color.WHITE),new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
  host.button(header,"返回",0xff27595b,v->host.closeMap());
  box.addView(header);
  TextView subtitle=label("点乐器选声部，再点开始  ·  循环 "+host.plan.repeat+" 次",12,0xffaee2d8);
  subtitle.setPadding(0,dp(3),0,dp(8));box.addView(subtitle);
  ListView tracks=new ListView(host);
  tracks.setDivider(null);tracks.setDividerHeight(dp(7));tracks.setAdapter(this);
  tracks.setVerticalScrollBarEnabled(true);
  box.addView(tracks,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
  if(songs.length==0||songs[0].builtin){
   TextView empty=label("还没有保存的乐谱，可先选内置曲目。",12,0xffd5eee4);
   empty.setPadding(0,dp(6),0,0);box.addView(empty);
  }
  return shade;
 }
 @Override public int getCount(){return songs.length;}
 @Override public Song getItem(int i){return songs[i];}
 @Override public long getItemId(int i){return i;}
 @Override public View getView(int position,View recycled,ViewGroup parent){
  Song song=getItem(position);
  LinearLayout row=recycled==null?new LinearLayout(host):(LinearLayout)recycled;
  row.removeAllViews();row.setOrientation(LinearLayout.VERTICAL);
  row.setBackground(host.bg(0xff205054));row.setPadding(dp(10),dp(8),dp(10),dp(8));
  TextView title=label(song.title,16,Color.WHITE);
  title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);row.addView(title);
  String meta=song.builtin?"内置":(song.ensemble?"合奏":"独奏")+" · "+date.format(new Date(song.updated));
  TextView details=label(meta+"  ·  "+song.bpm+" BPM",12,0xffb1dcd5);row.addView(details);
  LinearLayout parts=new LinearLayout(host);parts.setPadding(0,dp(7),0,0);
  for(int i=0;i<4;i++){
   if(!song.hasNotes(i))continue;
   final int part=i;
   boolean on=song.id.equals(host.songId)&&part==host.plan.instrument;
   TextView btn=host.button(parts,Plan.NAMES[i],on?0xff9af2d6:0xff0b7368,v->host.selectSong(song,part));
   if(on)btn.setTextColor(0xff103b38);
   btn.setSingleLine(true);btn.setTextSize(13);btn.setPadding(0,0,0,0);
   LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,dp(42),1);
   if(parts.getChildCount()>1)params.leftMargin=dp(5);
   btn.setLayoutParams(params);
  }
  if(parts.getChildCount()==0)row.addView(label("空谱，暂无可演奏的声部",12,0xfff6d595));
  else row.addView(parts);
  return row;
 }
}