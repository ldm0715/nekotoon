package com.nekotoon.app.data.repo

/**
 * 标签名的落库前规格化：去首尾空白、丢掉空串、精确去重（保序）。
 *
 * 不做大小写折叠：画师名里的大小写可能是有意义的，而站点按原样匹配。
 */
fun normalizeTagNames(tags: List<String>): List<String> =
    tags.map { it.trim() }.filter { it.isNotBlank() }.distinct()

/** 标签分组名的规格化，规则同 [normalizeTagNames]。 */
fun normalizeTagGroupNames(names: List<String>): List<String> = normalizeTagNames(names)

/** 一次「收藏标签」弹层保存要在全局标签表里增 / 删的项。 */
data class TagSelectionChange(
    val add: List<String>,
    val remove: List<String>,
) {
    val isEmpty: Boolean get() = add.isEmpty() && remove.isEmpty()
}

/**
 * [candidates] 是这本作品的标签全集，[favorited] 是打开弹层时全局已收藏的集合
 * （弹层预勾选的那份），[selected] 是保存时的勾选。
 *
 * ⚠️ **按「相对打开时的状态」算增删，而不是按「勾选了哪些」直接覆盖全局表。**
 * 后者在 Flow 还没吐出第一帧时会拿一个空集合当"全部未收藏"，把别的作品收藏的
 * 同名标签一起删掉。按差值算，最坏情况只是这次取消没生效（下次再点一次即可）。
 *
 * 候选范围之外的标签一概不动 —— 别的作品收藏的标签不归这次保存管。
 */
fun tagSelectionChange(
    candidates: List<String>,
    favorited: Set<String>,
    selected: Set<String>,
): TagSelectionChange {
    val unique = normalizeTagNames(candidates)
    val before = normalizeTagNames(favorited.toList()).toSet()
    val after = normalizeTagNames(selected.toList()).toSet()
    return TagSelectionChange(
        add = unique.filter { it in after && it !in before },
        remove = unique.filter { it in before && it !in after },
    )
}
