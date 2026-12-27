package com.nekotoon.app.ui.search

internal data class SearchExample(val query: String, val explanation: String)

internal val searchExamples = listOf(
    SearchExample("森林 冒险", "用空格分隔，两个词都要匹配。"),
    SearchExample("森林 OR 海洋", "用大写 OR 连接，匹配任意一个词。"),
    SearchExample("森林 -恐怖", "用减号排除“恐怖”，减号和词之间不留空格。"),
    SearchExample("\"星空 列车\"", "用英文双引号包住整段文字，按原样匹配。"),
    SearchExample("title:森林 tags:冒险", "标题包含森林，同时匹配冒险标签。"),
    SearchExample("uid:12345 森林", "把 12345 换成投稿者 ID，只在其作品中搜索“森林”。"),
    SearchExample("(森林 OR 海洋) tags:冒险 -恐怖", "先匹配括号里的任一词，再限定冒险标签并排除恐怖。"),
)
