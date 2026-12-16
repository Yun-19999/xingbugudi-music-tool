package com.xingbumusic.tingpu;
import java.util.ArrayList;
import java.util.List;

final class Plan {
 static final String[] NAMES={"竖笛","沙锤","吉他","小军鼓"};
 static final class Hit {
  final int at,span,instant,hold,release;
  final String keys;
  Hit(int t,int ms,String k,boolean sustain,boolean flute,int spacing,boolean connected){
   at=t;span=ms;keys=k;
   // Only reserve room for lifting a finger when another key immediately
   // follows. A written rest already provides that room.
   release=Math.min(Math.min(spacing,Math.max(18,span-56)),span/2);
   int budget=connected?span-release:span;
   hold=sustain?budget:Math.min(52,budget);
   instant=flute?Math.min(55,hold):hold;
  }
  int length(int j){return j==keys.length()-1?hold:instant;}
  int pressFor(long late){
   // Small timing errors may use at most one third of a press. A chord
   // must still have room for its auxiliary fingers to lift first.
   int floor=Math.min(hold,Math.max(keys.length()>1&&instant<hold?60:36,(2*hold+2)/3));
   return hold-(int)Math.min(Math.max(0,late),Math.min(48,hold-floor));
  }
  // Recover jitter against the original song clock, using spare time on
  // the next beat or rest. Only shift the clock for a persistent backlog.
  long shiftFor(long late){return Math.max(0,late-150);}
 }
 final List<Hit> hits=new ArrayList<>();
 final int instrument,repeat,release;
 final double unit;
 final int ticksPerMinute;
 final boolean legato;
 int cells,duration;
 Plan(int type,int bpm,int div,int times,boolean join){this(type,bpm,div,times,join,48);}
 Plan(int type,int bpm,int div,int times,boolean join,int spacing){
  if(type<0||type>3||bpm<20||bpm>400||div<1||div>840||times<1||times>99)throw new IllegalArgumentException();
  if(spacing!=24&&spacing!=48&&spacing!=72)throw new IllegalArgumentException();
  instrument=type;ticksPerMinute=bpm*div;unit=60000.0/ticksPerMinute;repeat=times;legato=join;release=spacing;
 }
 void add(String keys,int length){
  if(length<=0||length>100000||cells+length>100000||keys.length()<1||keys.length()>3)throw new IllegalArgumentException();
  int at=duration;
  cells+=length;duration=(int)((cells*60000L+ticksPerMinute/2)/ticksPerMinute);
  if(duration>3600000)throw new IllegalArgumentException();
  if(keys.equals("0"))return;
  if(duration<=at)throw new IllegalArgumentException();
  for(int j=0;j<keys.length();j++){
   char k=keys.charAt(j);
   if(k<'1'||k>'7'||keys.indexOf(k)!=j||((instrument%2)==1&&k!='4'&&k!='5'))throw new IllegalArgumentException();
  }
  hits.add(new Hit(at,duration-at,keys,instrument==0&&(length>1||legato),instrument==0,release,true));
 }
 void finish(){
  if(hits.isEmpty()||duration*(long)repeat>6L*3600000)throw new IllegalArgumentException();
  if(instrument!=0)return;
  for(int i=0;i<hits.size();i++){
   Hit hit=hits.get(i);
   int next=i+1<hits.size()?hits.get(i+1).at:repeat>1?duration+hits.get(0).at:Integer.MAX_VALUE;
   if(next>hit.at+hit.span){
    boolean sustain=legato||hit.span>unit*1.5;
    hits.set(i,new Hit(hit.at,hit.span,hit.keys,sustain,true,release,false));
   }
  }
 }
 String keys(){return instrument%2==1?"45":"1234567";}
 String label(){return NAMES[instrument]+" · "+hits.size()+" 音 × "+repeat;}
}