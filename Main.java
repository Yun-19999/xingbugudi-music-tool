package com.xingbumusic.tingpu;
import android.app.*;
import android.content.*;
import android.net.Uri;
import android.os.*;
import android.provider.Settings;
import android.webkit.*;
import android.widget.*;
import java.io.*;
import org.json.*;

public final class Main extends Activity {
 static final String SITE="https://appassets.androidplatform.net/";
 WebView page;
 ValueCallback<Uri[]> chooser;
 volatile File pending;
 boolean resumed;
 void say(String s){Toast.makeText(this,s,Toast.LENGTH_LONG).show();}
 void status(){if(page!=null)page.evaluateJavascript("window.serviceStatus&&serviceStatus("+(Player.live!=null)+")",null);}
 @Override public void onResume(){super.onResume();resumed=true;status();}
 @Override public void onPause(){resumed=false;super.onPause();}
 @Override public void onDestroy(){if(chooser!=null)chooser.onReceiveValue(null);page.destroy();super.onDestroy();}
 @Override public void onCreate(Bundle b){
  super.onCreate(b);
  page=new WebView(this);
  FrameLayout frame=new FrameLayout(this);
  frame.addView(page);setContentView(frame);
  if(Build.VERSION.SDK_INT>=35)frame.setOnApplyWindowInsetsListener((v,i)->{
   android.graphics.Insets in=i.getInsets(android.view.WindowInsets.Type.systemBars()|android.view.WindowInsets.Type.displayCutout()|android.view.WindowInsets.Type.ime());
   v.setPadding(in.left,in.top,in.right,in.bottom);return android.view.WindowInsets.CONSUMED;
  });
  WebSettings cfg=page.getSettings();
  cfg.setJavaScriptEnabled(true);cfg.setDomStorageEnabled(true);
  cfg.setAllowFileAccess(false);cfg.setAllowContentAccess(false);
  cfg.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
  page.setWebViewClient(new WebViewClient(){
   @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){return true;}
   @Override public WebResourceResponse shouldInterceptRequest(WebView v,WebResourceRequest req){
    String url=req.getUrl().toString();
    if(url.startsWith(SITE)){
     String name=url.substring(SITE.length());
     // Keep remote content out of the WebView. The only network operation
     // exposed to this local page is a read of the two fixed public feeds.
     if(!req.isForMainFrame()&&"GET".equals(req.getMethod())&&
        (name.equals("bugu")||name.equals("bugu-refresh"))){
      try{
       return new WebResourceResponse("application/json","UTF-8",200,"OK",
         java.util.Collections.singletonMap("Cache-Control","no-store"),
         BuguLibrary.load(name.equals("bugu-refresh")).json());
      }catch(IOException|JSONException|RuntimeException e){
       return new WebResourceResponse("text/plain","UTF-8",503,"Unavailable",null,null);
      }
     }
     if(name.equals("index.html"))try{
      return new WebResourceResponse("text/html","UTF-8",getAssets().open(name));
     }catch(IOException ignored){}
    }
    return new WebResourceResponse("text/plain","UTF-8",404,"Not Found",null,null);
   }
   @Override public void onPageFinished(WebView v,String url){status();}
  });
  page.setWebChromeClient(new WebChromeClient(){
   @Override public boolean onShowFileChooser(WebView view,ValueCallback<Uri[]> cb,FileChooserParams p){
    if(chooser!=null)chooser.onReceiveValue(null);
    chooser=cb;
    Intent intent=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
    try{startActivityForResult(intent,1);}catch(Exception e){chooser=null;cb.onReceiveValue(null);say("未找到文件选择器");}
    return true;
   }
  });
  page.addJavascriptInterface(new Bridge(),"Phone");
  page.loadUrl(SITE+"index.html");
  // Make JavaScript compatibility failures visible even on an old WebView.
  page.postDelayed(()->{
   if(!isFinishing()&&!isDestroyed())page.evaluateJavascript("typeof window.serviceStatus",v->{
    if("\"undefined\"".equals(v))say("页面加载异常，请更新 Android 系统 WebView 后重新打开");
   });
  },12000);
 }
 void settings(){
  new AlertDialog.Builder(this).setTitle("启用按谱点按").setMessage("开启后，听谱会显示悬浮控制条，使用窗口切换事件确认你校准的应用。只有你在浮窗点开始后，才会按乐谱在校准位置点按或长按。误触打断时会自动续奏，可点停止结束。不读取屏幕内容。仅在打开或刷新布谷小调时联网读取公开曲谱，搜索与点按均在本机处理。切换应用或锁屏会停止。可以随时在系统中关闭。请只在允许自动演奏的场景使用。")
   .setNegativeButton("取消",null).setPositiveButton("打开无障碍设置",(d,w)->{
    try{startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));}catch(Exception e){say("请在系统设置的无障碍中找到听谱测试版");}
   }).show();
 }
 final class Bridge {
  @JavascriptInterface public void enable(){runOnUiThread(()->{if(resumed)settings();});}
  private Song[] library=new Song[0];
  @JavascriptInterface public void syncLibrary(String json){
   try{
    JSONArray rows=new JSONArray(json);
    java.util.ArrayList<Song> list=new java.util.ArrayList<>();
    for(int i=0;i<rows.length();i++){
     JSONObject x=rows.optJSONObject(i);
     if(x==null)continue;
     JSONArray scores=x.optJSONArray("scores");
     if(scores==null||scores.length()!=4)continue;
     String[] lines=new String[4];
     for(int k=0;k<4;k++)lines[k]=scores.optString(k,"");
     list.add(new Song(x.optString("id"),x.optString("name"),x.optInt("bpm"),x.optInt("div"),
       x.optBoolean("legato",true),x.optBoolean("ensemble"),x.optBoolean("builtin"),x.optLong("updated"),lines));
    }
    final Song[] next=list.toArray(new Song[0]);
    library=next;
    runOnUiThread(()->{if(Player.live!=null&&Player.live.panel!=null)Player.live.library=next;});
   }catch(JSONException e){throw new IllegalArgumentException("曲库读取失败",e);}
  }
  @JavascriptInterface public void arm(String json){
   try{
    if(json.length()>2000000)throw new Exception();
    JSONObject data=new JSONObject(json);
    Plan plan=new Plan(data.getInt("instrument"),data.getInt("bpm"),data.getInt("div"),data.getInt("repeat"),data.getBoolean("legato"),data.getInt("release"));
    JSONArray notes=data.getJSONArray("notes");
    for(int i=0;i<notes.length();i++){JSONArray x=notes.getJSONArray(i);plan.add(x.getString(0),x.getInt(1));}
    plan.finish();
    final String title=data.optString("title","未命名乐谱"),id=data.optString("activeId","");
    final Song[] songs=library;
    runOnUiThread(()->{
     if(!resumed)return;
     if(Player.live==null){settings();return;}
     new AlertDialog.Builder(Main.this).setTitle(plan.label()).setMessage("换键间隔 "+plan.release+" 毫秒，快速音符会自动缩短间隔。打开浮窗后，先切换到目标乐器界面，点「校准」并依次触碰音键中心。确认位置后点「开始」。点「切谱」可选本地曲谱和声部，或从「布谷小调」在线选择竖笛谱。")
      .setNegativeButton("取消",null).setPositiveButton("打开浮窗",(d,w)->{if(Player.live!=null)Player.live.arm(plan,title,id,songs);else settings();}).show();
    });
   }catch(Exception e){runOnUiThread(()->say("请检查乐谱、速度和次数。单曲最长 1 小时，总时长最多 6 小时。"));}
  }
  @JavascriptInterface public void copy(String text){
   runOnUiThread(()->{if(resumed)((ClipboardManager)getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("听谱",text));});
  }
  private FileOutputStream out;
  private File spool;
  private int bytes;
  @JavascriptInterface public synchronized boolean begin(){
   if(pending!=null)return false;
   try{if(out!=null)out.close();spool=new File(getCacheDir(),"export.part");out=new FileOutputStream(spool);bytes=0;return true;}catch(Exception e){return false;}
  }
  @JavascriptInterface public synchronized boolean write(String s){
   try{byte[] raw=android.util.Base64.decode(s,0);bytes+=raw.length;if(bytes>192*1024*1024)return false;out.write(raw);return true;}catch(Exception e){return false;}
  }
  @JavascriptInterface public synchronized void save(String name,String mime){
   try{out.close();out=null;pending=spool;}catch(Exception e){return;}
   runOnUiThread(()->{
    try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(mime).putExtra(Intent.EXTRA_TITLE,name),2);}
    catch(Exception e){pending=null;say("无法打开导出位置");}
   });
  }
 }
 @Override protected void onActivityResult(int n,int result,Intent data){
  super.onActivityResult(n,result,data);
  Uri dest=result==RESULT_OK&&data!=null?data.getData():null;
  if(n==1&&chooser!=null){
   chooser.onReceiveValue(dest!=null&&"content".equals(dest.getScheme())?new Uri[]{dest}:null);chooser=null;
  }else if(n==2&&pending!=null){
   File file=pending;
   new Thread(()->{
    try{
     if(dest!=null&&"content".equals(dest.getScheme())){
      try(InputStream in=new FileInputStream(file);OutputStream out=getContentResolver().openOutputStream(dest)){
       byte[] b=new byte[65536];int len;while((len=in.read(b))>0)out.write(b,0,len);
      }
      runOnUiThread(()->say("已保存"));
     }
    }catch(Exception e){runOnUiThread(()->say("导出失败，请检查可用空间"));}
    finally{file.delete();pending=null;}
   }).start();
  }
 }
}
