using System;
using System.IO;
using System.Text;
using System.Net;
using System.Net.Sockets;
using System.Diagnostics;
using System.Threading;
using System.Reflection;
using System.Collections.Generic;
using System.Text.RegularExpressions;
using System.Windows.Forms;

[assembly: AssemblyVersion("2.0.3.0")]
[assembly: AssemblyFileVersion("2.0.3.0")]
[assembly: AssemblyInformationalVersion("2.0.3-beta.1")]
[assembly: AssemblyTitle("听谱 · 转谱测试版")]
[assembly: AssemblyProduct("听谱")]
class ScoreOnly {
 static readonly object gate=new object();
 static long heartbeat=DateTime.UtcNow.Ticks;
 static bool Expired(){return DateTime.UtcNow.Ticks-Interlocked.Read(ref heartbeat)>TimeSpan.FromSeconds(75).Ticks;}
 static readonly string library=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData),"TingPu","ScoreOnlyBeta");
 static string MediaKey(Dictionary<string,object> record){
  if(!record.ContainsKey("media")||record["media"]==null)return "";
  var media=(Dictionary<string,object>)record["media"];
  string key=(string)media["key"];
  if(!Regex.IsMatch(key,@"\A[a-f0-9]{32}\z"))throw new FormatException();
  return key;
 }
 static string AudioPath(string id,string key){
  return Path.Combine(library,id+"-"+key+".audio");
 }
 static void DropMedia(string id,string key){
  if(key!="")try{File.Delete(AudioPath(id,key));}catch(IOException){}catch(UnauthorizedAccessException){}
 }
 static string AudioChunk(string action,string body){
  try{
   var fields=body.Split(new[]{'\n'},4);
   if(fields.Length<3||!Regex.IsMatch(fields[0],@"\A[a-f0-9]{32}\z")||!Regex.IsMatch(fields[1],@"\A[a-f0-9]{32}\z"))return "!无效音频编号";
   Directory.CreateDirectory(library);
   string path=AudioPath(fields[0],fields[1]);
   long offset=long.Parse(fields[2]);
   if(offset<0)return "!音频位置有误";
   const int block=1048576;
   if(action=="audioGet"){
    using(var f=File.OpenRead(path)){
     f.Position=offset;
     var bytes=new byte[block];
     int count=f.Read(bytes,0,block);
     return Convert.ToBase64String(bytes,0,count);
    }
   }
   byte[] data=Convert.FromBase64String(fields[3]);
   if(data.Length>block||data.Length==0)return "!无效的音频数据";
   using(var f=new FileStream(path+".part",offset==0?FileMode.Create:FileMode.Open,FileAccess.Write,FileShare.None)){
    if(f.Length!=offset)return "!音频写入中断，请重新保存";
    f.Position=offset;f.Write(data,0,data.Length);
   }
   return "ok";
  }catch(Exception){return "!音频文件读写失败，请检查曲库和磁盘空间。";}
 }

 static string Library(string action,string body){
  try{
   Directory.CreateDirectory(library);
   if(action=="library"){
    var entries=new List<string>();
    foreach(string file in Directory.GetFiles(library,"*.json")){
     if(Regex.IsMatch(Path.GetFileNameWithoutExtension(file),"^[a-f0-9]{32}$"))
      entries.Add(File.ReadAllText(file).Replace("\n",""));
    }
    return String.Join("\n",entries);
   }
   var fields=body.Split(new[]{'\n'},3);
   if(fields.Length<2||!Regex.IsMatch(fields[0],"\\A[a-f0-9]{32}\\z"))return "!无效编号";
   string path=Path.Combine(library,fields[0]+".json");
   var serializer=new System.Web.Script.Serialization.JavaScriptSerializer{MaxJsonLength=16000000};
   using(var fileLock=new FileStream(path+".lock",FileMode.OpenOrCreate,FileAccess.ReadWrite,FileShare.None,1,FileOptions.DeleteOnClose)){
    string oldKey="";
    bool exists=File.Exists(path);
    if(exists){
     string old=File.ReadAllText(path);
     oldKey=MediaKey(serializer.Deserialize<Dictionary<string,object>>(old));
     if(fields[1]==""||(string)serializer.Deserialize<Dictionary<string,object>>(old)["revision"]!=fields[1])return "!记录已更新，请重新打开或另存";
    }else if(fields[1]!="")return "!记录已移除，请另存";
    if(action=="removeScore"){File.Delete(path);DropMedia(fields[0],oldKey);return "ok";}
    if(fields.Length!=3)return "!保存内容不完整";
    string json=fields[2];
    var record=serializer.Deserialize<Dictionary<string,object>>(json);
    if((string)record["id"]!=fields[0]||!Regex.IsMatch((string)record["revision"],"^[a-f0-9]{32}$"))return "!记录格式有误";
    string key=MediaKey(record);
    if(key!=""){
     string audio=AudioPath(fields[0],key);
     long size=Convert.ToInt64(((Dictionary<string,object>)record["media"])["size"]);
     if(!File.Exists(audio)&&File.Exists(audio+".part")&&new FileInfo(audio+".part").Length==size)
      File.Move(audio+".part",audio);
     if(!File.Exists(audio)||new FileInfo(audio).Length!=size)return "!未找到完整音频，请重新导入。";
    }
    json=serializer.Serialize(record);
    string temp=path+"."+Guid.NewGuid().ToString("N")+".tmp";
    try{
     File.WriteAllText(temp,json,new UTF8Encoding(false));
     if(exists)File.Replace(temp,path,null);else File.Move(temp,path);
    }finally{if(File.Exists(temp))File.Delete(temp);}
    if(oldKey!=key)DropMedia(fields[0],oldKey);
    return "ok";
   }
  }catch(Exception){return "!本地文件读写失败，请检查目录权限或稍后重试";}
 }
