package app.douvoice.ime;
import org.json.*;
public class ReleaseUpdatesSmoke {
 static JSONObject release(String tag,boolean draft,String file) {
  return new JSONObject().put("tag_name",tag).put("draft",draft).put("prerelease",true)
   .put("assets",new JSONArray().put(new JSONObject().put("name",file).put("state","uploaded")));
 }
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args){
  JSONArray all=new JSONArray().put(release("v0.1.54",false,"DouVoice-0.1.54.apk"))
   .put(release("v0.1.60",false,"DouVoice-0.1.60-source.zip"))
   .put(release("v0.1.58",false,"DouVoice-0.1.58-Plus.apk"))
   .put(release("v0.1.62",true,"DouVoice-0.1.62.apk"))
   .put(release("vx.x.x",false,"DouVoice-x.x.x.apk"))
   .put(release("v0.1.100",false,"DouVoice-0.1.100-Kotlin-Standard-community.apk"));
  check("0.1.100".equals(ReleaseUpdates.available("0.1.53",false,all.toString())));
  check("0.1.58".equals(ReleaseUpdates.available("0.1.53",true,all.toString())));
  check(ReleaseUpdates.available("0.1.100",false,all.toString())==null);
  check(ReleaseUpdates.available("0.1.58",true,all.toString())==null);
  check(ReleaseUpdates.available("0.1.53",true,"[]")==null);
  JSONObject notReady=release("v0.2.0",false,"DouVoice-0.2.0.apk");
  notReady.getJSONArray("assets").getJSONObject(0).put("state","new");
  check(ReleaseUpdates.available("0.1.53",false,new JSONArray().put(notReady).toString())==null);
  System.out.println("PASS public release matching: draft, prerelease, standard/Plus, numeric versions, missing assets and pending uploads");
 }
}
