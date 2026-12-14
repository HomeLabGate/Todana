# Third-party notices

Every dependency added by a task is listed here with its license and link, in the same task.
All dependencies must be GPL-3.0 compatible.

| Component | License | Link | Used by |
| --- | --- | --- | --- |
| Dewtype (ported code) | GPL-3.0-or-later (MIT up to 0.4.0; only the GPL versions are used) | https://github.com/PouryaFA81/Dewtype | `:voice:*` |
| Handy (pipeline design reference via Dewtype; notice in NOTICE) | MIT | https://github.com/cjpais/Handy | `:voice:*` |
| tinyasr by Dmitry Karaush (vendored in `native/tinyasr`, Rust, built into `libnagisumi_asr.so`) | GPL-3.0-or-later | https://github.com/dkaraush/tinyasr | `:voice:asr` |
| tinyasr model packs (12 `.tzf` files, downloaded at run time on request, pinned commit and SHA-256) | GPL-3.0-or-later | https://github.com/dkaraush/tinyasr/tree/fd5849b95a9bc7512f0c834158451aae219191fe/models | `:voice:models` |
| Silero VAD (`silero_vad.onnx`, downloaded with the first pack) | MIT | https://github.com/snakers4/silero-vad | `:voice:models` |
| YODAS v3 (training data of the tinyasr models; attribution only, not distributed) | CC BY 3.0 | https://huggingface.co/datasets/espnet/yodas3 | `:voice:models` |
| Rust toolchain, Android NDK and CMake (build time only, not shipped) | Apache-2.0 / MIT | https://www.rust-lang.org | `:voice:asr` |
| AndroidX and Jetpack Compose (core, activity, lifecycle, navigation, datastore, compose UI, foundation, material3, icons) | Apache-2.0 | https://developer.android.com/jetpack/androidx | `:core:design`, `:launcher` |
| Kotlin standard library, kotlinx.coroutines and kotlinx.serialization | Apache-2.0 | https://github.com/JetBrains/kotlin | all modules |
| Haze (glass blur) | Apache-2.0 | https://github.com/chrisbanes/haze | `:core:design` |
| AndroidX Media3 (data sources, ExoPlayer and session) | Apache-2.0 | https://developer.android.com/media/media3 | `:core:servers`, `:core:playback`, `:apps:feed` |
| Coil 3 image loading | Apache-2.0 | https://github.com/coil-kt/coil | `:core:servers`, `:core:playback`, `:apps:gallery`, `:apps:feed` |
| sshj (SSH/SFTP) | Apache-2.0 | https://github.com/hierynomus/sshj | `:core:servers` |
| smbj (SMB2/SMB3) | Apache-2.0 | https://github.com/hierynomus/smbj | `:core:servers` |
| Bouncy Castle (`bcprov-jdk18on`, `bcpkix-jdk18on`) | MIT | https://www.bouncycastle.org | `:core:servers` |
| Apache Commons Compress | Apache-2.0 | https://commons.apache.org/proper/commons-compress/ | `:core:files` |
| XZ for Java | 0BSD | https://tukaani.org/xz/java.html | `:core:files` |
| libVLC (dynamically linked) | LGPL-2.1-or-later | https://www.videolan.org/vlc/libvlc.html | `:apps:player` |
| NanoHTTPD | BSD-3-Clause | https://github.com/NanoHttpd/nanohttpd | `:apps:player`, `:apps:nearby` |
| ONNX Runtime for Android (on-device LLM rewrite; GenAI-format Qwen3 exports) | MIT | https://github.com/microsoft/onnxruntime | `:voice:rewrite` |
| Qwen3 0.6B / 1.7B int4 ONNX exports (downloaded at run time on request; SHA-256 pinned and verified on download) | Apache-2.0 | https://huggingface.co/Qwen | `:voice:models` |
