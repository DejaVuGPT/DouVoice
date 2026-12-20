package app.douvoice.ime;
import java.io.File;
import java.nio.file.Files;
public final class LocalRecordLibrarySmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  String name="20261220-151421-001.m4a";
  check(LocalRecordLibrary.savedName(name));
  check("2026-12-20  15:14:21".equals(LocalRecordLibrary.title(name)));
  for(String invalid:new String[]{"../../"+name,"recording.tmp","20261220-151421-001.mp3","notes.m4a",name+".part","",null})
   check(!LocalRecordLibrary.savedName(invalid));
  File dir=Files.createTempDirectory("local-recording-name").toFile();
  File own=new File(dir,name),link=new File(dir,"20261220-151421-002.m4a");
  try{
   check(own.createNewFile());
   check(LocalRecordLibrary.savedFile(own));
   Files.createSymbolicLink(link.toPath(),own.toPath());
   check(!LocalRecordLibrary.savedFile(link));
   System.out.println("PASS local recording name, timestamp, temporary/non-audio exclusion and symlink exclusion");
  }finally{link.delete();own.delete();dir.delete();}
 }
}
