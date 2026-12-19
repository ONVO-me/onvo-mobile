package me.onvo.presentation.feature.settings

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.ExperimentalTime
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

class SettingsCoreLogicTest {
    @OptIn(ExperimentalTime::class)
    @Test
    fun scheduleCodecConvertsLocalAndUtcAcrossMidnightAndFractionalOffsets() {
        val riyadh = TimeZone.of("UTC+03:00")
        val est = TimeZone.of("UTC-05:00")
        val ist = TimeZone.of("UTC+05:30")
        val now = Instant.parse("2026-06-15T23:30:00Z")

        assertEquals(180, ScheduleTimeCodec.offsetMinutesAt(riyadh, now))
        assertEquals(-300, ScheduleTimeCodec.offsetMinutesAt(est, now))
        assertEquals(330, ScheduleTimeCodec.offsetMinutesAt(ist, now))

        // Riyadh (UTC+3): 22:00-07:00 local -> 19:00-04:00 UTC -> round-trips back to 22:00-07:00
        assertEquals("19:00", ScheduleTimeCodec.localToUtc(LocalWallTime(22, 0), 180))
        assertEquals("04:00", ScheduleTimeCodec.localToUtc(LocalWallTime(7, 0), 180))
        assertEquals(LocalWallTime(22, 0), ScheduleTimeCodec.utcToLocal("19:00:00", 180))
        assertEquals(LocalWallTime(7, 0), ScheduleTimeCodec.utcToLocal("04:00", 180))

        // EST (UTC-5): 22:00 local -> 03:00 UTC next day; 01:00 local -> 06:00 UTC
        assertEquals("03:00", ScheduleTimeCodec.localToUtc(LocalWallTime(22, 0), -300))
        assertEquals(LocalWallTime(22, 0), ScheduleTimeCodec.utcToLocal("03:00", -300))

        // IST (UTC+05:30): 02:15 local -> 20:45 UTC previous day
        assertEquals("20:45", ScheduleTimeCodec.localToUtc(LocalWallTime(2, 15), 330))
        assertEquals(LocalWallTime(2, 15), ScheduleTimeCodec.utcToLocal("20:45", 330))

        assertEquals("UTC", ScheduleTimeCodec.formatUtcOffset(0))
        assertEquals("UTC+03:00", ScheduleTimeCodec.formatUtcOffset(180))
        assertEquals("UTC-05:00", ScheduleTimeCodec.formatUtcOffset(-300))
        assertEquals("UTC+05:30", ScheduleTimeCodec.formatUtcOffset(330))
    }

    @Test
    fun scheduleWindowRejectsEqualTimesAndDuplicates() {
        val existingUtc = listOf("19:00" to "04:00")
        assertFalse(
            ScheduleTimeCodec.canAddWindow(
                start = LocalWallTime(10, 0),
                end = LocalWallTime(10, 0),
                existingUtcPairs = emptyList(),
                offsetMinutes = 0,
            ),
        )
        assertFalse(
            ScheduleTimeCodec.canAddWindow(
                start = LocalWallTime(22, 0),
                end = LocalWallTime(7, 0),
                existingUtcPairs = existingUtc,
                offsetMinutes = 180,
            ),
        )
        assertTrue(
            ScheduleTimeCodec.canAddWindow(
                start = LocalWallTime(23, 0),
                end = LocalWallTime(7, 0),
                existingUtcPairs = existingUtc,
                offsetMinutes = 180,
            ),
        )
    }

    @Test
    fun ogColorHexClampsWideGamutP3ChannelsAndMatchesNormalizedHex() {
        // Wide-gamut Display P3 channels can exceed [0, 1] in extended sRGB
        assertEquals("#FF0080", OgColorHex.fromFloatRgb(red = 1.18f, green = -0.14f, blue = 0.5f))
        assertEquals("#00FF00", OgColorHex.fromFloatRgb(red = Float.NaN, green = 2.5f, blue = -99f))
        assertEquals("#6D3DF5", OgColorHex.normalize("6d3df5"))
        assertEquals("#AABBCC", OgColorHex.normalize("#abc"))
        assertNull(OgColorHex.normalize("#ZZZZZZ"))
        assertNull(OgColorHex.normalize("12345"))
        assertTrue(OgColorHex.matches("#6d3df5", "6D3DF5"))
        assertEquals(8, OgColorHex.PRESET_SWATCHES.size)
        assertEquals(0xFF6D3DF5L, OgColorHex.parseArgbLong("#6D3DF5"))
    }

