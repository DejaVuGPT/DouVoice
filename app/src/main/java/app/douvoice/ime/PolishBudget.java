package app.douvoice.ime;
final class PolishBudget {
 // This guard starts when polishing starts; recording duration is deliberately not an input.
 static final int TIMEOUT_MS=120000;
 static long deadline(long polishStartedAt){return polishStartedAt+TIMEOUT_MS;}
 static int remaining(long deadline,long now){
  if(deadline==0)return TIMEOUT_MS;
  return (int)Math.max(0,Math.min(TIMEOUT_MS,deadline-now));
 }
}
