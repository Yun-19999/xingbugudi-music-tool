package com.xingbumusic.tingpu;
import android.accessibilityservice.*;
import android.app.KeyguardManager;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.GradientDrawable;
import android.os.*;
import android.view.*;
import android.view.accessibility.AccessibilityEvent;
import android.widget.*;
import java.util.*;
import static android.view.WindowManager.LayoutParams.*;

public final class Player extends AccessibilityService {
 static Player live;
 final Handler h=new Handler(Looper.getMainLooper());
 WindowManager wm;
 WindowManager.LayoutParams layout;
 LinearLayout panel;
 FrameLayout overlay;
 Picker shelf;
 TextView hint,go,cal,caption;
 String front="",bound="",profile="";
 Plan plan;
 Point[] positions;
 int taken;
 boolean watching;
 final Playback play=new Playback();
 Song[] library=new Song[0];
 String songId="";
 final BroadcastReceiver off=new BroadcastReceiver(){
  public void onReceive(Context c,Intent i){dismiss();}
 };
 @Override protected void onServiceConnected(){
  super.onServiceConnected();live=this;wm=(WindowManager)getSystemService(WINDOW_SERVICE);
  if(!watching){
   IntentFilter filter=new IntentFilter(Intent.ACTION_SCREEN_OFF);
   if(Build.VERSION.SDK_INT>=33)registerReceiver(off,filter,RECEIVER_NOT_EXPORTED);else registerReceiver(off,filter);
   watching=true;
  }
 }
 @Override public void onDestroy(){
  dismiss();if(watching)unregisterReceiver(off);if(live==this)live=null;super.onDestroy();
 }
 @Override public boolean onUnbind(Intent i){dismiss();if(live==this)live=null;return super.onUnbind(i);}
 @Override public void onInterrupt(){dismiss();}
 @Override public void onAccessibilityEvent(AccessibilityEvent e){
  if(e.getEventType()!=AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED||e.getPackageName()==null)return;
  String pkg=e.getPackageName().toString();
  if(pkg.equals(getPackageName())&&!Main.class.getName().contentEquals(String.valueOf(e.getClassName())))return;
  if(pkg.equals(front))return;
  // The picker is a window of this service. Its IME is not a new
  // performance target. Keep all normal app-switch guards during play.
  if(shelf!=null&&shelf.usingKeyboard(pkg))return;
  front=pkg;
  if(panel==null)return;
  if(play.playing||overlay!=null){stop("已切换应用");closeMap();}
  loadPositions();
 }
 @Override public void onConfigurationChanged(Configuration c){
  super.onConfigurationChanged(c);
  if(panel!=null){
   stop("屏幕已变化");closeMap();layout.x=dp(10);layout.y=dp(36);
   wm.updateViewLayout(panel,layout);h.postDelayed(()->{if(panel!=null)loadPositions();},300);
  }
 }
 int dp(int n){return Math.round(n*getResources().getDisplayMetrics().density);}
 Point size(){Point p=new Point();wm.getDefaultDisplay().getRealSize(p);return p;}
 boolean allowed(){
  return !front.isEmpty()&&!front.equals(getPackageName())&&!front.equals("android")&&
   !front.equals("com.android.systemui")&&!front.equals("com.android.settings")&&
   !((KeyguardManager)getSystemService(KEYGUARD_SERVICE)).isKeyguardLocked();
 }
 String currentProfile(){
  Point p=size();
  return front+"_"+p.x+"_"+p.y+"_"+wm.getDefaultDisplay().getRotation()+"_"+plan.instrument;
 }
 void loadPositions(){
  positions=null;bound="";profile="";
  if(!allowed()){hint.setText("切到乐器界面");return;}
  String k=currentProfile();
  SharedPreferences sp=getSharedPreferences("keys",0);
  Point[] temp=new Point[8];
  for(char c:plan.keys().toCharArray()){
   int n=c-'0',x=sp.getInt(k+"x"+n,-1),y=sp.getInt(k+"y"+n,-1);
   if(x<0||y<0){hint.setText(Plan.NAMES[plan.instrument]+" · 待校准");return;}
   temp[n]=new Point(x,y);
  }
  bound=front;profile=k;positions=temp;
  hint.setText(Plan.NAMES[plan.instrument]+" × "+plan.repeat);
 }
 GradientDrawable bg(int color){
  GradientDrawable g=new GradientDrawable();g.setCornerRadius(dp(14));g.setColor(color);return g;
 }
 TextView button(LinearLayout parent,String label,int color,View.OnClickListener listener){
  TextView t=new TextView(this);t.setText(label);t.setTextColor(Color.WHITE);t.setTextSize(14);
  t.setGravity(Gravity.CENTER);t.setBackground(bg(color));t.setPadding(dp(9),dp(8),dp(9),dp(8));t.setMinHeight(dp(42));
  if(listener!=null)t.setOnClickListener(listener);
  parent.addView(t);return t;
 }
 WindowManager.LayoutParams params(int w,int ht){
  WindowManager.LayoutParams p=new WindowManager.LayoutParams(w,ht,TYPE_ACCESSIBILITY_OVERLAY,
   FLAG_NOT_FOCUSABLE|FLAG_NOT_TOUCH_MODAL|FLAG_LAYOUT_IN_SCREEN,PixelFormat.TRANSLUCENT);
  p.gravity=Gravity.TOP|Gravity.LEFT;
  if(Build.VERSION.SDK_INT>=30)p.layoutInDisplayCutoutMode=LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS;
  return p;
 }
 void toast(String s){Toast.makeText(this,s,Toast.LENGTH_SHORT).show();}
 void openShelf(){
  if(overlay!=null||panel==null)return;
  stop("已停止");
  panel.setVisibility(View.GONE);
  try{
   shelf=new Picker(this);
   overlay=shelf.view();
   WindowManager.LayoutParams p=params(MATCH_PARENT,MATCH_PARENT);
   // Only the song dialog accepts input. Never make the floating controls
   // or calibration overlay focusable, or they may intercept game input.
   p.flags&=~(FLAG_NOT_FOCUSABLE|FLAG_LAYOUT_IN_SCREEN);
   p.softInputMode=SOFT_INPUT_STATE_HIDDEN|SOFT_INPUT_ADJUST_RESIZE;
   if(Build.VERSION.SDK_INT>=28)p.layoutInDisplayCutoutMode=LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT;
   wm.addView(overlay,p);
  }catch(RuntimeException e){
   shelf=null;overlay=null;panel.setVisibility(View.VISIBLE);toast("曲库打开失败");
  }
 }
 void selectSong(Song song,int part){
  if(panel==null||overlay==null)return;
  if(song.octave(part)){toast("这个声部有八度标记，请先改成七键谱");return;}
  try{
   Plan next=song.select(part,plan);
   stop("已切谱");plan=next;songId=song.id;caption.setText(song.title);
   closeMap();loadPositions();
   toast("已选《"+song.title+"》 · "+Plan.NAMES[part]+(positions==null?"，请先校准":"，点开始演奏"));
  }catch(IllegalArgumentException e){toast("请检查这个声部的乐谱和时长");}
 }
 // Stop on finger-down, before a cancellation callback can restart a note.
 // Consume the rest of that tap so lifting the finger cannot restart playback.
 void stopOnPress(TextView target){
  target.setOnTouchListener(new View.OnTouchListener(){
   boolean consumed;
   public boolean onTouch(View v,MotionEvent e){
    if(e.getActionMasked()==MotionEvent.ACTION_DOWN){
     consumed=target==go&&play.playing;
     if(play.playing)stop("已停止");
    }
    return consumed;
   }
  });
 }
 void arm(Plan next,String title,String id,Song[] songs){
  dismiss();plan=next;front=getPackageName();library=songs;songId=id;
  panel=new LinearLayout(this);panel.setPadding(dp(3),dp(3),dp(3),dp(3));panel.setBackground(bg(0xf9153539));
  layout=params(WRAP_CONTENT,WRAP_CONTENT);layout.x=dp(10);layout.y=dp(36);
  LinearLayout grip=new LinearLayout(this);grip.setOrientation(LinearLayout.VERTICAL);
  grip.setGravity(Gravity.CENTER);grip.setPadding(dp(4),0,dp(4),0);
  panel.addView(grip,new LinearLayout.LayoutParams(dp(107),dp(44)));
  caption=new TextView(this);caption.setText(title);caption.setTextColor(0xffaaf3d9);
  caption.setSingleLine(true);caption.setEllipsize(android.text.TextUtils.TruncateAt.END);caption.setTextSize(12);
  hint=new TextView(this);hint.setText("切到乐器界面");hint.setTextColor(Color.WHITE);
  hint.setTextSize(12);hint.setSingleLine(true);grip.addView(caption);grip.addView(hint);
  grip.setOnTouchListener(new View.OnTouchListener(){
   float dx,dy;
   public boolean onTouch(View v,MotionEvent e){
    if(e.getAction()==MotionEvent.ACTION_DOWN){dx=e.getRawX()-layout.x;dy=e.getRawY()-layout.y;}
    if(e.getAction()==MotionEvent.ACTION_MOVE&&!play.playing){
     Point s=size();layout.x=Math.max(0,Math.min(s.x-panel.getWidth(),(int)(e.getRawX()-dx)));
     layout.y=Math.max(0,Math.min(s.y-panel.getHeight()-dp(22),(int)(e.getRawY()-dy)));
     wm.updateViewLayout(panel,layout);
    }
    return true;
   }
  });
  TextView picker=button(panel,"切谱",0xff235e67,v->openShelf());
  cal=button(panel,"校准",0xff275258,v->calibrate());
  go=button(panel,"开始",0xff087968,v->{if(play.playing)stop("已停止");else start();});
  TextView close=button(panel,"关闭",0xff894645,v->dismiss());
  for(TextView b:new TextView[]{picker,cal,go,close}){
   b.setMinWidth(dp(43));b.setPadding(dp(6),dp(6),dp(6),dp(6));b.setSingleLine(true);
  }
  stopOnPress(go);stopOnPress(picker);stopOnPress(close);
  try{wm.addView(panel,layout);}catch(RuntimeException e){panel=null;toast("浮窗未启动，请检查无障碍设置");}
 }
 void closeMap(){
  if(shelf!=null){shelf.detach();shelf=null;}
  if(overlay!=null){wm.removeViewImmediate(overlay);overlay=null;}
  if(panel!=null)panel.setVisibility(View.VISIBLE);
 }
 void dismiss(){
  stop("");closeMap();
  if(panel!=null){wm.removeViewImmediate(panel);panel=null;}
  plan=null;positions=null;library=new Song[0];songId="";
 }
 void calibrate(){
  if(play.playing)return;
  if(!allowed()){toast("请先切换到游戏乐器界面");return;}
  bound=front;profile=currentProfile();positions=new Point[8];taken=0;
  panel.setVisibility(View.GONE);
  overlay=new FrameLayout(this);overlay.setBackgroundColor(0x44172f34);
  LinearLayout bar=new LinearLayout(this);bar.setBackground(bg(0xfa153539));
  TextView step=button(bar,"",0x00000000,null);
  step.setTextSize(13);
  String keys=plan.keys();
  Runnable update=()->step.setText(Plan.NAMES[plan.instrument]+" · 点 "+keys.charAt(taken)+" 键中心");
  update.run();
  button(bar,"撤销",0xff28595c,v->{
   if(taken==0)return;
   positions[keys.charAt(--taken)-'0']=null;
   overlay.removeViewAt(overlay.getChildCount()-1);update.run();
  });
  FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(WRAP_CONTENT,WRAP_CONTENT,Gravity.TOP|Gravity.CENTER_HORIZONTAL);
  pos.topMargin=pos.bottomMargin=dp(34);
  button(bar,"移位",0xff087968,v->{
   pos.gravity=Gravity.CENTER_HORIZONTAL|((pos.gravity&Gravity.VERTICAL_GRAVITY_MASK)==Gravity.TOP?Gravity.BOTTOM:Gravity.TOP);
   bar.setLayoutParams(pos);
  });
  button(bar,"取消",0xff894645,v->{closeMap();loadPositions();});
  overlay.addView(bar,pos);
  overlay.setOnTouchListener((v,e)->{
   if(e.getActionMasked()!=MotionEvent.ACTION_UP||overlay==null)return true;
   if(!profile.equals(currentProfile())||!allowed()){closeMap();loadPositions();return true;}
   int x=Math.round(e.getRawX()),y=Math.round(e.getRawY());
   for(Point prev:positions)if(prev!=null&&Math.hypot(x-prev.x,y-prev.y)<dp(12)){toast("与已有音键太近，请重新点按");return true;}
   int n=keys.charAt(taken++)-'0';positions[n]=new Point(x,y);
   TextView dot=new TextView(this);dot.setText(String.valueOf(n));dot.setBackground(bg(0xdd087968));dot.setTextColor(Color.WHITE);dot.setGravity(Gravity.CENTER);
   FrameLayout.LayoutParams mark=new FrameLayout.LayoutParams(dp(28),dp(28));
   mark.leftMargin=Math.round(e.getX())-dp(14);mark.topMargin=Math.round(e.getY())-dp(14);overlay.addView(dot,mark);
   if(taken<keys.length())update.run();
   else{
    SharedPreferences.Editor edit=getSharedPreferences("keys",0).edit();
    for(int k=1;k<=7;k++)if(positions[k]!=null)edit.putInt(profile+"x"+k,positions[k].x).putInt(profile+"y"+k,positions[k].y);
    edit.apply();closeMap();loadPositions();toast("校准完成，点开始后倒计时 3 秒");
   }
   return true;
  });
  try{wm.addView(overlay,params(MATCH_PARENT,MATCH_PARENT));}catch(RuntimeException e){overlay=null;panel.setVisibility(View.VISIBLE);loadPositions();toast("无法显示校准层");}
 }
 boolean valid(){return allowed()&&bound.equals(front)&&positions!=null&&profile.equals(currentProfile());}
 boolean covered(){
  int[] loc=new int[2];panel.getLocationOnScreen(loc);
  Rect r=new Rect(loc[0]-4,loc[1]-4,loc[0]+panel.getWidth()+4,loc[1]+panel.getHeight()+4);
  for(Point p:positions)if(p!=null&&r.contains(p.x,p.y))return true;
  return false;
 }
 void start(){
  if(overlay!=null||play.playing)return;
  if(!valid()){toast("请在目标乐器界面先校准");loadPositions();return;}
  if(covered()){toast("浮窗挡住了按键，拖动左侧文字移开");return;}
  play.start(SystemClock.uptimeMillis());
  go.setText("停止");go.setBackground(bg(0xffbb463d));cal.setEnabled(false);countdown();
 }
 void countdown(){
  if(!play.playing)return;
  long remain=play.epoch-SystemClock.uptimeMillis();
  if(remain<=0){tick();return;}
  hint.setText("准备 "+((remain+999)/1000));h.postDelayed(this::countdown,Math.min(remain,1000));
 }
 void stop(String s){
  play.stop();h.removeCallbacksAndMessages(null);
  if(panel!=null){
   hint.setText(s);cal.setEnabled(true);go.setText("开始");go.setBackground(bg(0xff087968));
  }
 }
 void tick(){
  if(!play.playing)return;
  if(!valid()||covered()){stop("请检查位置");return;}
  long now=SystemClock.uptimeMillis();
  if(play.index>=plan.hits.size()){
   long wait=play.epoch+plan.duration-now;
   if(wait>0){h.postDelayed(this::tick,Math.min(300,wait));return;}
   if(++play.loop>=plan.repeat){stop("演奏完成");return;}
   play.epoch+=plan.duration;play.index=0;
  }
  Plan.Hit hit=plan.hits.get(play.index);
  long due=play.due(hit);
  long delta=play.next(hit)-now;
  String status=play.index==0&&delta>0?"首音还有 "+((delta+999)/1000)+" 秒":
   (play.loop+1)+"/"+plan.repeat+" · "+Math.max(0,(now-play.epoch)/1000)+" 秒";
  if(!status.contentEquals(hint.getText()))hint.setText(status);
  if(delta>0){

   h.postAtTime(this::tick,now+Math.min(delta,250));return;}
  // Do not replay stale gestures after a suspended application.
  if(now-due>1000){stop("系统长时间停顿");return;}
  int run=play.generation;
  try{
   GestureDescription.Builder batch=new GestureDescription.Builder();
   // Dispatch a single chord. No future note is queued in another app.
   // Keep the beat for normal jitter. Re-anchor after a stall rather
   // than discard a short note or squeeze several notes together.
   long lateness=Math.max(0,SystemClock.uptimeMillis()-due);
   int available=play.sustainOnly?play.remainingMs:hit.pressFor(lateness);
   play.epoch+=hit.shiftFor(lateness);
   play.index++;
   for(int j=play.sustainOnly?hit.keys.length()-1:0;j<hit.keys.length();j++){
    Point point=positions[hit.keys.charAt(j)-'0'];
    Path path=new Path();path.moveTo(point.x,point.y);
    batch.addStroke(new GestureDescription.StrokeDescription(path,0,Math.min(available,hit.length(j))));
   }
   long down=SystemClock.uptimeMillis();
   boolean ok=dispatchGesture(batch.build(),new GestureResultCallback(){
    @Override public void onCompleted(GestureDescription d){
     if(!play.accepts(run))return;
     play.complete(SystemClock.uptimeMillis(),hit);
     tick();
    }
    @Override public void onCancelled(GestureDescription d){
     if(!play.accepts(run))return;
     if(overlay!=null||!valid()||covered()){stop("请检查位置");return;}
     play.interrupted(hit,plan.instrument,down,available,SystemClock.uptimeMillis());
     hint.setText("准备续奏");
     h.postAtTime(()->{if(play.accepts(run))tick();},play.readyAfter);
    }
   },h);
   if(!ok)stop("系统拒绝触控");
  }catch(RuntimeException e){stop("触控失败");}
 }
}
