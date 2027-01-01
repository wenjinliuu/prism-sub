#include <android/log.h>
#include <jni.h>
#include <unistd.h>

#include <algorithm>
#include <atomic>
#include <chrono>
#include <mutex>
#include <sstream>
#include <string>
#include <vector>

#include "chat.h"
#include "common.h"
#include "llama.h"
#include "sampling.h"

namespace {

constexpr const char *TAG = "PrismLlamaJNI";
constexpr int BATCH_CHUNK = 512;

#define LOGI(...) __android_log_print(ANDROID_LOG_INFO, TAG, __VA_ARGS__)
#define LOGW(...) __android_log_print(ANDROID_LOG_WARN, TAG, __VA_ARGS__)
#define LOGE(...) __android_log_print(ANDROID_LOG_ERROR, TAG, __VA_ARGS__)

std::mutex g_mutex;
std::atomic<bool> g_cancel{false};
bool g_backend_ready = false;

llama_model *g_model = nullptr;
llama_context *g_context = nullptr;
common_batch g_batch;
common_chat_templates_ptr g_chat_templates;
std::string g_loaded_path;

void android_llama_log(enum ggml_log_level level, const char *text, void * /*user_data*/) {
    if (!text) return;
    if (level == GGML_LOG_LEVEL_ERROR) {
        __android_log_print(ANDROID_LOG_ERROR, TAG, "%s", text);
    } else if (level == GGML_LOG_LEVEL_WARN) {
        __android_log_print(ANDROID_LOG_WARN, TAG, "%s", text);
    }
}

bool is_valid_utf8(const std::string &str) {
    const auto *bytes = reinterpret_cast<const unsigned char *>(str.data());
    const size_t len = str.size();
    size_t i = 0;
    while (i < len) {
        int expected = 0;
        if ((bytes[i] & 0x80) == 0x00) {
            expected = 1;
        } else if ((bytes[i] & 0xE0) == 0xC0) {
            expected = 2;
        } else if ((bytes[i] & 0xF0) == 0xE0) {
            expected = 3;
        } else if ((bytes[i] & 0xF8) == 0xF0) {
            expected = 4;
        } else {
            return false;
        }
        if (i + expected > len) {
            return false;
        }
        for (int j = 1; j < expected; ++j) {
            if ((bytes[i + j] & 0xC0) != 0x80) {
                return false;
            }
        }
        i += expected;
    }
    return true;
}

void unload_locked() {
    g_chat_templates.reset();
    g_batch = common_batch();
    if (g_context) {
        llama_free(g_context);
        g_context = nullptr;
    }
    if (g_model) {
        llama_model_free(g_model);
        g_model = nullptr;
    }
    g_loaded_path.clear();
}

std::string format_prompt(const std::string &system_prompt, const std::string &user_prompt) {
    if (g_chat_templates && common_chat_templates_was_explicit(g_chat_templates.get())) {
        std::vector<common_chat_msg> past;
        if (!system_prompt.empty()) {
            common_chat_msg sys;
            sys.role = "system";
            sys.content = system_prompt;
            past.push_back(sys);
        }
        common_chat_msg user;
        user.role = "user";
        user.content = user_prompt;
        try {
            return common_chat_format_single(
                g_chat_templates.get(), past, user, /*add_ass=*/true, /*use_jinja=*/true);
        } catch (...) {
            LOGW("Jinja chat template failed; falling back to non-jinja template");
            try {
                return common_chat_format_single(
                    g_chat_templates.get(), past, user, /*add_ass=*/true, /*use_jinja=*/false);
            } catch (...) {
                LOGW("Fallback chat template failed; using plain prompt");
            }
        }
    }
    if (system_prompt.empty()) {
        return user_prompt;
    }
    return system_prompt + "\n\n" + user_prompt;
}

bool decode_prompt_chunks(const llama_tokens &tokens) {
    for (int i = 0; i < static_cast<int>(tokens.size()); i += BATCH_CHUNK) {
        if (g_cancel.load()) {
            return false;
        }
        const int chunk = std::min(static_cast<int>(tokens.size()) - i, BATCH_CHUNK);
        g_batch.clear();
        for (int j = 0; j < chunk; ++j) {
            const bool want_logit = (i + j == static_cast<int>(tokens.size()) - 1);
            g_batch.add(tokens[i + j], i + j, 0, want_logit);
        }
        if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, g_batch.get()) != 0) {
            LOGE("Prompt decode failed at offset %d", i);
            return false;
        }
    }
    return true;
}

} // namespace

