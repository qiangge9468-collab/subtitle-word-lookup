# 字幕点词 Subtitle Word Lookup

一个 Android 本地离线字幕点词工具：看 YouTube、Shorts 或其他视频时，点击悬浮按钮识别当前屏幕里的英文字幕，再点击识别出的英文单词查看中文释义，并把查过的词按日期记录到生词本。

## 功能特性

- 悬浮识别按钮，可覆盖在 YouTube 等 App 上使用
- MediaProjection 屏幕截图授权
- Google ML Kit 英文 OCR
- 竖屏、横屏字幕识别适配
- 识别结果以高亮文字覆盖显示，支持手动关闭
- 点击英文单词或整行短语查看中文释义、音标、例句
- 内置离线英汉词典数据库，支持几十万词条本地查询
- 简单词形还原，支持常见复数、过去式、进行时等形态
- 生词本功能，按日期统计查过的单词和短语，可进入某一天查看明细
- 可设置识别结果停留时间

## 版本说明

### v1.0.0

- 短语识别改为分层方案：内置高质量规则、SQLite 多词条最长匹配和学习型词块共同工作。
- 新增英语词形还原，支持 `headed → head`、`went → go`、`taken → take`、`making → make` 等规则与不规则变化。
- 新增可分离短语动词识别，例如 `check that lake out → check out`、`take your jacket off → take off`。
- 新增 `head down to`、`head up to`、`head over to` 等字幕常见方向词块。
- 词典数据库新增 `word_forms` 和 `phrases` 表；构建脚本会保留并筛选 ECDICT 的 2～5 词多词条。
- 数据库副本改用 v1.0.0 版本名，覆盖升级时不会继续读取 v0.2.0 遗留数据库。
- 新增短语匹配、词形还原和词典构建回归测试。

### v0.2.0

- 生词本改为按日期汇总，首页显示每天查过的单词/短语数量，点击日期可查看当天明细和查询次数。
- 字幕识别结果新增短语层，支持点击整行短语查询，也保留单词点查。
- 优化 YouTube 横屏和机翻字幕识别：增加多角度 OCR，放宽字幕候选筛选，减少有字幕但识别不到的情况。
- 优化识别结果点击命中范围，降低点击单词/短语时被 YouTube 控件抢走的概率。
- 修复横竖屏切换后悬浮“识别”按钮可能跑出屏幕的问题。

### v0.1.0

- 初始版本：悬浮识别、屏幕 OCR、离线词典点词和基础生词本。

## 下载安装

普通用户不需要自己编译源码，可以直接从 GitHub Releases 下载 APK：

1. 打开仓库右侧的 `Releases`。
2. 下载最新版本里的 `subtitle-word-lookup.apk`。
3. 传到 Android 手机并安装。
4. 如果系统提示“未知来源应用”，请允许浏览器或文件管理器安装 APK。

如果 Releases 暂时还没有 APK，说明维护者还没有发布版本。开发者可以在 GitHub Actions 里手动运行 `Android Release APK` 工作流，或推送 `v0.1.0` 这类版本标签自动生成 Release。

## 浏览器版工具

如果你想在电脑浏览器或 iPad Safari 的 YouTube 网页版上使用，可以尝试仓库里的浏览器字幕点词工具：

```text
web-tools/youtube-caption-helper/
```

它不做屏幕 OCR，而是直接读取 YouTube 网页播放器已经显示的字幕文本，因此在网页 YouTube 上通常比截图识别更准确。

- Chrome / Edge：加载 `web-tools/youtube-caption-helper/extension` 作为开发者扩展。
- iPad Safari：尝试使用 `web-tools/youtube-caption-helper/bookmarklet.txt` 里的书签脚本。

详细说明见 `web-tools/youtube-caption-helper/README.md`。

## 使用演示

1. 启动 App。
2. 按页面提示开启悬浮窗权限。
3. 授权屏幕识别，选择共享整个屏幕。
4. 点击“启动悬浮点词”。
5. 打开 YouTube 或其他视频 App，并显示英文字幕。
6. 点击屏幕上的“识别”悬浮按钮。
7. App 会识别当前画面中的英文字幕，并在原文附近显示青色可点击单词和黄色可点击短语。
8. 点击不认识的单词或短语，查看中文释义。
9. 继续点击同一句里的其他单词，或点击右上角 `×` 手动关闭本次识别结果。
10. 回到 App，打开“查看生词本”，按日期查看查过的单词。

## 截图与录屏

