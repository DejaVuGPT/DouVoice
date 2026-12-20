package app.douvoice.ime;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;

final class ModelCatalog {
 static final String GO="https://opencode.ai/inference/go/openai/v1/chat/completions";
 static final String DS="https://api.deepseek.com/chat/completions";
 static final String QWEN="https://dashscope.aliyuncs.com/compatible-mode/v1/chat/completions";
 static final String OPEN="https://api.openai.com/v1/chat/completions";
 static String endpoint(String input){
  String s=input.trim().replaceFirst("/+$","");
  if(!Net.valid(s))return "";
  URI uri=URI.create(s);
  if(uri.getRawQuery()!=null)return s;
  if(s.equals("https://opencode.ai/inference/go")||s.equals("https://opencode.ai/inference/go/v1"))return GO;
  if(s.endsWith("/chat/completions"))return s;
  if(s.equals("https://api.openai.com"))return OPEN;
  if(s.equals("https://dashscope.aliyuncs.com"))return QWEN;
  return s+"/chat/completions";
 }
 static String name(String endpoint){
  if(GO.equals(endpoint))return "OpenCode Go";
  if(DS.equals(endpoint))return "DeepSeek";
  if(QWEN.equals(endpoint))return "阿里云百炼";
  if(OPEN.equals(endpoint))return "OpenAI";
  if(!Net.valid(endpoint))return "添加接口";
  URI u=URI.create(endpoint);
  return u.getAuthority()+u.getPath().replaceFirst("/chat/completions$","");
 }
 static String modelsUrl(String endpoint){
  if(endpoint.equals(GO))return "https://opencode.ai/inference/go/v1/models";
  if(endpoint.equals(DS))return "https://api.deepseek.com/models";
  if(!Net.valid(endpoint)||URI.create(endpoint).getRawQuery()!=null||!endpoint.endsWith("/chat/completions"))return "";
  return endpoint.substring(0,endpoint.length()-"chat/completions".length())+"models";
 }
 static List<String> parse(JSONObject obj)throws JSONException{return parse(obj,false);}
 static boolean acceptsText(JSONArray types){
  if(types==null||types.length()==0)return true;
  for(int i=0;i<types.length();i++)if("text".equals(types.optString(i))||"text/plain".equals(types.optString(i)))return true;
  return false;
 }
 static boolean goText(JSONObject row,JSONObject api){
  JSONObject m=row.optJSONObject("modalities");
  if(m!=null&&(!acceptsText(m.optJSONArray("input"))||!acceptsText(m.optJSONArray("output"))))return false;
  return api==null||api.length()==0||api.has("chat-completions")||api.has("messages")||api.has("responses")||api.has("generate-content")||api.has("interactions");
 }
 static List<String> parse(JSONObject obj,boolean go)throws JSONException{
  JSONArray data=obj.getJSONArray("data");Set<String> names=new LinkedHashSet<>();
  for(int i=0;i<data.length()&&names.size()<500;i++){
   JSONObject row=data.optJSONObject(i);if(row==null)continue;
   JSONObject api=row.optJSONObject("api");
   if(go?!goText(row,api):api!=null&&api.length()>0&&!api.has("chat-completions"))continue;
   String id=row.optString("id","").trim();
   if(id.length()>0&&id.length()<=160&&!id.matches("(?s).*\\p{Cntrl}.*"))names.add(id);
  }
  return new ArrayList<>(names);
 }
 static List<String> fetch(String endpoint,String key)throws Exception{
  String url=modelsUrl(endpoint);if(url.isEmpty())throw new IOException();
  JSONObject json=GO.equals(endpoint)?fetchGoDirectory():Net.getJson(url,key);
  return parse(json,GO.equals(endpoint));
 }
 private static JSONObject fetchGoDirectory()throws Exception{
  // The Go inference catalog is public. Never attach the user's Key or follow redirects.
  HttpURLConnection c=(HttpURLConnection)new URL(modelsUrl(GO)).openConnection();
  try{
   c.setInstanceFollowRedirects(false);c.setConnectTimeout(5000);c.setReadTimeout(7000);
   c.setRequestProperty("Accept","application/json");
   int code=c.getResponseCode();if(code/100!=2)throw new Net.HttpError(code);
   try(InputStream in=c.getInputStream();ByteArrayOutputStream out=new ByteArrayOutputStream()){
    byte[] b=new byte[4096];int n;
    while((n=in.read(b))!=-1){if(out.size()+n>2097152)throw new IOException("Large catalog");out.write(b,0,n);}
    return new JSONObject(new String(out.toByteArray(),StandardCharsets.UTF_8));
   }
  }finally{c.disconnect();}
 }
 static final class Profile {
  final String url;
  String key="",model="";
  boolean onlineCatalog;
  final LinkedHashSet<String> choices=new LinkedHashSet<>();
  Profile(String url){
   this.url=url;
   if(GO.equals(url))choices.addAll(GoCatalogSnapshot.IDS);
   if(DS.equals(url))choices.add("deepseek-flash");
  }
  void select(String id){model=id;if(!id.isEmpty())choices.add(id);}
  void replaceOnline(List<String> ids){
   choices.clear();choices.addAll(ids);select(model);onlineCatalog=true;
  }
  void clearUnverifiedChoices(){
   if(GO.equals(url))return; // Public Go catalog does not vary with the entered Key.
   choices.clear();select(model);onlineCatalog=false;
  }
  String listTitle(){
   return !GO.equals(url)?"选择润色模型":onlineCatalog?"选择润色模型 · Go 目录":"选择润色模型 · Go 备用目录";
  }
 }
 final Map<String,Profile> all=new LinkedHashMap<>();
 Profile active;
 Profile use(String url){
  if(!all.containsKey(url))all.put(url,new Profile(url));
  return active=all.get(url);
 }
 ModelCatalog(String json,String current,String model,String key){
  for(String url:new String[]{GO,DS,QWEN,OPEN})use(url);
  try{
   JSONArray list=new JSONArray(json);
   for(int i=0;i<list.length();i++){
    JSONObject o=list.getJSONObject(i);String url=o.getString("url");
    if(!Net.valid(url))continue;
    Profile p=use(url);p.key=o.optString("key","");p.select(o.optString("model",""));
    JSONArray choices=o.optJSONArray("choices");
    if(choices!=null&&choices.length()>0&&o.optBoolean("onlineCatalog")){
     p.choices.clear();p.onlineCatalog=true;
    }
    if(choices!=null)for(int j=0;j<choices.length();j++)p.choices.add(choices.getString(j));
    p.select(p.model);
   }
  }catch(JSONException ignored){}
  if(Net.valid(current)){Profile p=use(current);p.key=key;p.select(model);}
  else use(GO);
 }
 String save(){
  JSONArray array=new JSONArray();
  try{
   for(Profile p:all.values())array.put(new JSONObject().put("url",p.url).put("key",p.key)
    .put("model",p.model).put("onlineCatalog",p.onlineCatalog).put("choices",new JSONArray(p.choices)));
  }catch(JSONException ex){throw new IllegalStateException(ex);}
  return array.toString();
 }
}
