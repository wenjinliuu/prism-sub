# PrismSub · 架构与交互设计文档

## 1. 产品定位与设计原则

**PrismSub（棱镜字幕）** 是一款运行在旗舰 Android 平板（首要适配 **小米平板 7 Ultra · 玄戒 O1 · 14" 3.2K OLED · 12GB RAM · HyperOS 2**）上的本地实时字幕与翻译工具。

设计围绕三条核心原则展开：
1. **压榨硬件，但不失控**：充分利用 Cortex-X925 大核 + Arm KleidiAI 向量加速跑 0.6B ASR + 4B/7B 翻译模型，同时通过精简 KV Cache（`n_ctx = 1536`）、按需卸载与内存预算可视化守住 12GB 物理内存红线。
2. **字幕即悬浮窗，无干扰优先**：观看视频时，悬浮窗本身就是纯粹的影视字幕；只有轻触字幕时才浮现半透明玻璃控制层，操作完毕数秒后自动退回纯净字幕。
3. **引擎解耦，模型如卡带般热切换**：ASR 统一封装在 `sherpa-onnx` 接口下，翻译统一封装在 `llama.cpp` GGUF 接口下，任何新模型只需放入目录并配置 Prompt 模板即可切换，无需重构。

---

## 2. 悬浮窗状态机（Adaptive Glass Subtitle HUD）

这是字幕软件体验的核心。悬浮窗采用双态平滑过渡设计，而非传统常驻工具栏的笨重浮窗：

```mermaid
stateDiagram-v2
    [*] --> PureSubtitle: 启动捕获
    PureSubtitle --> ActiveHud: 轻触字幕区域
    ActiveHud --> PureSubtitle: 3.5s 无交互自动淡出 / 点击收起
    ActiveHud --> LockedPassThrough: 点击「锁定防误触」
    LockedPassThrough --> ActiveHud: 通知栏点击「解锁」/ 双击边角微柄
```

### 2.1 纯字幕沉浸态（Pure Subtitle Mode）
- **视觉表现**：无标题栏、无按钮、无多余图标；默认采用**电影级柔和多层描边阴影 + 可调微透底衬（0%～35%）**，确保在纯白亮画面与暗夜画面下均具备 ≥ 4.5:1 可读对比度。
- **双语排布与防闪烁**：
  - 上行（可选隐藏）：识别原文，字号为译文的 `72%`，透明度 `78%`，轻量呈现；
  - 下行（主视线）：高质量中文译文，加粗无衬线字体，最多 2 行居中/左对齐排版，切换时采用平滑淡入更新，避免逐词重排引发的视觉闪烁。

### 2.2 轻触加深控制态（Active Glass HUD）
- 轻触字幕任意位置后，背景在 `280ms` 内平滑加深为**深邃半透明磨砂胶囊（alpha 0.78 + 顶部 0.75dp 玻璃高光线）**，同时在字幕上方展开一行紧凑控制条：
  - **源语言快切胶囊**：`自动` / `日语` / `英语` / `韩语` / `中文`，点击展开横向气泡条一步切换，无需切回主 App；
  - **双语 / 仅中文** 一键切换；
  - **字号 `A-` / `A+`** 实时微调；
  - **暂停 / 恢复** 音频捕获；
  - **性能微标开关**：按需显示 `内存 · tok/s · 延迟` 与实时声音电平圆点；
  - **位置与宽度调整**：激活态可直接按住字幕拖拽到屏幕任意位置，左右拖拉手柄可调节字幕条宽度（屏幕宽度的 `48%～92%`）；
  - **锁定防误触**：进入穿透锁定后点击穿透至底层视频播放器（防止误拖字幕），可通过通知栏动作按钮一键解锁。
- 每次操作自动重置倒计时（默认 `3.5s`，设置页可调 `2s～8s`），超时后平滑退回纯字幕态。

---

## 3. 主界面视觉语言（Studio Surface）

- **空间布局**：针对 14 寸平板横屏（宽度 ≥ 840dp）采用 **左侧导航轨 + 右侧 Studio 工作台**；控制台页内部采用左右双栏——左侧为实时控制与内存仪表，右侧为可交互悬浮窗实时预览与快捷配置。竖屏及手机自动折叠为单栏 + 底部精简导航。
- **色彩与层次**：
  - 日间 Studio 浅灰白画布（`#F5F7FA`）+ 纯白卡片表面（`#FFFFFF`）+ 极细描边（`#E4E8F0`）+ 克制的棱镜青蓝强调色（`#0B74DE` / `#0D9488`）；
  - 夜间 OLED 观影深色画布（`#0B0D12`）+ 柔炭表面（`#141821`），减少观影切回设置页时的刺眼感；
  - 摒弃多余卡片嵌套、无意义渐变字和重度阴影，聚焦状态清晰度与操作效率。

