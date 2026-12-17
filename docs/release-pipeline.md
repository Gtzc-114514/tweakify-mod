# 发布流水线说明

本文档说明 `.github/workflows/release.yml` 的触发条件、步骤顺序、失败语义与已知取舍，
方便回看而不用翻提交记录与聊天记录。

**基线**：`release.yml` 以提交 `0f81e7a`（2026-11-22，优先使用 main 的最新发布说明）为准；此前 `414f1ec`（2026-11-16）已完成 `action-gh-release` v2 → v3 升级。本文件随 main 演进，
该文件后续变动时以实际文件为准，步骤名与数量请以 `- name:` 原文重新核对。

## 触发条件

| 项 | 值 |
| --- | --- |
| 触发 | `on.push.tags: ['v*']`（只认标签，普通分支 push 不会触发） |
| 权限 | `permissions.contents: write` |
| 并发 | `concurrency.cancel-in-progress: false`（同标签排队而非取消，避免中断在 Release 创建中途） |
| 超时 | `timeout-minutes: 30` |
| Runner | `ubuntu-24.04`，JDK 25（microsoft distribution） |

## 步骤顺序与失败语义

| # | 步骤 | 失败条件 | 失败表现 | 后续步骤 |
| --- | --- | --- | --- | --- |
| 1 | checkout repository | 网络/权限 | action 报错 | 全部跳过 |
| 2 | validate gradle wrapper | wrapper jar 被篡改 | action 报错 | 全部跳过 |
| 3 | setup jdk | JDK 25 不可用 | action 报错 | 全部跳过 |
| 4 | setup gradle | 缓存服务异常 | action 报错 | 全部跳过 |
| 5 | make gradle wrapper executable | 文件缺失 | 命令报错 | 全部跳过 |
| 6 | **resolve mod version**（`id: gv`） | 解析不到 version | `::error::...仅支持形如 version=1.0.1 的单行写法...` | **7–11 全跳过** |
| 7 | **verify tag matches mod version** | 标签 ≠ `gradle.properties` | `::error::Tag vX (version X) does not match ...` | 8–11 跳过 |
| 8 | build | 编译/测试失败 | Gradle 输出 | 9–11 跳过 |
| 9 | **verify jar mod version** | 见「6 类 `::error::` 分支」 | 6 类 `::error::` | 10–11 跳过 |
| 10 | **resolve release notes**（`id: notes`） | **不会失败** | `::warning::` + 回退自动生成 | 11 正常执行 |
| 11 | create GitHub Release | action 失败 / 产物不匹配 | `fail_on_unmatched_files: true` | — |

**关键设计**：全文件无 `if: always()` / `continue-on-error`，任一前置失败都会让后续（含 Release 创建）全部跳过，严格 fail-closed。

## 版本一致性校验链

```
6 resolve mod version     解析一次 gradle.properties → steps.gv.outputs.version
7 verify tag matches      标签 ←→ output         （env 传入）
9 verify jar mod version  jar  ←→ output         （env 传入）
⇒ 传递结论：标签 = gradle.properties = jar
```

- 第 6 步的提取规则对齐 Gradle `Properties` 的常用写法（`tr -d '\r'` 去 CRLF、正则允许行首与等号两侧空格、`tail -n 1` 取末值/后覆盖前）；
  不支持 `key: value`，也不裁剪值尾空白（错误文案已在注解中说明）；
- 解析逻辑单点，两个校验步骤通过 `env: GRADLE_VERSION: ${{ steps.gv.outputs.version }}` 消费，不会漂移；
- 解析提前到 build 与 unzip 之前：配置错误最先暴露，不用等完整构建。

## 6 类 `::error::` 分支（verify jar mod version）

| 类别 | 触发条件 | 注解 |
| --- | --- | --- |
| 工具链 | `find`/`unzip`/`python3` 任一缺失 | `runner 镜像缺少 <tool>，无法校验 jar 版本` |
| 目录不存在 | `build/libs` 缺失或不是目录 | `build/libs 不存在或不是目录（build 步骤未产出，或路径被同名文件占用）` |
| 枚举失败 | 目录存在但 `find` 非零（权限/挂载异常） | `无法枚举 build/libs（目录存在但 find 失败，可能是权限或挂载问题）` |
| 无匹配 jar | `find` 成功但零匹配 | `No main jar found in build/libs` |
| 内容问题 | 无 `fabric.mod.json` / jar 损坏 / 缺 `version` | `无法从 <jar> 读取 fabric.mod.json 的 version（文件缺失、jar 损坏或缺少 version 字段）` |
| 版本不一致 | 值与 `GRADLE_VERSION` 不等 | `Version mismatch: fabric.mod.json=X gradle.properties=Y` |

各分支互斥：任一运行只输出一条 `::error::`，且不会出现「失败但无注解」的路径。

## GitHub Release Action 版本

- `create GitHub Release` 使用 `softprops/action-gh-release@v3`（当前 v3.0.4，`runs.using: node24`）；
- 与 v2 的 inputs 兼容：继续使用 `files`、`body_path`、`generate_release_notes`、`fail_on_unmatched_files`；
  `permissions.contents: write` 保持不变；
- v2 在 Actions 上会触发 Node.js 20 弃用注解；v3 起改用 Node.js 24，该注解应在下一次标签发布时消失。

## 发布正文机制（resolve release notes）

- 优先使用 `origin/main` 上同名的 `docs/release-notes/<tag>.md`（`-s` + `grep -q '[^[:space:]]'` 双条件，0 字节或纯空白都视为无效）；
- 如果 main 不可用、文件不存在或为空白，回退到 tag checkout 中的同名文件；两者都无效时输出 `::warning::` 并回退到 `generate_release_notes: true`（GitHub 自动生成）；
- **约定**：首次发布仍建议把 notes 在**打标签之前**合入 main，保证 tag 自包含；**从包含本改动的标签起**，重跑时优先读取 main 最新版本，tag 后修正 notes 不需要移动标签；
- **旧标签例外**：GitHub re-run 使用原始 `GITHUB_SHA`/ref 对应的 workflow 文件。`v1.2.0` 标签仍指向旧提交，不包含本机制，直接重跑仍会用旧 workflow 和旧正文覆盖；不要直接重跑该标签，需创建新补丁标签，或显式移动标签并接受下方风险；
- 文件名必须与标签名一致（`vX.Y.Z.md` ↔ `vX.Y.Z`）；
- 发布后如需补充正文，修改 main 上的 notes 并提交，再用 `gh release edit <tag> --notes-file docs/release-notes/<tag>.md` 同步；从包含本改动的新标签起，重跑该标签的 workflow 会读取 main 上的最新版，不再用 tag 提交中的旧正文覆盖；
- **风险**：发布正文不再与 tag 提交严格一致，main 分支上后续对同名 notes 的修改会影响重跑结果；main 应保持受保护，且不要把无关版本的 notes 写到当前文件名；代码、jar 与 tag 指向仍保持不可变；
- 详细约定见 `docs/release-notes/README.md`。

## 验证记录：v1.0.2 首次真实发布

版本一致性校验链与 notes 机制在 v1.0.2 的发布中首次完整生效：

