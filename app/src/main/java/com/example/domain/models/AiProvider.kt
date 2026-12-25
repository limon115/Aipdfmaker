package com.example.domain.models

enum class AiProvider(
    val displayName: String,
    val description: String,
    val chatCompletionsUrl: String,
    val modelsUrl: String,
    val defaultModel: String,
    val hasFreeTier: Boolean = false,
    val isLocal: Boolean = false
) {
    GOOGLE_GEMINI(
        "Google Gemini",
        "Fast, capable models by Google (free tier available)",
        "https://generativelanguage.googleapis.com/v1beta/models",
        "https://generativelanguage.googleapis.com/v1beta/models",
        "gemini-2.5-flash",
        hasFreeTier = true
    ),
    GROQ(
        "Groq",
        "Ultra-fast free tier (Llama 3.3, Qwen, DeepSeek)",
        "https://api.groq.com/openai/v1/chat/completions",
        "https://api.groq.com/openai/v1/models",
        "llama-3.3-70b-versatile",
        hasFreeTier = true
    ),
    OPENROUTER(
        "OpenRouter",
        "100+ models via one key, includes :free models",
        "https://openrouter.ai/api/v1/chat/completions",
        "https://openrouter.ai/api/v1/models",
        "meta-llama/llama-3.3-70b-instruct:free",
        hasFreeTier = true
    ),
    CEREBRAS(
        "Cerebras",
        "Extremely fast free inference tier",
        "https://api.cerebras.ai/v1/chat/completions",
        "https://api.cerebras.ai/v1/models",
        "llama-3.3-70b",
        hasFreeTier = true
    ),
    MISTRAL(
        "Mistral AI",
        "Free experiment tier (Mistral Small, Codestral)",
        "https://api.mistral.ai/v1/chat/completions",
        "https://api.mistral.ai/v1/models",
        "mistral-small-latest",
        hasFreeTier = true
    ),
    GITHUB_MODELS(
        "GitHub Models",
        "Free tier using a GitHub Personal Access Token",
        "https://models.inference.ai.azure.com/chat/completions",
        "https://models.inference.ai.azure.com/models",
        "gpt-4o-mini",
        hasFreeTier = true
    ),
    SAMBANOVA(
        "SambaNova",
        "Fast free cloud tier (Llama & DeepSeek)",
        "https://api.sambanova.ai/v1/chat/completions",
        "https://api.sambanova.ai/v1/models",
        "Meta-Llama-3.3-70B-Instruct",
        hasFreeTier = true
    ),
    HUGGINGFACE(
        "Hugging Face",
        "Free Inference Router access to open models",
        "https://router.huggingface.co/v1/chat/completions",
        "https://router.huggingface.co/v1/models",
        "meta-llama/Llama-3.3-70B-Instruct",
        hasFreeTier = true
    ),
    NVIDIA_NIM(
        "NVIDIA NIM",
        "Free developer credits (DeepSeek, Llama, Qwen)",
        "https://integrate.api.nvidia.com/v1/chat/completions",
        "https://integrate.api.nvidia.com/v1/models",
        "meta/llama-3.3-70b-instruct",
        hasFreeTier = true
    ),
    COHERE(
        "Cohere",
        "Free trial API (Command A / Command R+)",
        "https://api.cohere.com/compatibility/v1/chat/completions",
        "https://api.cohere.com/v1/models",
        "command-r-plus-08-2024",
        hasFreeTier = true
    ),
    TOGETHER(
        "Together AI",
        "Open-source models with starter credits",
        "https://api.together.xyz/v1/chat/completions",
        "https://api.together.xyz/v1/models",
        "meta-llama/Llama-3.3-70B-Instruct-Turbo",
        hasFreeTier = true
    ),
    FIREWORKS(
        "Fireworks AI",
        "Fast open-weight inference",
        "https://api.fireworks.ai/inference/v1/chat/completions",
        "https://api.fireworks.ai/inference/v1/models",
        "accounts/fireworks/models/llama-v3p3-70b-instruct",
        hasFreeTier = true
    ),
    DEEPSEEK(
        "DeepSeek",
        "Strong reasoning & math (DeepSeek Chat / R1)",
        "https://api.deepseek.com/v1/chat/completions",
        "https://api.deepseek.com/v1/models",
        "deepseek-chat"
    ),
    OPENAI(
        "OpenAI",
        "GPT-4o, GPT-4o-mini, and o-series models",
        "https://api.openai.com/v1/chat/completions",
        "https://api.openai.com/v1/models",
        "gpt-4o-mini"
    ),
    ANTHROPIC_CLAUDE(
        "Anthropic Claude",
        "Native Messages API (Sonnet, Haiku, Opus)",
        "https://api.anthropic.com/v1/messages",
        "https://api.anthropic.com/v1/models",
        "claude-3-5-haiku-20241022"
    ),
    OLLAMA(
        "Ollama (Local)",
        "Local models on device (127.0.0.1:11434)",
        "http://127.0.0.1:11434/v1/chat/completions",
        "http://127.0.0.1:11434/v1/models",
        "llama3",
        hasFreeTier = true,
        isLocal = true
    ),
    LM_STUDIO(
        "LM Studio",
        "Local server (127.0.0.1:1234)",
        "http://127.0.0.1:1234/v1/chat/completions",
        "http://127.0.0.1:1234/v1/models",
        "local-model",
        hasFreeTier = true,
        isLocal = true
    ),
    CUSTOM(
        "Custom (OpenAI Compatible)",
        "Any OpenAI-compatible API endpoint",
        "https://api.openai.com/v1/chat/completions",
        "https://api.openai.com/v1/models",
        "gpt-4o-mini"
    );

    companion object {
        fun fromString(value: String): AiProvider {
            val v = value.trim()
            return entries.firstOrNull {
                it.name.equals(v, true) || it.displayName.equals(v, true)
            } ?: when {
                v.contains("gemini", true) || v.contains("google", true) -> GOOGLE_GEMINI
                v.contains("groq", true) -> GROQ
                v.contains("openrouter", true) -> OPENROUTER
                v.contains("cerebras", true) -> CEREBRAS
                v.contains("mistral", true) -> MISTRAL
                v.contains("github", true) -> GITHUB_MODELS
                v.contains("sambanova", true) -> SAMBANOVA
                v.contains("hugging", true) -> HUGGINGFACE
                v.contains("nvidia", true) -> NVIDIA_NIM
                v.contains("cohere", true) -> COHERE
                v.contains("together", true) -> TOGETHER
                v.contains("fireworks", true) -> FIREWORKS
                v.contains("deepseek", true) -> DEEPSEEK
                v.contains("anthropic", true) || v.contains("claude", true) -> ANTHROPIC_CLAUDE
                v.contains("ollama", true) -> OLLAMA
                v.contains("lm studio", true) || v.contains("lmstudio", true) -> LM_STUDIO
                v.contains("openai", true) -> OPENAI
                else -> CUSTOM
            }
        }
    }
}
