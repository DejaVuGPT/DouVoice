package app.douvoice.ime;
import java.util.Locale;
import java.util.regex.Pattern;

/** Retain counts for known product names only, never arbitrary dictated phrases. */
final class FamiliarTerms {
 private static final String[] TERMS={"Codex","ChatGPT","DeepSeek","Wispr Flow","WordPress","VPS","OpenCode Go","豆豆语音","悬浮球","Gboard","Echo","API","Android"};
 private static final int[] hits=new int[TERMS.length];
 private static final Pattern[] matchers=new Pattern[TERMS.length];
 static{
  for(int i=0;i<TERMS.length;i++)matchers[i]=Pattern.compile("(?<![a-zA-Z0-9])"+Pattern.quote(TERMS[i])+"(?![a-zA-Z0-9])",Pattern.CASE_INSENSITIVE);
 }
 static synchronized void learn(String text){
  for(int i=0;i<hits.length;i++)if(hits[i]<2&&matchers[i].matcher(text).find())hits[i]++;
 }
 static synchronized String suggest(String text,String manual){
  StringBuilder words=new StringBuilder(manual);
  String lower=text.toLowerCase(Locale.ROOT).replace(" ","");
  for(int i=0;i<hits.length;i++){
   String name=TERMS[i];
   if(hits[i]>=2&&lower.contains(name.toLowerCase(Locale.ROOT).replace(" ",""))&&!manual.contains(name)){
    if(words.length()>0)words.append('\n');words.append(name);
   }
  }
  return words.toString();
 }
}
