package me.onvo.ui.common

import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import me.onvo.core.ui.UiText
import me.onvo.domain.settings.LanguagePreference
import me.onvo.ui.theme.OnvoRadius
import me.onvo.ui.theme.OnvoSpacing

class I18nAndRtlTest {
    @Test fun localeDefaultsToEnglishAndMapsArabicToRtl() {
        assertEquals(AppLocale.En, LanguagePreference.System.toAppLocale())
        assertEquals(AppLocale.En, LanguagePreference.English.toAppLocale())
        assertEquals(AppLocale.Ar, LanguagePreference.Arabic.toAppLocale())
        assertEquals(LayoutDirection.Ltr, AppLocale.En.layoutDirection)
        assertEquals(LayoutDirection.Rtl, AppLocale.Ar.layoutDirection)
        assertEquals(AppLocale.En, AppLocale.fromCode(null))
        assertEquals(AppLocale.Ar, AppLocale.fromCode("ar"))
    }

    @Test fun interpolationAndFallbackChainMatchIosL() {
        val en = OnvoStrings.fromJson("""{"greeting":"Hello {name}!","only.en":"English fallback"}""")
        val ar = OnvoStrings.fromJson("""{"greeting":"مرحبًا {name}!"}""")
        val stringsAr = OnvoStrings(AppLocale.Ar, primary = ar, fallback = en)

        assertEquals("مرحبًا سارة!", stringsAr.format("greeting", "name" to "سارة"))
        assertEquals("English fallback", stringsAr["only.en"])
        // Seed fallback for keys not in primary/fallback tables
        assertEquals("إلغاء", stringsAr["common.cancel"])
        // Unknown key returns raw key
        assertEquals("missing.key.xyz", stringsAr["missing.key.xyz"])
    }

    @Test fun uiTextResolvesDynamicAndResourceWithArgs() {
        val strings =
            OnvoStrings(
                locale = AppLocale.En,
                primary = mapOf("stories.replyingTo" to "Replying to {name}"),
                fallback = emptyMap(),
            )
        assertEquals("raw", UiText.DynamicString("raw").resolve(strings))
        assertEquals(
            "Replying to Ali",
            UiText.Resource("stories.replyingTo", listOf("name" to "Ali")).resolve(strings),
        )
        assertEquals("Wrong email or password.", UiText.Resource("error_invalid_credentials").resolve(strings))
    }

    @Test fun firstStrongBidiDetectsRtlAndLtrIgnoringNeutrals() {
        assertTrue(isRtlText("مرحبا بالعالم"))
        assertTrue(isRtlText("1234 !@# مرحبا Hello"))
        assertTrue(isRtlText("👋 أهلاً"))
        assertTrue(isRtlText("שלום"))
        assertFalse(isRtlText("Hello مرحبا"))
        assertFalse(isRtlText("2026 @onvo"))
        assertFalse(isRtlText("👋🔥 123"))
        assertFalse(isRtlText(""))
    }

    @Test fun iosRadiusAndSpacingScalesMatchSpec() {
        assertEquals(8.dp, OnvoRadius.sm)
        assertEquals(11.dp, OnvoRadius.md)
        assertEquals(14.dp, OnvoRadius.lg)
        assertEquals(18.dp, OnvoRadius.xl)
        assertEquals(22.dp, OnvoRadius.xxl)
        assertEquals(999.dp, OnvoRadius.pill)

        assertEquals(4.dp, OnvoSpacing.xs)
        assertEquals(8.dp, OnvoSpacing.sm)
        assertEquals(12.dp, OnvoSpacing.md)
        assertEquals(16.dp, OnvoSpacing.lg)
        assertEquals(24.dp, OnvoSpacing.xl)
        assertEquals(32.dp, OnvoSpacing.xxl)
    }
}