    @Test
    fun profileLinkTypesCoverAll16IosTypesAndDirtyCheckIncludesTitle() {
        assertEquals(16, ProfileLinkType.entries.size)
        assertEquals(ProfileLinkType.Instagram, ProfileLinkType.fromWire("ig"))
        assertEquals(ProfileLinkType.X, ProfileLinkType.fromWire("tw"))
        assertEquals(ProfileLinkType.Email, ProfileLinkType.fromWire("gm"))
        assertEquals(ProfileLinkType.Anghami, ProfileLinkType.fromWire("an"))

        // Bug #12 fix: changing only `title` must mark links dirty
        val base = listOf(EditableProfileLink(rowId = 1, type = ProfileLinkType.GitHub, url = "onvo", title = "Work"))
        val sameDifferentId = listOf(EditableProfileLink(rowId = 99, type = ProfileLinkType.GitHub, url = "onvo", title = "Work"))
        val editedTitle = listOf(EditableProfileLink(rowId = 1, type = ProfileLinkType.GitHub, url = "onvo", title = "OSS"))
        assertFalse(ProfileLinkUtils.hasChanged(sameDifferentId, base))
        assertTrue(ProfileLinkUtils.hasChanged(editedTitle, base))

        val sanitized =
            ProfileLinkUtils.sanitizeForSave(
                listOf(
                    EditableProfileLink(rowId = 1, type = ProfileLinkType.GitHub, url = "  onvo  ", title = "  Code  "),
                    EditableProfileLink(rowId = 2, type = ProfileLinkType.Instagram, url = "   ", title = "Blank"),
                ),
            )
        assertEquals(1, sanitized.size)
        assertEquals("onvo", sanitized[0].url)
        assertEquals("Code", sanitized[0].title)
    }

    @Test
    fun genderSaveTrackerPersistsRevertToInitialValueAfterFirstSave() {
        // Bug #13 fix: "" -> "male" (saved) -> "" MUST still trigger a save
        var tracker = GenderSaveTracker().hydrate("")
        assertFalse(tracker.shouldSave(""))
        assertTrue(tracker.shouldSave("male"))
        tracker = tracker.withSelection("male").onSaveSucceeded("male")
        assertFalse(tracker.shouldSave("male"))
        assertTrue(tracker.shouldSave(""))
        tracker = tracker.withSelection("").onSaveFailed()
        assertEquals("male", tracker.selected)
    }

    @Test
    fun bioCapPasswordValidationAndBlockedWordNormalization() {
        val longBio = "a".repeat(320)
        assertEquals(280, SettingsLogic.clampBio(longBio).length)

        assertEquals(
            SettingsLogic.PasswordValidationError.TooShort,
            SettingsLogic.validatePasswordChange("1234567", "1234567"),
        )
        assertEquals(
            SettingsLogic.PasswordValidationError.Mismatch,
            SettingsLogic.validatePasswordChange("12345678", "87654321"),
        )
        assertNull(SettingsLogic.validatePasswordChange("12345678", "12345678"))

        assertEquals("spam", SettingsLogic.normalizeNewBlockedWord("  SPAM  ", listOf("other")))
        assertNull(SettingsLogic.normalizeNewBlockedWord("   ", emptyList()))
        assertNull(SettingsLogic.normalizeNewBlockedWord("Spam", listOf("spam")))
    }

    @Test
    fun preferenceHydrationGuardBlocksSpuriousPostBeforeHydration() {
        // Bug #11 fix
        val initial = PreferenceHydrationState(loaded = false, loading = true)
        assertFalse(initial.canPersistUserToggle)
        val ready = PreferenceHydrationState(loaded = true, loading = false)
        assertTrue(ready.canPersistUserToggle)
    }
}
