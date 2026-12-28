# UNO · Paper 插件版

把 Fabric 模组 [zbx1425/minopp](https://github.com/zbx1425/minopp)（Minecraft 里的 UNO 牌桌，原项目名 minopp）移植为**纯服务端 Paper 插件**
仅需要客户端安装材质包即可

## 1.2.1 新内容

- **配置文件自动升级**：`config.yml` 顶部新增 `config-version`（当前为 `2`）。插件启动时如果发现配置版本比当前旧，会先把旧文件备份为 `config-backup-v<旧版本>.yml`，再用新版模板重写 `config.yml` 并把原来的设置全部带过去（旧版的整包 `resource-pack.url` / `github-url` 会自动换算成按语言模板；`resource-pack.sha1.<language>` 这类自定义项也会保留）；新版本号的配置不会被旧插件改动。
- **+4 / +2 罚抽规则修复**：打出最后一张 `+2` 或 `+4` 时，下家仍会先抽完罚牌再结算胜负；罚抽待结算时不允许用同色 `+2` 抢出，只能按规则叠加抽牌或摸牌。
- **GitHub 备用下载链接改为 `releases/latest`**：不再写死 `v1.2.0`，以后升级版本也能直接回退到最新 Release 的语言包。

## 1.2.0 新内容

- **资源包自动下载（按需单个语言）与回退**：插件 jar 不再内嵌资源包（约 268KB）。启动时按 `resource-pack.language`（默认 `auto`，跟随 `language`）**只下载这一个语言**的包 `UNO-ResourcePack-<language>.zip`（每个约 3MB）到 `plugins/UNO/` 并校验 SHA-1（已有且校验通过则复用），不会下载全部语言；下载失败（例如 OSS 流量用尽）时控制台警告、在线 `uno.admin` 玩家收到带 GitHub 链接的提示，并每 `resource-pack.retry-minutes`（默认 30）分钟重试。玩家客户端报告下载失败（`FAILED_DOWNLOAD` / `INVALID_URL`）时也会收到可点击的 GitHub 下载链接。`resource-pack.send-to-players`（默认 `false`；线上已有 DynamicResourcePack 派发合并包时保持 `false`）决定是否同时由插件主动推包给进服玩家。
- **多语言卡面**：`zh_cn` / `en_us` / `fr_fr` / `de_de` / `ja_jp` / `es_es` 六种语言的牌面文字、动作物品图标与手牌位图字体全部内置；在 `config.yml` 的 `language` 切换。中文词条也独立放在 `lang/zh_cn.txt`。
- **向下兼容**：Paper 1.21.4 ~ 1.21.11 以及 26.1 ~ 26.3（Java 21+）。
- **Folia 支持**：`folia-supported: true`，牌桌 tick 按所在区域调度，传送、背包、菜单点击都切到对应线程。
- **更新提醒**：`update-check.enabled`（默认 `true`）与 `update-check.interval-minutes`（默认 `30`）。启动后异步访问 GitHub Release，发现比当前 jar 新的版本时，每隔 30 分钟给有 `uno.admin` 权限的在线玩家发一条带下载链接的聊天提示，控制台也记一条日志。


## 安装

1. 将插件放入plugins文件夹
2. 设置服务器分发资源包
3. 权限：`uno.admin`（默认 OP）用于 `stop` / `reset` / `remove` / `removebot` / `lock` / 规则设置等管理命令；房主也可以拆自己的牌桌。**规则只有管理员可以查看和修改**，普通玩家的牌桌菜单里不会显示规则详情。
4. 数据目录：`plugins/UNO/`（`tables.yml` 牌桌、`backups.yml` 背包备份、`UNO-ResourcePack-<language>.zip` 启动时按语言从 OSS 自动下载的资源包）。
5. 资源包配置（`config.yml`）：`resource-pack.enabled`（默认 `true`）、`resource-pack.language`（`auto` 跟随 `language`，或 `zh_cn` / `en_us` / `fr_fr` / `de_de` / `ja_jp` / `es_es`）、`resource-pack.url-template` 与 `resource-pack.github-url-template`（`{language}` 占位符）、`resource-pack.retry-minutes`（默认 `30`）、`resource-pack.send-to-players` / `force` / `prompt`；各语言包 SHA-1 默认内置于插件，可用 `resource-pack.sha1.<language>` 覆盖。旧版 `resource-pack.url` / `github-url` / `sha1` 整包配置会在启动时自动迁移。
6. 配置文件版本：`config.yml` 里的 `config-version` 由插件维护；旧版本配置会在启动时自动升级并备份为 `config-backup-v<旧版本>.yml`（当前 `config-version: 2`）。

## 快速开始

```
/uno create        在面前 2.5 格处放一张固定牌桌并自动入座
/uno wild          不用牌桌，直接在面前随手摆一桌「野外 UNO」并全服广播邀请（打完自动收摊）
/uno start         开始游戏：只有你一个真人时自动补齐 3 个机器人直接开局；有其他真人时发起投票
```

也可以右键牌桌方块入座 / 打开牌桌菜单；菜单里的 `[...]` 都可以点击。普通玩家再右键牌桌只会看到一个「开始游戏」按钮（不会显示规则列表）。

### 快捷物品（开局时自动发放）

开局时你的背包会被**暂存清空**并换发 4 件 UNO 物品（占用快捷栏）：

| 物品 | 操作 | 作用 |
|---|---|---|
| **UNO 手牌** | 左键 / 右键 | 左键切到下一张（图标、名字随牌面实时变化）；右键打出当前选中的牌（转色牌弹选色菜单，开 7 换牌规则时弹换牌对象菜单） |
| **摸牌** | 左键或右键 | 摸牌 / 过牌 / 承受 +2、+4 罚抽（按当前阶段自动判断） |
| **喊 UNO** | 左键或右键 | 手牌只剩 1 张时喊出 UNO |
| **退出** | 左键或右键 | 退出牌局并恢复背包；牌局进行中点击会结束本局 |

- **动作栏手牌展示**：游戏进行中，你的动作栏会并排显示整手牌（金色边框 = 当前选中的牌，其余为白色边框），后面跟着「卡名 | 手牌 N/M 张 | ✓可出 / ✘不可出 / ⚡可抢出 / 等待 xxx」。手牌按颜色+点数排序，始终只显示给你自己。
- **手牌多行显示**：一张牌 24×32 像素（3 倍超采样图集，内部实际为 72×96 像素，GUI 缩放 3 下 1 像素对应屏幕 1 像素），一行最多 13 张；超过 13 张会自动分成 2～4 行（尽量平均分配、每行居中），行距 36 像素；超过 4 行（52 张）时压缩到 4 行内排布。多行是在同一条动作栏文本里用自定义位图字体的高条带字形 + 负间距「空白」字形实现换行的，不需要客户端模组。卡面字形显式关闭了动作栏的投影（`ShadowColor.none()`），否则原版会给每个字形叠一份偏移 1 像素的暗色副本、让卡面看起来发虚。
- 这些 UNO 物品不能丢出、不能放进容器/展示框/盔甲架、不能与副手交换、死亡不掉落；失效（不在座/牌桌已拆）时再操作会提示并移除。
- 旧的 `/uno hand`、`/uno draw`、`/uno shout` 子命令、潜行快捷（潜行+左键喊 UNO、潜行+右键手牌界面）、Q 开菜单、抬头弹界面均已**移除**，统一改用上面 4 件物品。

### 背包备份与掉线托管

- 开局时对每位真人玩家：把当前整个背包（含护甲、副手）快照保存到 `plugins/UNO/backups.yml` → 清空背包 → 发放 4 件 UNO 物品。
- **牌局结束 / 主动退出 / 管理员终止/重置/拆桌 / 插件卸载**：清掉 UNO 物品，原样恢复进入游戏前的背包。
- **中途意外掉线**：立刻恢复该玩家的背包；其座位的手牌由 AI 临时接管（动作栏/座位标签标注），牌局继续。玩家重新上线可立即顶回自己的座位亲手继续。若游戏结束时该玩家仍未回来，其座位会被清理。
- 服务器重启后若有未恢复的备份，玩家再次上线时自动恢复。

### 自动匹配大厅（挂机等人）

- **第一位真人玩家入座**时：如果牌桌还有空位，自动补机器人把座位填满到 4 人，并发出**全服可点击的广播**（点击即可传送到 UNO 桌旁并接手一个机器人座位），同时开始 **60 秒倒计时**，倒计时结束后自动开局（无需手动 `/uno start`）。
- 倒计时期间其他真人入座 / 点击广播传送：**顶替一个机器人**并直接接手它的手牌/座位。
- 一局结束后机器人自动离场；如果大厅里已经没有真人，倒计时取消、机器人清空。
- 非大厅情况（例如管理员用 `/uno bot` 添加的机器人）不受影响。

### 开始游戏与投票

- **只有 1 个真人**：点「开始游戏」（或 `/uno start`）→ 立刻补齐 3 个机器人直接开局。
- **有 2 个及以上真人**：不能直接开局，会弹出 30 秒的**开局投票**广播，所有在座真人可点击聊天栏的 `[ ✔ 同意 ]` / `[ ✖ 拒绝 ]`（或 `/uno vote yes|no`）；**过半真人同意**就补齐机器人并开局，超过半数拒绝 / 全部投完 / 30 秒超时则本次投票失败，可以稍后再发起。
- 管理员（`uno.admin`）仍可直接开局；规则不在投票范围内，只有管理员能改。

### 野外 UNO（`/uno wild`）

- 不用放牌桌：在任意地点执行 `/uno wild`，会**在你面前 2.5 格处凭空摆起一桌野外 UNO**（不放置任何方块、不写入存档）。
- 和普通牌桌一样：立刻自动补 3 个机器人、全服广播可点击的传送邀请（`/uno tp <编号>`），**60 秒后自动开局**；其他真人入座会顶替机器人。
- 本局结束（打完 / 退出 / 管理员终止）后野外牌桌**自动收摊**，实体和座位一起清理，不会留下任何东西。

## 命令一览

大多数子命令可以带牌桌编号（`/uno list` 或菜单标题里的 `#ab12` 这种 4 位短 id，例如 `/uno play ab12 3`）；不带时自动使用你所在/最近的牌桌。座位方向可写 `north/east/south/west` 或 `北/东/南/西`。颜色可写 `red/yellow/green/blue` 或 `红/黄/绿/蓝`。

| 命令 | 说明 | 谁可以用 |
|---|---|---|
| `/uno help` | 游戏内帮助 | 所有人 |
| `/uno create` | 在面前放牌桌并自动入座 | 玩家 |
| `/uno wild` | 随地开一桌野外 UNO（无方块、全服邀请、打完自动收摊） | 玩家 |
| `/uno vote <yes\|no>` | 开局投票：同意 / 拒绝 | 在座真人 |
| `/uno join [编号] [座位]` | 入座（自动选空位 / 顶替机器人 / 指定方向） | 玩家 |
| `/uno tp [编号]` | 传送到牌桌旁边并直接入座 | 玩家 |
| `/uno leave` | 离座（进行中会结束本局并恢复背包） | 玩家 |
| `/uno menu` | 打开牌桌菜单 | 玩家 |
| `/uno start [编号]` | 开始游戏：1 个真人直接补 3 个机器人开局；多个真人发起 30 秒投票 | 入座玩家（OP 直接开局） |
| `/uno bot [名字]` | 添加电脑玩家 | 房主/OP |
| `/uno removebot <座位>` | 移除电脑玩家 | 房主/OP |
| `/uno play <序号> [颜色]` | 打出第 N 张手牌（转色牌选色、7 换牌用 `swap7` 选对象） | 在座玩家 |
| `/uno doubt [座位]` | 质疑某位只剩 1 张却没喊 UNO 的玩家 | 在座玩家 |
| `/uno rules` / `/uno rule <1-7>` | 查看 / 切换规则 | 仅 OP（`uno.admin`） |
| `/uno info [编号]` / `/uno list` | 牌桌信息 / 全部牌桌 | 所有人 |
| `/uno award [clear]` | 把主手物品设为本桌胜利奖励（发给赢家） / 清除奖励 | 房主或 OP |
| `/uno stop [编号]` | 终止当前牌局 | 房主/OP |
| `/uno lock [编号]` | 锁定/解锁规则 | OP |
| `/uno reset [编号]` | 重置牌桌（清空座位，保留牌桌） | 房主/OP |
| `/uno remove [编号]` | 拆除牌桌并清理结构 | 房主/OP |

命令只有 `/uno`（旧别名 `minopp` / `mino` 已随改名移除）。

## 规则（可切换，顺序即 `/uno rule <n>` 的编号）

牌组共 108 张：红/黄/绿/蓝各 0–9（0 一张，1–9 各两张）加 跳过 / 反转 / +2 各两张，再加 4 张转色、4 张转色 +4。开局每人 7 张，出完手牌即获胜；牌堆抽空时把弃牌堆洗回牌堆。

| # | 规则 | 默认 | 说明 |
|---|---|---|---|
| 1 | 叠加罚抽 `stackingEnabled` | 开 | 被 +2/+4 针对时可以用抽牌叠加：+2 可压 +2，+4 可压 +4，也可以 +4 压 +2；否则摸牌承受全部罚抽并结束回合 |
| 2 | 抢出 `jumpInEnabled` | 开 | 不是自己回合时，也可以打出与当前顶牌完全相同的牌（截胡） |
| 3 | 7 换牌 `sevenRuleEnabled` | 关 | 打出数字 7 时必须选择一名玩家交换全部手牌 |
| 4 | 0 轮转 `zeroRuleEnabled` | 关 | 打出数字 0 时所有玩家按当前出牌方向把整副手牌传给下一位 |
| 5 | 抽到能出为止 `drawUntilMatch` | 开 | 没有可出的牌时一次摸到能压过顶牌的牌才停；关闭后回到原版：普通情况只摸 1 张 |
| 6 | 强制出牌 `forcePlay` | 关 | 摸牌后若摸到的牌可以出，则必须打出它 |
| 7 | 转色 +4 自由出 `wildDrawFourFreeUse` | 关 | 关时遵守原版限制：手里还有与当前颜色相同的牌时不能出转色 +4 |

默认掩码 `19`（叠加 + 抢出 + 摸到能出为止）。规则切换现在**立即生效并原样保存**（不会在读档时被强制改写）。

### 本轮规则修复（对照原版模组）

- **叠加罚抽**：`+2` 只能压 `+2`，`+4` 只能压 `+4`（或压 `+2`），不能再用任意同色/同数字牌「借色」压；罚抽数累加（如 +2 接 +4 = 6 张）。
- **罚抽结算**：被 +2/+4 命中后若选择不叠加，则一次抽完所有罚抽数并**直接结束回合**，下一家正常出牌。顶牌颜色保持出牌者指定的颜色。
- **最后一张抽牌**：打出最后一张 +2 / +4 时先让下家抽完罚牌（可叠加的全部数量）再结算胜利。
- **罚抽待结算期间**：只有当前被罚的玩家可以叠加抽牌（需开启叠加规则）或摸牌，其他玩家不能在这时用同色 +2 抢出。
- **转色 +4 限制**：关闭「自由出」时，只要手里还有**与当前顶牌颜色相同**的牌就不能出 +4（不再用「有没有任意可出的牌」的旧判定）。
- **摸到能出为止**：开启时，罚抽之外的普通摸牌会一直摸到能出为止；HUD 的「✓可出」提示与实际规则完全一致（叠加状态、强制出牌、+4 限制都会计入）。
- **规则开关**：修复了之前「开了和没开没区别」的问题——读档不再把 `drawUntilMatch` 强制打开；所有规则都通过同一份配置实时生效。

## 玩法要点

- **出牌**：右键手牌物品打出当前选中的牌，或 `/uno play <序号> [颜色]`。牌只能压同色的牌或同数字/同效果牌；转色牌可任意压；转色牌需选色。
- **摸牌 / 过牌**：点「摸牌」物品。开着「抽到能出为止」时，没有可出的牌就一次摸到能出为止；摸到能出后若还想放弃出牌权，可再点一次「摸牌」过牌（强制出牌规则开着时不行）。
- **UNO**：只剩 1 张时点「喊 UNO」物品。忘喊被质疑成功会罚抽 2 张；手牌多于 1 张乱喊也会被罚抽 2 张。`/uno doubt [座位]` 只能质疑只剩 1 张且没喊 UNO 的非当前回合玩家。
- **胜利**：打完最后一张牌后放烟花、赢家发光、发放 `/uno award` 设置的奖励并广播结果，随后回到空闲状态（大厅牌桌会清掉机器人等待下一位真人）。
- **电脑玩家**：移植了原版模组 `AutoPlayer` 的全部策略（出牌打分、转色偏好、7/0 规则收益、喊 UNO 遗忘率等）。
- **奖励**：主手拿着奖励物品执行 `/uno award`；`/uno award clear` 清除。

## 牌桌展示

- 牌桌占 2×2 方块：底层 4 块深色橡木木板，上层 4 块红色地毯；`/uno remove` 清理。
- 展示实体（全部 `setPersistent(false)`）：牌堆（3 个 `ItemDisplay` 牌背）、当前顶牌、8 个弃牌位 `ItemDisplay`（显示最近打出的牌，含被压掉的转色牌原本牌面）、状态 `TextDisplay`（牌桌号、牌堆数、已出 N、罚抽数、战报）、4 个座位标签 `TextDisplay`。
- **每人各自朝向**：12 个逻辑牌位为 24 格内每位非旁观玩家各生成一套私有 `ItemDisplay` 副本，按该玩家方向旋转，牌面正立朝向观看者；走远/下线即删除副本。
- 卡牌全部是原版 `PAPER` + 自定义模型数据（`range_dispatch`）：1–54 为牌面，55 牌背，56 手牌图标，57 摸牌、58 喊 UNO、59 退出；模型/贴图都在 `llsgllsg` 命名空间。
- 动作栏手牌使用位图字体 `llsgllsg:cards`（`assets/llsgllsg/font/cards.json` + 4 张 `textures/font/cards*.png` 图集）。每张牌显示为 24×32 GUI 像素，图集按 3 倍超采样（每格 72×96 纹理像素）；4 个条带在 JSON 里的行高分别是 32 / 68 / 104 / 140（行距 36），用来在同一行动作栏文字里把上方几行抬高；`U+E000 + band*0x200 + i` 为普通牌面，`U+E100 + band*0x200 + i` 为金色选中边框（`i = card.modelId() - 1`）。另有一个 `space` provider 提供 `U+F100+c`（向左回退 `12.5*c` 像素）和 `U+F200+d`（向右 `12.5*d` 像素）两种间距字形，用于换行与居中。
- 牌桌与座位保存在 `plugins/UNO/tables.yml`；**进行中的牌局不跨重启保存**（重启后保留牌桌/座位/规则/机器人，回到空闲状态）。

## 移植说明与和模组的差异

- `cn.llsgllsg.uno.plugin.game` 包是纯 Java 的规则引擎移植（`Card` / `CardGame` / `CardPlayer` / `Shard` / `Effect` / `ActionReport` / `AutoPlayer` / `TableRuleConfig`），不依赖 Bukkit，可脱离服务端跑自测；插件层只负责把 `ActionReport` 的 `Shard` 转成中文消息、把 `Effect` 转成声音/发光/烟花/粒子/奖励，并把状态同步到实体与手牌。
- 模组把牌桌渲染在客户端；插件端改为服务端方块结构 + 展示实体，手牌 = 带 PDC 的纸张物品 + 动作栏位图字体，因此**客户端不需要装 Mod**，只要资源包。
- 原模组 `LICENSE.md` 把 `assets/`（模型、贴图、音效）列为 All Rights Reserved。本移植**没有复制任何原模组资源文件**：牌面/牌背/手牌图标/动作图标/位图字体全部由 `tools/gen_resource_pack.py`（Pillow）原创生成；音效改用原版 Minecraft 声音事件（`UnoTable.SOUND_MAP` 映射）。
- 规则引擎中移植了原模组的两处「补全」：出转色牌必须提供颜色；7 换牌必须在出牌前指定合法对象。
- 没有实现（插件端无意义或未包含）：模组客户端渲染/按键、自定义方块与物品注册、原版本地化与自定义音效。
- 命名空间全部为 `llsgllsg`：资源包 `assets/llsgllsg/...`、模型引用 `llsgllsg:item/...`、PDC 键（`HandItem.NAMESPACE`）、Java 包 `cn.llsgllsg.uno.plugin`、Maven groupId `cn.llsgllsg.uno`。

## 测试

- **无头规则自测**：`src/test/java/cn/llsgllsg/uno/plugin/game/GameSelfTest.java`（纯 Java，`main` 方法）。
  `java -cp "target\classes;target\test-classes" cn.llsgllsg.uno.plugin.game.GameSelfTest`
  最近一次结果：`ALL TESTS PASSED (1112 checks, 60 simulated games)`。覆盖牌组构成、可压牌判断、叠加罚抽（含 +4 压 +2、罚抽结束回合）、转色、7 换牌、0 轮转、喊 UNO/质疑、强弱制出牌、胜负判定、牌数守恒、4 人 AutoPlayer 随机长对局，以及规则开关/读档不被改写。
- **实机测试**：`tools/livetest/LiveTestPlugin.java` 在 Paper 26.3 上用 4 个机器人跑多局，验证展示实体、每人私有牌面、牌桌存读档、清理等；`tools/foliatest/FoliaLiveTest.java` 在 Folia 26.3 上验证区域调度下的建桌、机器人对局与存读档。
- 需要真实客户端才能看到的效果：动作栏位图手牌、各玩家独立牌面朝向、物品图标、点击菜单等，服务端冒烟只能确认不抛异常。

## 统计（bStats）

- 插件内置 [bStats](https://bstats.org/plugin/bukkit/Uno/36184)，插件 ID **36184**，依赖 `org.bstats:bstats-bukkit:3.2.1`，通过 `maven-shade-plugin` 打进 jar 并重定位到 `cn.llsgllsg.uno.bstats`。
- bStats 只上报匿名的基础服务端信息（服务端与插件版本、在线人数等），可在 `plugins/bStats/config.yml` 里关闭（`enabled: false`）。

## 自动发布（GitHub Actions）

- 工作流：`.github/workflows/release.yml`（名称 **Auto Release**）。
- **打 tag 触发**：`git tag v1.1.0 && git push origin v1.1.0` → 用该 tag 的版本号（去掉前缀 `v`）构建，并把 `UNO-1.1.0.jar`、`UNO-ResourcePack-1.1.0.zip`、`pack-preview.png` 上传到 GitHub Release（GitHub 自动生成发布说明）。
- **手动触发**：在 GitHub 的 Actions 页面选 **Auto Release** → Run workflow → 选择 `patch` / `minor` / `major`。工作流会自动把 `pom.xml` 的版本号 +1、提交 `chore(release): vX.Y.Z`、打 tag 并推送，然后构建并创建 Release。
- 构建环境：Ubuntu + Temurin JDK 25 + Maven 3.9，命令 `mvn -B -DskipTests clean package`（jar 内的 `plugin.yml`、bStats 版本号都来自 `pom.xml` 的 `project.version`）。
- 注意：本仓库 `dist/UNO-ResourcePack.zip`、`dist/pack-preview.png` 是生成脚本的产物并已提交进仓库；改了贴图/字体后要本地重新运行 `tools/gen_resource_pack.py` 并提交，Release 才会带上新资源包。

## 目录结构

```
uno/
├─ pom.xml                       Maven 构建（paper-api 1.21.4 provided，release 21）
├─ README.md
├─ LICENSE                       本项目（代码 + 原创素材）的 MIT 许可
├─ NOTICE.md                     上游 minopp 的 MIT 代码许可、私有素材声明与 bStats 声明
├─ .github\workflows\release.yml 自动发布 Release 的工作流
├─ dist\
│  ├─ UNO-1.1.0.jar              成品插件
│  ├─ UNO-ResourcePack.zip       成品资源包
│  └─ pack-preview.png           牌面 + 动作图标预览
├─ resource-pack\                资源包展开目录（pack.mcmeta + assets）
├─ src\main\java\cn\llsgllsg\uno\plugin\
│  ├─ UnoPlugin.java            插件入口（注册命令、监听、牌桌管理器，每 5 tick 驱动）
│  ├─ TableManager.java          牌桌注册/持久化/结构放置/tick 调度
│  ├─ UnoTable.java             牌桌核心（大厅、座位、开局、AI、背包、展示实体、手牌物品）
│  ├─ InventoryBackups.java      开局背包快照 / 恢复（backups.yml）
│  ├─ UnoCommand.java            /uno 命令与 Tab 补全
│  ├─ Menus.java                 可点击聊天菜单（牌桌/选色/换牌/规则/质疑/帮助）
│  ├─ UnoListener.java          交互监听（手牌物品与动作物品、右键桌、防破坏、掉线/上线）
│  ├─ HandItem.java              UNO 手牌 / 摸牌 / 喊 UNO / 退出 物品
│  ├─ Hud.java                   动作栏位图字体手牌拼接
│  ├─ CardModels.java            PAPER + custom_model_data 物品构造
│  ├─ Seat.java                  座位方向枚举（北/东/南/西）
│  ├─ Ui.java                    MiniMessage 与 Shard 文案
│  └─ game\                      Card / CardGame / CardPlayer / Shard / Effect / ActionReport / AutoPlayer / TableRuleConfig
├─ src\main\resources\plugin.yml
├─ src\test\java\...\game\GameSelfTest.java
├─ tools\
│  ├─ gen_resource_pack.py       生成贴图、字体、模型与资源包 zip（Pillow）
│  ├─ preview_font.py            用生成的图集模拟多行动作栏手牌（调试预览）
│  └─ livetest\                  实机测试插件源码（不随成品发布）
```

## 生成资源包

```
python tools\gen_resource_pack.py 26.3     # 生成给 Minecraft 26.3 的包（[97,1]）
python tools\gen_resource_pack.py 26.2     # 生成给 Minecraft 26.2 的包（[88,0]）
python tools\gen_resource_pack.py          # 范围 [88,0]..[97,1]
```

脚本需要 Pillow 和 Windows 自带字体（微软雅黑粗体、Arial Black 等），会重建 `resource-pack/`、六语言整包 `dist/UNO-ResourcePack.zip`、6 个按语言精简包 `dist/UNO-ResourcePack-<language>.zip`（约 3MB / 个，只含该语言的牌面、字体、图标与 `paper.json` 阈值，供插件按需下载）以及 `dist/pack-preview.png`。资源包内的自定义命名空间为 `llsgllsg`。除 54 张牌面、牌背、手牌图标外，还生成 3 个动作物品图标（摸牌 / 喊 UNO / 退出）与动作栏用的位图字体（4 个条带图集 `cards.png` / `cards_r1.png` / `cards_r2.png` / `cards_r3.png`，加一组 `space` 间距字形）。

## 许可与致谢

- 规则引擎与电脑策略移植自 [zbx1425/minopp](https://github.com/zbx1425/minopp)。原模组**代码**为 MIT License（Copyright (c) 2024 Zbx1425），完整原文与版权声明保留在 [NOTICE.md](NOTICE.md)；原模组的**素材**（`assets/` 下的模型、贴图、音效）为 **All Rights Reserved**（Copyright (c) 2024 Zbx1425 and MalayP），是作者私有版权素材，**不是**开源素材，本仓库没有复制或再分发它们。
- 插件端架构（服务端展示实体、聊天交互菜单等）参考 [7yunluo/MahjongPlay](https://github.com/7yunluo/MahjongPlay)。
- 本项目的全部卡面、牌背、手牌/动作物品图标、位图字体、模型 JSON 和生成脚本都是 `llsgllsg` 用 Pillow 从零制作的原创素材（见 `tools/gen_resource_pack.py`），不来自原模组；音效使用 Minecraft 原版声音事件，没有使用原模组的音频文件。
- 本项目自身的代码与原创素材以 MIT License 发布，见 [LICENSE](LICENSE)。
