# PrismSub · 棱镜字幕

> 面向 Android 大屏平板与旗舰设备的**纯端侧实时系统字幕与高质量翻译**工具——直接捕获系统播放音频，在本地完成人声切句、多语听写与上下文连贯翻译，并以沉浸式玻璃悬浮窗实时呈现。

---

## 核心特性

- **零云端依赖 · 纯端侧旗舰双引擎**
  - **听写引擎（耳朵）**：基于 [`sherpa-onnx`](https://github.com/k2-fsa/sherpa-onnx) + 内置 **Silero VAD v5 / TEN-VAD** 人声门限过滤，首发内置 **`Qwen3-ASR-0.6B`**（30+ 语种与多口音统一识别），支持热切换 `SenseVoiceSmall`、`FunASR-Nano`、`Parakeet-TDT-0.6B`。
  - **翻译引擎（大脑）**：基于 [`llama.cpp`](https://github.com/ggml-org/llama.cpp)（ARM64 + Arm KleidiAI + OpenMP 加速编译），首发支持腾讯 **`Hy-MT3-7B`**（102 语种全能翻译，含 `Q4_K_M` 与 12GB 内存友好型 `IQ2`），同时兼容 `Hy-MT3-1.8B`、`SakuraLLM / GalTransl-v4-4B`、`TranslateGemma-4B` 及任意本地导入 `.gguf` 模型。
- **上下文连贯 + 防幻觉流水线**
  - 严格人声切句与静音门限过滤，抑制纯背景音/气声/静音段常见的 ASR 复读幻觉；
  - 翻译时自动携带前 2–3 句滚动上下文并做重复坍缩拦截，保持人称、专有名词与口语连贯；
  - 智能队列防积压机制：当语速极快时自动合并/跳过陈旧队列，避免字幕越看越滞后。
- **「字幕即悬浮窗」沉浸交互**
  - **纯字幕沉浸态**：日常观看时隐藏所有边框与按钮，仅保留带柔和阴影/微透底衬的高可读字幕浮于画面之上；
  - **轻触加深唤醒态**：点击字幕任意区域，背景平滑加深为半透明磨砂玻璃胶囊，展开精简浮层控制条（快捷切换源语言、双语/仅中文、字号加减、暂停、锁定防误触、拖拽移位、实时性能监测）；
  - **无操作自动还原**：松手后倒计时（默认 3.5 秒，可调）自动淡出控件并还原为纯字幕。
- **大屏平板优先的 Studio 界面**
  - 针对 14 英寸 3:2 平板横屏（如小米平板 7 Ultra）打造双栏 Studio 布局，同时自适应竖屏与手机；
  - 直观的 **物理内存预算条**，实时评估「系统 + 听写模型 + 翻译模型」在 12GB/16GB 设备上的安全余量；
  - 内置可交互的悬浮窗预览沙盒、断点续传模型下载器（支持 Hugging Face / 镜像源与本地文件导入）及 HyperOS 保活引导。

---

## 系统架构

```mermaid
flowchart LR
    A["系统播放音频<br/>AudioPlaybackCapture 16kHz"] --> B["人声检测切句<br/>Silero VAD v5 / TEN-VAD"]
    B --> C["端侧听写 ASR<br/>sherpa-onnx (Qwen3-ASR-0.6B)"]
    C --> D["防幻觉清洗 + 上下文滑窗"]
    D --> E["端侧翻译 MT<br/>llama.cpp ARM64 + KleidiAI<br/>(Hy-MT3-7B / 1.8B / GalTransl-4B)"]
    E --> F["沉浸式双语悬浮窗<br/>纯字幕态 ↔ 轻触加深控制态"]
```

完整架构与交互设计说明见 [`docs/DESIGN.md`](docs/DESIGN.md)。

---

## 推荐模型组合（12GB 平板参考）

| 场景预设 | 听写模型（耳朵） | 翻译模型（大脑） | 预计模型内存 | 特点 |
| :--- | :--- | :--- | :--- | :--- |
| **综合旗舰（默认开路）** | `Qwen3-ASR-0.6B` (int8) | `Hy-MT3-7B` (`Q4_K_M` / `IQ2`) | ~6.4 GB / ~5.2 GB | 102 语种通吃、翻译上限极高；12GB 机推荐优先试 `IQ2` 或配合轻量 ASR |
| **极速全能** | `Qwen3-ASR-0.6B` (int8) | `Hy-MT3-1.8B` (`Q4_K_M`) | ~2.6 GB | 极低延迟、极稳不杀后台，中英日全能 |
| **日语口语专精** | `Qwen3-ASR-0.6B` (int8) | `GalTransl-v4-4B` (`Q5_K_S`) | ~4.1 GB | 日译中口语自然直白、无审查、12GB 甜点档 |
| **英文影音专精** | `Parakeet-TDT-0.6B v3` | `TranslateGemma-4B` (`Q4_K_M`) | ~3.5 GB | 英文极速听写 + 细腻长难句翻译 |

> 注：APK 安装包本体仅包含软件界面、VAD 模型与原生推理引擎（约 30–60 MB），大模型文件由 App 内下载或本地导入，存放在设备存储空间中，运行时仅加载当前选中的一套模型。

---

## 小米平板 7 Ultra / HyperOS 使用提示

1. **内录兼容范围**：基于 Android 标准 `AudioPlaybackCapture` API，支持浏览器网页视频（含 YouTube）、主流本地/私有播放器、播客及大部分普通视频 App；启用了 Widevine 硬件加密或声明禁止内录的流媒体 App（如 Netflix）会由系统返回静音。
2. **后台保活**：在 HyperOS 中建议将 PrismSub 设为「省电策略：无限制」，并在最近任务中下拉加锁，防止长时间全屏观影时前台服务被系统回收。
3. **关于内存扩展**：HyperOS 的“内存扩展”本质是闪存虚拟内存，不可直接承载大模型推理，但开启 +4G/+6G 有助于将闲置后台移出物理内存，为 12GB 物理内存腾出更多空间。

---

## 构建与安装

本仓库已配置 GitHub Actions（[`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml)），推送代码或手动触发工作流即可自动拉取 `sherpa-onnx` AAR 与 `llama.cpp` 源码并编译 `arm64-v8a` APK。

本地构建前置条件：JDK 17、Android SDK (API 35/36)、Android NDK r28+、CMake 3.22+。

```bash
# 1. 准备第三方原生依赖（可参考 CI workflow）
#    - 克隆 ggml-org/llama.cpp (b13852) 至 third_party/llama.cpp
#    - 下载 sherpa-onnx-static-link-onnxruntime-2.0.4.aar 至 app/libs/sherpa-onnx.aar
#    - 下载 silero_vad.onnx 与 ten-vad.onnx 至 app/src/main/assets/vad/

# 2. 编译 arm64-v8a APK
./gradlew assembleDebug
```

---

## 致谢

- [k2-fsa/sherpa-onnx](https://github.com/k2-fsa/sherpa-onnx)
- [ggml-org/llama.cpp](https://github.com/ggml-org/llama.cpp)
- [Tencent Hy-MT3](https://huggingface.co/collections/tencent/hy-mt3-6afbaa13eaed980ca91d4ff6) · [Qwen3-ASR](https://huggingface.co/Qwen) · [SakuraLLM / GalTransl](https://huggingface.co/SakuraLLM) · [Google TranslateGemma](https://huggingface.co/google/translategemma-4b-it)