extern "C"
JNIEXPORT void JNICALL
Java_com_prismsub_app_engine_LlamaBridge_nativeInit(
    JNIEnv *env,
    jobject /*thiz*/,
    jstring jNativeLibDir
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (g_backend_ready) {
        return;
    }
    llama_log_set(android_llama_log, nullptr);

    const char *dir = env->GetStringUTFChars(jNativeLibDir, nullptr);
    if (dir) {
        LOGI("Loading ggml backends from: %s", dir);
        ggml_backend_load_all_from_path(dir);
        env->ReleaseStringUTFChars(jNativeLibDir, dir);
    }

    llama_backend_init();
    g_backend_ready = true;
    LOGI("PrismLlamaJNI initialized. System: %s", llama_print_system_info());
}

extern "C"
JNIEXPORT jint JNICALL
Java_com_prismsub_app_engine_LlamaBridge_nativeLoadModel(
    JNIEnv *env,
    jobject /*thiz*/,
    jstring jModelPath,
    jint jNCtx,
    jint jNThreads
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    g_cancel.store(false);

    const char *path_cstr = env->GetStringUTFChars(jModelPath, nullptr);
    if (!path_cstr) return -1;
    std::string model_path(path_cstr);
    env->ReleaseStringUTFChars(jModelPath, path_cstr);

    unload_locked();

    llama_model_params mparams = llama_model_default_params();

    LOGI("Loading GGUF model: %s", model_path.c_str());
    g_model = llama_model_load_from_file(model_path.c_str(), mparams);
    if (!g_model) {
        LOGE("Failed to load GGUF model: %s", model_path.c_str());
        return -2;
    }

    const int hw_cpus = std::max(2, static_cast<int>(sysconf(_SC_NPROCESSORS_ONLN)));
    const int decode_threads = std::max(2, std::min(jNThreads > 0 ? static_cast<int>(jNThreads) : 4, hw_cpus));
    // Prompt prefill (pp) is compute-bound; using up to 6 perf cores cuts TTFT without hurting decode.
    const int batch_threads = std::max(decode_threads, std::min(6, hw_cpus - 2));
    const int trained_ctx = llama_model_n_ctx_train(g_model);
    const int target_ctx = std::min(std::max(512, static_cast<int>(jNCtx)), trained_ctx > 0 ? trained_ctx : 2048);

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = target_ctx;
    cparams.n_batch = BATCH_CHUNK;
    cparams.n_ubatch = BATCH_CHUNK;
    cparams.n_threads = decode_threads;
    cparams.n_threads_batch = batch_threads;

    g_context = llama_init_from_model(g_model, cparams);
    if (!g_context) {
        LOGE("Failed to create llama_context (n_ctx=%d, tg_t=%d, pp_t=%d)", target_ctx, decode_threads, batch_threads);
        unload_locked();
        return -3;
    }

    g_batch = common_batch(g_context);
    g_chat_templates = common_chat_templates_init(g_model, "");
    g_loaded_path = model_path;

    LOGI("Model ready: ctx=%d, tg_t=%d, pp_t=%d, params=%.2fB",
         target_ctx, decode_threads, batch_threads, static_cast<double>(llama_model_n_params(g_model)) / 1e9);
    return 0;
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_prismsub_app_engine_LlamaBridge_nativeTranslate(
    JNIEnv *env,
    jobject /*thiz*/,
    jstring jSystemPrompt,
    jstring jUserPrompt,
    jint jMaxTokens,
    jfloat jTemp,
    jfloat jTopP,
    jint jTopK,
    jfloat jRepeatPenalty,
    jobject jCallback
) {
    std::lock_guard<std::mutex> lock(g_mutex);
    if (!g_model || !g_context) {
        return env->NewStringUTF("ERR\t0\t0\t0\t0\nModel not loaded");
    }

    g_cancel.store(false);

    const char *sys_c = jSystemPrompt ? env->GetStringUTFChars(jSystemPrompt, nullptr) : nullptr;
    const char *usr_c = jUserPrompt ? env->GetStringUTFChars(jUserPrompt, nullptr) : nullptr;
    std::string system_prompt = sys_c ? sys_c : "";
    std::string user_prompt = usr_c ? usr_c : "";
    if (sys_c) env->ReleaseStringUTFChars(jSystemPrompt, sys_c);
    if (usr_c) env->ReleaseStringUTFChars(jUserPrompt, usr_c);

    jmethodID on_token_mid = nullptr;
    if (jCallback) {
        jclass cb_cls = env->GetObjectClass(jCallback);
        on_token_mid = env->GetMethodID(cb_cls, "onToken", "(Ljava/lang/String;)V");
        env->DeleteLocalRef(cb_cls);
    }

    llama_memory_clear(llama_get_memory(g_context), false);

    const std::string formatted = format_prompt(system_prompt, user_prompt);
    const bool has_tmpl = g_chat_templates && common_chat_templates_was_explicit(g_chat_templates.get());
    llama_tokens tokens = common_tokenize(g_context, formatted, /*add_special=*/true, /*parse_special=*/has_tmpl);

    const int n_ctx = static_cast<int>(llama_n_ctx(g_context));
    const int max_new = std::max(16, std::min(static_cast<int>(jMaxTokens), 512));
    const int max_prompt_tokens = std::max(128, n_ctx - max_new - 8);
    if (static_cast<int>(tokens.size()) > max_prompt_tokens) {
        tokens.erase(tokens.begin(), tokens.end() - max_prompt_tokens);
    }

    const auto t0 = std::chrono::steady_clock::now();
    if (!decode_prompt_chunks(tokens)) {
        const bool was_cancelled = g_cancel.load();
        std::ostringstream oss;
        oss << (was_cancelled ? "OK" : "ERR") << "\t0\t0\t0\t" << (was_cancelled ? 1 : 0) << "\n";
        return env->NewStringUTF(oss.str().c_str());
    }
    const auto t1 = std::chrono::steady_clock::now();

    common_params_sampling sparams;
    sparams.temp = jTemp;
    sparams.top_p = jTopP;
    sparams.top_k = jTopK;
    sparams.penalty_repeat = jRepeatPenalty;
    sparams.penalty_last_n = 64;
    common_sampler *sampler = common_sampler_init(g_model, sparams);

    const llama_vocab *vocab = llama_model_get_vocab(g_model);
    int cur_pos = static_cast<int>(tokens.size());
    int generated_tokens = 0;
    bool cancelled = false;
    std::string pending_utf8;
    std::string full_output;

    for (int step = 0; step < max_new; ++step) {
        if (g_cancel.load()) {
            cancelled = true;
            break;
        }
        if (cur_pos >= n_ctx - 2) {
            break;
        }

        const llama_token next_id = common_sampler_sample(sampler, g_context, -1);
        if (llama_vocab_is_eog(vocab, next_id)) {
            break;
        }

        common_sampler_accept(sampler, next_id, true);
        ++generated_tokens;

        pending_utf8 += common_token_to_piece(g_context, next_id);
        if (is_valid_utf8(pending_utf8)) {
            full_output += pending_utf8;
            if (jCallback && on_token_mid && !pending_utf8.empty()) {
                jstring chunk = env->NewStringUTF(pending_utf8.c_str());
                if (chunk) {
                    env->CallVoidMethod(jCallback, on_token_mid, chunk);
                    env->DeleteLocalRef(chunk);
                }
            }
            pending_utf8.clear();
        }

        // Guard against runaway single-line subtitle generation
        if (full_output.size() > 600) {
            break;
        }

        g_batch.clear();
        g_batch.add(next_id, cur_pos, 0, true);
        if (llama_process(g_context, LLAMA_PROCESS_TYPE_DECODE, g_batch.get()) != 0) {
            LOGE("Token decode failed at pos %d", cur_pos);
            break;
        }
        ++cur_pos;
    }

    common_sampler_free(sampler);
    const auto t2 = std::chrono::steady_clock::now();

    const long prompt_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t1 - t0).count();
    const long gen_ms = std::chrono::duration_cast<std::chrono::milliseconds>(t2 - t1).count();

    std::ostringstream oss;
    oss << "OK\t" << prompt_ms << "\t" << gen_ms << "\t" << generated_tokens << "\t"
        << (cancelled ? 1 : 0) << "\n" << full_output;
    return env->NewStringUTF(oss.str().c_str());
}

extern "C"
JNIEXPORT void JNICALL
Java_com_prismsub_app_engine_LlamaBridge_nativeCancel(JNIEnv * /*env*/, jobject /*thiz*/) {
    g_cancel.store(true);
}

extern "C"
JNIEXPORT void JNICALL
Java_com_prismsub_app_engine_LlamaBridge_nativeUnload(JNIEnv * /*env*/, jobject /*thiz*/) {
    g_cancel.store(true);
    std::lock_guard<std::mutex> lock(g_mutex);
    unload_locked();
}

extern "C"
JNIEXPORT jstring JNICALL
Java_com_prismsub_app_engine_LlamaBridge_nativeSystemInfo(JNIEnv *env, jobject /*thiz*/) {
    std::ostringstream oss;
    oss << "backends=[";
    const size_t n_reg = ggml_backend_reg_count();
    for (size_t i = 0; i < n_reg; ++i) {
        if (i > 0) oss << ",";
        oss << ggml_backend_reg_name(ggml_backend_reg_get(i));
    }
    oss << "] | " << llama_print_system_info();
    return env->NewStringUTF(oss.str().c_str());
}
