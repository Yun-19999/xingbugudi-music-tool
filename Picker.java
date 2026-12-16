package com.xingbumusic.tingpu;

import android.graphics.Color;
import android.provider.Settings;
import android.text.*;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import org.json.*;
import java.io.IOException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Locale;
import java.util.concurrent.*;
import static android.view.ViewGroup.LayoutParams.*;

final class Picker extends BaseAdapter {
 final Player host;
 final Song[] songs;
 final SimpleDateFormat date=new SimpleDateFormat("MM/dd HH:mm",Locale.CHINA);
 final ArrayList<Entry> results=new ArrayList<>();
 ArrayList<Entry> catalog;
 boolean online;
 FrameLayout shade;
 LinearLayout tools;
 EditText search;
 ListView tracks;
 TextView local,remote,refresh,status,empty;
 final ExecutorService worker=Executors.newSingleThreadExecutor();
 Future<?> pending;
 int generation;
 String message="",warning="";
 boolean failed,selecting;

 // Keep the compact public rows in memory; only expand the selected score.
 static final class Entry {
  final JSONObject data;
  final String title,author,subtitle,match;
  Entry(JSONObject row){
   data=row;
   title=plain(row,"title");author=plain(row,"author");subtitle=plain(row,"subtitle");
   match=normalize(title+" "+subtitle+" "+author);
  }
  static String plain(JSONObject row,String key){
   Object raw=row.opt(key);
   if(!(raw instanceof String))return "";
   String s=(String)raw;
   if(s.length()>160)s=s.substring(0,160);
   return s.replaceAll("[\\p{Cc}\\p{Cf}\\p{Zl}\\p{Zp}]"," ").trim();
  }
  static String normalize(String s){return s.toLowerCase(Locale.ROOT).replaceAll("[\\s\\p{Z}]+","");}
 }
 Picker(Player h){host=h;songs=h.library;}
 int dp(int i){return host.dp(i);}
 TextView label(String value,int size,int color){
  TextView t=new TextView(host);
  t.setText(value);t.setTextColor(color);t.setTextSize(size);return t;
 }
 FrameLayout view(){
  shade=new FrameLayout(host){
   @Override public boolean dispatchKeyEvent(KeyEvent event){
    if(event.getKeyCode()!=KeyEvent.KEYCODE_BACK)return super.dispatchKeyEvent(event);
    if(event.getAction()==KeyEvent.ACTION_UP&&!event.isCanceled()&&host.shelf==Picker.this)host.closeMap();
    return true;
   }
  };
  shade.setBackgroundColor(0x63001519);
  shade.setFocusableInTouchMode(true);
  shade.setOnClickListener(v->host.closeMap());
  // Size to the available window, including in landscape with the IME up.
  LinearLayout box=new LinearLayout(host){
   @Override protected void onMeasure(int w,int h){
    super.onMeasure(MeasureSpec.makeMeasureSpec(Math.min(dp(430),MeasureSpec.getSize(w)),MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(Math.min(dp(520),MeasureSpec.getSize(h)),MeasureSpec.EXACTLY));
   }
  };
  box.setOrientation(LinearLayout.VERTICAL);box.setClickable(true);
  box.setPadding(dp(10),dp(8),dp(10),dp(8));box.setBackground(host.bg(0xfc113b3e));
  FrameLayout.LayoutParams frame=new FrameLayout.LayoutParams(MATCH_PARENT,MATCH_PARENT,Gravity.CENTER);
  frame.setMargins(dp(12),dp(6),dp(12),dp(6));shade.addView(box,frame);
  LinearLayout header=new LinearLayout(host);
  local=host.button(header,"本地曲谱",0,v->source(false));
  remote=host.button(header,"布谷小调",0,v->source(true));
  for(TextView tab:new TextView[]{local,remote}){
   tab.setSingleLine();tab.setPadding(dp(3),0,dp(3),0);
   LinearLayout.LayoutParams p=new LinearLayout.LayoutParams(0,dp(42),1);
   p.rightMargin=dp(6);tab.setLayoutParams(p);
  }
  host.button(header,"返回",0xff27595b,v->host.closeMap());
  box.addView(header);
  tools=new LinearLayout(host);tools.setPadding(0,dp(6),0,0);
  search=new EditText(host);
  search.setSingleLine();search.setTextSize(14);search.setHint("搜索曲名或作者");
  search.setBackground(host.bg(0xffe1f5ef));search.setTextColor(0xff0b3234);search.setHintTextColor(0xff466963);
  search.setPadding(dp(10),0,dp(10),0);
  search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
  search.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
  search.setImeOptions(EditorInfo.IME_ACTION_SEARCH|EditorInfo.IME_FLAG_NO_EXTRACT_UI|
    EditorInfo.IME_FLAG_NO_FULLSCREEN|EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
  search.setOnEditorActionListener((v,action,event)->{hideKeyboard();return true;});
  search.addTextChangedListener(new TextWatcher(){
   public void beforeTextChanged(CharSequence s,int start,int count,int after){}
   public void onTextChanged(CharSequence s,int start,int before,int count){}
   public void afterTextChanged(Editable s){
    if(selecting)cancel();
    if(online)filter();
   }
  });
  LinearLayout.LayoutParams input=new LinearLayout.LayoutParams(0,dp(42),1);
  input.rightMargin=dp(6);tools.addView(search,input);
  refresh=host.button(tools,"刷新",0xff087968,v->{hideKeyboard();load(true);});
  box.addView(tools);
  status=label("",12,0xffaee2d8);status.setPadding(dp(3),dp(5),0,dp(6));
  status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);box.addView(status);
  tracks=new ListView(host);
  tracks.setDivider(null);tracks.setDividerHeight(dp(7));tracks.setAdapter(this);
  tracks.setVerticalScrollBarEnabled(true);
  box.addView(tracks,new LinearLayout.LayoutParams(MATCH_PARENT,0,1));
  empty=label("还没有保存的乐谱，可先选内置曲目。",12,0xffd5eee4);
  empty.setPadding(0,dp(6),0,0);box.addView(empty);
  source(false);shade.requestFocus();
  return shade;
 }
 boolean usingKeyboard(String pkg){
  if(!online||!search.hasFocus())return false;
  try{
   String ime=Settings.Secure.getString(host.getContentResolver(),Settings.Secure.DEFAULT_INPUT_METHOD);
   return ime!=null&&ime.startsWith(pkg+"/");
  }catch(SecurityException e){return false;}
 }
 void hideKeyboard(){
  if(!search.hasFocus())return;
  InputMethodManager ime=host.getSystemService(InputMethodManager.class);
  if(ime!=null)ime.hideSoftInputFromWindow(search.getWindowToken(),0);
  shade.requestFocus();
 }
 void source(boolean web){
  if(host.shelf!=this||web&&online)return;
  online=web;
  for(TextView tab:new TextView[]{local,remote}){
   boolean active=(tab==remote)==web;
   tab.setSelected(active);tab.setBackground(host.bg(active?0xff9af2d6:0xff205054));
   tab.setTextColor(active?0xff103b38:Color.WHITE);
  }
  if(!web){cancel();hideKeyboard();}
  tools.setVisibility(web?View.VISIBLE:View.GONE);
  empty.setVisibility(!web&&(songs.length==0||songs[0].builtin)?View.VISIBLE:View.GONE);
  if(web&&catalog==null)load(false);
  else filter();
 }
 void filter(){
  results.clear();
  if(online&&catalog!=null){
   String term=Entry.normalize(search.getText().toString());
   for(Entry entry:catalog)if(entry.match.contains(term))results.add(entry);
  }
  String text="点乐器选声部，再点开始  ·  循环 "+host.plan.repeat+" 次";
  if(online){
   text=results.isEmpty()?"没有匹配的乐谱，试试其他关键词":results.size()+" 首  ·  点竖笛选曲，再点开始";
   if(!warning.isEmpty())text=(results.isEmpty()?"没有匹配的乐谱":results.size()+" 首")+"  ·  "+warning;
   if(!message.isEmpty())text=message;
   refresh.setText(failed||!warning.isEmpty()?"重试":"刷新");
   refresh.setEnabled(pending==null);refresh.setAlpha(pending==null?1f:.5f);
  }
  status.setTextColor(online&&(failed||!warning.isEmpty())?0xffffd689:0xffaee2d8);status.setText(text);
  notifyDataSetChanged();tracks.setSelection(0);
 }
 void cancel(){
  generation++;
  if(pending!=null)pending.cancel(true);
  pending=null;message="";failed=selecting=false;
 }
 void detach(){online=false;cancel();worker.shutdownNow();hideKeyboard();}
 boolean accepts(int token){return token==generation&&host.shelf==this&&online;}
 void load(boolean force){
  if(!online||pending!=null||host.shelf!=this)return;
  final int token=++generation;
  message="正在读取布谷小调谱库…";failed=false;
  pending=worker.submit(()->{
   ArrayList<Entry> list=new ArrayList<>();
   try{
    BuguLibrary.Result result=BuguLibrary.load(force);
    JSONArray rows=result.songs;
    for(int i=0;i<rows.length();i++){
     if(Thread.currentThread().isInterrupted())return;
     JSONObject row=rows.optJSONObject(i);
     if(row==null||!(row.opt("sheet") instanceof String))continue;
     Entry entry=new Entry(row);
     if(!entry.title.isEmpty())list.add(entry);
    }
    host.h.post(()->loaded(token,list,result.warning));
   }catch(IOException|RuntimeException e){
    host.h.post(()->loaded(token,null,""));
   }
  });
  filter();
 }
 void loaded(int token,ArrayList<Entry> list,String notice){
  if(!accepts(token))return;
  pending=null;failed=list==null||list.isEmpty();
  if(!failed){catalog=list;warning=notice;}
  message=!failed?"":catalog==null?"读取失败，请检查网络后重试或选本地曲谱":"刷新失败，仍显示上次的曲谱";
  filter();
 }
 void pick(Entry entry){
  if(!online||pending!=null||host.shelf!=this||!results.contains(entry))return;
  hideKeyboard();
  final int token=++generation;
  selecting=true;
  status.setText("正在读取乐谱…");refresh.setEnabled(false);
  pending=worker.submit(()->{
   try{
    Song song=BuguSong.parse(entry.data);
    host.h.post(()->{
     if(!accepts(token))return;
     pending=null;selecting=false;refresh.setEnabled(true);status.setText("已读取乐谱，可切换其他曲目");
     host.selectSong(song,0);
    });
   }catch(RuntimeException e){
    host.h.post(()->{
     if(!accepts(token))return;
     pending=null;selecting=false;refresh.setEnabled(true);
     status.setText("这首曲谱暂时无法演奏，请换一首");
    });
   }
  });
 }
 @Override public int getCount(){return online?results.size():songs.length;}
 @Override public Object getItem(int i){return online?results.get(i):songs[i];}
 @Override public long getItemId(int i){return i;}
 @Override public int getViewTypeCount(){return 2;}
 @Override public int getItemViewType(int i){return online?1:0;}
 View onlineRow(Entry entry,View recycled){
  LinearLayout row=recycled==null?new LinearLayout(host):(LinearLayout)recycled;
  row.removeAllViews();row.setGravity(Gravity.CENTER_VERTICAL);
  row.setBackground(host.bg(0xff205054));row.setPadding(dp(10),dp(8),dp(8),dp(8));
  LinearLayout info=new LinearLayout(host);info.setOrientation(LinearLayout.VERTICAL);
  info.setPadding(0,0,dp(6),0);
  row.addView(info,new LinearLayout.LayoutParams(0,WRAP_CONTENT,1));
  TextView title=label(entry.title,16,Color.WHITE);
  title.setMaxLines(2);title.setEllipsize(TextUtils.TruncateAt.END);info.addView(title);
  if(!entry.subtitle.isEmpty()){
   TextView sub=label(entry.subtitle,12,0xffb1dcd5);
   sub.setSingleLine();sub.setEllipsize(TextUtils.TruncateAt.END);info.addView(sub);
  }
  TextView meta=label(entry.data.optInt("bpm")+" BPM  ·  "+(entry.author.isEmpty()?"未署名":entry.author),12,0xffb1dcd5);
  meta.setSingleLine();meta.setEllipsize(TextUtils.TruncateAt.END);info.addView(meta);
  boolean chosen=host.songId.equals("bugu:"+entry.data.optString("id"));
  View.OnClickListener listener=v->pick(entry);
  row.setOnClickListener(listener);
  TextView flute=host.button(row,"竖笛",chosen?0xff9af2d6:0xff087968,listener);
  if(chosen)flute.setTextColor(0xff103b38);
  return row;
 }
 @Override public View getView(int position,View recycled,ViewGroup parent){
  if(online)return onlineRow(results.get(position),recycled);
  Song song=songs[position];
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
   TextView btn=host.button(parts,Plan.NAMES[i],on?0xff9af2d6:0xff0b7368,v->{
    if(!online&&host.shelf==this)host.selectSong(song,part);
   });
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
