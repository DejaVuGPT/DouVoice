package app.douvoice.ime;
import org.json.JSONObject;
public final class RecordingPolishSmoke {
 static void ok(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  ok(CardBounds.move(40,20,380,246,5)==60);
  ok(CardBounds.move(120,500,380,246,5)==129&&CardBounds.move(120,-500,380,246,5)==5);
  ok(CardBounds.move(40,20,240,246,5)==0&&CardBounds.move(40,20,250,246,10)==2);
  ok(DraftGuard.preserves("裁成 196毫米，宽 20 cm，先别发。","裁成 196 mm，宽 20厘米，先别发。"));
  ok(!DraftGuard.preserves("裁成 196毫米，先别发。","裁成 196厘米，先别发。"));
  ok(!DraftGuard.preserves("裁成 196毫米，先别发。","裁成 196 mm，已经发了。"));
  JSONObject body=new JSONObject();
  PolishReasoning.apply(body,"opencode.ai",true,"deepseek-v4.1-flash-fast","max");ok("max".equals(body.getString("reasoning_effort")));
  body=new JSONObject();
  PolishReasoning.apply(body,"api.deepseek.com",false,"deepseek-chat","enabled");ok("enabled".equals(body.getJSONObject("thinking").getString("type"))&&!body.has("reasoning_effort"));
  body=new JSONObject();
  PolishReasoning.apply(body,"dashscope-intl.aliyuncs.com",false,"qwen3.8-flash","xhigh");ok(body.getBoolean("enable_thinking")&&"xhigh".equals(body.getString("reasoning_effort"))&&!body.has("thinking_budget"));
  body=new JSONObject();
  PolishReasoning.apply(body,"not-dashscope.aliyuncs.com",false,"qwen3.8-flash","xhigh");ok(body.isEmpty());
  String log="1\t1\t悬浮球\tPOLISH\tPOLISH_APPLIED\t0\n2\t1\t悬浮球\tPOLISH\tPOLISH_APPLIED\t0\n"+
   "3\t2\t悬浮球\tPOLISH\tGUARDED_NUMBER\t0\n4\t3\t悬浮球\tPOLISH\tPOLISH_UNCHANGED\t0\n"+
   "5\t4\t悬浮球\tPOLISH\tSHORT_REPLY\t0\n6\t5\t悬浮球\tPOLISH\tCANCELLED\t0";
  String summary=VoiceJournal.polishSummary(log);
  ok(summary.contains("1/3")&&summary.contains("未走 AI 1")&&summary.contains("中止或切换目标 1"));
  System.out.println("PASS card drag bounds, provider reasoning capabilities, equivalent dimension units, and diagnostic outcome count");
 }
}
