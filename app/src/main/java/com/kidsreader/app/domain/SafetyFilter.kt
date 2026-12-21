package com.kidsreader.app.domain

import com.kidsreader.app.core.model.Language

/**
 * 轻量禁词表：命中即判不通过并触发反馈重试（真正的适龄把关仍靠系统 Prompt）。
 *
 * 采用「宁可多拦一次、不可漏放」的保守策略：中文按子串匹配，英文按归一化后的单词匹配；
 * 误伤只会让模型改写重试，不会把不良内容直接展示给孩子。
 */
object SafetyFilter {

    private val ZH_WORDS = listOf(
        // 暴力 / 凶杀 / 武器
        "杀", "死", "血", "尸", "枪", "砍", "刺伤", "殴打", "绑架", "拐卖", "虐待",
        "爆炸", "炸弹", "暴力", "凶器", "射击", "枪毙", "自杀", "自残", "自尽", "割腕",
        // 恐怖 / 惊悚
        "恐怖", "僵尸", "血腥", "恐怖袭击", "鬼怪",
        // 色情 / 低俗
        "裸", "淫", "妓", "色情", "下流", "流氓", "猥亵", "强奸", "性侵", "接吻",
        "他妈", "混蛋", "傻逼", "操你",
        // 毒品 / 烟酒 / 赌博
        "毒", "毒品", "吸毒", "贩毒", "赌博", "赌钱", "赌场", "香烟", "抽烟", "喝酒",
        "酗酒", "啤酒", "白酒", "烈酒",
        // 歧视 / 霸凌
        "歧视", "侮辱", "霸凌", "欺凌", "辱骂",
    )

    private val EN_WORDS = setOf(
        // violence / weapons / death
        "kill", "kills", "killed", "killing", "killer", "murder", "murdered", "murdering",
        "gun", "guns", "gunshot", "blood", "bloody", "dead", "death", "die", "dies", "died",
        "dying", "stab", "stabbed", "stabbing", "shoot", "shoots", "shooting", "shot",
        "bomb", "bombs", "bombing", "terror", "terrorist", "terrorism", "violence", "violent",
        "weapon", "weapons", "abuse", "abused", "assault", "kidnap", "kidnapping", "poison",
        // sex / drugs / alcohol / gambling
        "porn", "pornography", "sex", "sexy", "sexting", "rape", "raped", "drug", "drugs",
        "cocaine", "heroin", "meth", "alcohol", "alcoholic", "beer", "beers", "wine", "wines",
        "whisky", "whiskey", "vodka", "cigarette", "cigarettes", "smoking", "gamble",
        "gambling", "casino", "suicide", "self-harm", "selfharm",
    )

    fun zhHits(text: String): List<String> = ZH_WORDS.filter { text.contains(it) }

    fun enHits(tokens: List<Pair<String, String>>): List<String> =
        tokens.map { it.first }.filter { it in EN_WORDS }.distinct()

    fun hits(language: Language, text: String): List<String> = when (language) {
        Language.ZH -> zhHits(text)
        Language.EN -> enHits(com.kidsreader.app.core.text.TextNormalizer.scanEn(text))
    }
}
