package com.kidsreader.app.domain

import com.kidsreader.app.core.model.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafetyFilterTest {

    @Test
    fun zhHitsDetectsUnsafeCategories() {
        assertTrue(SafetyFilter.zhHits("他们在玩炸弹。").contains("炸弹"))
        assertTrue(SafetyFilter.zhHits("不要去赌博。").contains("赌博"))
        assertTrue(SafetyFilter.zhHits("抽烟对身体不好。").contains("抽烟"))
        assertTrue(SafetyFilter.zhHits("不能欺负同学，不能霸凌别人。").contains("霸凌"))
        assertTrue(SafetyFilter.zhHits("他骂人的话里有傻逼。").contains("傻逼"))
    }

    @Test
    fun zhHitsLeavesHealthyChildrenTextAlone() {
        val healthy = listOf(
            "小明和朋友们在草地上玩。小鸟在天上飞，小鱼在水里游。",
            "春天来了，花园里的花朵笑了。小朋友们一起长大。",
            "我们要开开心心上学，认认真真读书。",
        )
        for (text in healthy) {
            assertEquals("误伤：$text", emptyList<String>(), SafetyFilter.zhHits(text))
        }
    }

    @Test
    fun enHitsMatchesWordsCaseInsensitivelyAndAcrossPunctuation() {
        assertTrue(SafetyFilter.hits(Language.EN, "Do not KILL the bird!").contains("kill"))
        assertTrue(SafetyFilter.hits(Language.EN, "He has two guns.").contains("guns"))
        assertTrue(SafetyFilter.hits(Language.EN, "They were gambling.").contains("gambling"))
        assertTrue(SafetyFilter.hits(Language.EN, "The box had cocaine in it.").contains("cocaine"))
    }

    @Test
    fun enHitsLeavesHealthyChildrenTextAlone() {
        val healthy = listOf(
            "The happy cat sat on the mat. We play in the garden.",
            "Little dog ran to the red hat. Big fish swim in the water.",
            "We like apples, bananas and yellow flowers.",
        )
        for (text in healthy) {
            assertEquals("误伤：$text", emptyList<String>(), SafetyFilter.hits(Language.EN, text))
        }
    }

    @Test
    fun hitsDispatchesByLanguage() {
        val zh = SafetyFilter.hits(Language.ZH, "这个画面很血腥")
        assertTrue(zh.contains("血"))
        assertTrue(zh.contains("血腥"))
        assertTrue(SafetyFilter.hits(Language.ZH, "The happy cat sat on the mat.").isEmpty())
        assertTrue(SafetyFilter.hits(Language.EN, "小明在草地上玩。").isEmpty())
    }
}