// Offline transcription runs outside the library/player lock. The browser
// may send PCM and timestamps, never a command line or a file name.
static class VocalHost {
 static readonly object sync=new object();
 static MemoryStream audio;
 static Process worker;
 static volatile string status="0";
 static volatile bool canceled;
 static string FindEngine(){
  string baseDir=AppDomain.CurrentDomain.BaseDirectory;
  foreach(string folder in new[]{Path.Combine(baseDir,"ROSVOT"),Path.GetFullPath(Path.Combine(baseDir,@"..\ROSVOT"))}){
   if(!File.Exists(Path.Combine(folder,@"runtime\python.exe"))||!File.Exists(Path.Combine(folder,"infer.py")))continue;
   bool complete=true;
   foreach(string model in new[]{"rosvot","rwbd","rmvpe"})
    if(!File.Exists(Path.Combine(folder,"checkpoints",model,"model.pt")))complete=false;
   if(complete)return folder;
  }
  return null;
 }
 public static string Handle(string action,string body){
  if(action=="nnCheck")return FindEngine()==null?"missing":"ready";
  if(action=="nnStatus")return status;
  lock(sync){
   if(action=="nnCancel"){
    canceled=true;
    if(audio!=null){audio.Dispose();audio=null;}
    if(worker!=null)try{worker.Kill();}catch(Exception){}
    return "ok";
   }
   if(worker!=null)return "!有转谱任务正在运行。";
   if(action=="nnBegin"){
    if(audio!=null)audio.Dispose();
    audio=new MemoryStream();canceled=false;status="0";
    return "ok";
   }
   if(audio==null)return "!音频传输中断。";
   if(action=="nnData"){
    if(body.Length>1500000)return "!音频块过大。";
    byte[] data=Convert.FromBase64String(body);
    if(audio.Length+data.Length>67108864)return "!选段过长，请选取较短的片段。";
    audio.Write(data,0,data.Length);
    return "ok";
   }
   if(action!="nnRun"||body.Length>1000000||body.Contains("\n")||body.Contains("\r"))return "!时间点数据有误。";
   worker=new Process();
  }
  try{
   string root=FindEngine();
   if(root==null)return "!未找到完整模型。";
   var p=worker;
   p.StartInfo=new ProcessStartInfo(Path.Combine(root,@"runtime\python.exe"),"-I -B -u -X utf8 infer.py"){
    WorkingDirectory=root,UseShellExecute=false,CreateNoWindow=true,
    RedirectStandardInput=true,RedirectStandardOutput=true,RedirectStandardError=true};
   string lastError="";
   p.ErrorDataReceived+=(s,e)=>{if(!String.IsNullOrEmpty(e.Data))lastError=e.Data;};
   MemoryStream samples;
   lock(sync){
    if(canceled)return "!已取消";
    samples=audio;audio=null;
    p.Start();
   }
   p.BeginErrorReadLine();
   using(samples)
   using(var timer=new System.Threading.Timer(_=>{try{p.Kill();}catch(Exception){}},null,1800000,Timeout.Infinite)){
    using(var input=p.StandardInput.BaseStream){
     var line=Encoding.ASCII.GetBytes(body+"\n");
     input.Write(line,0,line.Length);samples.WriteTo(input);
    }
    string result=null,s;
    while((s=p.StandardOutput.ReadLine())!=null){
     if(s.StartsWith("%"))status=s.Substring(1);
     else if(s.StartsWith("["))result=s;
    }
    p.WaitForExit();
    if(canceled)return "!已取消";
    if(p.ExitCode==0&&result!=null)return result;
    return "!推理失败。"+(lastError.Length>160?lastError.Substring(0,160):lastError);
   }
  }catch(Exception ex){return canceled?"!已取消":"!本地模型启动失败。"+ex.Message;}
  finally{
   lock(sync){
    try{if(!worker.HasExited)worker.Kill();}catch(Exception){}
    worker.Dispose();worker=null;
    if(audio!=null){audio.Dispose();audio=null;}
   }
  }
 }
}



 // No client-supplied URL, credentials, local files or queries leave the PC.
 // Keep slow network reads outside the local score and transcription locks.
 static string PublicSongs(bool community){
  const int limit=4*1024*1024;
  try{
   var request=(HttpWebRequest)WebRequest.Create("https://bugu-tunes.yixiaojiu.top"+
      (community?"/api/v1/songs":"/client/songs.json"));
   request.Method="GET";request.AllowAutoRedirect=false;
   request.Accept="application/json";request.UserAgent="TingPu/2.0.3-beta";
   request.Timeout=8500;request.ReadWriteTimeout=6000;
   request.AutomaticDecompression=DecompressionMethods.GZip|DecompressionMethods.Deflate;
   request.CachePolicy=new System.Net.Cache.RequestCachePolicy(System.Net.Cache.RequestCacheLevel.NoCacheNoStore);
   using(var deadline=new System.Threading.Timer(_=>request.Abort(),null,13000,Timeout.Infinite))
   using(var response=(HttpWebResponse)request.GetResponse()){
    if(response.StatusCode!=HttpStatusCode.OK||response.ContentLength>limit)throw new IOException();
    using(var data=new MemoryStream())
    using(var stream=response.GetResponseStream()){
     byte[] buffer=new byte[16384];int count;
     while((count=stream.Read(buffer,0,buffer.Length))!=0){
      if(data.Length+count>limit)throw new IOException();
      data.Write(buffer,0,count);
     }
     return Encoding.UTF8.GetString(data.ToArray());
    }
   }
  }catch(Exception){return "!布谷小调谱库暂时无法连接";}
 }

 static string Handle(string action,string body){
  if(action=="bugu-community"||action=="bugu-catalog")return PublicSongs(action=="bugu-community");
  if(action.StartsWith("nn",StringComparison.Ordinal))return VocalHost.Handle(action,body);
  lock(gate){
   Interlocked.Exchange(ref heartbeat,DateTime.UtcNow.Ticks);
   if(action=="audioPut"||action=="audioGet")return AudioChunk(action,body);
   if(action=="library"||action=="saveScore"||action=="removeScore")return Library(action,body);
   return action=="state"?"ok":"!未知请求";
  }
 }
 
 static string token=Guid.NewGuid().ToString("N"),host,html;
 static void Serve(object arg){
  using(var socket=(TcpClient)arg)try{
   socket.ReceiveTimeout=3000;socket.SendTimeout=3000;
   var stream=socket.GetStream();
   var reader=new StreamReader(stream,Encoding.ASCII,false,4096,true);
   string first=reader.ReadLine();
   if(first==null)return;
   var parts=first.Split(' ');
   if(parts.Length!=3||!parts[1].StartsWith("/"+token+"/"))return;
   string action=parts[1].Substring(token.Length+2);
   string line;int length=0;bool validHost=false,authorized=false;
   while(!string.IsNullOrEmpty(line=reader.ReadLine())){
    if(line.Equals("Host: "+host,StringComparison.OrdinalIgnoreCase))validHost=true;
    if(line.Equals("X-Score: "+token,StringComparison.OrdinalIgnoreCase))authorized=true;
    if(line.StartsWith("Content-Length:",StringComparison.OrdinalIgnoreCase))length=int.Parse(line.Substring(15));
   }
   if(!validHost||length<0||length>16000000)return;
   string response;
   if(action==""&&parts[0]=="GET")response=html;
   else{
    if(!authorized||parts[0]!="POST")return;
    var chars=new char[length];
    if(reader.ReadBlock(chars,0,length)!=length)return;
    response=Handle(action,new string(chars));
   }
   var data=Encoding.UTF8.GetBytes(response);
   var header=Encoding.ASCII.GetBytes("HTTP/1.1 200 OK\r\nContent-Type: "+(action==""?"text/html":"text/plain")+"; charset=utf-8\r\nCache-Control: no-store\r\nReferrer-Policy: no-referrer\r\nX-Frame-Options: DENY\r\nConnection: close\r\nContent-Length: "+data.Length+"\r\n\r\n");
   stream.Write(header,0,header.Length);stream.Write(data,0,data.Length);
  }catch(IOException){}catch(SocketException){}catch(FormatException){}catch(OverflowException){}
 }
 [STAThread] public static void Main(){
  try{
   using(var reader=new StreamReader(Assembly.GetExecutingAssembly().GetManifestResourceStream("page")))html=reader.ReadToEnd();
   ServicePointManager.SecurityProtocol=SecurityProtocolType.Tls12;
   var server=new TcpListener(IPAddress.Loopback,0);
   server.Start();host=server.LocalEndpoint.ToString();
   var url="http://"+host+"/"+token+"/";
   var edge=Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86),@"Microsoft\Edge\Application\msedge.exe");
   if(File.Exists(edge))Process.Start(edge,"--app="+url);else Process.Start(url);
   while(!Expired()){
    if(server.Pending())ThreadPool.QueueUserWorkItem(Serve,server.AcceptTcpClient());
    else Thread.Sleep(15);
   }
   server.Stop();
  }catch(Exception e){MessageBox.Show(e.Message,"听谱");}
 }
}
