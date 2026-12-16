package com.xingbumusic.tingpu;

final class Song {
 final String id,title;
 final boolean legato,ensemble,builtin;
 final int bpm,division;
 final long updated;
 final String[] scores;

 Song(String key,String label,int speed,int grid,boolean join,boolean group,boolean bundled,long saved,String[] lines){
  id=key;title=label.trim().isEmpty()?"未命名乐谱":label;
  bpm=speed;division=grid;legato=join;ensemble=group;builtin=bundled;updated=saved;scores=lines;
 }
 boolean hasNotes(int part){
  String line=scores[part];
  for(int i=0;i<line.length();i++)if(line.charAt(i)>='1'&&line.charAt(i)<='7')return true;
  return false;
 }
 boolean octave(int part){
  return scores[part].indexOf('\u0323')>=0||scores[part].indexOf('\u0307')>=0;
 }
 // Compile only the requested track. This retains the saved tempo and
 // divisions while using the active overlay's repeat and release controls.
 Plan select(int part,Plan active){
  if(!hasNotes(part)||octave(part))throw new IllegalArgumentException();
  Plan plan=new Plan(part,bpm,division,active.repeat,legato,active.release);
  String s=scores[part];
  String keys=null;int length=0;
  for(int i=0;i<s.length();i++){
   char c=s.charAt(i);
   if(Character.isWhitespace(c)||c=='|'||c=='\\')continue;
   if(c=='—'||c=='-'){
    if(keys==null)throw new IllegalArgumentException();
    length++;continue;
   }
   if(keys!=null)plan.add(keys,length);
   length=1;
   if(c=='['){
    int end=s.indexOf(']',i+1);
    if(end-i<3||end-i>4)throw new IllegalArgumentException();
    keys=s.substring(i+1,end);i=end;
   }else if(c=='_'||c=='0')keys="0";
   else if(c>='1'&&c<='7')keys=String.valueOf(c);
   else throw new IllegalArgumentException();
  }
  if(keys!=null)plan.add(keys,length);
  plan.finish();
  return plan;
 }
}