| 项 | 值 |
| --- | --- |
| Run ID | `43526912662` |
| 对应提交 | `11f6e9a`（`v1.0.2` 标签提交；当时 `verify jar mod version` 为 5 类归因，尚未拆分目录预检/枚举失败） |
| 触发 | push tag `v1.0.2` |
| 结论 | **success**，job 耗时 36 秒（run 39 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面另含 `Set up job`、3 个 `Post` 步骤与 `Complete job`，共 16 行，均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.0.2` 并写入 `$GITHUB_OUTPUT` | ✅ |
| `verify tag matches mod version` | 标签 `v1.0.2` 去前缀后与版本 `1.0.2` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.0.2` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.0.2.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.0.2` 开头（614 字符 / UTF-8 1,156 字节），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.0.2.jar`（557,981 字节）、`tweakify-mod-1.0.2-sources.jar`（406,450 字节）。

## 验证记录：v1.0.3 发布（CI 细化首次生效）

v1.0.2 之后累积的 CI 改动在本次发布首次真实生效，版本一致性校验链与 notes 机制再次完整通过：

| 项 | 值 |
| --- | --- |
| Run ID | `43543826316` |
| 对应提交 | `84edc61`（`v1.0.3` 标签提交；含手写 notes 与 1.0.3 版本号） |
| 触发 | push tag `v1.0.3` |
| 结论 | **success**，job 耗时 42 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面另含 `Set up job`、3 个 `Post` 步骤与 `Complete job`，共 16 行，均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.0.3` 并写入 `$GITHUB_OUTPUT` | ✅ |
| `verify tag matches mod version` | 标签 `v1.0.3` 去前缀后与版本 `1.0.3` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.0.3` 与版本一致；无 head 预检与 6 类归因正常通过 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.0.3.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.0.3` 开头（946 字符），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.0.3.jar`（562,825 字节）、`tweakify-mod-1.0.3-sources.jar`（410,179 字节）。

同时 main 分支 push 触发的 `build.yml`（run `43543809341`）同为 success。

## 验证记录：v1.0.4 发布

本次无 `release.yml` 改动，版本一致性校验链与 notes 机制按既有流程再次通过：

| 项 | 值 |
| --- | --- |
| Run ID | `43606022836` |
| 对应提交 | `2e4d87c`（`v1.0.4` 标签提交；含 1.0.4 版本号、notes 与版本索引） |
| 触发 | push tag `v1.0.4` |
| 结论 | **success**，job 耗时 47 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面另含 `Set up job`、3 个 `Post` 步骤与 `Complete job`，共 16 行，均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.0.4` 并写入 `$GITHUB_OUTPUT` | ✅ |
| `verify tag matches mod version` | 标签 `v1.0.4` 去前缀后与版本 `1.0.4` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.0.4` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.0.4.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.0.4` 开头（1,282 字符），与仓库内 notes 逐字一致，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.0.4.jar`（569,837 字节）、`tweakify-mod-1.0.4-sources.jar`（415,124 字节）。

同时 main 分支 push 触发的 `build.yml`（run `43606035408`）同为 success。

> 备注：本次 `git push origin main` 首次失败（`Empty reply from server`），tag 推送成功后再补推 main；
> tag 指向的提交已包含 notes，Release 正文未受影响。

## 验证记录：v1.0.5 发布

本次无 `release.yml` 改动，版本一致性校验链与 notes 机制按既有流程再次通过：

| 项 | 值 |
| --- | --- |
| Run ID | `43611085835` |
| 对应提交 | `23d8fd7`（`v1.0.5` 标签提交；含 1.0.5 版本号、notes 与版本索引） |
| 触发 | push tag `v1.0.5` |
| 结论 | **success**，job 耗时 34 秒（run 36 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面另含 `Set up job`、3 个 `Post` 步骤与 `Complete job`，共 16 行，均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.0.5` 并写入 `$GITHUB_OUTPUT` | ✅ |
| `verify tag matches mod version` | 标签 `v1.0.5` 去前缀后与版本 `1.0.5` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.0.5` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.0.5.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.0.5` 开头（962 字符），与仓库内 notes 逐字一致，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.0.5.jar`（571,148 字节）、`tweakify-mod-1.0.5-sources.jar`（416,422 字节）。

同时 main 分支 push 触发的 `build.yml`（run `43610999806`）同为 success。

> 备注：本次 `git push origin main` 连续失败 8 次（`Connection was reset` / `Failed to connect` / `Empty reply`，含 HTTP/1.1 尝试），
> 第 9 次成功；tag 推送重试 1 次。GitHub 443 服务间歇性不可用，不影响版本一致性校验。
>
> v1.0.5 发布后对 notes 的措辞修正（状态管理分述与耗时口径）已用 `gh release edit v1.0.5 --notes-file docs/release-notes/v1.0.5.md` 同步线上；
> 重跑该标签的 release 工作流会用 tag 提交中的旧版正文覆盖，届时需重新 edit。

## 验证记录：v1.0.6 发布

本次无 `release.yml` 改动，版本一致性校验链与 notes 机制按既有流程再次通过；本次同时升级 Fabric Loader 到 0.20.1：

| 项 | 值 |
| --- | --- |
| Run ID | `43625965816` |
| 对应提交 | `54bbfd1`（`v1.0.6` 标签提交；含 notes 与版本索引；Loader 0.20.1 与版本号在父提交 `e9cffbf`） |
| 触发 | push tag `v1.0.6` |
| 结论 | **success**，job 耗时 49 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面另含 `Set up job`、3 个 `Post` 步骤与 `Complete job`，共 16 行，均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.0.6` | ✅ |
| `verify tag matches mod version` | 标签 `v1.0.6` 去前缀后与版本 `1.0.6` 一致 | ✅ |
| `build` | Fabric Loader 0.20.1 依赖解析与全量测试通过 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.0.6` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.0.6.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.0.6` 开头（1,004 字符），与仓库内 notes 逐字一致，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.0.6.jar`（571,149 字节）、`tweakify-mod-1.0.6-sources.jar`（416,422 字节）。

同时 main 分支 push 触发的 `build.yml`（run `43625946723`）同为 success。

## 验证记录：v1.0.7 发布

本次无 `release.yml` 改动；版本一致性校验链与 notes 机制按既有流程再次通过（首发为功能扩展版本，新增 34 个配置项）：

| 项 | 值 |
| --- | --- |
| Run ID | `43640805357` |
| 对应提交 | `735bbbc`（`v1.0.7` 标签提交；含 1.0.7 版本号、notes 与版本索引） |
| 触发 | push tag `v1.0.7` |
| 结论 | **success**，job 耗时 59 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面另含 `Set up job`、3 个 `Post` 步骤与 `Complete job`，共 16 行，均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.0.7` | ✅ |
| `verify tag matches mod version` | 标签 `v1.0.7` 去前缀后与版本 `1.0.7` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.0.7` 与版本一致（本地同步核对过） | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.0.7.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.0.7` 开头（2,902 字符），与仓库内 notes 逐字一致，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.0.7.jar`（636,499 字节）、`tweakify-mod-1.0.7-sources.jar`（474,293 字节）。

