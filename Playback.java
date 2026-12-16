package com.xingbumusic.tingpu;

// A cancellation ends one Android gesture, not necessarily the performance.
// Each callback belongs to exactly one generation, invalidated by any stop.
final class Playback {
 boolean playing;
 int generation,loop,index,cancellations,remainingMs;
 long epoch,readyAfter;
 boolean sustainOnly;
 void start(long now){
  generation++;playing=true;index=loop=cancellations=0;
  epoch=now+3000;readyAfter=0;sustainOnly=false;
 }
 void stop(){playing=false;generation++;sustainOnly=false;}
 boolean accepts(int run){return playing&&run==generation;}
 void complete(long now,Plan.Hit hit){
  cancellations=0;readyAfter=now+hit.release;sustainOnly=false;
 }
 void interrupted(Plan.Hit hit,int instrument,long down,int duration,long now){
  long elapsed=Math.max(0,now-down);
  long remaining=duration-elapsed;
  int delay=Math.min(650,180+Math.min(4,cancellations)*120);
  boolean retry=cancellations==0&&elapsed<24;
  boolean resume=instrument==0&&!retry&&remaining>=130&&cancellations<2;
  cancellations=Math.min(5,cancellations+1);
  readyAfter=now+delay;
  // Only pick up a held melody key. Never repeat a chord's short ornament
  // or an already sounded percussive attack when resuming mid-note.
  sustainOnly=resume;remainingMs=resume?(int)remaining:0;
  if(retry||resume){
   index--;
   long resumeAt=hit.at+(retry?0:Math.max(0,hit.hold-remaining));
   epoch=readyAfter-resumeAt;
  }else{
   // Preserve the next onset even if this interruption overlaps it.
   long boundary=hit.at+hit.span;
   epoch=Math.max(epoch,readyAfter-boundary);
  }
 }
 long due(Plan.Hit hit){return epoch+hit.at+(sustainOnly?hit.hold-remainingMs:0);}
 long next(Plan.Hit hit){return Math.max(readyAfter,due(hit));}
}