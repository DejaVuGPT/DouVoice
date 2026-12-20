package app.douvoice.ime;

/** Reusable, deterministic classification of a single pointer gesture. */
final class BubbleGesture {
 static final long HOLD_MS=3000;
 enum Outcome {NONE, TAP, RECORD}
 private boolean down,blocked;
 private long since;
 void start(long start){since=start;down=true;blocked=false;}
 void cancel(){blocked=true;down=false;}
 boolean pending(){return down&&!blocked;}
 long deadline(){return since+HOLD_MS;}
 float fraction(long now){return pending()?Math.min(1f,Math.max(0,now-since)/(float)HOLD_MS):0;}
 Outcome timer(long now){
  if(!pending()||now<deadline())return Outcome.NONE;
  cancel();return Outcome.RECORD;
 }
 Outcome release(long now,boolean inside){
  if(!pending()||!inside){cancel();return Outcome.NONE;}
  Outcome result=now>=deadline()?Outcome.RECORD:Outcome.TAP;
  cancel();return result;
 }
}