同时 main 分支 push 触发的 `build.yml`（run `43640792189`）同为 success。

> 备注：本次 `git push origin main` 直连连续失败 7 次（`Empty reply from server`），
> 改用本地代理 `-c http.proxy=http://127.0.0.1:26561` 后首次成功；tag 推送同样走代理。

## 验证记录：v1.0.8 发布

本次无 `release.yml` 改动；版本一致性校验链与 notes 机制按既有流程再次通过（定位栏与参考实现对齐的收尾版本，含配置版本 3 → 4 迁移）：

| 项 | 值 |
| --- | --- |
| Run ID | `43642263037` |
| 对应提交 | `8c9818c`（`v1.0.8` 标签提交；含 1.0.8 版本号、notes 与版本索引） |
| 触发 | push tag `v1.0.8` |
| 结论 | **success**，job 耗时 52 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面另含 `Set up job`、3 个 `Post` 步骤与 `Complete job`，共 16 行，均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.0.8` | ✅ |
| `verify tag matches mod version` | 标签 `v1.0.8` 去前缀后与版本 `1.0.8` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.0.8` 与版本一致（本地同步核对过） | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.0.8.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.0.8` 开头（1,076 字符），与仓库内 notes 逐字一致，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.0.8.jar`（640,361 字节）、`tweakify-mod-1.0.8-sources.jar`（477,208 字节）。

同时 main 分支 push 触发的 `build.yml`（run `43642250116`）同为 success。

> 备注：本次沿用本地代理 `-c http.proxy=http://127.0.0.1:26561`，main 与标签均首次推送成功。

## 验证记录：v1.1.0 发布

本次无 `release.yml` 改动；版本一致性校验链与 notes 机制按既有流程再次通过（七轮子设置补齐与全局开关审计）：

| 项 | 值 |
| --- | --- |
| Run ID | `43738777693` |
| 对应提交 | `2262ee0`（`v1.1.0` 标签提交；含 1.1.0 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.0` |
| 结论 | **success**，job 耗时 46 秒（run 50 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.0` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.0` 去前缀后与版本 `1.1.0` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.0` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.0.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文与仓库内 notes 逐字一致（1,733 字符），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.0.jar`（720,879 字节）、`tweakify-mod-1.1.0-sources.jar`（545,187 字节）。

同时 main 分支 push 触发的 `build.yml`（run `43738760447`）同为 success。

> 备注：本次运行仍使用 `action-gh-release@v2`，Actions 出现 Node.js 20 弃用注解；发布后已将 action 升级到
> `@v3`（v3.0.4，`runs.using: node24`，提交 `414f1ec`），inputs 与 permissions 兼容，下一次标签发布验证该注解消失。
> 升级后的 main 构建（run `43741195244`）为 success。

## 验证记录：v1.1.1 发布

本次无 `release.yml` 改动；首次验证 `action-gh-release@v3`（Node.js 24），也是 12 项原版修复与 T5 缓存的集中发布：

| 项 | 值 |
| --- | --- |
| Run ID | `44158909471` |
| 对应提交 | `06d7639`（`v1.1.1` 标签提交；含 1.1.1 版本号、notes 与探针台账） |
| 触发 | push tag `v1.1.1` |
| 结论 | **success**，job 耗时 59 秒（run 1 分 04 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.1` 去前缀后与版本 `1.1.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.1` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文与仓库内 notes 逐字一致（2,576 字节），含 compare 链接；使用 `action-gh-release@v3` | ✅ |

产物：`tweakify-mod-1.1.1.jar`（779,451 字节）、`tweakify-mod-1.1.1-sources.jar`（584,196 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44158881891`）同为 success。

> 备注：本次 main 与标签均通过本地代理首次推送成功；release 页面正文在 PowerShell 控制台显示为乱码属于终端解码问题，GitHub API 读取的正文与仓库 notes 完全一致。

## 验证记录：v1.1.2 发布

本次为 1.1.1 启动崩溃的热修复版本，同时纳入 MC-8187；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44341351180` |
| 对应提交 | `4dc78bc`（`v1.1.2` 标签提交；含 1.1.2 版本号与 notes） |
| 触发 | push tag `v1.1.2` |
| 结论 | **success**，job 耗时 1 分 12 秒（run 1 分 16 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.2` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.2` 去前缀后与版本 `1.1.2` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.2` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.2.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文与仓库内 notes 逐字一致（1,275 字节），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.2.jar`（782,023 字节）、`tweakify-mod-1.1.2-sources.jar`（586,682 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44341330348`）同为 success。

> 备注：v1.1.1 的启动崩溃由客户端 Mixin 配置缺少 `mixinextras.minVersion` 导致；1.1.2 已在配置中声明 `0.5.5` 并新增 `MixinConfigTest`。

## 验证记录：v1.1.3 发布

本次为平滑滚动与搜索高亮的功能版本（配置界面 / 创造物品栏 / 聊天栏 / Mod Menu），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44505264128` |
| 对应提交 | `3976a30`（`v1.1.3` 标签提交；含 1.1.3 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.3` |
| 结论 | **success**，job 耗时 1 分 06 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.3` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.3` 去前缀后与版本 `1.1.3` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.3` 与版本一致（本地同步核对过） | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.3.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.3` 开头（36 行），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.3.jar`（817,086 字节）、`tweakify-mod-1.1.3-sources.jar`（620,480 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44505056428`，1 分 13 秒）同为 success。

> 备注：本次 main（`99be866..3976a30`）与标签均通过本地代理 `-c http.proxy=http://127.0.0.1:26561` 首次推送成功；
> 本地构建的 jar 体积（821,265 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。

## 验证记录：v1.1.4 发布

本次为配置与存档收藏系统的功能版本，并包含全部配置项名称优化与三语言同步；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44590104794` |
| 对应提交 | `03fa393`（`v1.1.4` 标签提交；含 1.1.4 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.4` |
| 结论 | **success**，job 耗时 53 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.4` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.4` 去前缀后与版本 `1.1.4` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.4` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.4.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.4` 开头（33 行），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.4.jar`（845,425 字节）、`tweakify-mod-1.1.4-sources.jar`（643,266 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44590074970`，约 57 秒）同为 success。

> 备注：本次 main（`82de0fe..03fa393`）与标签均通过本地代理 `-c http.proxy=http://127.0.0.1:26561` 推送成功；
> 本地构建的 jar 体积（849,656 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。

## 验证记录：v1.1.5 发布

本次为窄窗口下配置界面收藏星与重置按钮重叠的补丁修复，`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44593915842` |
| 对应提交 | `ac46309`（`v1.1.5` 标签提交；含 1.1.5 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.5` |
| 结论 | **success**，job 耗时 1 分 05 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.5` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.5` 去前缀后与版本 `1.1.5` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.5` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.5.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.5` 开头（23 行），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.5.jar`（845,419 字节）、`tweakify-mod-1.1.5-sources.jar`（643,389 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44593884529`，约 1 分 05 秒）同为 success。

> 备注：本次 main（`7b05164..ac46309`）与标签均通过本地代理 `-c http.proxy=http://127.0.0.1:26561` 推送成功；
> 本地构建的 jar 体积（849,650 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。

