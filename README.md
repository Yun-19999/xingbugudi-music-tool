# 听谱 · 星布谷地生成简谱和自动演奏工具

[下载 2.0.2](https://github.com/Yun-19999/xingbugudi-music-tool/releases/tag/v2.0.2) · [所有版本](https://github.com/Yun-19999/xingbugudi-music-tool/releases)

| 平台 | 下载文件 | 功能 |
| --- | --- | --- |
| Windows x64 | `TingPu-Windows-x64-2.0.2.zip` | 纯转谱、编辑、试听和导出，不模拟键盘 |
| Android 8.0 及以上 | `TingPu-Android-2.0.2.apk` | 本地转谱、曲库、乐器试听和浮窗自动演奏 |

Windows 解压后运行「听谱-自动转谱版.exe」，需要 Microsoft Edge。主程序可独立快速转谱。要使用本地人声分析，可沿用 [2.0.0 版 ROSVOT 模型包](https://github.com/Yun-19999/xingbugudi-music-tool/releases/download/v2.0.0/TingPu-ROSVOT-2.0.0-Windows-x64.zip)。将解压得到的 `ROSVOT` 文件夹放在 EXE 旁边，重新打开听谱。

Android 公开版内置《昔链》、Moon Halo、《我不曾忘记》、TruE 的独奏与合奏谱，另有《昔链》实奏接续谱。保留乐器采样，不含四首歌曲的原曲录音。点曲名可试听和演奏。重新转谱请自行导入本地音频或视频。旧版升级建议先导出谱码，使用同一签名的 APK 覆盖安装。旧谱关联的内置原曲不再提供。

## 2.0.2 曲谱互通

数字谱和字母谱采用相同的节奏写法。用空格分拍，竖线分小节，0 休止，短横线延续前音或休止。方括号在一拍内按顺序均分时间，例如 [AS] 先后各奏半拍，A [-S] 中 A 持续一拍半。听谱的圆括号 (AS) 表示同时按，延续末键，也可写在分拍内。

- 从布谷小调的写谱页复制 JSON，在听谱点「导入曲谱」粘贴。也可以选择本地 JSON、TXT 或带 songs 列表的曲库文件。纯谱面可直接粘贴到编辑器，速度单独填写。
- 在听谱选择声部，点「复制 JSON」，粘贴到布谷小调的[「AI 导入」](https://bugu-tunes.yixiaojiu.top/import)。网站只支持竖笛单旋律，其他乐器仅交换按键与节奏，同按仅取末键，多八度按七键归并，末拍不足时以休止补齐。
- 需要保留所有乐器、同按及八度时，使用「压缩谱码」分享 TP2 谱码。已保存的乐谱可从本机乐谱管理器打开。导入支持 20–400 BPM，每拍等分数的最小公倍数不超过 840，展开后每轨最多 10 万格。

## 2.0.1 更新

- 竖笛参考持续音高选调，减少抢拍和鼓点引起的重复吹奏。
- 吉他独奏优先跟随清晰的主旋律，合奏选和弦时兼顾持续期间的旋律音。
- 沙锤和小军鼓根据高低频起音及强弱拍分工，减少同时敲击。
- 四轨合奏共用主旋律的调性和时间轴。已保存的谱不会自动改写，想对比新版效果，可重新导入音频转谱并另存。

## 转谱与演奏

1. 导入音乐或视频，选择要转谱的片段，设置 BPM，选择独奏或合奏。竖笛、沙锤、吉他、小军鼓可任意组合。
2. 生成后试听各轨。数字 1 到 7 对应 A、S、D、F、J、K、L。0 休止，- 延续，[ ] 分拍，( ) 同按。沙锤和小军鼓使用 F、J。
3. 可在本机保存乐谱，或导出数字谱、字母谱 PNG 和压缩谱码。通过谱码可跨平台分享编配，音频不随谱码传输。
4. Android 自动演奏需手动启用听谱无障碍服务。在目标乐器界面校准键位，选好声部后从浮窗开始。可以暂停、停止、循环和切换已保存的乐谱。仅在允许自动操作的场景使用，游戏规则及实际触控效果请自行确认。仅转谱、试听无需启用该服务。

## 从源码构建

在 Windows 上打开项目根目录，使用 PowerShell。产物写入 `dist`。两个平台共用 `scoreOnly.html` 的转谱、编辑、乐器采样和试听代码。

- **Windows** 使用 .NET Framework 4.x 的 64 位 C# 编译器，运行 `./build-windows.ps1`。桌面启动程序为 `ScoreOnly.cs`。未安装离线模型时可用快速转谱。
- **Android** 使用 Python 3.10 或更高版本、JDK 17、Android SDK Platform 36 和 Build Tools 36.0.0。配置 `JAVA_HOME`、`ANDROID_HOME`，确保 `python` 可用，运行 `./build-android.ps1`。脚本从 `scores.json` 和共用页面生成安卓资源，编译 Java、打包并签名。首次构建会在当前用户的 `.android/tingpu-local-build` 下创建本地签名，私钥不要提交。自行签名的 APK 不能直接覆盖官方包。
- **可选人声模型** 运行环境为 Windows x64 Python 3.12、PyTorch CPU。发行模型包解压后可直接使用。自定义推理逻辑见 `infer.py`，适配的模型定义见 `ROSVOT-modules.zip`，在 `ROSVOT` 目录解压并保留 `modules` 层级。运行时和权重不在源码包内。

模型代码基于 [ROSVOT](https://github.com/RickyL-2000/ROSVOT)，许可见 [LICENSE-ROSVOT.txt](LICENSE-ROSVOT.txt)。七键编配参考了[布谷小调](https://github.com/yixiaojiu/bugu-tunes)的移调思路。

工具作者星空码 **MG7XQFMI**。支持作者请为作者的岛点赞，谢谢。

