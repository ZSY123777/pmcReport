---
name: repo-hygiene
description: 项目目录整洁守则——仓库根目录（一级）只保留子目录和必需的配置文件；临时/一次性脚本、调试产物、会话导出等不许散落在根目录或各子项目一级目录，用完即删或收进 scratch 目录。
---

# 项目目录整洁守则

仓库根目录（本项目为 `D:\report`）**一级只允许存在**：

- 子目录：`budget`、`poi-service`、`pva-service`、`desktop-agent`、`scripts`、`docs`、`templates`、`skills` ……
- 必需的根级配置文件：`.gitignore`、`skills-lock.json`（以及各构建工具自己的锁文件）

**禁止**在根目录（以及任意一层"一级目录"）遗留这类零散文件：

- 一次性补丁/改写脚本：`_patch_*.py`、`_v.py`、`_v2.py`
- 临时探查脚本：`_tmp_*.js`、`_tmp_*.py`
- 会话导出/总结：`_claude_session_summary.txt`
- 其它 `_*`、`*_tmp*` 命名的一次性产物

## 规则

1. 需要写一次性脚本时，放到 `scripts/tmp/`（或专门 scratch 目录）；跑完并确认结果后**立即删除**——改动以 git 历史为准，不必保留脚本本体。
2. 临时调试产物（解压目录、导出文件、日志）放进对应子项目自己的临时目录，并遵守根 `.gitignore`。
3. 提交前自查 `git status`：根目录不得出现新的零散文件；是调试产物就删掉或移入 scratch 目录再提交。
4. 别为"下次可能还看"就把脚本堆在仓库根目录——真正复用价值的脚本放 `scripts/` 并写清用途。
5. 以 `.` 开头的配置/工具目录（`.claude`、`.cursor`、`.vscode`、`.agents` …）一律保持在 `.gitignore` 中，不随仓库分发；需要共享给团队的内容放进本 `skills/` 或 `docs/` 等已跟踪目录。

## 「能否删除」默认判定顺序

- 已写进源码、可从 git 历史恢复的一次性脚本 → **删除**。
- 别处还会用、但非运行时必需的文件 → **移入** `scripts/` 或 `docs/`。
- 真正的配置/锁文件（`.gitignore`、`skills-lock.json`、`package.json`）→ **保留原位**。