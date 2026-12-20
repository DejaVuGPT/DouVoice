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
  JSONArray goRows=new JSONArray()
   .put(new JSONObject().put("id","qwen-native").put("api",new JSONObject().put("messages",new JSONObject())))
   .put(new JSONObject().put("id","gpt-native").put("api",new JSONObject().put("responses",new JSONObject())))
   .put(new JSONObject().put("id","gemini-text").put("api",new JSONObject().put("generate-content",new JSONObject())))
   .put(new JSONObject().put("id","embedding").put("api",new JSONObject().put("embeddings",new JSONObject())))
   .put(new JSONObject().put("id","image-only").put("api",new JSONObject().put("generate-content",new JSONObject()))
    .put("modalities",new JSONObject().put("input",new JSONArray().put("text")).put("output",new JSONArray().put("image/png"))));
  JSONObject goList=new JSONObject().put("data",goRows);
  check(ModelCatalog.parse(goList,true).equals(java.util.Arrays.asList("qwen-native","gpt-native","gemini-text")));
  check(ModelCatalog.parse(goList,false).isEmpty());
  ModelCatalog defaults=new ModelCatalog("[]",ModelCatalog.GO,Net.GO_QWEN,"fake-key");
  check(defaults.active.choices.size()>10&&defaults.active.choices.contains("glm-5.3-flash"));
  check(!defaults.active.choices.contains("qwen3-embedding-8b")&&!defaults.active.onlineCatalog);
  defaults.active.clearUnverifiedChoices();
  check(defaults.active.choices.contains("kimi-k3")&&defaults.active.model.equals(Net.GO_QWEN));
  defaults.active.replaceOnline(java.util.Arrays.asList("glm-5.3-flash","kimi-k3"));
  ModelCatalog reloaded=new ModelCatalog(defaults.save(),ModelCatalog.GO,defaults.active.model,"fake-key");
  check(reloaded.active.onlineCatalog&&reloaded.active.choices.size()==3&&reloaded.active.key.equals("fake-key"));
  System.out.println("PASS migration, provider switch, key isolation, saved model, custom URLs and model filtering");
 }
}
