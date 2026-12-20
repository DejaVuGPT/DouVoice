package app.douvoice.ime;
public final class InsertSmoke {
 public static void main(String[] args){
  if(!BubbleRules.waitForWindow(4,-1,false,16)||!BubbleRules.waitForWindow(4,8,true,29)||
    BubbleRules.waitForWindow(4,4,false,16)||BubbleRules.waitForWindow(4,8,false,16)||
    BubbleRules.waitForWindow(4,-1,false,30)||BubbleRules.waitForWindow(-1,-1,false,0))throw new AssertionError();
  int[][] screens={{720,1600},{1080,2400},{1440,3200},{2400,1080},{2208,1840},{1080,1080}};
  for(int[] screen:screens){
   int w=screen[0],h=screen[1],top=h*2/3;
   if(BubbleRules.keyboardTop(w,h,0,top,w,h,110)!=top||
      BubbleRules.keyboardTop(w,h,0,0,w,h,110)!=h||
      BubbleRules.keyboardTop(w,h,w/4,top,3*w/4,h,110)!=h||
      BubbleRules.keyboardTop(w,h,0,h/3,w,h/2,110)!=h||
      BubbleRules.keyboardTop(w,h,0,top,w,top,110)!=h)throw new AssertionError();
  }
  for(int mask=0;mask<16;mask++){
   if(BubbleRules.directEntry((mask&1)!=0,(mask&2)!=0,(mask&4)!=0,(mask&8)!=0)!=(mask==15))throw new AssertionError();
  }
  if(!BubbleRules.confirmedEmptyInsert(true,true,false,new StringBuilder("你好"),"你好")||
    BubbleRules.confirmedEmptyInsert(false,true,false,"你好","你好")||
    BubbleRules.confirmedEmptyInsert(true,false,false,"你好","你好")||
    BubbleRules.confirmedEmptyInsert(true,true,true,"你好","你好")||
    BubbleRules.confirmedEmptyInsert(true,true,false,"","你好")||
    BubbleRules.confirmedEmptyInsert(true,true,false,"已有草稿","你好"))throw new AssertionError();
  System.out.println("PASS original field guards and insertion readback");
 }
}
