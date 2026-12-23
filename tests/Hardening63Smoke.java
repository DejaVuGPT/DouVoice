package app.douvoice.ime;
import java.io.*;
import java.util.*;
import java.util.concurrent.atomic.*;
import org.json.*;
public class Hardening63Smoke {
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
    CaptureGap g=new CaptureGap(0);check(!g.observe(4999,0));check(g.observe(5000,0));check(g.observe(5001,1280));
    CaptureGap quiet=new CaptureGap(0);for(int i=40;i<120000;i+=40)check(!quiet.observe(i,1280));
    AtomicInteger calls=new AtomicInteger();
    PolishResult r=EchoPolish.run("嗯今天我们要打三份",true,true,null,null,new EchoPolisher.Settings("mock"),new PolishCall(null),(b,c)->{
       if(calls.incrementAndGet()==1)throw new Net.InterruptedStream();
       return "今天我们要打3份。";
    });
    check(calls.get()==2&&r.fill&&r.text.equals("今天我们要打3份。"));
    check(!PolishRetry.retryable(new Net.HttpError(401))&&!PolishRetry.retryable(new Net.HttpError(429))&&PolishRetry.retryable(new Net.HttpError(503)));
    check(!PolishRetry.retryable(new Net.IncompletePolish()));
    AtomicInteger all=new AtomicInteger(),failedChunk=new AtomicInteger();
    StringBuilder source=new StringBuilder();for(int i=0;i<210;i++)source.append("第").append(i).append("份资料需要正常整理并核对尺寸。");String longRaw=source.toString();
    java.util.List<TranscriptChunk> chunks=TranscriptChunker.split(longRaw,1800,850);
    check(chunks.size()>1);
    String first=chunks.get(0).getText();
    EchoPolisher.Result composed=EchoPolisher.polish(longRaw,null,null,new EchoPolisher.Settings("mock"),new PolishCall(null),(body,call)->{
        all.incrementAndGet();
        String content=body.getJSONArray("messages").getJSONObject(1).getString("content");
        String raw=content.substring(content.indexOf("<transcript>\n")+13,content.lastIndexOf("\n</transcript>"));
        if(raw.equals(first)&&failedChunk.incrementAndGet()==1)throw new Net.InterruptedStream();
        return raw;
    });
    if(!(composed.chunkCount==chunks.size()&&all.get()==chunks.size()+1&&failedChunk.get()==2))throw new AssertionError("chunks="+chunks.size()+" calls="+all+" failed="+failedChunk);
    PolishCall cancel=new PolishCall(null);AtomicInteger canceledCalls=new AtomicInteger();
    PolishResult canceled=EchoPolish.run("今天我们测试主动取消",true,true,null,null,new EchoPolisher.Settings("mock"),cancel,(body,call)->{
        canceledCalls.incrementAndGet();cancel.cancel();throw new Net.InterruptedStream();
    });
    check(!canceled.fill&&canceledCalls.get()==1);
    File folder=java.nio.file.Files.createTempDirectory("dv63-wav").toFile();
    try(AudioSession s=new AudioSession("https://example.invalid","fake","m","",null,null,folder)){
       byte[] pcm=new byte[3200];new Random(3).nextBytes(pcm);s.append(pcm,pcm.length);
       check(s.saveInterrupted(folder));File[] saved=folder.listFiles((d,n)->n.endsWith("-interrupted.wav"));
       check(saved.length==1&&Arrays.equals(Net.wav(pcm),java.nio.file.Files.readAllBytes(saved[0].toPath())));
       check(LocalRecordLibrary.savedName(saved[0].getName()));saved[0].delete();
    }
    folder.delete();
    System.out.println("PASS capture gap, normal silence, exact WAV, transient polish replay, permanent errors");
 }
}
