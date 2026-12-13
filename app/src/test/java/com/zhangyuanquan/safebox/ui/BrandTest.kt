package com.zhangyuanquan.safebox.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * 平台图标的匹配规则。
 *
 * 这条测试存在的理由很具体：旧版是**精确匹配** `银行`，
 * 于是「招商银行」「工商银行」「建设银行」全部落到默认图标上，
 * 看起来就像没做图标。改成包含匹配之后才算真的能用。
 */
class BrandTest {

    @Test
    fun bankNamesAllHitBankColor() {
        // 四家都应该命中同一个「银行」品牌色，而不是各回默认
        val a = Brands.of("招商银行").color
        val b = Brands.of("工商银行").color
        val c = Brands.of("建设银行").color
        val d = Brands.of("中国银行").color
        assertEquals(a, b)
        assertEquals(a, c)
        assertEquals(a, d)
        assertNotEquals("不能落到默认暖金", Brands.of("完全不认识的东西").color, a)
    }

    @Test
    fun wechatAndQQAreDistinct() {
        assertNotEquals(Brands.of("微信").color, Brands.of("QQ").color)
        assertEquals("微", Brands.of("微信").glyph)
        assertEquals("Q", Brands.of("QQ").glyph)
    }

    @Test
    fun englishNamesMatchToo() {
        assertEquals("G", Brands.of("GitHub").glyph)
        assertEquals("G", Brands.of("github.com").glyph)
        assertEquals("G", Brands.of("GITHUB").glyph)
    }

    @Test
    fun unknownPlatformFallsBackToFirstChar() {
        val b = Brands.of("某个小众网站")
        assertEquals("某", b.glyph)
    }

    @Test
    fun blankPlatformGetsQuestionMark() {
        assertEquals("?", Brands.of("").glyph)
        assertEquals("?", Brands.of("   ").glyph)
    }

    @Test
    fun containsMatchNotPrefixMatch() {
        // 「我的招商银行」这种带前缀的写法也要认出来
        assertEquals(Brands.of("招商银行").color, Brands.of("我的招商银行").color)
        assertEquals(Brands.of("微信").color, Brands.of("微信小号").color)
    }
}
