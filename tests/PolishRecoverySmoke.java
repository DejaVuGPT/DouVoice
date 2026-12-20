package app.douvoice.ime;
import java.net.SocketTimeoutException;

public final class PolishRecoverySmoke {
 static int assertions;
 static final String A="我觉得按钮太小了",B="这次把宽度加大",C="边距也留宽一点";
 static void check(boolean ok){if(!ok)throw new AssertionError("case "+assertions);assertions++;}
 static void eq(String a,String b){if(!a.equals(b))throw new AssertionError(a+" != "+b);assertions++;}
 static String mocked(String input,String ai){return PolishResult.finish(input,true,true,"",s->ai).text;}
 public static void main(String[] args){
  eq(A+"。"+B+"。",mocked(A+"。"+B+"。",A+"。"+A+"。"+B+"。"));
  eq(A+"。"+B+"，"+C+"。",mocked(A+"。"+B+"，"+C+"。",A+"。"+A+"。"+B+"，"+C+"。"));
  eq(A+"，"+B+"。",mocked(A+"，"+B+"。",A+"，"+A+"，"+B+"。"));
  eq(A+"。"+B+"。",mocked(A+"。"+B+"。",A+"，"+A+"。"+B+"。"));
  eq(A+"。"+B+"。",mocked(A+"。"+B+"。",A+"。 "+A+"。"+A+"。"+B+"。"));
  eq(A,mocked(A+"。",A+"。"+A));
  eq(A,mocked(A+"。",A+"，"+A));
  eq(A+"，"+A+"。",mocked(A+"，"+A+"。",A+"，"+A+"。"));
  eq(A+"。"+A+"。"+B+"。",mocked(A+"。"+A+"。"+B+"。",A+"。"+A+"。"+B+"。"));
  eq(B+"。"+B+"。"+A+"。",mocked(B+"。"+B+"。"+A+"。",B+"。"+B+"。"+A+"。"+A+"。"));
  eq(A+"，我觉得按钮实在太小了。",mocked(A+"。",A+"，我觉得按钮实在太小了。"));
  eq(A+"。"+B+"。"+A+"。",mocked(A+"。"+B+"。",A+"。"+B+"。"+A+"。"));
  eq(A+"！"+A+"！",mocked(A+"。",A+"！"+A+"！"));
  eq(A+"。\n\n"+A+"。",mocked(A+"。",A+"。\n\n"+A+"。"));
  eq("请逐字保留“"+A+"”。"+A+"。"+A+"。",mocked("请逐字保留“"+A+"”。"+A+"。","请逐字保留“"+A+"”。"+A+"。"+A+"。"));
  eq("一定要把宽度加大。一定要把宽度加大。",mocked("一定要把宽度加大。","一定要把宽度加大。一定要把宽度加大。"));
  eq("从企业微信发给他。从企业微信发给他。",mocked("从企业微信发给他。","从企业微信发给他。从企业微信发给他。"));
  eq("还是微信先别发。",mocked("还是微信先别发。","还是微信先别发。还是微信先别发。"));
  eq("会议推迟到14:30。",mocked("会议推迟到14:30。","会议推迟到14:30。会议推迟到14:30。"));
  eq(A+"。"+A+"。不对，我说的是对话框。",mocked(A+"。不对，我说的是对话框。",A+"。"+A+"。不对，我说的是对话框。"));
  eq(A+"。"+B+"。"+C+"。"+B+"。",mocked(A+"。"+B+"。"+C+"。",A+"。"+A+"。"+B+"。"+C+"。"+B+"。"));
  String raw="我我觉得按钮太小了。后半段要保存完整，先别部署。再把尺寸设成196×196 mm。";
  String cleaned=A+"。后半段要保存完整，先别部署。再把尺寸设成196×196 mm。";
  PolishResult t=PolishResult.finish(raw,true,true,"",s->{throw new SocketTimeoutException();});
  eq(cleaned,t.text);check(t.why==VoiceJournal.Reason.TIMEOUT&&t.status.contains("保守本地整理"));
  PolishResult p=PolishResult.finish(raw,true,true,"",s->{throw new Net.IncompletePolish();});
  eq(cleaned,p.text);check(p.why==VoiceJournal.Reason.POLISH_INCOMPLETE&&p.status.contains("保守本地整理"));
  eq(cleaned,PolishResult.timeout(raw).text);
  eq(raw,PolishResult.finish(raw,false,true,"",s->{throw new AssertionError();}).text);
  String literal="请逐字保留“我我觉得按钮太小了”。后面的条件也不要删。";
  t=PolishResult.timeout(literal);eq(literal,t.text);check(t.status.contains("转写原文"));
  String emphatic="明天记得带电脑，明天记得带电脑。后续照这个顺序来。";
  eq(emphatic,PolishResult.timeout(emphatic).text);
  System.out.println("PASS "+assertions+" mocked output-repair and full-draft recovery cases");
 }
}
