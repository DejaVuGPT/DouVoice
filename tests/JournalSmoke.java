package app.douvoice.ime;
public final class JournalSmoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  String data="";
  for(int i=0;i<1005;i++)data=VoiceJournal.append("0\t"+i+"\t悬浮球\tPOLISH\tAUTH\t401",data);
  check(data.split("\n").length==1000&&data.startsWith("0\t1004\t"));
  String report=VoiceJournal.report(data+"\n0\t777\tillicit-value\tINSERT\tTARGET_CHANGED\t919191\n0\t17\tforbidden\tINSERT\tBAD_VALUE\t123","0.1.14");
  check(report.contains("鉴权失败 | 401")&&report.contains("原输入目标已变更")&&!report.contains("illicit-value")&&!report.contains("forbidden")&&!report.contains("919191"));
  check(VoiceJournal.code(1000)==0&&VoiceJournal.code(12)==12);
  EchoPolisher.Settings s=new EchoPolisher.Settings("demo");
  check(EchoPolish.run("内容很长一点。",false,false,null,null,s,new PolishCall(null),(b,c)->"x").why==VoiceJournal.Reason.POLISH_OFF);
  PolishResult failed=EchoPolish.run("内容很长一点。",true,true,null,null,s,new PolishCall(null),(b,c)->{throw new Net.HttpError(401);});
  check(failed.code==401&&failed.why==VoiceJournal.Reason.AUTH&&!failed.fill&&failed.recovery.equals("内容很长一点。"));
  check(VoiceJournal.report("0\t31\t语音备忘\tTRANSCRIBE\tCOMPLETED\t0\t125","0.1.78").contains("语音备忘 | 转写"));
  String timed=VoiceJournal.report("0\t31\t悬浮球\tRETRY\tRETRY_ASR\t0\t125\n"
    +"0\t31\t悬浮球\tTRANSCRIBE\tCOMPLETED\t0\t226\n"
    +"0\t31\t悬浮球\tPOLISH\tTIMEOUT\t0\t315\n"
    +"0\t31\t悬浮球\tINSERT\tWRITE_CONFIRMED\t10\t452\n"
    +"0\t31\t悬浮球\tTOTAL\tWRITE_CONFIRMED\t0\t3002","0.1.28");
  check(timed.contains("转写重试（本次尝试） | – | 125 ms"));
  check(timed.contains("转写 | 完成 | – | 226 ms"));
  check(timed.contains("AI 异常 · 超时 | – | 315 ms"));
  check(timed.contains("填字 | 已确认填入 | 10 | 452 ms"));
  check(timed.contains("全流程 | 已确认填入 | – | 3002 ms"));
  System.out.println("PASS journal cap, stable codes, privacy, skip and fallback routing");
 }
}
