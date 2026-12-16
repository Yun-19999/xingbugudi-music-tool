package com.xingbumusic.tingpu;

import java.io.*;
import java.net.URL;
import javax.net.ssl.HttpsURLConnection;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.*;
import org.json.*;

/** Read-only public feeds shared by the editor and the independent floating picker.
 * No user input, local score, file, URL or gesture data is sent to the site. */
final class BuguLibrary {
 private static final int LIMIT=4*1024*1024, MAX_ROWS=3000;
 private static final long TTL=TimeUnit.MINUTES.toNanos(15);
 private static final Feed[] feeds={new Feed("/api/v1/songs"),new Feed("/client/songs.json")};
 private static final ExecutorService workers=Executors.newFixedThreadPool(2);

 static final class Result {
  final JSONArray songs;
  final String warning;
  Result(JSONArray items,String message){songs=items;warning=message;}
  InputStream json() throws JSONException {
   String body=new JSONObject().put("songs",songs).put("warning",warning).toString();
   return new ByteArrayInputStream(body.getBytes(StandardCharsets.UTF_8));
  }
 }
 private static final class Feed {
  final String path;
  JSONArray cache;
  long fetched;
  Feed(String suffix){path=suffix;}
  JSONArray read() throws IOException,JSONException {
   HttpsURLConnection connection=(HttpsURLConnection)new URL("https://bugu-tunes.yixiaojiu.top"+path).openConnection();
   try{
    connection.setConnectTimeout(5500);connection.setReadTimeout(6500);
    connection.setInstanceFollowRedirects(false);connection.setUseCaches(false);
    connection.setRequestProperty("Accept","application/json");
    connection.setRequestProperty("User-Agent","TingPu/2.0.3-beta");
    if(connection.getResponseCode()!=200||connection.getContentLengthLong()>LIMIT)throw new IOException();
    ByteArrayOutputStream bytes=new ByteArrayOutputStream();
    long start=System.nanoTime();
    try(InputStream in=connection.getInputStream()){
     byte[] buf=new byte[16384];
     for(int n;(n=in.read(buf))!=-1;){
      if(bytes.size()+n>LIMIT||System.nanoTime()-start>TimeUnit.SECONDS.toNanos(10)||
         Thread.currentThread().isInterrupted())throw new IOException();
      bytes.write(buf,0,n);
     }
    }
    String json=new String(bytes.toByteArray(),StandardCharsets.UTF_8);
    JSONArray rows=new JSONObject(json).getJSONArray("songs");
    if(rows.length()>MAX_ROWS)throw new IOException();
    JSONArray clean=new JSONArray();
    for(int i=0;i<rows.length();i++){
     JSONObject row=rows.optJSONObject(i);
     if(row==null||!row.optString("id").matches("[a-z0-9]{8}")||
         !(row.opt("title") instanceof String)||row.optString("title").trim().isEmpty()||
         !(row.opt("sheet") instanceof String)||row.optString("sheet").length()>500000||
         !"recorder".equals(row.optString("instrument","recorder")))continue;
     // Only transport public notation and display fields to the editor.
     clean.put(new JSONObject(row,new String[]{"id","title","subtitle","author","author_url","notes",
       "tags","difficulty","instrument","bpm","sheet"}));
    }
    if(clean.length()==0&&rows.length()!=0)throw new IOException();
    return clean;
   }finally{connection.disconnect();}
  }
 }
 // Never run on the UI thread. Each feed can succeed, fail or be refreshed independently.
 static synchronized Result load(boolean refresh) throws IOException {
  long start=System.nanoTime();
  long limit=start+TimeUnit.SECONDS.toNanos(13);
  List<Future<JSONArray>> calls=new ArrayList<>();
  for(Feed feed:feeds)calls.add(!refresh&&feed.cache!=null&&start-feed.fetched<TTL
    ?null:workers.submit(feed::read));
  JSONArray songs=new JSONArray();
  Set<String> seen=new HashSet<>();
  int failed=0;
  try{
   for(int n=0;n<feeds.length;n++){
    Feed feed=feeds[n];
    Future<JSONArray> call=calls.get(n);
    if(call!=null){
     try{
      feed.cache=call.get(Math.max(0,limit-System.nanoTime()),TimeUnit.NANOSECONDS);
      feed.fetched=System.nanoTime();
     }catch(TimeoutException|ExecutionException ex){failed++;}
    }
    if(feed.cache==null)continue;
    for(int i=0;i<feed.cache.length();i++){
     JSONObject row=feed.cache.optJSONObject(i);
     if(seen.add(row.optString("id")))songs.put(row);
    }
   }
  }catch(InterruptedException e){
   Thread.currentThread().interrupt();throw new IOException("已取消",e);
  }finally{
   for(Future<?> call:calls)if(call!=null&&!call.isDone())call.cancel(true);
  }
  if(songs.length()==0)throw new IOException("暂时无法读取布谷小调谱库");
  return new Result(songs,failed==0?"":failed==feeds.length?"刷新失败，显示上次结果":"部分曲目未更新");
 }
}
