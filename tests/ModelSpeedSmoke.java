package app.douvoice.ime;

import java.io.*;

public final class ModelSpeedSmoke {
 interface Action {void run() throws Exception;}
 static void check(boolean pass){if(!pass)throw new AssertionError();}
 static void rejects(Class<? extends Exception> type,Action run) throws Exception{
  try{run.run();throw new AssertionError("Expected "+type.getSimpleName());}
  catch(Exception ex){if(!type.isInstance(ex))throw ex;}
 }
 public static void main(String[] args)throws Exception{
  check(ModelSpeed.validAsr(Echo.URL,"synthetic-test-key",Echo.MODEL));
  check(ModelSpeed.validAsr("https://example.invalid/v1/audio/transcriptions","test-key","whisper-1"));
  check(!ModelSpeed.validAsr(Echo.URL,"synthetic-test-key","&model=new"));
  check(!ModelSpeed.validAsr("http://example.invalid","test-key","whisper-1"));
  check(!ModelSpeed.validAsr("https://example.invalid","","whisper-1"));
  check(!ModelSpeed.validPolish("https://example.invalid","token with space","flash"));
  check(!ModelSpeed.validPolish("https://example.invalid","token","bad\nmodel"));
  check(ModelSpeed.validPolish("https://example.invalid/v1/chat/completions","test-key","flash"));
  byte[] pcm=new byte[3200];
  check(ModelSpeed.readSample(new ByteArrayInputStream(pcm)).length==pcm.length);
  rejects(IOException.class,()->ModelSpeed.readSample(new ByteArrayInputStream(new byte[3201])));
  rejects(IOException.class,()->ModelSpeed.readSample(new ByteArrayInputStream(new byte[160002])));
  rejects(IOException.class,()->ModelSpeed.readSample(new ByteArrayInputStream(new byte[3198])));
  check(ModelSpeed.run(()->{Thread.sleep(12);return "测试结果";})>=10);
  rejects(ModelSpeed.Empty.class,()->ModelSpeed.run(()->" "));
  check(ModelSpeed.failure(new Net.HttpError(401),false).contains("HTTP 401"));
  check(!ModelSpeed.failure(new IOException("pretend-user-key"),true).contains("pretend-user-key"));
  System.out.println("PASS model speed configuration, fixed audio bounds, elapsed milliseconds, nonempty response, and sanitized errors");
 }
}
