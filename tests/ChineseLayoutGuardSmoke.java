package app.douvoice.ime;
import java.util.List;
class ChineseLayoutGuardSmoke {
 static void check(boolean v){ if(!v)throw new AssertionError(); }
 public static void main(String[] args) {
  String raw="嗯，就是说我我先看下录音按钮，那个录音按钮先看一下。还有设置页的说明也整理一下。";
  String draft="1. 先检查录音按钮。\n2. 整理设置页的说明。";
  check(!DraftGuard.preserves(raw,draft));
  check(EchoChinese.preservesPresentation(raw,draft));
  check(EchoChinese.preservesPresentation(raw,"1、先检查录音按钮。\n2、整理设置页的说明。"));
  check(!EchoChinese.preservesPresentation(raw,"1. 先检查录音按钮。\n3. 整理设置页的说明。"));
  check(!EchoChinese.preservesPresentation(raw,"1. 先检查录音按钮。\n2. 整理设置页的说明。\n2. 其他。"));
  String protect="先打印3份。先别发送。";
  check(EchoChinese.preservesPresentation(protect,"1. 先打印3份。\n2. 先别发送。"));
  check(!EchoChinese.preservesPresentation(protect,"1. 先打印5份。\n2. 先别发送。"));
  check(!EchoChinese.preservesPresentation(protect,"1. 先打印3份。\n2. 先发送。"));
  check(!EchoChinese.preservesPresentation(protect,"1. 先打印3份。\n2. 先别发送到微信。"));
  check(!EchoChinese.preservesPresentation("1. 先打印3份。\n2. 先别发送。","1. 先打印3份。\n3. 先别发送。"));
  check(!EchoChinese.preservesPresentation("先打印3份。先别发送。","1. 先别发送。\n2. 不允许事先打印。"));
  check(EchoChinese.INSTANCE.run(raw,true,true,List.of(),new PolishCall(null),(p,h,c)->draft).text.equals(draft));
  check(EchoChinese.INSTANCE.run(raw,true,true,List.of(),new PolishCall(null),(p,h,c)->raw).why==VoiceJournal.Reason.POLISH_UNCHANGED_ROUGH);
  System.out.println("PASS Chinese layout: reproduced old fallback, accepts sequential display numbers, protects values, destinations, negatives and existing lists");
 }
}