---

## 4. 实时音频与 AI 推理流水线

### 4.1 音频捕获（`AudioCaptureEngine`）
- 通过 `MediaProjection` + `AudioPlaybackCaptureConfiguration` 捕获 `USAGE_MEDIA`、`USAGE_GAME`、`USAGE_UNKNOWN`；
- 统一以 `16000 Hz / MONO / PCM16` 读取并归一化为 `FloatArray[-1.0f, 1.0f]`；
- 同步计算实时 RMS 能量并推送到 UI 电平条；连续 6 秒全零帧时给出友好提示（排查目标 App 是否静音或启用了 DRM 保护）。

### 4.2 人声检测与防幻觉切句（`VadSegmenter`）
- 内置 **Silero VAD v5** 与 **TEN-VAD**（轻量 `.onnx` 直接随 APK 打包进 `assets/vad/`）；
- 关键参数（面向影视对白与轻声/背景音场景）：
  - `threshold = 0.55f`（可在设置页 `0.35–0.80` 调节，越高越严格过滤背景音与纯气声）；
  - `minSpeechDuration = 0.30s`（过滤极短爆音）；
  - `minSilenceDuration = 0.45s`（自然停顿即闭合子句，控制端到端延迟）；
  - `maxSpeechDuration = 6.5s`（长独白强制切分，避免憋 15 秒不出字幕）。

### 4.3 端侧听写（`AsrEngine`）
- 封装 `sherpa-onnx` `OfflineRecognizer`，自动根据模型类型装配：
  - `Qwen3-ASR-0.6B`：`conv_frontend.onnx` + `encoder.int8.onnx` + `decoder.int8.onnx` + `tokenizer/`；
  - `SenseVoiceSmall`：`model.int8.onnx` + `tokens.txt`（支持指定语言或自动检测 + ITN 标点）；
  - `FunASR-Nano`：`encoder_adaptor` + `llm` + `embedding` + `tokenizer`；
  - `Parakeet-TDT-0.6B`：`encoder.int8.onnx` + `decoder.int8.onnx` + `joiner.int8.onnx` + `tokens.txt`。
- 内置 **ASR 幻觉过滤器**：过滤静音幻觉高频模板串、单字/双字无限复读串与纯噪声符号。

### 4.4 端侧翻译与 12GB 内存优化（`LlamaBridge` + `TranslationEngine`）
- **原生编译优化**：开启 `GGML_CPU_KLEIDIAI=ON`、`GGML_OPENMP=ON`、`GGML_BACKEND_DL=ON`、`GGML_CPU_ALL_VARIANTS=ON`，配合 `extractNativeLibs="true"`，启动时自动加载匹配 Cortex-X925 的最优 ARMv9/KleidiAI 后端。
- **12GB 物理内存保护策略**：
  - 将上下文窗口精确控制在 `n_ctx = 1536`（相比默认 8192 为 7B 模型直接省下约 **450–600MB KV Cache 内存**）；
  - 每句翻译前执行 `llama_memory_clear`，将最近 3 句「原文 → 译文」以紧凑格式注入 Prompt，既保持连贯又杜绝长时运行内存膨胀；
  - 默认推理线程数为 `6`（适配玄戒 O1 双 X925 + 六 A725 性能集群，留余量给视频硬解与 ASR）；
  - **陈旧队列淘汰机制**：若翻译队列堆积超过 1 条，直接丢弃中间过时句子、优先翻译最新一句，确保字幕始终紧跟画面；
  - **重复坍缩守护**：检测异常长重复输出并即时中止生成，配合 `repeat_penalty = 1.05` 杜绝死循环。

---

## 5. 模型管理与存储设计

- 模型统一存放在 `Android/data/com.prismsub.app/files/models/`（按 `asr/<id>/` 与 `mt/<file>.gguf` 分目录管理，卸载可控、无需敏感全局存储权限）；
- 下载器支持 **HTTP Range 断点续传**（`.part` 临时文件原子落盘）、`.tar.bz2` 自动流式解压与下载源一键切换（官方 Hugging Face / GitHub 直连、镜像加速或自定义前缀）；
- 支持通过 Android 系统文件选择器（SAF）直接导入任意本地 `.gguf` 文件，便于第一时间试用社区最新量化版本。
