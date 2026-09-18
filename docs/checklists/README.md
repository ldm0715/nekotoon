# 真机验收清单索引

> **约定：一次改动一个文件**，文件名就是改动名（同 [`../changes/`](../changes/README.md)）。
>
> 这里是**要反复执行**的操作手册：照着在真机上勾，出问题时照着定位。
> 不记过程与理由（那是 `../changes/`），也不描述「现在是什么样」
> （那是 [`../implementation-plan.md`](../implementation-plan.md)）。
>
> 为什么单独一类：单测只有 `WorkSafeGuardTest` 那几条源码扫描，
> 界面行为靠 `./gradlew testDebugUnitTest` **验不出来** —— 只能人肉走一遍。
> 写下来是为了让「这次改了哪些要重看」有据可依，而不是每次凭记忆随手点。

## 索引

| 日期 | 清单 | 对应改动 |
|---|---|---|
| 2026-09-18 | [grid-list-toggle](grid-list-toggle.md) | 四个列表页加列表视图；筛选控件收成左上角按钮 |
| 2026-09-18 | [search-history](search-history.md) | 搜索历史胶囊：显示时机 / 长按删除 / 清空确认 / 上限与排序 / 滚动与触达区 |
| 2026-09-18 | [hide-recents-content](hide-recents-content.md) | 最近任务隐藏内容：卡片是素的 / 主动截屏不受影响 / 开关能关 / 冷启动那一小段 |
| 2026-09-18 | [detail-desc-section](detail-desc-section.md) | 详情页简介块：位置在标签上方 / 空值整块消失 / 隐蔽模式一并收起 / 相邻块没被挪坏 |
| 2026-09-18 | [detail-tag-block](detail-tag-block.md) | 详情页标签块：行距 4dp / 胶囊 24dp / 两行截断与展开收起 / 换作品自动收起 / 超长标签省略 |
| 2026-09-18 | [detail-tag-click-to-search](detail-tag-click-to-search.md) | 点标签去搜：跳转与预填 / 特殊字符标签 / 首页搜索框回归 / 搜索历史 / 触达区实测 |
| 2026-09-18 | [detail-tag-overflow-indicator](detail-tag-overflow-indicator.md) | 标签末行「+N」：空白有没有填上 / 数字对不对 / 点了是展开不是搜「+7」 / 三种状态组合 |
| 2026-09-18 | [download-queue-redesign](download-queue-redesign.md) | 下载队列：加入≠开始 / 并发真的只有 2 本 / 下完自动排空 / 删了不复活 / 冷启动续跑 |
| 2026-09-18 | [reader-redesign](reader-redesign.md) | 阅读器：滑块拖完画面真跳 / 三档阅读方式与双页配对 / 顶栏收藏下载 / 画面调节四项与是否遮暗 / 阅读器全屏而别处不变 |
| 2026-09-18 | [favorite-groups](favorite-groups.md) | 收藏分组：DB v3 迁移与旧数据 / 取消收藏不留归属 / 常驻条换分组与自动滚动 / 弹层搜索与限高 / 三个 ♥ 的长按 / 换分组回顶 |