## 验证记录：v1.1.6 发布

本次为技术债台账复查与归档的维护版本（无运行时行为变更），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44597167936` |
| 对应提交 | `71ced4c`（`v1.1.6` 标签提交；含 1.1.6 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.6` |
| 结论 | **success**，job 耗时 1 分 03 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.6` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.6` 去前缀后与版本 `1.1.6` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.6` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.6.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.6` 开头（23 行），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.6.jar`（845,419 字节）、`tweakify-mod-1.1.6-sources.jar`（643,389 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44597142672`，约 1 分 20 秒）同为 success。

> 备注：本次 main（`8035492..71ced4c`）与标签均通过本地代理 `-c http.proxy=http://127.0.0.1:26561` 推送成功；
> 本地构建的 jar 体积（849,650 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。

## 验证记录：v1.1.7 发布

本次为测试基础设施维护版本（T4 升级为 Fabric Loader 真实 Mixin 集成测试，无运行时行为变更），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44721714448` |
| 对应提交 | `2c1fed4`（`v1.1.7` 标签提交；含 1.1.7 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.7` |
| 结论 | **success**，job 耗时 1 分 15 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.7` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.7` 去前缀后与版本 `1.1.7` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.7` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.7.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.7` 开头（25 行），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.7.jar`（845,484 字节）、`tweakify-mod-1.1.7-sources.jar`（643,544 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44721694211`，约 1 分 21 秒）同为 success，CI 中 `loaderTest` 集成用例同步通过。

> 备注：本次 main（`2d8cb87..2c1fed4`）与标签均通过本地代理 `-c http.proxy=http://127.0.0.1:26561` 推送成功；
> 本地构建的 jar 体积（849,715 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。

## 验证记录：v1.1.8 发布

本次为功能与性能版本（存档游玩时长、不死图腾背包生效、更好的药水显示、T6 异步优化），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44851579836` |
| 对应提交 | `7b52ba0`（`v1.1.8` 标签提交；含 1.1.8 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.8` |
| 结论 | **success**，job 耗时 1 分 0 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.8` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.8` 去前缀后与版本 `1.1.8` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.8` 与版本一致（本地同步核对过） | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.8.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.8` 开头（931 字符），与仓库内 notes 逐字一致，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.8.jar`（871,417 字节）、`tweakify-mod-1.1.8-sources.jar`（661,777 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44851562899`）同为 success。

> 备注：本次 main（`97b2127..7b52ba0`）与标签均通过本地代理 `-c http.proxy=http://127.0.0.1:26561` 推送成功；
> Release 正文通过 GitHub API 以 UTF-8 复核，931 字符与仓库 notes 完全一致；PowerShell 控制台直接显示中文乱码属终端解码问题。
>
> 发布后修正：`514bf37` 删除存档游玩时长条目误植的过滤/配色描述、修正「双向锚点」措辞，并已用
> `gh release edit v1.1.8 --notes-file docs/release-notes/v1.1.8.md` 同步线上；修正后正文仍为 931 字符并与仓库 notes 一致。

## 验证记录：v1.1.9 发布

本次为工程化维护版本（测试/门禁加固、配置类拆分、T3/T5/T6 首轮采样，无功能与配置字段变更），
`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44864038913` |
| 对应提交 | `b6a1bad`（`v1.1.9` 标签提交；含 1.1.9 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.9` |
| 结论 | **success**，job 耗时 1 分 24 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.9` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.9` 去前缀后与版本 `1.1.9` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.9` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.9.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.9` 开头（1043 字符），与仓库内 notes 逐字一致 | ✅ |

产物：`tweakify-mod-1.1.9.jar`（882,421 字节）、`tweakify-mod-1.1.9-sources.jar`（672,208 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44864032983`）同为 success。

> 备注：本次 main（`aca7f63..b6a1bad`）与标签均通过本地代理
> `-c http.proxy=http://127.0.0.1:26561` 推送成功；Dependabot 首次运行随本次推送触发，
> 已开 4 个 PR（JUnit 5.13.4→6.1.3、junit-platform-launcher 1.13.4→6.1.3、
> gradle-wrapper 9.7.1→9.9.1、GitHub Actions 分组），均需人工评估后再决定是否合并。

## 验证记录：v1.1.9.1 发布

本次为 1.1.9 的补丁版本（定位栏头像 Mixin 签名修复 + T3/T5 降负），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44909070154` |
| 对应提交 | `31a47d3`（`v1.1.9.1` 标签提交；含 1.1.9.1 版本号、notes 与版本索引） |
| 触发 | push tag `v1.1.9.1` |
| 结论 | **success**，job 耗时 62 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.1.9.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.1.9.1` 去前缀后与版本 `1.1.9.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.1.9.1` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.1.9.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.1.9.1` 开头（617 字符），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.1.9.1.jar`（883,662 字节）、`tweakify-mod-1.1.9.1-sources.jar`（672,509 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44908958806`）为 success。

## 验证记录：v1.2.0 发布

本次为显示标签、范围可视化、F2/F9 截图与告示牌优化的功能版本，`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44970955635` |
| 对应提交 | `dc371f2`（`v1.2.0` 标签提交；含 1.2.0 版本号、notes 与版本索引） |
| 触发 | push tag `v1.2.0` |
| 结论 | **success**，job 耗时 1 分 21 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.0` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.0` 去前缀后与版本 `1.2.0` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.0` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.0.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.2.0` 开头，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.0.jar`（943,167 字节）、`tweakify-mod-1.2.0-sources.jar`（712,088 字节）。

> 备注：本地构建的 jar 体积（947,851 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。

## 验证记录：v1.2.0.1 发布

本次为 1.2.0 的补丁版本（聊天截图卡片不渲染与错位修复、卡片两行布局），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `44978178518` |
| 对应提交 | `407c91b`（`v1.2.0.1` 标签提交；含 1.2.0.1 版本号、notes 与版本索引） |
| 触发 | push tag `v1.2.0.1` |
| 结论 | **success**，job 耗时 1 分 12 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.0.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.0.1` 去前缀后与版本 `1.2.0.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.0.1` 与版本一致（本地同步核对过） | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.0.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.2.0.1` 开头，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.0.1.jar`（944,647 字节）、`tweakify-mod-1.2.0.1-sources.jar`（713,670 字节）。

同时 main 分支 push 触发的 `build.yml`（run `44978169835`，1 分 23 秒）同为 success。

> 备注：main 与标签直连推送首次成功，无需代理；本地构建 jar 为 949,374 字节，与 CI 产物差异属打包时间戳差异，不影响版本校验。

## 验证记录：v1.2.1 发布

本次为功能版本（手持物品信息、背包快捷右键与 80 余个配置子项），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `45223275659` |
| 对应提交 | `5d5e880`（`v1.2.1` 标签提交；含 1.2.1 版本号、notes、README 与全部功能改动） |
| 触发 | push tag `v1.2.1` |
| 结论 | **success**，job 耗时 1 分 30 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.1` 去前缀后与版本 `1.2.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.1` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.2.1` 开头，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.1.jar`（1,054,447 字节）、`tweakify-mod-1.2.1-sources.jar`（797,540 字节）。

