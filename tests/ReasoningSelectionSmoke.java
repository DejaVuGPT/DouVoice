package app.douvoice.ime;
import java.util.Arrays;
import org.json.JSONObject;
public final class ReasoningSelectionSmoke {
 static void ok(boolean v){if(!v)throw new AssertionError();}
 static JSONObject run(String host,boolean go,String model,String level)throws Exception{
  JSONObject json=new JSONObject();PolishReasoning.apply(json,host,go,model,level);return json;
 }
 public static void main(String[] args)throws Exception{
  String go=ModelCatalog.GO,ds=ModelCatalog.DS,q=ModelCatalog.QWEN,flash="deepseek-v4.1-flash",qw="qwen3.8-flash";
  ok(PolishReasoning.options(go,flash).equals(Arrays.asList("default","low","high","max")));
  ok(PolishReasoning.options(go,"deepseek-v4.1-flash-fast").equals(Arrays.asList("default","none","low","high","max")));
  ok(PolishReasoning.options(go,"deepseek-v4-pro").equals(Arrays.asList("default","high","max")));
  ok(PolishReasoning.options(go,qw).equals(Arrays.asList("default","none","low","medium","xhigh")));
  ok(PolishReasoning.options(ds,"deepseek-flash").equals(Arrays.asList("default","disabled","low","high","max")));
  ok(PolishReasoning.options(q,"qwen4-max").equals(Arrays.asList("default","none","low","high","xhigh")));
  ok(PolishReasoning.options("https://custom.example/v1/chat/completions",qw).size()==1);
  String saved=PolishReasoning.save("{}",go,flash,"max");saved=PolishReasoning.save(saved,go,qw,"medium");
  ok(PolishReasoning.saved(saved,go,flash).equals("max")&&PolishReasoning.saved(saved,go,qw).equals("medium"));
  ok(PolishReasoning.saved(saved,q,qw).equals("default"));
  ok(PolishReasoning.saved(PolishReasoning.save(saved,go,qw,"high"),go,qw).equals("default"));
  ok(PolishReasoning.saved("DEEP",go,qw).equals("default"));
  ok(run("api.deepseek.com",false,"deepseek-flash","disabled").getJSONObject("thinking").getString("type").equals("disabled"));
  ok(run("api.deepseek.com",false,"deepseek-flash","high").getString("reasoning_effort").equals("high"));
  ok(run("opencode.ai",true,flash,"none").isEmpty()&&run("opencode.ai",true,qw,"medium").getString("reasoning_effort").equals("medium"));
  ok(run("dashscope.aliyuncs.com",false,qw,"high").isEmpty());
  ok(!run("dashscope.aliyuncs.com",false,qw,"none").getBoolean("enable_thinking"));
  ok(run("dashscope.aliyuncs.com",false,qw,"xhigh").getString("reasoning_effort").equals("xhigh"));
  ok(run("compatible.example",false,qw,"xhigh").isEmpty());
  System.out.println("PASS exact native efforts, provider default, per-model selection, unsupported values ignored");
 }
}
