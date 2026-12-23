package app.douvoice.ime;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.json.*;
public final class EchoPolishSmoke {
 static void check(boolean v,String m){if(!v)throw new AssertionError(m);}
 static String user(JSONObject body){return body.getJSONArray("messages").getJSONObject(1).getString("content");}
 static String system(JSONObject body){return body.getJSONArray("messages").getJSONObject(0).getString("content");}
 static String transcript(JSONObject body){String u=user(body);return u.substring(u.indexOf("<transcript>\n")+13,u.lastIndexOf("\n</transcript>"));}
 public static void main(String[] a)throws Exception{
  // TranscriptChunker (Echo v1.5.0): threshold 1800, target 850, tail context 130.
  check(TranscriptChunker.split("  ",1800,850).isEmpty(),"empty");
  check(TranscriptChunker.split("短句。",1800,850).size()==1,"short");
  String longText="先准备报告，再回到具体测试步骤。".repeat(160);
  List<TranscriptChunk> chunks=TranscriptChunker.split(longText,1800,850);
  StringBuilder joined=new StringBuilder();for(TranscriptChunk c:chunks)joined.append(c.getText());
  check(chunks.size()==3&&joined.toString().equals(longText),"balanced sentence chunks "+chunks.size());
  check(chunks.get(0).getPrecedingContext()==null&&chunks.get(1).getPrecedingContext().length()<=130,"tail context");
  check(chunks.get(1).getLeadingSeam()==ChunkSeamKind.SENTENCE&&chunks.get(0).getTrailingSeam()==ChunkSeamKind.SENTENCE,"sentence seams");
  check(TranscriptChunker.split("看看。".repeat(300),1800,850).size()==1,"below threshold");
  List<TranscriptChunk> hard=TranscriptChunker.split("汉".repeat(2200),1800,850);
  check(hard.size()>1&&hard.get(0).getTrailingSeam()==ChunkSeamKind.HARD_SLICE&&hard.get(1).getLeadingSeam().isMidSentence(),"hard slice");
  String fragment="这一大段并没有句号，后半句要继续保留。".repeat(160)+"保留尾巴";
  List<TranscriptChunk> pieces=TranscriptChunker.split(fragment,1800,850);
  check(pieces.size()>1&&pieces.get(pieces.size()-1).getText().length()>=120,"orphan tail merged");
  // A continuation-led unit stays with its bucket within the 1.32 soft slack.
  String risky=("第一件事是先把服务器上的旧日志全部清理一遍。").repeat(40)+"所以我们明天再看。"+("另外的事项稍后再讨论清楚。").repeat(70);
  for(TranscriptChunk c:TranscriptChunker.split(risky,1800,850))check(!c.getText().startsWith("所以我们明天再看"),"continuation kept");
  // Seam joining.
  check(ChunkSeamKind.SENTENCE.separator("1. 第一项","2. 第二项",OutputMode.POLISH).equals("\n"),"list seam");
  check(ChunkSeamKind.SENTENCE.separator("正文","2. 第二项",OutputMode.POLISH).equals("\n\n"),"paragraph seam");
  check(ChunkSeamKind.HARD_SLICE.separator("接口 API,","OpenCode Go",OutputMode.POLISH).equals(" "),"ascii seam");
  check(ChunkSeamKind.CONTINUATION.separator("先备","份再更新",OutputMode.POLISH).isEmpty(),"han seam");
  check(ChunkSeamKind.CONTINUATION.separator("we need it,","then go",OutputMode.TRANSLATE_TO_ENGLISH).equals(" "),"english seam");

  // PromptBuilder.
  Vocab vocab=Vocab.parse("# comment\nCodex\n锻炼 -> 断链\ncodex\n");
  check(vocab.getTerms().equals(List.of("Codex","断链"))&&vocab.getMappings().size()==1,"vocab parse");
  String sys=PromptBuilder.systemPrompt(vocab,OutputMode.POLISH);
  check(sys.startsWith("你是一个克制、精准的中文与中英混说语音口述整理助手。")&&sys.contains("7. 直接输出整理后的纯文本结果"),"polish rules");
  check(sys.endsWith("个人词表与术语参考：\n常用专词与正确拼写：Codex、断链\n常见语音误听对照（遇到左侧误听词时优先修正为右侧）：\n- 锻炼 -> 断链"),"vocab section");
  check(PromptBuilder.systemPrompt(new Vocab(List.of(),List.of()),OutputMode.POLISH).endsWith("行内反引号。"),"no vocab");
  check(PromptBuilder.systemPrompt(vocab,OutputMode.TRANSLATE_TO_ENGLISH).contains("Personal glossary and terminology reference"),"translate");
  String u=PromptBuilder.userPrompt("今天开会",  "微信",null,"刚才的稿子",null,null,OutputMode.POLISH);
  check(u.equals("当前输入场景（前台应用）：微信\n同一窗口会话刚刚的口述记录（仅供短句同音错字纠偏与专词延续参考，绝对不要重复输出 <recent_history> 中的任何文字）：\n<recent_history>\n刚才的稿子\n</recent_history>\n请整理以下 <transcript> 标签内的语音口述原文，只输出整理后的文本：\n<transcript>\n今天开会\n</transcript>"),"user prompt "+u);
  String seam=PromptBuilder.userPrompt("汉".repeat(150),null,"上文",  "历史",ChunkSeamKind.HARD_SLICE,null,OutputMode.POLISH);
  check(seam.contains("<context>\n上文\n</context>")&&!seam.contains("recent_history")&&seam.contains("本段开头是半句")&&seam.contains("本段口述较长"),"seam prompt");
  check(PromptBuilder.appName("Safari - Echo")!=null&&PromptBuilder.appName("Safari - Echo").equals("Safari"),"app name");
  check(PromptBuilder.appName("a<b>")==null&&PromptBuilder.appName("bad\nname")==null&&PromptBuilder.appName("   ")==null,"app guard");

  // Request body: stream, temperature only without reasoning.
  JSONObject body=EchoPolisher.buildRequestBody(new EchoPolisher.Settings("m"),"你好世界",null);
  check(body.getBoolean("stream")&&body.getDouble("temperature")==0.1&&body.getString("model").equals("m"),"body");
  check(!EchoPolisher.buildRequestBody(new EchoPolisher.Settings("m",vocab,null,"high"),"你好世界",null).has("temperature"),"reasoning");

  // SSE parsing.
  String sse="data: {\"choices\":[{\"delta\":{\"role\":\"assistant\"}}]}\r\n\ndata: {\"choices\":[{\"delta\":{\"content\":\"你好\"},\"finish_reason\":\"\"}]}\n"
   +"data: {\"choices\":[{\"delta\":{\"content\":\"，世界\"},\"finish_reason\":null}]}\n: keep-alive\ndata: {\"choices\":[{\"delta\":{},\"finish_reason\":\"stop\"}]}\ndata: [DONE]\ndata: {\"choices\":[{\"delta\":{\"content\":\"X\"}}]}\n";
  check(Net.readSse(new ByteArrayInputStream(sse.getBytes(StandardCharsets.UTF_8)),null).equals("你好，世界"),"sse");
  try{Net.readSse(new ByteArrayInputStream("data: {\"choices\":[{\"delta\":{\"content\":\"a\"},\"finish_reason\":\"length\"}]}\n".getBytes(StandardCharsets.UTF_8)),null);check(false,"length");}catch(Net.IncompletePolish ok){}
  try{SSEChunkParser.parse("data: {\"error\":{\"message\":\"quota\"}}");check(false,"error");}catch(EchoPolishError.ServiceError ok){}
  check(SSEChunkParser.wholeContent("{\"choices\":[{\"message\":{\"content\":\"整段\"},\"finish_reason\":\"stop\"}]}").equals("整段"),"whole");

  // Context leak detection.
  String ctx="我们上周已经把服务器迁移到新的机房并且完成了所有数据库的备份工作";
  TranscriptChunk c1=new TranscriptChunk(1,"今天继续检查日志。",ctx,ChunkSeamKind.SENTENCE,null);
  ContextLeakDetector d=new ContextLeakDetector(c1,null);
  check(d.detectsLeak(ctx+"。今天继续检查日志。"),"leak");
  check(!d.detectsLeak("今天继续检查日志。"),"no leak");
  check(!new ContextLeakDetector(new TranscriptChunk(0,ctx+"，今天再看",null,null,null),ctx).detectsLeak(ctx+"，今天再看。"),"supported by source");

  // Polisher: short skip, single chunk with recent history, leak retry without context, concurrent chunks and seams.
  EchoPolisher.Settings st=new EchoPolisher.Settings("m",vocab,null,"default");
  check(EchoPolisher.polish("好的",null,null,st,new PolishCall(null),(b,c)->{throw new AssertionError();}).skipped,"min chars");
  AtomicInteger calls=new AtomicInteger();
  EchoPolisher.Result r=EchoPolisher.polish("今天再看看文档",  "微信",ctx,st,new PolishCall(null),(b,c)->{
   int n=calls.getAndIncrement();
   if(n==0){check(user(b).contains("<recent_history>")&&!user(b).contains("当前输入场景"),"first has history, not app name");return "<transcript>"+ctx+"，今天再看看文档。</transcript>";}
   check(!user(b).contains("recent_history")&&!user(b).contains("微信"),"retry strips context");return " 今天再看看文档。 ";
  });
  check(r.text.equals("今天再看看文档。")&&calls.get()==2&&!r.skipped,"leak retry");
  try{EchoPolisher.polish("今天再看看文档",null,ctx,st,new PolishCall(null),(b,c)->ctx+"，今天再看看文档。");check(false,"double leak");}catch(EchoPolishError.ContextLeak ok){}
  try{EchoPolisher.polish("今天再看看文档",null,null,st,new PolishCall(null),(b,c)->"  ");check(false,"empty");}catch(EchoPolishError.EmptyResponse ok){}
  Set<String> threads=Collections.synchronizedSet(new HashSet<>());
  EchoPolisher.Result many=EchoPolisher.polish(longText,null,"不应发送",st,new PolishCall(null),(b,c)->{
   threads.add(Thread.currentThread().getName());
   check(!user(b).contains("recent_history"),"no history for chunks");
   return transcript(b);
  });
  check(many.chunkCount==3&&many.text.equals(String.join("\n\n",chunks.get(0).getText(),chunks.get(1).getText(),chunks.get(2).getText())),"chunks joined");

  // DouVoice outcome mapping (Echo fallbackToRawOnPolishError = true).
  PolishResult ok=EchoPolish.run("嗯今天再看看文档",true,true,null,null,st,new PolishCall(null),(b,c)->"今天再看看文档。");
  check(ok.why==VoiceJournal.Reason.POLISH_APPLIED&&ok.text.equals("今天再看看文档。"),"applied");
  PolishResult same=EchoPolish.run("今天再看看文档。",true,true,null,null,st,new PolishCall(null),(b,c)->"今天再看看文档。");
  check(same.why==VoiceJournal.Reason.POLISH_UNCHANGED,"unchanged");
  PolishResult cut=EchoPolish.run("今天再看看文档",true,true,null,null,st,new PolishCall(null),(b,c)->{throw new Net.IncompletePolish();});
  check(cut.why==VoiceJournal.Reason.POLISH_INCOMPLETE&&!cut.fill&&cut.recovery.equals("今天再看看文档")&&!PolishDelivery.autoFill(true,cut.why),"no automatic raw fallback");
  check(EchoPolish.run("今天再看看文档",true,false,null,null,st,new PolishCall(null),(b,c)->{throw new AssertionError();}).why==VoiceJournal.Reason.POLISH_SETTINGS,"settings");
  String longRaw="汉".repeat(121);
  EchoPolish.run(longRaw,true,true,null,"历史",st,new PolishCall(null),(b,c)->{check(!user(b).contains("历史"),"history only <=120");return "好";});

  // Recent history: same key, two newest, 180 s, flattened.
  EchoRecent mem=new EchoRecent();
  mem.remember("k",1,"第一条\n稿子");mem.remember("k",2,"第二条");mem.remember("k",3,"第三条");
  check("第二条\n第三条".equals(mem.read("k",4)),"recent two");
  check(mem.read("other",5)==null&&mem.read("k",6)==null,"scoped");
  mem.remember("k",10,"旧稿");check(mem.read("k",180_011)==null,"ttl");
  System.out.println("PASS Echo 1.5.0 chunker, seams, prompts, vocab, request body, SSE, context leak retry, concurrent chunks, no automatic raw fallback, recent history");
 }
}
