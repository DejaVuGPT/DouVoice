package app.douvoice.ime;

public final class RepetitionAndOrderSmoke {
 static void agree(String original, String proposal) {
  if (!DraftGuard.preserves(original, proposal)) throw new AssertionError("Should accept: " + proposal);
 }
 static void refuse(String original, String proposal) {
  if (DraftGuard.preserves(original, proposal)) throw new AssertionError("Should reject: " + original + " → " + proposal);
 }
 public static void main(String[] args) {
  String raw = "先打三份，打三份，黑白双面。封面另外用彩色";
  agree(raw, "先用黑白双面打三份。封面另外用彩色");
  String digits = DraftGuard.restore(raw, "先用黑白双面打3份。封面另外用彩色");
  if (!digits.contains("三份")) throw new AssertionError("Should restore the speaker's original number form");
  agree("打印3份，打印3份，彩色单面。", "彩色单面打印3份。");
  refuse(raw, "打四份。封面另外用彩色");
  refuse("先打三份，再打三份。", "打三份。");
  refuse("打三份，另打三份。", "打三份。");
  refuse("正文打三份，封面打三份。", "打三份。");
  refuse("打三份，打三份给另一位同学。", "打三份。");
  refuse("打三份，打三份，第二批给小张。", "打三份，第二批给小张。");
  refuse("打三份，打三份，每种颜色各一份。", "打三份，每种颜色各一份。");
  refuse("打印三份，打印两份。", "打印三份。");
  refuse("说好的原话是“打三份，打三份。”", "说好的原话是“打三份。”");
  refuse("先打三份，再印三份。另留10份。", "先打三份。另留10份。");
  refuse("先备份，再刷入。", "先刷入，再备份。");
  refuse("先备份，再刷入。", "刷入完再备份。");
  refuse("备份完成再刷入。", "请先刷入，然后备份。");
  refuse("步骤：先备份，再刷入。", "步骤：先刷入，然后再备份。");
  agree("先备份，再刷入。", "备份完再刷入。");
  agree("先备份，再刷入。", "备份好，再刷入。");
  agree("先备份，再刷入。", "刷入前先备份。");
  agree("先备份，再刷入。不要删除。", "备份完再刷入，不要删除。");
  refuse("先备份，再刷入。不要删除。", "备份完再刷入，然后删除。");
  System.out.println("PASS exact adjacent print repetitions; distinct amounts and objects; explicit reversed action order; equivalent completion phrasing");
 }
}