当前仓库暂未内置截图或录屏素材。建议后续在真机上录制以下演示并放到 `docs/` 目录：

- 竖屏 Shorts 字幕识别和点词
- 横屏全屏 YouTube 字幕识别和点词
- 生词本按日期查看
- 设置识别结果停留时间

## 构建要求

- Android Studio Ladybug 或更新版本
- Android SDK 35
- JDK 17
- Android 8.0 或更新系统

项目依赖：

- Android Gradle Plugin 8.5.2
- Kotlin Android Plugin 2.0.10
- Google ML Kit Text Recognition 16.0.1

## 本地构建

```powershell
git clone <your-repo-url>
cd subtitle-word-lookup-debug
.\gradlew.bat assembleDebug
```

生成的调试 APK 位于：

```text
app/build/outputs/apk/debug/app-debug.apk
```

## 发布 APK

本仓库已配置 GitHub Actions 自动构建 APK。

发布一个新版本：

```powershell
git tag v1.0.0
git push origin v1.0.0
```

GitHub Actions 会自动构建 `subtitle-word-lookup.apk` 并上传到对应的 GitHub Release。

## 目录结构

```text
app/src/main/java/com/codex/subtitlewordlookup/
  MainActivity.kt                 App 主界面、权限入口、设置和生词本入口
  overlay/OverlayService.kt       悬浮按钮、识别结果显示、点词弹窗
  ocr/ScreenCaptureService.kt     屏幕截图、ML Kit OCR、字幕候选筛选
  ocr/OcrBus.kt                   OCR 结果分发
  data/Dictionary.kt              离线词典、lemma 和数据库短语查询
  data/EnglishLemmatizer.kt       英语规则/不规则词形还原兜底
  data/PhraseLibrary.kt           内置短语、可分离结构和学习词块
  data/VocabularyBook.kt          生词本记录
app/src/main/assets/
  dictionary-v1.db                v1.0.0 离线单词、词形与短语数据库
```

## 词典数据

当前 App 已内置生成好的 `app/src/main/assets/dictionary-v1.db`，可直接离线查询。v0.2.0 的 `dictionary.db` 仍保留在仓库中，但 v1.0.0 构建时不会重复打包。

v1.0.0 数据库包含三类数据：

- `entries`：单词、音标和英汉释义。
- `word_forms`：表面词形到 lemma 的映射。
- `phrases`：约 1.6 万条经过动词结构筛选的 2～5 词表达，以及标准形式、类型、优先级和来源。

运行时优先使用数据库词形表；旧数据库没有该表时，会使用 App 内置的不规则词形表和规则还原。

如果需要重新生成词典数据库，可以从 ECDICT 项目下载 `ecdict.csv`，放到 `tools/ECDICT/ecdict.csv`，然后执行：

```powershell
python tools/build_dictionary_db.py tools/ECDICT/ecdict.csv app/src/main/assets/dictionary-v1.db
```

ECDICT 是 Free English to Chinese Dictionary Database。重新分发或替换词典数据时，请同时遵守对应数据源的授权说明。

构建脚本会过滤大写专名、超过 5 个词的长条目和包含异常字符的多词条。内置 `PhraseLibrary` 仍作为高优先级修正层，用于可分离属性、学习词块和更适合中文学习者的释义。

## 测试

运行 Kotlin 单元测试和 Debug APK 构建：

```powershell
.\gradlew.bat testDebugUnitTest assembleDebug
```

运行词典构建脚本回归测试：

```powershell
python -m unittest tools/test_build_dictionary_db.py
```

重点回归场景包括 `headed down to`、`went through`、`check it out`、`check that lake out`，以及相邻的 `have to check out`。

## 当前限制

- 当前是手动点击识别，不是逐帧实时识别。
- OCR 准确率会受字幕字体、描边、背景、视频压缩、旋转方向影响。
- YouTube 页面标题、简介、评论、按钮文字也可能被 OCR 识别，需要继续优化字幕区域判断。
- App 不能直接读取 YouTube 字幕文件，只能识别屏幕画面中的文字。
- 不同 Android 系统对悬浮窗和屏幕录制权限限制不同，真机适配还需要持续验证。

## 迭代方向

- 增加字幕区域手动框选，进一步减少标题、简介、按钮干扰
- 引入更强 OCR 后端，例如 PaddleOCR Android 方案
- 增加整句翻译、发音和复习模式
- 支持导出生词本
- 增加真实截图和演示录屏
- 发布正式 Release APK

## 开源协议

本项目使用 MIT License。
