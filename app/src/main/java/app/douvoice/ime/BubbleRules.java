package app.douvoice.ime;
final class BubbleRules {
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
 static boolean emptyFieldFallback(boolean sameNode,boolean foreground,boolean safeType,boolean action,
                                   boolean initiallyEmpty,boolean stillEmpty,boolean composing) {
  return sameNode&&foreground&&safeType&&action&&initiallyEmpty&&stillEmpty&&!composing;
 }
}
