package com.nekotoon.app.data.download

/**
 * 这一轮该把哪些排队中的条目交给 WorkManager。
 *
 * ## 为什么是独立的纯函数
 *
 * `DownloadScheduler` 是个 object，它那个 `inFlight` 可变集合在单测之间不隔离、
 * 也没有 reset 入口，带着它测等于测一个全局单例。所以**凡是能测的判断都放这里**，
 * object 那边只留编排（读 DB、拿锁、调 WorkManager）。
 *
 * ## 空位怎么算
 *
 * 空位由 [inFlight] 的**大小**决定，不是由它在 [queued] 里出现了几次决定 ——
 * 一本已经被挑走、正在跑的書，状态早就不是 `QUEUED` 了，`queued` 里根本没有它，
 * 但它照样占着一个坑。按「queued 里还剩几个」算会超额。
 *
 * @param queued 状态为 `QUEUED` 的全部 aid，顺序与下载页列表一致（`updatedAt DESC`，从上到下）。
 * @param inFlight 已经交给 WorkManager、还没跑完的 aid。
 * @param max 同时最多跑几本（= `DownloadScheduler.MAX_CONCURRENT`）。
 * @return 按 [queued] 顺序取的 aid，长度不会超过剩余空位。
 */
internal fun pickToStart(queued: List<Long>, inFlight: Set<Long>, max: Int): List<Long> {
    val slots = max - inFlight.size
    if (slots <= 0) return emptyList()

    val picked = ArrayList<Long>(minOf(slots, queued.size))
    for (aid in queued) {
        if (picked.size >= slots) break
        // 理论上 queued 里不该有 inFlight 的成员（它们状态已经是 RUNNING），
        // 但「全部暂停」再「全部开始」这类操作会让 DB 先于内存状态变化，
        // 这里挡一道，重复入队虽然会被 ExistingWorkPolicy 吃掉，但会白占坑位。
        if (aid in inFlight) continue
        picked += aid
    }
    return picked
}
