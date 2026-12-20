package app.douvoice.ime;

import java.net.URI;
import java.util.*;
import org.json.JSONObject;
import org.json.JSONException;

/** Exposes verified native levels only; no aliases or translation between providers. */
final class PolishReasoning {
 static final String PREF="polishReasoningByModel",DEFAULT="default";
 private enum Route { DEFAULT_ONLY,DS_TOGGLE,DS_V4,GO_DS_FLASH,GO_DS_FAST,GO_DS_PRO,GO_QWEN38,GO_QWEN4,ALI_TOGGLE,ALI_QWEN38,ALI_QWEN4 }
 private static Route route(String host,boolean go,String model){
  String id=model==null?"":model.toLowerCase(Locale.ROOT).trim();
  if("api.deepseek.com".equalsIgnoreCase(host)){
   if(id.equals("deepseek-flash")||id.matches("deepseek-v4(?:\\.1)?-(?:flash|pro)(?:-[0-9]+)?"))return Route.DS_V4;
   if(id.equals("deepseek-chat")||id.equals("deepseek-reasoner"))return Route.DS_TOGGLE;
  }
  if(go){
   if(id.equals("deepseek-v4.1-flash"))return Route.GO_DS_FLASH;
   if(id.equals("deepseek-v4.1-flash-fast"))return Route.GO_DS_FAST;
   if(id.equals("deepseek-v4-pro"))return Route.GO_DS_PRO;
   if(id.equals("qwen3.8-flash")||id.equals("qwen3.8-max"))return Route.GO_QWEN38;
   if(id.equals("qwen4-max"))return Route.GO_QWEN4;
  }
  if("dashscope.aliyuncs.com".equalsIgnoreCase(host)||"dashscope-intl.aliyuncs.com".equalsIgnoreCase(host)){
   if(id.equals("qwen4-max")||id.equals("qwen4-35b-a3b"))return Route.ALI_QWEN4;
   if(id.matches("qwen3\\.8-(?:flash|max|27b|2\\.4t-a95b)(?:-[0-9-]+)?")||id.equals("qwen3.6-flash"))return Route.ALI_QWEN38;
   if(id.matches("qwen3\\.[5-7]-(flash|plus|max)(-[0-9-]+)?")||id.equals("qwen-flash"))return Route.ALI_TOGGLE;
  }
  return Route.DEFAULT_ONLY;
 }
 private static List<String> levels(Route r){
  switch(r){
   case DS_TOGGLE:case ALI_TOGGLE:return Arrays.asList(DEFAULT,"disabled","enabled");
   case DS_V4:return Arrays.asList(DEFAULT,"disabled","low","high","max");
   case GO_DS_FLASH:return Arrays.asList(DEFAULT,"low","high","max");
   case GO_DS_FAST:return Arrays.asList(DEFAULT,"none","low","high","max");
   case GO_DS_PRO:return Arrays.asList(DEFAULT,"high","max");
   case GO_QWEN38:case ALI_QWEN38:return Arrays.asList(DEFAULT,"none","low","medium","xhigh");
   case GO_QWEN4:case ALI_QWEN4:return Arrays.asList(DEFAULT,"none","low","high","xhigh");
   default:return Collections.singletonList(DEFAULT);
  }
 }
 static List<String> options(String endpoint,String model){
  try{return levels(route(URI.create(endpoint).getHost(),Net.isGo(endpoint),model));}
  catch(RuntimeException invalid){return Collections.singletonList(DEFAULT);}
 }
 static String label(String effort){return DEFAULT.equals(effort)?"服务商默认":effort;}
 private static String key(String endpoint,String model){return endpoint+"\n"+model;}
 private static JSONObject prefs(String json){try{return new JSONObject(json);}catch(Exception e){return new JSONObject();}}
 static String saved(String json,String endpoint,String model){
  String selected=prefs(json).optString(key(endpoint,model),DEFAULT);
  return options(endpoint,model).contains(selected)?selected:DEFAULT;
 }
 static String save(String json,String endpoint,String model,String selected){
  JSONObject map=prefs(json);
  String k=key(endpoint,model);
  if(DEFAULT.equals(selected)||!options(endpoint,model).contains(selected)){map.remove(k);return map.toString();}
  try{map.put(k,selected);}catch(JSONException ex){throw new IllegalStateException(ex);}
  return map.toString();
 }
 static void apply(JSONObject body,String host,boolean go,String model,String effort)throws JSONException{
  Route r=route(host,go,model);
  if(DEFAULT.equals(effort)||!levels(r).contains(effort))return;
  switch(r){
   case DS_TOGGLE:body.put("thinking",new JSONObject().put("type",effort));break;
   case DS_V4:
    boolean on=!"disabled".equals(effort);
    body.put("thinking",new JSONObject().put("type",on?"enabled":"disabled"));
    if(on)body.put("reasoning_effort",effort);
    break;
   case ALI_TOGGLE:body.put("enable_thinking","enabled".equals(effort));break;
   case ALI_QWEN38:case ALI_QWEN4:
    body.put("enable_thinking",!"none".equals(effort));body.put("reasoning_effort",effort);break;
   default:body.put("reasoning_effort",effort);
  }
 }
}
