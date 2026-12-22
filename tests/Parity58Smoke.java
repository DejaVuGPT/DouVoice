package app.douvoice.ime;
import java.nio.file.*;
import java.util.*;
import java.io.*;
import org.json.*;

public class Parity58Smoke extends EchoSmoke {
 final ByteArrayOutputStream audio=new ByteArrayOutputStream();
 public boolean send(String s) {
  JSONObject j=new JSONObject(s);
  if(j.getString("type").equals("input_audio_buffer.append")) audio.writeBytes(Base64.getDecoder().decode(j.getString("audio")));
  if(!j.getString("type").equals("session.finish")) return super.send(s);
  for(String seg:List.of(" 用 Echo "," Flow ")) callback.onMessage(this,new JSONObject().put("type","conversation.item.input_audio_transcription.completed").put("transcript",seg).toString());
  callback.onMessage(this,new JSONObject().put("type","conversation.item.input_audio_transcription.text").put("text","写").put("stash","稿").toString());
  callback.onMessage(this,new JSONObject().put("type","conversation.item.input_audio_transcription.delta").put("delta","文").toString());
  callback.onMessage(this,new JSONObject().put("type","session.finished").toString());
  return true;
 }
 public static void main(String[] args)throws Exception {
  String words="豆豆\n# 注释\n扣得斯 -> Codex\ncodex";
  Vocab v=Vocab.parse(words);
  check(v.asrCorpusText().equals("豆豆, Codex") && v.asrCorpusText(8).equals("豆豆"));
  check(Vocab.parse("好".repeat(4001)).asrCorpusText().isEmpty());
  for(int i=0;i<8;i++)check(Translate.shouldRead((i&1)>0,(i&2)>0,(i&4)>0)==(i==7));
  String english="Hello there! 🎉longword";
  var parts=Translate.speechParts(english,4);
  check(String.join("",parts).equals(english)&&parts.stream().allMatch(p->p.length()<=4&&!Character.isHighSurrogate(p.charAt(p.length()-1))));
  byte[] pcm=Files.readAllBytes(Path.of("app/src/main/res/raw/model_speed_sample.pcm"));
  Parity58Smoke socket=new Parity58Smoke();
  try(Echo e=new Echo("demo",Echo.MODEL,words,(req,l)->{socket.callback=l;return socket;})){
   e.onMessage(socket,"{\"type\":\"session.created\"}");
   String joined=e.finish(pcm,pcm.length);
   check(joined.equals("用 Echo Flow写文稿"));
   check(Arrays.equals(socket.audio.toByteArray(),Arrays.copyOf(pcm,pcm.length+10240)));
   Path ref=Path.of("../parity/reference.json");
   if(Files.exists(ref)){
    JSONObject swift=new JSONObject(Files.readString(ref));
    check(swift.getString("model").equals(Echo.MODEL));
    JSONObject session=new JSONObject(swift.getString("session")).getJSONObject("session");
    JSONObject vad=session.getJSONObject("turn_detection");
    vad.put("threshold",vad.getDouble("threshold"));
    check(Echo.update(words).getJSONObject("session").similar(session));
    check(swift.getString("joined").equals(joined));
    check(swift.getString("audio").equals(Base64.getEncoder().encodeToString(socket.audio.toByteArray())));
    check(swift.getString("system").equals(PromptBuilder.systemPrompt(v,OutputMode.POLISH)));
    check(swift.getString("user").equals(PromptBuilder.userPrompt("今天开会","微信",null,"刚才的稿子",null,null,OutputMode.POLISH)));
    System.out.println("PASS Echo v1.5 Swift comparison: model ID, session, PCM, mock transcript, Chinese system + user prompts");
   }
  }
  System.out.println("PASS vocabulary, PCM tail, transcript events, speech gating and splitting");
 }
}