同时 main 分支 push 触发的 `build.yml`（run `45223260750`）同为 success。

> 备注：本次 main 与标签均直连推送首次成功，无需代理；本地构建的 jar 体积（1,059,488 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。
> PowerShell 控制台直接显示 Release 中文正文为乱码属终端解码问题，正文由 `body_path` 从仓库 notes 读取。

## 验证记录：v1.2.2 发布

本次为功能收尾版本（区块中心、物品数量缩放、创造飞行穿墙、MC-19830、更好的进度与定位栏），`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `45443253247` |
| 对应提交 | `c922fd1`（`v1.2.2` 标签提交；含 1.2.2 版本号、notes、文档与全部收尾改动） |
| 触发 | push tag `v1.2.2` |
| 结论 | **success**，job 耗时 1 分 35 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.2` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.2` 去前缀后与版本 `1.2.2` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.2` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.2.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.2.2` 开头，含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.2.jar`（1,094,129 字节）、`tweakify-mod-1.2.2-sources.jar`（827,608 字节）。

同时 main 分支 push 触发的 `build.yml`（run `45443229753`）同为 success。

> 备注：本次 main 与标签均直连推送首次成功，无需代理；本地构建的 jar 体积（1,098,988 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。

## 验证记录：v1.2.3 发布

本次为功能版本（禁用实验性提示、禁用潜行名字、聊天消失进度条、进度界面平滑滚动与 8 项长矛修复），并同步更新模组介绍；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `45660521279` |
| 对应提交 | `1666163`（`v1.2.3` 标签提交；含 1.2.3 版本号、notes、README、模组介绍与版本索引） |
| 触发 | push tag `v1.2.3` |
| 结论 | **success**，job 耗时 1 分 15 秒（run 1 分 19 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.3` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.3` 去前缀后与版本 `1.2.3` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.3` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.3.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.2.3` 开头，与仓库内 notes 逐字一致（1,059 字符），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.3.jar`（1,121,607 字节）、`tweakify-mod-1.2.3-sources.jar`（851,312 字节）。

同时 main 分支 push 触发的 `build.yml`（run `45660496498`，1 分 09 秒）同为 success。

> 备注：本次 main 与标签均直连推送首次成功，无需代理；本地构建的 jar 体积（1,126,661 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。
> Release 正文已通过固定 IP 的 GitHub API 以 UTF-8 复核，与仓库 notes 完全一致；PowerShell 控制台直接显示中文乱码属终端解码问题。

## 验证记录：v1.2.4 发布

本次为功能版本（辅助方块选区、聊天签名隐藏、自定义游戏图标，以及配置搜索父子项修复与「更好的方块放置」分组整理）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `45857105733` |
| 对应提交 | `221e9ba`（`v1.2.4` 标签提交；含 1.2.4 版本号、notes、README、版本索引与全部功能改动） |
| 触发 | push tag `v1.2.4` |
| 结论 | **success**，job 耗时 1 分 22 秒（run 1 分 26 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.4` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.4` 去前缀后与版本 `1.2.4` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.4` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.4.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | 正文以手写标题 `## Tweakify Mod 1.2.4` 开头，与仓库内 notes 逐字一致（953 字符），含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.4.jar`（1,136,508 字节）、`tweakify-mod-1.2.4-sources.jar`（863,991 字节）。

同时 main 分支 push 触发的 `build.yml`（run `45857058805`，1 分 10 秒）同为 success。

> 备注：本次 main 与标签均直连推送首次成功，无需代理；本地构建的 jar 体积（1,141,591 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。
> Release 正文已通过 GitHub CLI 以 UTF-8 复核，与仓库 notes 完全一致；PowerShell 控制台直接显示中文乱码属终端解码问题。

## 验证记录：v1.2.6 发布

本次为功能版本（日志清理、丢弃确认、启动时间，以及退出保存异步化与慢盘超时兜底）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46020171406` |
| 对应提交 | `9322d05`（`v1.2.6` 标签提交；含 1.2.6 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.2.6` |
| 结论 | **success**，job 耗时 1 分 9 秒（run 1 分 13 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.6` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.6` 去前缀后与版本 `1.2.6` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.6` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.6.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文使用手写 notes | ✅ |

产物：`tweakify-mod-1.2.6.jar`（1,161,535 字节）、`tweakify-mod-1.2.6-sources.jar`（883,971 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46020161126`，1 分 26 秒）同为 success。

> 备注：本地构建 jar 体积（1,166,938 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。Release 正文由 `docs/release-notes/v1.2.6.md` 提供，与仓库内文件一致。

## 验证记录：v1.2.7 发布

本次为功能版本（消耗品优化、雕刻书架可视化、禁用玩家盔甲渲染、快速滚动、NBT 自动补全与
更好的盔甲架，以及配置 v5 迁移、旁观者交互与跨维度快照修复）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46079866115` |
| 对应提交 | `d96a91d`（`v1.2.7` 标签提交；含 1.2.7 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.2.7` |
| 结论 | **success**，job 耗时 1 分 20 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 17 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.7` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.7` 去前缀后与版本 `1.2.7` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.7` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.7.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文使用手写 notes | ✅ |

产物：`tweakify-mod-1.2.7.jar`（1,212,300 字节）、`tweakify-mod-1.2.7-sources.jar`（923,629 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46079849787`，build 1 分 04 秒、Windows compile 49 秒）
同为 success。

> 备注：release 的 `build` 步骤包含服务端 GameTest，与单测一并通过；本地构建 jar 体积
> （1,218,035 字节）与 CI 产物略有差异，属打包时间戳差异，不影响版本校验。
> Release 正文由 `docs/release-notes/v1.2.7.md` 提供，与仓库内文件一致。

## 验证记录：v1.2.7.1 发布

本次为修复版本（盔甲架姿态改用基岩版官方 13 姿势，配置版本 6 自动迁移旧代码）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46160741876` |
| 对应提交 | `978fe89`（`v1.2.7.1` 标签提交；含 1.2.7.1 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.2.7.1` |
| 结论 | **success**，job 耗时 1 分 11 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 17 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.7.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.7.1` 去前缀后与版本 `1.2.7.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.7.1` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.7.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文使用手写 notes | ✅ |

产物：`tweakify-mod-1.2.7.1.jar`（1,214,582 字节）、`tweakify-mod-1.2.7.1-sources.jar`（925,653 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46160730629`，build 1 分 25 秒、Windows compile 1 分 21 秒）
同为 success。

> 备注：release 的 `build` 步骤包含服务端 GameTest，与单测一并通过；本地构建 jar 体积与 CI 产物
> 略有差异，属打包时间戳差异，不影响版本校验。
> Release 正文由 `docs/release-notes/v1.2.7.1.md` 提供，与仓库内文件一致。

## 验证记录：v1.2.7.2 发布

本次为修复版本（姿态预设 null 迁移防护、旧代码规范化与 13 姿势全量测试/文档补齐）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46162881997` |
| 对应提交 | `3351f16`（`v1.2.7.2` 标签提交；含 1.2.7.2 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.2.7.2` |
| 结论 | **success**，job 耗时 1 分 17 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 17 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.7.2` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.7.2` 去前缀后与版本 `1.2.7.2` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.7.2` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.7.2.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文使用手写 notes | ✅ |

