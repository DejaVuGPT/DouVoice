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
 static List<String> parse(JSONObject obj)throws JSONException{
  JSONArray data=obj.getJSONArray("data");Set<String> names=new LinkedHashSet<>();
  for(int i=0;i<data.length()&&names.size()<500;i++){
   JSONObject row=data.optJSONObject(i);if(row==null)continue;
   JSONObject api=row.optJSONObject("api");
   if(api!=null&&api.length()>0&&!api.has("chat-completions"))continue;
   String id=row.optString("id","").trim();
   if(id.length()>0&&id.length()<=160&&!id.matches("(?s).*\\p{Cntrl}.*"))names.add(id);
  }
  return new ArrayList<>(names);
 }
 static List<String> fetch(String endpoint,String key)throws Exception{
  String url=modelsUrl(endpoint);if(url.isEmpty())throw new IOException();
  HttpURLConnection c=(HttpURLConnection)new URL(url).openConnection();
  try{
   c.setInstanceFollowRedirects(false);c.setConnectTimeout(5000);c.setReadTimeout(7000);
   c.setUseCaches(false);c.setRequestProperty("Accept","application/json");
   if(!key.isEmpty()&&!GO.equals(endpoint))c.setRequestProperty("Authorization","Bearer "+key);
   int code=c.getResponseCode();if(code/100!=2)throw new Net.HttpError(code);
   try(InputStream in=c.getInputStream();ByteArrayOutputStream buf=new ByteArrayOutputStream()){
    byte[] b=new byte[8192];int n;
    while((n=in.read(b))!=-1){
     if(buf.size()+n>2097152)throw new IOException();
     buf.write(b,0,n);
    }
    JSONObject json=new JSONObject(new String(buf.toByteArray(),StandardCharsets.UTF_8));
    List<String> ids=parse(json);
    // Go also accepts this model on its chat route despite listing Messages as preferred.
    if(GO.equals(endpoint)&&!ids.contains(Net.GO_QWEN)){
     JSONArray rows=json.getJSONArray("data");
     for(int i=0;i<rows.length();i++){
      JSONObject row=rows.optJSONObject(i);
      if(row!=null&&Net.GO_QWEN.equals(row.optString("id"))){ids.add(0,Net.GO_QWEN);break;}
     }
    }
    return ids;
   }
  }finally{c.disconnect();}
 }
 static final class Profile {
  final String url;
  String key="",model="";
  final LinkedHashSet<String> choices=new LinkedHashSet<>();
  Profile(String url){
   this.url=url;
   if(GO.equals(url)){choices.add(Net.GO_QWEN);choices.add(Net.GO_DEEPSEEK);}
   if(DS.equals(url))choices.add("deepseek-flash");
  }
  void select(String id){model=id;if(!id.isEmpty())choices.add(id);}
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
    if(choices!=null)for(int j=0;j<choices.length();j++)p.choices.add(choices.getString(j));
   }
  }catch(JSONException ignored){}
  if(Net.valid(current)){Profile p=use(current);p.key=key;p.select(model);}
  else use(GO);
 }
 String save(){
  JSONArray array=new JSONArray();
  try{
   for(Profile p:all.values())array.put(new JSONObject().put("url",p.url).put("key",p.key)
    .put("model",p.model).put("choices",new JSONArray(p.choices)));
  }catch(JSONException ex){throw new IllegalStateException(ex);}
  return array.toString();
 }
}
