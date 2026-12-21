# NOTICE · 移植来源与第三方许可

本项目是 Fabric 模组 [zbx1425/minopp](https://github.com/zbx1425/minopp) 的 Paper 插件端移植，
插件结构参考了 [7yunluo/MahjongPlay](https://github.com/7yunluo/MahjongPlay)。

## 上游代码许可（MIT）

规则引擎（`Card` / `CardGame` / `CardPlayer` / `Shard` / `Effect` / `ActionReport` /
`AutoPlayer` / `TableRuleConfig`）与电脑玩家策略移植、改写自 minopp 的代码。
上游代码以 MIT License 发布，原文如下：

```
MIT License

Copyright (c) 2024 Zbx1425

Permission is hereby granted, free of charge, to any person obtaining a copy
of this software and associated documentation files (the "Software"), to deal
in the Software without restriction, including without limitation the rights
to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
copies of the Software, and to permit persons to whom the Software is
furnished to do so, subject to the following conditions:

The above copyright notice and this permission notice shall be included in all
copies or substantial portions of the Software.

THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
SOFTWARE.
```

## 上游素材许可（All Rights Reserved，未使用）

minopp 的 `LICENSE.md` 对下列目录下的文件（含子目录）单独规定了 **Assets Terms**：

- `src/main/resources/assets/minopp/models/`
- `src/main/resources/assets/minopp/sounds/`
- `src/main/resources/assets/minopp/textures/`

> All Rights Reserved
>
> Copyright (c) 2024 Zbx1425 and MalayP

也就是说：**原模组的贴图、模型和音效是作者私有的版权素材**，既不是 MIT 也不是公有领域素材。
本项目**没有**复制、修改、转换或再分发这些文件，也**没有**使用 minopp 的名称、命名空间
（`assets/minopp`、`minopp:*`）或原版本地化文本。原模组素材如需用于衍生作品，需要联系其版权方
（`support at zbx1425 dot cn`）。

## 本项目的素材

以下文件全部由本项目使用 `tools/gen_resource_pack.py`（Pillow）**原创生成**，并非取自原模组：

- 54 张卡牌贴图（模型 `llsgllsg:item/card/*`）与牌背；
- 手牌物品、摸牌 / 喊 UNO / 退出 三个动作物品的图标；
- 动作栏手牌用的位图字体（4 个条带图集 + 间距字形）；
- 所有物品模型 JSON、`paper.json` 的 `range_dispatch` 定义与 `pack.mcmeta`。

贴图上的汉字与数字使用 Windows 系统字体绘制；音效全部使用 Minecraft 原版声音事件
（`UnoTable.SOUND_MAP`），没有打包任何音频文件。

## 运行时依赖

- [bStats](https://bstats.org/plugin/bukkit/Uno/36184)（`org.bstats:bstats-bukkit:3.2.1`，MIT）：
  已用 maven-shade-plugin 打进插件 jar 并重定位到 `cn.llsgllsg.uno.bstats`。
  可在 `plugins/bStats/config.yml` 中关闭统计上报。