产物：`tweakify-mod-1.2.7.2.jar`（1,214,636 字节）、`tweakify-mod-1.2.7.2-sources.jar`（925,830 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46162876077`，build 1 分 10 秒、Windows compile 59 秒）
同为 success。

> 备注：release 的 `build` 步骤包含服务端 GameTest，与单测一并通过；本地构建 jar 体积与 CI 产物
> 略有差异，属打包时间戳差异，不影响版本校验。Release 正文由 `docs/release-notes/v1.2.7.2.md` 提供；
> 同时已用 `gh release edit v1.2.7.1 --notes-file docs/release-notes/v1.2.7.1.md` 同步 1.2.7.1 的
> 降级提示与模型层级说明。

## 验证记录：v1.2.8 发布

本次为功能版本（卸载实体、计分板/字幕背景、教学提示、多人游戏警告与复述热键开关）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46169512050` |
| 对应提交 | `125fad3`（`v1.2.8` 标签提交；含 1.2.8 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.2.8` |
| 结论 | **success**，job 耗时 1 分 20 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.8` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.8` 去前缀后与版本 `1.2.8` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.8` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.8.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.2.8` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.8.jar`（1,225,754 字节）、`tweakify-mod-1.2.8-sources.jar`（936,742 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46169507511`，build 1 分 16 秒、Windows compile 59 秒）
同为 success。

> 备注：本次新增卸载实体的 5 个服务端 GameTest（总数 11），release 的 `build` 步骤包含 GameTest，
> 与 979 项单测、2 项 loaderTest 一并通过；本地构建 jar 体积（1,231,589 字节）与 CI 产物差异属打包
> 时间戳差异，不影响版本校验。Release 正文由 `docs/release-notes/v1.2.8.md` 提供。

## 验证记录：v1.2.9 发布

本次为功能版本（收藏系统补齐、宠物伤害与骨粉扩展、提示弹窗开关）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46180575921` |
| 对应提交 | `9d04c6b`（`v1.2.9` 标签提交；含 1.2.9 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.2.9` |
| 结论 | **success**，job 耗时 1 分 22 秒（run 1 分 25 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过**（CI 界面 16 行均通过） |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.9` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.9` 去前缀后与版本 `1.2.9` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.9` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.9.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.2.9` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.9.jar`（1,253,179 字节）、`tweakify-mod-1.2.9-sources.jar`（959,810 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46180570847`，build 1 分 13 秒）同为 success。

> 备注：本次包含收藏星尺寸/颜色与三种样式、来源跳转按实际显示列表定位、收藏子项展开、
> 收藏页快捷键、存档列表收藏开关，以及宠物/骨粉/提示弹窗改动；本地 `gradlew build` 成功
>（单元测试 993 项、loaderTest 2 项、GameTest 11 个）。Release 正文由 `docs/release-notes/v1.2.9.md` 提供。

## 验证记录：v1.2.9.1 发布

本次为补丁版本（收藏星默认样式改为星形纹理）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46235897191` |
| 对应提交 | `2f3ceec`（`v1.2.9.1` 标签提交；含 1.2.9.1 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.2.9.1` |
| 结论 | **success**，job 耗时 1 分 23 秒（run 1 分 26 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.2.9.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.2.9.1` 去前缀后与版本 `1.2.9.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.2.9.1` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.2.9.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.2.9.1` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.2.9.1.jar`（1,253,190 字节）、`tweakify-mod-1.2.9.1-sources.jar`（959,939 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46235891575`，build 1 分 08 秒）同为 success；
前置默认样式提交 `abfe618` 的 build run `46235693851`（1 分 25 秒）也已通过。

> 备注：本补丁将新配置的默认 `favoriteStarStyle` 从 `star` 改为 `star_texture`，
> 并同步 OptionList 默认项与 `fromCode` 回退；已保存该字段的配置保持原值，不覆盖用户选择。
> 本地 `gradlew build` 成功（单元测试 993 项、loaderTest 2 项、GameTest 11 个）。

## 验证记录：v1.3.0 发布

本次为功能版本（右键收割、更好的条目选择器、更好的指令了解、更好的聊天框与聊天子设置迁移）；
`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46275688613` |
| 对应提交 | `1cd07a2`（`v1.3.0` 标签提交；含 1.3.0 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.3.0` |
| 结论 | **success**，job 耗时 1 分 28 秒（run 1 分 59 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.0` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.0` 去前缀后与版本 `1.3.0` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.0` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.0.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.0` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.0.jar`（1,325,126 字节）、`tweakify-mod-1.3.0-sources.jar`（1,005,849 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46275682022`，Windows compile 1 分 09 秒、build 1 分 12 秒）同为 success；
功能提交 `6c4dafe` 的 build run `46275527387` 被后续发布推送取消（正常）。

> 备注：本次新增右键收割（掉落扣种补种、锄头等级范围、饥饿/经验结算）、
> 更好的条目选择器（图标/搜索/实体预览）、更好的指令了解（补全右侧用法）与更好的聊天框
> （时间戳/头像/重复压缩/历史上限），并把聊天框内容记忆、消失进度条、聊天文字框选
> 迁移为更好的聊天框子设置。本地 `gradlew build -PskipGameTest` 成功（单元测试 1032 项、
> loaderTest 2 项）。Release 正文由 `docs/release-notes/v1.3.0.md` 提供。

## 验证记录：v1.3.0.1 发布

本次为补丁版本（v1.3.0 新功能的两轮性能优化，行为不变）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46285936499` |
| 对应提交 | `e2d2322`（`v1.3.0.1` 标签提交；含 1.3.0.1 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.3.0.1` |
| 结论 | **success**，job 耗时 1 分 22 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.0.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.0.1` 去前缀后与版本 `1.3.0.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.0.1` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.0.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.0.1` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.0.1.jar`（1,328,155 字节）、`tweakify-mod-1.3.0.1-sources.jar`（1,007,422 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46285932036`，Windows compile 49 秒、build 1 分 09 秒）同为 success；
性能优化提交 `64e957b` 的 build run `46285210056` 也已通过。

> 备注：本补丁为两轮性能优化（右键收割提前退出与偏移表缓存、选择器惰性索引、
> 聊天状态合并与头像缓存、压缩刷新节流与原始文本缓存），行为不变。
> 本地 `gradlew test` 与 `gradlew loaderTest` 全部通过。Release 正文由 `docs/release-notes/v1.3.0.1.md` 提供。

## 验证记录：v1.3.0.2 发布

本次为补丁版本（重复消息压缩的渲染兜底刷新修复）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46292703956` |
| 对应提交 | `03f9b04`（`v1.3.0.2` 标签提交；含 1.3.0.2 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.3.0.2` |
| 结论 | **success**，job 耗时 1 分 18 秒 |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.0.2` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.0.2` 去前缀后与版本 `1.3.0.2` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.0.2` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.0.2.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.0.2` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.0.2.jar`（1,328,257 字节）、`tweakify-mod-1.3.0.2-sources.jar`（1,007,594 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46292689711`，Windows compile 59 秒、build 1 分 24 秒）同为 success；
修复提交 `7669f33` 的 build run `46292099248` 也已通过。

