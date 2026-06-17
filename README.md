# 字幕点词 Subtitle Word Lookup

一个 Android 本地离线字幕点词工具：看 YouTube、Shorts 或其他视频时，点击悬浮按钮识别当前屏幕里的英文字幕，再点击识别出的英文单词查看中文释义，并把查过的词按日期记录到生词本。

## 功能特性

- 悬浮识别按钮，可覆盖在 YouTube 等 App 上使用
- MediaProjection 屏幕截图授权
- Google ML Kit 英文 OCR
- 竖屏、横屏字幕识别适配
- 识别结果以高亮文字覆盖显示，支持手动关闭
- 点击英文单词查看中文释义、音标、例句
- 内置离线英汉词典数据库，支持几十万词条本地查询
- 简单词形还原，支持常见复数、过去式、进行时等形态
- 生词本功能，按日期记录查过的单词
- 可设置识别结果停留时间

## 使用演示

1. 启动 App。
2. 按页面提示开启悬浮窗权限。
3. 授权屏幕识别，选择共享整个屏幕。
4. 点击“启动悬浮点词”。
5. 打开 YouTube 或其他视频 App，并显示英文字幕。
6. 点击屏幕上的“识别”悬浮按钮。
7. App 会识别当前画面中的英文字幕，并在原文附近显示青色可点击单词。
8. 点击不认识的单词，查看中文释义。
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

## 目录结构

```text
app/src/main/java/com/codex/subtitlewordlookup/
  MainActivity.kt                 App 主界面、权限入口、设置和生词本入口
  overlay/OverlayService.kt       悬浮按钮、识别结果显示、点词弹窗
  ocr/ScreenCaptureService.kt     屏幕截图、ML Kit OCR、字幕候选筛选
  ocr/OcrBus.kt                   OCR 结果分发
  data/Dictionary.kt              离线词典查询
  data/VocabularyBook.kt          生词本记录
app/src/main/assets/
  dictionary.db                   离线英汉词典数据库
```

## 词典数据

当前 App 已内置生成好的 `app/src/main/assets/dictionary.db`，可直接离线查询。

如果需要重新生成词典数据库，可以从 ECDICT 项目下载 `ecdict.csv`，放到 `tools/ECDICT/ecdict.csv`，然后执行：

```powershell
python tools/build_dictionary_db.py tools/ECDICT/ecdict.csv app/src/main/assets/dictionary.db
```

ECDICT 是 Free English to Chinese Dictionary Database。重新分发或替换词典数据时，请同时遵守对应数据源的授权说明。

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
