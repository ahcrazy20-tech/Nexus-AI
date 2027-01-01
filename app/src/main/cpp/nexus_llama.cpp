#include <jni.h>
#include "llama.h"
#include "ggml-backend.h"
#include <algorithm>
#include <chrono>
#include <memory>
#include <mutex>
#include <stdexcept>
#include <string>
#include <vector>

namespace {
std::once_flag init_flag;
std::string bytes(JNIEnv * env, jbyteArray input) {
    const auto size = env->GetArrayLength(input);
    std::string s(size, '\0');
    if (size) env->GetByteArrayRegion(input, 0, size, reinterpret_cast<jbyte *>(s.data()));
    if (s.find('\0') != std::string::npos) throw std::runtime_error("NUL byte in input");
    return s;
}
void require(bool ok, const char * reason) { if (!ok) throw std::runtime_error(reason); }
}
extern "C" JNIEXPORT void JNICALL
Java_com_ahcrazy_nexusai_chat_GgufNative_generateNative(
    JNIEnv * env, jobject, jbyteArray path, jobjectArray roles, jobjectArray values, jobject callback, jint max_tokens, jint threads) {
    try {
        std::call_once(init_flag, [] { llama_backend_init(); });
        const auto filename = bytes(env, path);
        const int n = env->GetArrayLength(values);
        require(n > 0 && n <= 32 && env->GetArrayLength(roles) == n, "Invalid chat history");
        std::vector<std::string> role_strings, messages;
        role_strings.reserve(n); messages.reserve(n);
        for (int i = 0; i < n; ++i) {
            auto role = static_cast<jbyteArray>(env->GetObjectArrayElement(roles, i));
            auto value = static_cast<jbyteArray>(env->GetObjectArrayElement(values, i));
            role_strings.push_back(bytes(env, role)); messages.push_back(bytes(env, value));
            env->DeleteLocalRef(role); env->DeleteLocalRef(value);
        }
        std::vector<llama_chat_message> chat;
        for (int i = 0; i < n; ++i) chat.push_back({role_strings[i].c_str(), messages[i].c_str()});
        auto mp = llama_model_default_params();
        ggml_backend_dev_t device = ggml_backend_dev_by_name("GPUOpenCL");
        require(device != nullptr, "OpenCL GPU not available to Nexus AI on this device");
        ggml_backend_dev_t devices[] = {device, nullptr};
        mp.devices = devices;
        mp.n_gpu_layers = -1;
        std::unique_ptr<llama_model, decltype(&llama_model_free)> model(llama_model_load_from_file(filename.c_str(), mp), llama_model_free);
        require(model != nullptr, "GGUF model could not be loaded");
        const auto * vocab = llama_model_get_vocab(model.get());
        const char * templ = llama_model_chat_template(model.get(), nullptr);
        require(templ != nullptr, "GGUF lacks a chat template");
        int formatted_size = llama_chat_apply_template(templ, chat.data(), chat.size(), true, nullptr, 0);
        require(formatted_size > 0 && formatted_size < 256000, "Unsupported GGUF chat template");
        std::vector<char> formatted(formatted_size + 1);
        require(llama_chat_apply_template(templ, chat.data(), chat.size(), true, formatted.data(), formatted.size()) == formatted_size, "Chat formatting failed");
        int token_count = -llama_tokenize(vocab, formatted.data(), formatted_size, nullptr, 0, true, true);
        require(token_count > 0 && token_count < 4096, "Prompt exceeds the model context");
        std::vector<llama_token> tokens(token_count);
        require(llama_tokenize(vocab, formatted.data(), formatted_size, tokens.data(), token_count, true, true) == token_count, "Tokenization failed");
        auto cp = llama_context_default_params();
        cp.n_ctx = 4096; cp.n_batch = 512; cp.n_ubatch = 256;
        cp.n_threads = std::max(1, std::min(8, static_cast<int>(threads))); cp.n_threads_batch = cp.n_threads;
        std::unique_ptr<llama_context, decltype(&llama_free)> ctx(llama_init_from_model(model.get(), cp), llama_free);
        require(ctx != nullptr, "GGUF context allocation failed");
        std::unique_ptr<llama_batch_ext, decltype(&llama_batch_ext_free)> batch(llama_batch_ext_init(ctx.get()), llama_batch_ext_free);
        require(batch != nullptr, "GGUF batch allocation failed");
        auto sampler_params = llama_sampler_chain_default_params();
        std::unique_ptr<llama_sampler, decltype(&llama_sampler_free)> sampler(llama_sampler_chain_init(sampler_params), llama_sampler_free);
        require(sampler != nullptr, "GGUF sampler allocation failed");
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_k(40));
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_top_p(0.9f, 1));
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_temp(0.7f));
        llama_sampler_chain_add(sampler.get(), llama_sampler_init_dist(LLAMA_DEFAULT_SEED));
        jclass cbclass = env->GetObjectClass(callback);
        jmethodID on_token = env->GetMethodID(cbclass, "onToken", "([B)Z");
        jmethodID is_active = env->GetMethodID(cbclass, "isActive", "()Z");
        jmethodID on_metrics = env->GetMethodID(cbclass, "onMetrics", "(IJIJ)V");
        require(on_token && is_active && on_metrics, "Invalid JNI callback");
        const auto prefill_start = std::chrono::steady_clock::now();
        for (int offset = 0; offset < token_count; offset += 512) {
            if (!env->CallBooleanMethod(callback, is_active) || env->ExceptionCheck()) return;
            llama_batch_ext_clear(batch.get());
            const int len = std::min(512, token_count - offset);
            for (int j = 0; j < len; ++j) {
                const int idx = llama_batch_ext_add_token(batch.get(), 0, tokens[offset + j]);
                require(idx >= 0, "GGUF batch rejected token");
                const llama_pos pos = offset + j;
                llama_batch_ext_set_pos(batch.get(), idx, &pos);
            }
            llama_batch_ext_set_output_logits(batch.get(), len - 1, true);
            require(llama_process(ctx.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get()) == 0, "GGUF prompt evaluation failed");
        }
        const auto generation_start = std::chrono::steady_clock::now();
        const auto prefill_ms = std::chrono::duration_cast<std::chrono::milliseconds>(generation_start - prefill_start).count();
        int generated = 0;
        for (int i = 0; i < std::min<int>(max_tokens, 4096-token_count); ++i) {
            if (!env->CallBooleanMethod(callback, is_active) || env->ExceptionCheck()) return;
            const llama_token token = llama_sampler_sample(sampler.get(), ctx.get(), -1);
            if (llama_vocab_is_eog(vocab, token)) break;
            ++generated;
            char temp[256];
            int len = llama_token_to_piece(vocab, token, temp, sizeof(temp), 0, false);
            std::vector<char> long_piece;
            const char * piece = temp;
            if (len < 0) {
                long_piece.resize(-len);
                len = llama_token_to_piece(vocab, token, long_piece.data(), long_piece.size(), 0, false);
                piece = long_piece.data();
            }
            require(len >= 0, "GGUF token decoding failed");
            if (len > 0) {
                jbyteArray result = env->NewByteArray(len);
                require(result != nullptr, "Output allocation failed");
                env->SetByteArrayRegion(result, 0, len, reinterpret_cast<const jbyte *>(piece));
                const auto active = env->CallBooleanMethod(callback, on_token, result);
                env->DeleteLocalRef(result);
                if (!active || env->ExceptionCheck()) return;
            }
            llama_batch_ext_clear(batch.get());
            const int idx = llama_batch_ext_add_token(batch.get(), 0, token);
            require(idx >= 0, "GGUF batch refused output");
            const llama_pos pos = token_count + i;
            llama_batch_ext_set_pos(batch.get(), idx, &pos);
            llama_batch_ext_set_output_logits(batch.get(), idx, true);
            require(llama_process(ctx.get(), LLAMA_PROCESS_TYPE_DECODE, batch.get()) == 0, "GGUF token generation failed");
        }
        const auto decode_ms = std::chrono::duration_cast<std::chrono::milliseconds>(std::chrono::steady_clock::now() - generation_start).count();
        env->CallVoidMethod(callback, on_metrics, static_cast<jint>(generated), static_cast<jlong>(decode_ms), static_cast<jint>(token_count), static_cast<jlong>(prefill_ms));
    } catch (const std::exception & e) {
        if (!env->ExceptionCheck()) env->ThrowNew(env->FindClass("java/lang/IllegalStateException"), e.what());
    }
}
