package app.douvoice.ime;
import java.net.SocketTimeoutException;
public final class PolishBudgetSmoke {
 static void ok(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] a){
  long started=73000;
  long deadline=PolishBudget.deadline(started);
  ok(deadline-started==120000&&PolishBudget.deadline(10000)-10000==120000);
  ok(PolishBudget.remaining(0,10000)==120000&&PolishBudget.remaining(deadline,started+5000)==115000);
  ok(PolishBudget.remaining(deadline,deadline)==0&&PolishBudget.remaining(deadline,deadline+1000)==0);
  String raw="这个问题比较复杂，需要把前因后果放在一起看。后半段还有额外的条件，不能删掉。";
  PolishResult partial=PolishResult.finish(raw,true,true,"",t->{throw new Net.IncompletePolish();});
  ok(partial.why==VoiceJournal.Reason.POLISH_INCOMPLETE&&raw.equals(partial.text));
  PolishResult slow=PolishResult.finish(raw,true,true,"",t->{throw new SocketTimeoutException();});
  ok(slow.why==VoiceJournal.Reason.TIMEOUT&&raw.equals(slow.text));
  String emphasis="请明天带电脑，请明天带电脑。";
  ok(PolishResult.finish(emphasis,true,true,"",t->{throw new Net.HttpError(429);}).text.equals(emphasis));
  ok(PolishResult.finish(emphasis,true,false,"",t->{throw new AssertionError();}).text.equals(emphasis));
  System.out.println("PASS standalone 120 second polish deadline, independent of recording, and complete safe fallback for incomplete or timed-out polish");
 }
}
