package app.douvoice.ime;
import java.util.List;
public final class TermCorrectionsSmoke {
 static void eq(String a,String b){if(!a.equals(b))throw new AssertionError(a+" != "+b);}
 static void yes(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args){
  var scoped=new TermCorrections.Entry("扣德克斯","Codex","代码，测试");
  var plain=new TermCorrections.Entry("欧盆扣德","OpenCode","");
  var mixed=new TermCorrections.Entry("cahtgpt","ChatGPT","");
  var list=List.of(scoped,plain,mixed);
  eq(TermCorrections.apply("用扣德克斯跑一下测试，先别发。",list),"用Codex跑一下测试，先别发。");
  eq(TermCorrections.apply("扣德克斯。然后测试。",list),"扣德克斯。然后测试。");
  eq(TermCorrections.apply("我说的是扣德克斯",list),"我说的是扣德克斯");
  eq(TermCorrections.apply("欧盆扣德",list),"OpenCode");
  eq(TermCorrections.apply("CAHTGPT 和 xcahtgpt_x",list),"ChatGPT 和 xcahtgpt_x");
  eq(TermCorrections.apply("https://example.com/cahtgpt cahtgpt",list),"https://example.com/cahtgpt ChatGPT");
  eq(TermCorrections.apply("把欧盆扣德改成 OpenCode",list),"把欧盆扣德改成 OpenCode");
  eq(TermCorrections.apply("“欧盆扣德”",list),"“欧盆扣德”");
  eq(TermCorrections.apply("先不发，代码用扣德克斯 0.1.18。",list),"先不发，代码用Codex 0.1.18。");
  eq(TermCorrections.apply("小智｜开发板",List.of(new TermCorrections.Entry("小智","小智 AI","开发板"))),"小智 AI｜开发板");
  eq(TermCorrections.apply("小智是人名",List.of(new TermCorrections.Entry("小智","小智 AI","开发板"))),"小智是人名");
  yes(!new TermCorrections.Entry("不要更新","更新","").valid());
  yes(!new TermCorrections.Entry("Qwen 3.8","Qwen 3.9","").valid());
  yes(!new TermCorrections.Entry("错词","正词","错词").valid());
  yes(TermCorrections.duplicate(list,new TermCorrections.Entry("CAHTGPT","ChatGPT",""),-1));
  yes(!TermCorrections.duplicate(list,mixed,2));
  yes(TermCorrections.read(TermCorrections.encode(list)).size()==3);
  yes(TermCorrections.read("bad JSON").isEmpty());
  EchoPolisher.Settings st=new EchoPolisher.Settings("demo");
  eq(EchoPolish.run(TermCorrections.apply("欧盆扣德",list),false,false,null,null,st,new PolishCall(null),(b,c)->{throw new AssertionError();}).text,"OpenCode");
  eq(EchoPolish.run(TermCorrections.apply("欧盆扣德",list),true,true,null,null,st,new PolishCall(null),(b,c)->{throw new java.io.IOException();}).recovery,"OpenCode");
  System.out.println("PASS 20 term corrections, scoped keywords, local fallback, literal and numeric guards");
 }
}