> 备注：本补丁在 `ChatComponentDecorRenderMixin` 的渲染 HEAD（`require = 1`）里兜底消费
> 压缩刷新请求，避免 `tick` 注入失效时重复消息次数不刷新；正常路径仅多一次布尔检查。
> 探针统计不变（100/103/75/69）。本地 `gradlew test` 与 `gradlew loaderTest` 全部通过。

## 验证记录：v1.3.1 发布

本次为性能收尾版本（HUD、配置界面与 Mixin 热路径每帧开销优化，显示范围与逐帧输出不变）；`release.yml` 无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46726574982` |
| 对应提交 | `393eaeb`（`v1.3.1` 标签提交；含 1.3.1 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.3.1` |
| 结论 | **success**（job 耗时 1 分 26 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.1` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.1` 去前缀后与版本 `1.3.1` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.1` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.1.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.1` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.1.jar`（1,346,858 字节）、`tweakify-mod-1.3.1-sources.jar`（1,022,382 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46726547895`，Windows compile 55 秒、build 1 分 15 秒）同为 success。

> 备注：本版本为纯性能收尾（HUD/配置界面/进度界面/创造栏与 Mixin 热路径的缓存、分配与反射清理），
> 显示范围与逐帧输出保持不变；探针统计不变（100/103/75/69）。本地 `gradlew test`（170 类）
> 与 `gradlew loaderTest`（2 类）全部通过。

## 验证记录：v1.3.2 发布

本次为功能版本（聊天框上移、可拖动资源包）与 26.3 鼠标左键判定 / 拖动触发修复；`release.yml` 自 v1.3.1 起无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `46927597224` |
| 对应提交 | `665b1c4`（`v1.3.2` 标签提交；含 1.3.2 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.3.2` |
| 结论 | **success**（job 耗时 1 分 04 秒，run 1 分 08 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.2` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.2` 去前缀后与版本 `1.3.2` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.2` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.2.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.2` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.2.jar`（1,357,779 字节）、`tweakify-mod-1.3.2-sources.jar`（1,034,569 字节）。

同时 main 分支 push 触发的 `build.yml`（run `46927578080`，Windows compile 与 build 均 1 分 03 秒，run 1 分 07 秒）同为 success。

> 备注：本版本新增 `chatRaise`（聊天框上移）与 `draggableResourcePacks`（可拖动资源包），并修复
> 26.3 `MouseButtonEvent.isLeft()` 误判导致的拖动 / 框选失效；探针统计不变。本地 `gradlew test`（172 类）、
> `gradlew loaderTest`（3 类）与 `gradlew build -PskipGameTest` 全部通过。

## 验证记录：v1.3.3 发布

本次为功能版本（高亮预设编辑器重构、内嵌实体选择器、图形/Tab 补全、配置 V7 迁移），并修复配置档案编辑器重复模糊崩溃；`release.yml` 自 v1.3.1 起无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `47633945939` |
| 对应提交 | `f2f4992`（`v1.3.3` 标签提交；含 1.3.3 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.3.3` |
| 结论 | **success**（job 耗时 1 分 28 秒，run 1 分 39 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.3` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.3` 去前缀后与版本 `1.3.3` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.3` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.3.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.3` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.3.jar`（1,403,225 字节）、`tweakify-mod-1.3.3-sources.jar`（1,063,521 字节）。

同时 main 分支 push 触发的 `build.yml`（run `47633930812`，Windows compile 1 分 07 秒、build 1 分 32 秒，run 2 分 29 秒）同为 success。

> 备注：本版本将固定三预设重构为可自由增删排序的高亮预设列表，编辑页内嵌实体选择器并保留图形选择器与 Tab 补全；
> 配置升级到 V7，旧主配置与配置档案均迁移到 `highlightPresets`。本地 `gradlew test`（175 类、1079 例）、
> `gradlew loaderTest`（3 类、4 例）与完整 `gradlew build`（含 GameTest）全部通过。

## 验证记录：v1.3.5 发布

本次为修复与优化版本（Jade 兼容布局偏差与断线清理并发修复、物品收藏与 Jade 折行缓存优化、Jade 兼容基准依赖）；
`release.yml` 自 v1.3.1 起无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `49355980721` |
| 对应提交 | `ebaf4b6`（`v1.3.5` 标签提交；含 1.3.5 版本号、notes、README、版本索引） |
| 触发 | push tag `v1.3.5` |
| 结论 | **success**（job 耗时 1 分 56 秒，run 2 分 00 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.5` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.5` 去前缀后与版本 `1.3.5` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.5` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.5.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.5` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.5.jar`（1,441,300 字节）、`tweakify-mod-1.3.5-sources.jar`（1,096,230 字节）。

同时 main 分支 push 触发的 `build.yml`（run `49355949820`，Windows compile 1 分 31 秒、build 1 分 41 秒，run 1 分 45 秒）同为 success。

> 备注：本版本修复 Jade 与 TAB 列表兼容的页眉/页脚折行宽度、80 人上限与空组件 1px 边界，并将断线清理统一迁到客户端线程
> （待清理标记 + tick/JOIN/停止同步兜底，覆盖 dropAllTasks 清空队列）；物品收藏匹配不再复制 ItemStack，收藏存储改为
> 单个 volatile 不可变快照无锁读取；新增 Jade `26.3.5+fabric` 可选依赖与注入点静态校验。本地 `gradlew test`
> （181 类、1108 例）、`gradlew loaderTest`（3 类、4 例）与完整 `gradlew build`（含 GameTest 11 项）全部通过。

## 验证记录：v1.3.6 发布

本次为功能版本（陶罐取物、共享坐标、指令注释与聊天元数据/安全修复）；`release.yml` 自 v1.3.1 起无改动：

| 项 | 值 |
| --- | --- |
| Run ID | `50098173673` |
| 对应提交 | `2686519`（`v1.3.6` 标签提交；含 1.3.6 版本号、notes、版本索引） |
| 触发 | push tag `v1.3.6` |
| 结论 | **success**（job 耗时 1 分 20 秒，run 1 分 22 秒） |
| 步骤结果 | `release.yml` 定义的 **11 个步骤全部通过** |

关键验证点：

| 步骤 | 验证内容 | 结果 |
| --- | --- | --- |
| `resolve mod version` | 从 `gradle.properties` 解析出 `1.3.6` | ✅ |
| `verify tag matches mod version` | 标签 `v1.3.6` 去前缀后与版本 `1.3.6` 一致 | ✅ |
| `verify jar mod version` | jar 内 `fabric.mod.json` 的 `1.3.6` 与版本一致 | ✅ |
| `resolve release notes` | 找到非空的 `docs/release-notes/v1.3.6.md`，`body_path` 生效 | ✅ |
| `create GitHub Release` | Release 已创建（非 draft / 非 prerelease），正文以手写标题 `## Tweakify Mod 1.3.6` 开头并含 compare 链接 | ✅ |

产物：`tweakify-mod-1.3.6.jar`（1,606,787 字节）、`tweakify-mod-1.3.6-sources.jar`（1,210,910 字节）。

