// SilverTape — https://github.com/jeronimofs/silvertape-app-android
// Copyright 2026 Jerônimo Fagundes da Silva
// Licensed under the PolyForm Noncommercial License 1.0.0
// (see LICENSE). Required Notice: Copyright 2026 Jerônimo Fagundes da Silva.

#include <jni.h>
#include <string>
#include <vector>
#include "llama.h"

namespace {
struct LlamaSession {
    llama_model* model = nullptr;
    llama_context* ctx = nullptr;
};
} // namespace

extern "C" JNIEXPORT jlong JNICALL
Java_br_dev_jeronimo_silvertape_summarization_JniLlamaBridge_nativeLoadModel(
    JNIEnv* env, jobject, jstring jModelPath, jint nCtx, jint nThreads) {
    const char* path = env->GetStringUTFChars(jModelPath, nullptr);
    llama_backend_init();

    llama_model_params mparams = llama_model_default_params();
    mparams.use_mmap = true;
    llama_model* model = llama_model_load_from_file(path, mparams);
    env->ReleaseStringUTFChars(jModelPath, path);
    if (!model) return 0;

    llama_context_params cparams = llama_context_default_params();
    cparams.n_ctx = static_cast<uint32_t>(nCtx);
    cparams.n_threads = nThreads;
    cparams.n_threads_batch = nThreads;
    llama_context* ctx = llama_init_from_model(model, cparams);
    if (!ctx) {
        llama_model_free(model);
        return 0;
    }

    auto* session = new LlamaSession{model, ctx};
    return reinterpret_cast<jlong>(session);
}

extern "C" JNIEXPORT jstring JNICALL
Java_br_dev_jeronimo_silvertape_summarization_JniLlamaBridge_nativeGenerate(
    JNIEnv* env, jobject, jlong handle, jstring jSys, jstring jUser,
    jint maxTokens, jfloat temperature, jint seed) {
    auto* session = reinterpret_cast<LlamaSession*>(handle);
    if (!session || !session->ctx || !session->model) {
        return env->NewStringUTF("");
    }

    const char* sysChars = env->GetStringUTFChars(jSys, nullptr);
    const char* userChars = env->GetStringUTFChars(jUser, nullptr);
    std::string prompt = std::string(sysChars) + "\n\n" + std::string(userChars);
    env->ReleaseStringUTFChars(jSys, sysChars);
    env->ReleaseStringUTFChars(jUser, userChars);

    const llama_vocab* vocab = llama_model_get_vocab(session->model);
    int nPromptTokens = -llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), nullptr, 0, true, true);
    if (nPromptTokens <= 0) return env->NewStringUTF("");

    std::vector<llama_token> tokens(static_cast<size_t>(nPromptTokens));
    llama_tokenize(vocab, prompt.c_str(), static_cast<int32_t>(prompt.size()), tokens.data(), nPromptTokens, true, true);

    llama_memory_clear(llama_get_memory(session->ctx), true);
    llama_batch batch = llama_batch_get_one(tokens.data(), static_cast<int32_t>(tokens.size()));
    if (llama_decode(session->ctx, batch) != 0) {
        return env->NewStringUTF("");
    }

    llama_sampler* sampler = llama_sampler_chain_init(llama_sampler_chain_default_params());
    llama_sampler_chain_add(sampler, llama_sampler_init_temp(temperature));
    llama_sampler_chain_add(sampler, llama_sampler_init_dist(static_cast<uint32_t>(seed)));

    std::string output;
    for (int i = 0; i < maxTokens; ++i) {
        llama_token tok = llama_sampler_sample(sampler, session->ctx, -1);
        if (llama_vocab_is_eog(vocab, tok)) break;
        char buf[256];
        int n = llama_token_to_piece(vocab, tok, buf, sizeof(buf), 0, true);
        if (n > 0) output.append(buf, static_cast<size_t>(n));
        llama_batch next = llama_batch_get_one(&tok, 1);
        if (llama_decode(session->ctx, next) != 0) break;
    }

    llama_sampler_free(sampler);
    return env->NewStringUTF(output.c_str());
}

extern "C" JNIEXPORT void JNICALL
Java_br_dev_jeronimo_silvertape_summarization_JniLlamaBridge_nativeFreeModel(
    JNIEnv*, jobject, jlong handle) {
    auto* session = reinterpret_cast<LlamaSession*>(handle);
    if (!session) return;
    if (session->ctx) llama_free(session->ctx);
    if (session->model) llama_model_free(session->model);
    delete session;
}
