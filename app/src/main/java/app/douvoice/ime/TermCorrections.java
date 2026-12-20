package app.douvoice.ime;
import java.util.*;
import java.util.regex.*;
import org.json.*;

final class TermCorrections {
 static final String PREF="termCorrections019";
 static final int LIMIT=100;
 static final String STOPS="。！？!?；;\n\r";
 static final Pattern META=Pattern.compile("误识别|听成|识别成|应该写|错别字|写成|改成|“[^”]*”|「[^」]*」|《[^》]*》");
 static final Pattern LITERAL=Pattern.compile("(?i)(?:\\b(?:https?://|www\\.)|[A-Z]:\\\\|(?:^|\\s)[~/]|\\S+@)\\S+|\\x60[^\\x60]*\\x60");
 static final Pattern NEG=Pattern.compile("不要|先别|不许|不能|不得|禁止|勿|暂不|先不|别发|不发");
 static Pattern mention(String s){return Pattern.compile("(?<![A-Za-z0-9_])"+Pattern.quote(s)+"(?![A-Za-z0-9_])",Pattern.CASE_INSENSITIVE|Pattern.UNICODE_CASE);}
 static class Entry {
  final String wrong,right,context;
  final Pattern pattern;
  final List<Pattern> cues=new ArrayList<>();
  Entry(String wrong,String right,String context){
   this.wrong=wrong.trim();this.right=right.trim();this.context=context.trim();pattern=mention(this.wrong);
   for(String cue:this.context.split("[,，、]")){
    String s=cue.trim();
    if(!s.isEmpty()&&!s.equalsIgnoreCase(this.wrong)&&!s.equalsIgnoreCase(this.right))cues.add(mention(s));
   }
  }
  boolean valid(){
   return word(wrong)&&word(right)&&!wrong.equals(right)&&context.length()<=120&&!context.matches("(?s).*\\p{C}.*")&&
    (context.isEmpty()||!cues.isEmpty())&&DraftGuard.preserves(wrong,right)&&DraftGuard.preserves(right,wrong)&&
    digits(wrong).equals(digits(right))&&!NEG.matcher(wrong).find()&&!NEG.matcher(right).find();
  }
  boolean inContext(String text){
   if(context.isEmpty())return true;
   for(Pattern p:cues)if(p.matcher(text).find())return true;
   return false;
  }
 }
 static boolean word(String s){return s.length()<=60&&s.matches("(?s).*\\p{L}.*")&&!s.matches("(?s).*[\\p{C}。！？!?；;].*");}
 static String digits(String s){return s.replaceAll("[^\\p{Nd}]","");}
 static boolean duplicate(List<Entry> entries,Entry entry,int skip){
  for(int i=0;i<entries.size();i++)if(i!=skip&&entries.get(i).wrong.equalsIgnoreCase(entry.wrong))return true;
  return false;
 }
 static List<Entry> read(String stored){
  List<Entry> result=new ArrayList<>();
  try{JSONArray a=new JSONArray(stored);for(int i=0;i<a.length()&&result.size()<LIMIT;i++){
   JSONObject j=a.optJSONObject(i);if(j==null)continue;
   String wrong=j.optString("wrong"),right=j.optString("right"),context=j.optString("context");
   if(wrong.length()>60||right.length()>60||context.length()>120)continue;
   Entry e=new Entry(wrong,right,context);
   if(e.valid()&&!duplicate(result,e,-1))result.add(e);
  }}catch(JSONException ignored){}
  return result;
 }
 static String encode(List<Entry> entries){
  JSONArray a=new JSONArray();
  for(Entry e:entries)try{a.put(new JSONObject().put("wrong",e.wrong).put("right",e.right).put("context",e.context));}
  catch(JSONException impossible){throw new IllegalArgumentException(impossible);}
  return a.toString();
 }
 static String apply(String raw,List<Entry> entries){
  if(entries.isEmpty()||raw.isEmpty())return raw;
  List<int[]> literals=new ArrayList<>();
  Matcher protect=LITERAL.matcher(raw);while(protect.find())literals.add(new int[]{protect.start(),protect.end()});
  TreeMap<Integer,Replacement> edits=new TreeMap<>();
  for(Entry e:entries){
   if(!e.valid())continue;
   Matcher m=e.pattern.matcher(raw);
   while(m.find()){
    boolean skip=false;
    for(int[] literal:literals)if(literal[0]<m.end()&&m.start()<literal[1]){skip=true;break;}
    if(skip)continue;
    int a=m.start(),b=m.end();
    while(a>0&&STOPS.indexOf(raw.charAt(a-1))<0)a--;
    while(b<raw.length()&&STOPS.indexOf(raw.charAt(b))<0)b++;
    if(META.matcher(raw.substring(a,b)).find()||!e.inContext(raw.substring(a,m.start())+" "+raw.substring(m.end(),b)))continue;
    Replacement old=edits.get(m.start());
    if(old==null||old.end<m.end())edits.put(m.start(),new Replacement(m.end(),e.right));
   }
  }
  StringBuilder out=new StringBuilder(raw.length());int offset=0;
  for(Map.Entry<Integer,Replacement> item:edits.entrySet()){
   if(item.getKey()<offset)continue;
   Replacement r=item.getValue();out.append(raw,offset,item.getKey()).append(r.text);offset=r.end;
  }
  if(offset==0)return raw;
  String result=out.append(raw,offset,raw.length()).toString();
  return DraftGuard.preserves(raw,result)&&DraftGuard.preserves(result,raw)?result:raw;
 }
 static class Replacement {final int end;final String text;Replacement(int e,String t){end=e;text=t;}}
}
