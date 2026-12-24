# 故障排查

## AE 中没有出现样板

检查：

1. 链接器是否有频道、能量并属于预期 Grid。
2. 目标区块是否加载、方块实体是否仍与指纹一致。
3. 是否命中机器适配器，适配器扫描到多少条/过滤多少条。
4. RecipeManager 代数是否在 `/reload` 后更新。
5. 是否达到 4096 样板或 64 ingredient 变体硬上限。
6. 是否调用 `ICraftingProvider.requestUpdate`。

## JEI 有配方但 AE 没有

这不一定是错误。JEI 可能展示不可自动化、概率、环境或客户端伪配方。查看过滤原因；只有适配器能完整表达输入、确定输出和投料语义时才发布。

## AE 显示可合成但投料失败

- 机器忙碌或输入槽被外部物流占用。
- 侧面配置变化，适配器无法插入。
- 模拟与提交之间出现竞态。
- 目录已过期但 provider 尚未刷新。
- 输入的组件/NBT 与具体化样板不一致。

拒绝必须返回 `false` 且零修改。若出现部分投料，视为高优先级数据安全 bug。

## 聚合样板放入供应器后没有配方

1. 用 `/aeallpattern status` 查看 `degraded` 与 `unsupportedHosts`：前者列出出错的兼容层，后者列出无法写入子样板的供应器。
2. 开启了配方集规则的样板会在后台展开，重启或 `/reload` 后需要稍等片刻才能下单。
3. 在管理界面确认配方已启用。图块提示会写明是手动固定、规则还是配方集规则将其排除。
4. 目录为空时重新用生成器右击机器，并确认客户端装有 JEI，或 EMI 与 TooManyRecipeViewers。

## 样板使用了错误的原料

配方接受多种物品时（例如“任意玻璃”），由服务端 `config/aeallpattern-common.toml` 中的 `aggregatePattern.ingredientPreference` 决定首选物品：

1. 把想要的物品 ID（例如 `minecraft:birch_planks`）或模组 ID 加入列表。物品 ID 优先于模组 ID，其次靠前的条目优先。
2. 保存后无需重启；先让正在进行的合成任务完成。
3. 在管理界面确认该配方显示了新的原料。

0.2.11 之前的版本没有此设置，总是使用按字母顺序最靠前的 ID（LangQi99/ae-all-pattern#53）。

## 连接服务器时提示模组版本不匹配

客户端与服务端必须使用同一版本的本模组。网络协议不同的版本不能互相连接。

## 专服启动崩溃

优先搜索 `NoClassDefFoundError`/`ClassNotFoundException`：公共服务端类可能引用 JEI、渲染或可选 Mek 类。把 compat/client 类物理隔离，并避免它们出现在公共字段和方法签名。

## `/reload` 后重复或旧样板

检查旧代缓存是否清除、指纹 schema、稳定排序、目录原子替换和 `requestUpdate` 次数。不要在玩家登录时用全局清缓存掩盖问题。

## 性能高

使用 `/aeallpattern perf` 和 spark：比较绑定数量、配方总数、目录重建次数、provider 刷新和 push 接受/拒绝数。若空闲机器仍反复访问 RecipeManager，先修生命周期，不用单纯增加缓存掩盖。