同时 main 分支 push 触发的 `build.yml`（run `50098153423`，Windows compile 59 秒、build 1 分 19 秒，run 1 分 23 秒）同为 success。

> 备注：本版本新增蹲下右键陶罐取物、共享坐标（`{ctp}` 内联分享、`/ctp` 邀请与 `@a/@s` 补全、可信管理员与聊天队列安全加固）以及「更好的指令了解」指令注释（全量指令覆盖与四语言词条），并修复聊天过滤/超长消息/陶罐预测/极窄窗口布局问题。本地 `gradlew test`
> （187 类、1144 例）、`gradlew loaderTest`（3 类、4 例）与完整 `gradlew build`（含 11 项 GameTest）全部通过。

## 已知但决定不改的点

| # | 位置 | 内容 | 不修理由 |
| --- | --- | --- | --- |
| L1 | `release.yml` 的 `find` 行 | ~~`find ... 2>/dev/null` 让 ENOENT 与 EACCES 无法区分~~ **已修（`c1d1a8c`）**：去掉 `2>/dev/null` 并新增 `[ ! -d ]` 预检，拆为「目录不存在」「枚举失败」两条注解 | 已完成，保留作历史记录 |
| L2 | `release.yml` 的 `JAR=$(printf ... \| head -n1)` | ~~保留了管道路径~~ **已修（`5ea1ab9`）**：改为纯 bash 参数展开 `${JAR_LIST%%$'\n'*}`，无子进程、无 SIGPIPE 面 | 已完成，保留作历史记录 |
| L3 | `release.yml` 的 `No main jar found in build/libs` 与 `Version mismatch:` 两条注解 | `No main jar found` 为英文、其余中文；`"version": ""` 的 jar 会归因为 mismatch | 既有文案；空 version 的 jar 现实中不会出现 |
| L4 | `release.yml` 的 `create GitHub Release` | ~~`action-gh-release@v2`（node20）触发 Node.js 20 弃用注解~~ **已修（`414f1ec`）**：升级 v3（v3.0.4，`runs.using: node24`），inputs 与 permissions 兼容 | 已完成，保留作历史记录 |
| H1 | 3 个 Mixin 中的 8 个 `require = 0` 注入点 | **已补齐（58/58）**：`LevelRendererOutlineStyleMixin`×1、`VillagerMixin`×6、`mixin/modmenu/ModsScreenScrollMixin`×1 均已配 `HookProbe` 探针，全仓 58 个注入点 1:1 覆盖 | 已完成，保留作历史记录 |
| H2 | `release.yml` 的 jar 读取分支 | 内容问题的三种原因（无清单/损坏/缺字段）合并为一条注解 | stderr 被刻意收敛；如需细分可改为落临时文件后 `cat` |

## 下次发布清单

1. 提升 `gradle.properties` 的 `version`，同步 README 的版本表；
2. 在 `docs/release-notes/` 写好 `<新标签>.md`，**并先提交推送到 main**；
3. 打 annotated 标签：`git tag -a vX.Y.Z -m "Tweakify Mod X.Y.Z"`；
4. `git push origin vX.Y.Z`；
5. 在 Actions 查看 release 运行：`resolve mod version` → `verify tag matches mod version` → `build` → `verify jar mod version` → `resolve release notes` → `create GitHub Release` 全绿即完成。

## 发版前检查清单

适用于 `a5dd88d` 之后的版本。逐项勾选后即可打标签；发现不适用或已失效的条目，顺手更新本节。

### 一、版本与文档（打标签前完成）

- [ ] `gradle.properties` 的 `version` 改为新版本号；
- [ ] `README.md` 版本表同步（`| Tweakify Mod | X.Y.Z |`）；
- [ ] `docs/release-notes/vX.Y.Z.md`：一句话概述 → 按改动主题分节（如 性能 / 测试 / 兼容性 / 构建与发布）→ 末尾 `compare/v上一个...vX.Y.Z` 链接；
- [ ] 若本次改了 Fabric Loader 或依赖版本：同步 `gradle.properties`、`src/main/resources/fabric.mod.json` 的 `depends` 与 README 环境要求表（v1.0.6 的三处同步即此情形）；
- [ ] 若本次改了 Mixin 注入点：`docs/mixin-probes.md` 的覆盖数、字段数、基线一并同步。

### 二、时序（最容易踩的坑）

- [ ] notes 必须在**打标签之前**合入 main——tag 触发时 checkout 的是 tag 指向的提交，晚于 tag 的 notes 不会被看到；
- [ ] 顺序：改版本号 + notes → 提交推送 main → 打 annotated 标签 → 推送标签 → 等 CI。

### 三、CI 首次验证

> `c1d1a8c` 之后的 CI 改动（6 类归因、参数展开取首行、无 head 预检）已在 v1.0.3 发布中首次生效并通过
> （run `43543826316`，详见「验证记录」）；后续发布按本节逐项核对即可。

- [ ] 6 类归因首次生效：正常构建下不会触发枚举失败分支，确认步骤名与顺序与本文档一致即可；
- [ ] 参数展开取首行（`${JAR_LIST%%$'\n'*}`）与无 head 预检通过；
- [ ] `verify tag matches mod version` 日志中 `tag_version` 与 `gradle_version` 一致；
- [ ] `verify jar mod version` 日志中 `jar_version` 等于版本号。

### 四、发布后核对

- [ ] Release 正文以手写标题 `## Tweakify Mod X.Y.Z` 开头（非自动生成的 Full Changelog 单行）；
- [ ] 产物：`tweakify-mod-X.Y.Z.jar` + `sources.jar`，文件名与版本一致；
- [ ] 更新本文档：基线锚点 → main 上最后一次修改 `release.yml` 的提交；「验证记录」追加本次 run 的 ID / 耗时 / 步骤结果 / 产物大小；
- [ ] release 运行无 Node.js 20 弃用注解（`action-gh-release` v3 / node24）；
- [ ] 若本次改动了 `release.yml`：核对 6 类表与注解文本；
- [ ] 「已知不改」清单：L3/H2 仍在，若触及 jar 读取分支可顺带处理 H2。

### 备注

- 打标签用 annotated（`git tag -a`），消息格式 `Tweakify Mod X.Y.Z`；
- 推送遇到 `Connection was reset` 时重试即可（本仓库多次出现，通常 2–3 次内成功）；
- 提交信息文件用 Write 工具生成，避免 PowerShell `Set-Content -Encoding UTF8` 引入 BOM。

## 相关文件

| 文件 | 作用 |
| --- | --- |
| `.github/workflows/release.yml` | 发布流水线本体 |
| `docs/release-notes/README.md` | 发布说明文件的命名与提交时序约定 |
| `docs/release-notes/v1.0.1.md` | 1.0.1 的发布正文 |
| `gradle.properties` | `version` 单一来源（标签与 jar 都以它为准） |
| `docs/tech-debt.md` | 技术债台账（测试覆盖与性能取舍类，T1–T4；条目状态以该文件为准） |
| `docs/t3-profiler-checklist.md` | T3 实机 profiler 采集与判定（T1 复用其 A/B/C 场景） |
