#include <jni.h>
#include <llama.h>
#include <algorithm>
#include <mutex>
#include <string>
#include <thread>
#include <vector>
#include <stdexcept>
namespace {
std::once_flag backendOnce;
struct Session { llama_model *model=nullptr; llama_context *ctx=nullptr; const llama_vocab *vocab=nullptr; std::mutex mutex;
 ~Session(){if(ctx)llama_free(ctx);if(model)llama_model_free(model);} };
void fail(JNIEnv*e,const char*m){jclass c=e->FindClass("java/lang/IllegalStateException");if(c)e->ThrowNew(c,m);}
jstring javaString(JNIEnv *env, const std::string &value) {
 std::vector<jchar> chars;
 for (size_t i=0;i<value.size();) {
  uint32_t cp=(unsigned char)value[i++];
  if(cp>=0xF0){cp=((cp&0x07)<<18)|(((unsigned char)value[i++]&0x3F)<<12)|(((unsigned char)value[i++]&0x3F)<<6)|((unsigned char)value[i++]&0x3F);}
  else if(cp>=0xE0){cp=((cp&0x0F)<<12)|(((unsigned char)value[i++]&0x3F)<<6)|((unsigned char)value[i++]&0x3F);}
  else if(cp>=0xC0){cp=((cp&0x1F)<<6)|((unsigned char)value[i++]&0x3F);}
  if(cp<=0xFFFF) chars.push_back((jchar)cp);
  else {cp-=0x10000;chars.push_back((jchar)(0xD800+(cp>>10)));chars.push_back((jchar)(0xDC00+(cp&0x3FF)));}
 }
 return env->NewString(chars.data(),(jsize)chars.size());
}
std::string utf8(JNIEnv*e,jstring v){const char*p=e->GetStringUTFChars(v,nullptr);if(!p)return{};std::string s(p);e->ReleaseStringUTFChars(v,p);return s;}
void put(llama_batch&b,int i,llama_token t,llama_pos p,bool logits){b.token[i]=t;b.pos[i]=p;b.n_seq_id[i]=1;b.seq_id[i][0]=0;b.logits[i]=logits?1:0;}
std::string promptFor(Session*s,const std::string&sys,const std::string&usr){
 const char*t=llama_model_chat_template(s->model,nullptr);
 const std::string plain="System:\n"+sys+"\n\nUser:\n"+usr+"\n\nAssistant:\n";
 if(!t)return plain;
 llama_chat_message m[2]={{"system",sys.c_str()},{"user",usr.c_str()}};
 std::vector<char>b(std::max<size_t>(1024,(sys.size()+usr.size())*4+1024));
 int n=llama_chat_apply_template(t,m,2,true,b.data(),(int)b.size());
 if(n<0)return plain; // The C API supports a finite template set, not arbitrary Jinja templates.
 if((size_t)n>=b.size()){b.resize((size_t)n+1);n=llama_chat_apply_template(t,m,2,true,b.data(),(int)b.size());if(n<0||(size_t)n>=b.size())throw std::runtime_error("Chat template output overflow.");}
 return std::string(b.data(),(size_t)n);
}
}
extern "C" JNIEXPORT jlong JNICALL Java_com_lbnstudio_app_LlamaCppNative_nativeCreate(JNIEnv*e,jobject,jstring path,jint requested,jint threads){
 try{
  std::call_once(backendOnce,[]{llama_backend_init();});
  std::string p=utf8(e,path);if(p.empty())throw std::runtime_error("GGUF path is empty.");
  Session*s=new Session();llama_model_params mp=llama_model_default_params();mp.n_gpu_layers=0;
  s->model=llama_model_load_from_file(p.c_str(),mp);
  if(!s->model){delete s;throw std::runtime_error("llama.cpp could not load model; check architecture, file and available memory.");}
  s->vocab=llama_model_get_vocab(s->model);int trained=llama_model_n_ctx_train(s->model);
  llama_context_params cp=llama_context_default_params();cp.n_ctx=std::max(512,trained>0?std::min(requested,trained):requested);
  cp.n_batch=std::min<uint32_t>(512,cp.n_ctx);cp.n_ubatch=std::min<uint32_t>(512,cp.n_ctx);
  int cores=(int)std::thread::hardware_concurrency();int nt=std::max(1,std::min(threads,std::max(1,cores-1)));
  cp.n_threads=nt;cp.n_threads_batch=nt;s->ctx=llama_init_from_model(s->model,cp);
  if(!s->ctx){delete s;throw std::runtime_error("Could not allocate inference context; try a smaller model or context.");}
  return(jlong)s;
 }catch(const std::exception&x){fail(e,x.what());return 0;}
}
extern "C" JNIEXPORT jstring JNICALL Java_com_lbnstudio_app_LlamaCppNative_nativeGenerate(JNIEnv*e,jobject,jlong h,jstring sj,jstring uj,jint max){
 Session*s=(Session*)h;if(!s){fail(e,"llama.cpp session is not initialized.");return nullptr;}
 try{
  std::lock_guard<std::mutex>g(s->mutex);std::string p=promptFor(s,utf8(e,sj),utf8(e,uj));
  int need=llama_tokenize(s->vocab,p.c_str(),(int)p.size(),nullptr,0,true,false);if(need>=0)throw std::runtime_error("Unexpected tokenizer sizing result.");
  std::vector<llama_token>ts((size_t)-need);int n=llama_tokenize(s->vocab,p.c_str(),(int)p.size(),ts.data(),(int)ts.size(),true,false);
  if(n<=0)throw std::runtime_error("Tokenizer rejected prompt.");ts.resize((size_t)n);
  if(ts.size()+8>=llama_n_ctx(s->ctx))throw std::runtime_error("Prompt exceeds configured context.");
  llama_memory_clear(llama_get_memory(s->ctx),true);int cap=(int)std::min<uint32_t>(512,llama_n_ctx(s->ctx));
  llama_batch b=llama_batch_init(cap,0,1);if(!b.token)throw std::runtime_error("Token batch allocation failed.");
  int pos=0;for(size_t off=0;off<ts.size();off+=(size_t)cap){int count=(int)std::min<size_t>((size_t)cap,ts.size()-off);b.n_tokens=count;
   for(int i=0;i<count;i++)put(b,i,ts[off+(size_t)i],pos+i,off+(size_t)i==ts.size()-1);
   if(llama_decode(s->ctx,b)!=0){llama_batch_free(b);throw std::runtime_error("Prompt evaluation failed.");}pos+=count;}
  llama_sampler*sam=llama_sampler_chain_init(llama_sampler_chain_default_params());if(!sam){llama_batch_free(b);throw std::runtime_error("Sampler init failed.");}
  llama_sampler_chain_add(sam,llama_sampler_init_top_k(40));llama_sampler_chain_add(sam,llama_sampler_init_top_p(.90f,1));
  llama_sampler_chain_add(sam,llama_sampler_init_temp(.20f));llama_sampler_chain_add(sam,llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
  std::string out;std::vector<char>piece(16384);
  for(int i=0;i<std::max(1,std::min((int)max,8192));i++){llama_token tok=llama_sampler_sample(sam,s->ctx,-1);if(llama_vocab_is_eog(s->vocab,tok))break;
   int z=llama_token_to_piece(s->vocab,tok,piece.data(),(int)piece.size(),0,true);
   if(z<0){piece.resize((size_t)-z+1);z=llama_token_to_piece(s->vocab,tok,piece.data(),(int)piece.size(),0,true);}
   if(z>0)out.append(piece.data(),(size_t)z);b.n_tokens=1;put(b,0,tok,pos++,true);if(llama_decode(s->ctx,b)!=0)break;}
  llama_sampler_free(sam);llama_batch_free(b);if(out.empty())throw std::runtime_error("Model returned an empty response.");
  return javaString(e,out);
 }catch(const std::exception&x){fail(e,x.what());return nullptr;}
}
extern "C" JNIEXPORT void JNICALL Java_com_lbnstudio_app_LlamaCppNative_nativeClose(JNIEnv*,jobject,jlong h){delete(Session*)h;}
