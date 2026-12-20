package app.douvoice.ime;
final class BubbleRules {
 // Ignore floating keyboards and transient zero-sized IME surfaces.
 static int keyboardTop(int width,int height,int left,int top,int right,int bottom,int minTop){
  if(width<=0||height<=0||top<minTop||top>=height||bottom<=top||bottom<height-height/8)return height;
  int covered=Math.min(right,width)-Math.max(0,left);
  return covered>=width*3/4?top:height;
 }
 // Only extend the wait for a missing window or our own recording card.
 static boolean waitForWindow(int original,int active,boolean ownCard,int attempt){
  return original>=0&&active!=original&&(active<0||ownCard)&&attempt<30;
 }
 static final int MIN_DIAMETER=48, DEFAULT_DIAMETER=54, MAX_DIAMETER=76;
 // A separate dp preference keeps the previous small/medium/large selection on upgrade.
 static final String DIAMETER_KEY="bubbleSizeDp", LEGACY_SIZE_KEY="bubbleSize";
 static int diameter(int savedDp,int legacySize){
  if(savedDp>0)return clamp(savedDp,MIN_DIAMETER,MAX_DIAMETER);
  return legacySize==0?48:legacySize==2?66:DEFAULT_DIAMETER;
 }
 static int edge(int span,int diameter,int margin){return Math.max(margin,span-diameter-margin);}
 static int bottom(int screen,int keyboard,int diameter,int keyboardGap,int screenGap){
  return Math.min(screen-diameter-screenGap,keyboard-diameter-keyboardGap);
 }
 static float positionFraction(int x,int width,int size,int margin){
  return Math.max(0f,Math.min(1f,(float)(x-margin)/Math.max(1,width-size-2*margin)));
 }
 static int threshold(int mode,int slop){return mode==0?Math.max(1,slop*2/3):mode==2?slop*2:slop;}
 static float alpha(int level){return (100-clamp(level,0,80))/100f;}
 static int position(float fraction,int width,int size,int margin){return margin+Math.round(Math.max(0,Math.min(1,fraction))*Math.max(0,width-size-2*margin));}
 static int clamp(int y,int top,int bottom){return Math.max(top,Math.min(bottom,y));}
 static boolean show(boolean preview,boolean blocked,boolean pinned,boolean editor,boolean node){
  return !blocked&&(preview||pinned||editor||node);
 }
 static boolean target(boolean editor, boolean sameWindow,String oldPackage,String newPackage,int oldField,int newField,
                       boolean hasNode,boolean sameNode,boolean sameSession,int start,int end,int nowStart,int nowEnd,int composingStart) {
  boolean sameIdentity=hasNode?sameNode:oldField>0||sameSession;
  boolean sameSelection=start==nowStart&&end==nowEnd&&(start>=0&&end>=0||sameSession);
  boolean sameField=oldField==newField||(hasNode&&sameNode);
  return editor&&sameWindow&&oldPackage!=null&&oldPackage.equals(newPackage)&&sameField&&
    sameIdentity&&sameSelection&&composingStart<0;
 }
 static boolean customTextNode(boolean editable,boolean matchingTextEditor,int nodeType,boolean knownPlainText){
  return editable&&(knownPlainText||(nodeType==0&&matchingTextEditor));
 }
 static boolean noNewSelection(int start,int end,int nowStart,int nowEnd){
  if(start>0||end>0||nowStart>0||nowEnd>0)return false;
  return true; // Empty field: Android may report the cursor as 0 or unknown after reconnecting.
 }
 static boolean canRefocus(boolean noEditor,boolean sameWindow,boolean originalNode,boolean otherFocusedEditor,boolean originallyEmpty,boolean alreadyTried){
  return noEditor&&sameWindow&&originalNode&&!otherFocusedEditor&&originallyEmpty&&!alreadyTried;
 }
 static boolean retryAtFocusedEditor(boolean foreground,boolean textEditor,boolean commit,boolean safeSet){
  return foreground&&((textEditor&&commit)||safeSet);
 }
 // Use the normal editor callback for a long WeChat draft only when both existing write routes were safe.
 static boolean prioritizeLongWeChatIme(String pkg,String value,boolean sameEditor,boolean sameSession,boolean safeSet,boolean hasConnection){
  return "com.tencent.mm".equals(pkg)&&sameEditor&&sameSession&&safeSet&&hasConnection&&value.codePointCount(0,value.length())>=80;
 }
 static boolean directEntry(boolean eligible,boolean unchanged,boolean focused,boolean samePackage){
  return eligible&&unchanged&&focused&&samePackage;
 }
 static boolean confirmedEmptyInsert(boolean refreshed,boolean sameTarget,boolean hint,CharSequence actual,String expected){
  return refreshed&&sameTarget&&!hint&&actual!=null&&!expected.isEmpty()&&expected.contentEquals(actual);
 }
 static boolean emptyFieldFallback(boolean sameNode,boolean foreground,boolean safeType,boolean action,
                                   boolean initiallyEmpty,boolean stillEmpty,boolean composing) {
  return sameNode&&foreground&&safeType&&action&&initiallyEmpty&&stillEmpty&&!composing;
 }
}
