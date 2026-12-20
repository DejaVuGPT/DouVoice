package app.douvoice.ime;
public class LevelsSmoke{
 public static void main(String[] args){
  byte[] b={0,0,0,1,0,-1,0,-128};
  if(Levels.pcm(b,0,2)!=0||Levels.pcm(b,2,2)<=0||Levels.pcm(b,2,2)!=Levels.pcm(b,4,2)||Levels.pcm(b,6,2)!=1)throw new AssertionError();
  System.out.println("PASS audio meter silence, offset, polarity and clipping");
 }
}
