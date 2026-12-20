package app.douvoice.ime;
import org.json.*;
import java.util.*;
class ModelCatalogSmoke {
 static void check(boolean ok){if(!ok)throw new AssertionError();}
 public static void main(String[] args)throws Exception{
  String go=ModelCatalog.GO,ds=ModelCatalog.DS;
  ModelCatalog c=new ModelCatalog("[]",go,Net.GO_QWEN,"go-test");
  check(c.active.model.equals(Net.GO_QWEN));c.active.select(Net.GO_DEEPSEEK);
  check(c.use(ds).key.isEmpty());c.active.key="ds-test";c.active.select("test-v2");
  check(c.use(go).model.equals(Net.GO_DEEPSEEK)&&c.active.key.equals("go-test"));
  String custom=ModelCatalog.endpoint("https://example.test/sub/v1/");
  check(custom.equals("https://example.test/sub/v1/chat/completions"));
  check(ModelCatalog.modelsUrl(custom).equals("https://example.test/sub/v1/models"));
  check(ModelCatalog.modelsUrl(go).equals("https://opencode.ai/inference/go/v1/models"));
  check(ModelCatalog.endpoint("http://example.test").isEmpty());
  check(ModelCatalog.endpoint("https://key@example.test").isEmpty());
  check(c.use(custom).key.isEmpty());c.active.select("my-model");c.active.key="one";
  check(c.use(ModelCatalog.endpoint("https://example.test/other")).key.isEmpty());
  c=new ModelCatalog(c.save(),custom,"my-model","one");
  check(c.active.model.equals("my-model")&&c.active.key.equals("one"));
  check(c.use(ds).key.equals("ds-test")&&c.active.model.equals("test-v2"));
  check(c.use(go).key.equals("go-test")&&c.active.model.equals(Net.GO_DEEPSEEK));
  JSONObject j=new JSONObject("{'data':[{'id':'a'},{'id':'a'},{'id':'b','api':{'chat-completions':{}}},{'id':'msg','api':{'messages':{}}},{}]}");
  check(ModelCatalog.parse(j).equals(Arrays.asList("a","b")));
  System.out.println("PASS migration, provider switch, key isolation, saved model, custom URLs and model filtering");
 }
}
