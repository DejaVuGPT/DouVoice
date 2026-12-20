package app.douvoice.ime;
final class Levels {
 static float pcm(byte[] data,int offset,int length){
  double sum=0;
  for(int i=offset;i+1<offset+length;i+=2){
   int sample=(data[i]&255)|(data[i+1]<<8);
   sum+=(double)sample*sample;
  }
  double rms=Math.sqrt(sum/Math.max(1,length/2));
  return (float)Math.min(1,Math.log1p(rms/100)/4.6);
 }
}
