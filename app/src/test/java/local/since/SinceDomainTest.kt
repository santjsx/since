package local.since

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayInputStream
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZonedDateTime

class SinceDomainTest {

    private val utc = ZoneId.of("UTC")
    private val ny = ZoneId.of("America/New_York")

    // Test 02: Blank, whitespace, 80 vs 81 characters, Unicode/Telugu, normalization
    @Test
    fun testNameBoundariesAndUnicodeNormalization() {
        assertEquals(0, characters(""))
        assertEquals(0, characters("   ".trim()))
        val exact80 = "a".repeat(80)
        val over81 = "a".repeat(81)
        assertEquals(80, characters(exact80))
        assertEquals(81, characters(over81))

        val telugu = "బట్టలు మార్చడం"
        assertTrue(characters(telugu) in 1..80)
        assertEquals(normalized("  Haircut "), normalized("haircut"))
        assertEquals(normalized(telugu), normalized(" $telugu "))
    }

    // Test 03: No entry, 14-day interval, no first due date -> "Never logged", no invented date
    @Test
    fun testNoEntryWithoutFirstDateHasNoDueDate() {
        val tracker = Tracker(name = "Haircut", every = 14, unit = "days", first = null)
        val row = Row(tracker, last = null, count = 0)
        val today = LocalDate.of(2026, 3, 10)
        assertNull(row.dueIn(utc))
        assertEquals(4, row.group(today, utc))
        assertEquals("Starts after your first log", row.status(today, utc))
        assertEquals("Never logged", elapsed(null, ZonedDateTime.of(2026, 3, 10, 9, 0, 0, 0, utc).toInstant().toEpochMilli(), utc))
    }

    // Test 04: Initial due 12 March, first log 10 March, interval 7 days -> 17 March; removing restores 12 March
    @Test
    fun testInitialDueLifecycle() {
        val initialDue = LocalDate.of(2026, 3, 12)
        val tracker = Tracker(name = "Water plants", every = 7, unit = "days", first = initialDue)
        assertEquals(initialDue, tracker.due(null, utc))

        val log10 = ZonedDateTime.of(2026, 3, 10, 8, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals(LocalDate.of(2026, 3, 17), tracker.due(log10, utc))

        // Removing only entry restores fallback initial due date
        assertEquals(initialDue, tracker.due(null, utc))
    }

    // Test 05: Everyday journey — 1 March, due 8 March, complete 10 March -> due 17 March
    @Test
    fun testEverydayBedSheetsJourney() {
        val tracker = Tracker(name = "Change bedsheets", every = 7, unit = "days")
        val mar1 = ZonedDateTime.of(2026, 3, 1, 10, 0, 0, 0, utc).toInstant().toEpochMilli()
        val mar8 = ZonedDateTime.of(2026, 3, 8, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        val mar10 = ZonedDateTime.of(2026, 3, 10, 14, 0, 0, 0, utc).toInstant().toEpochMilli()

        val rowOnMar8 = Row(tracker, mar1, 1)
        assertEquals(LocalDate.of(2026, 3, 8), rowOnMar8.dueIn(utc))
        assertEquals(1, rowOnMar8.group(LocalDate.of(2026, 3, 8), utc)) // Today
        assertEquals("Due today", rowOnMar8.status(LocalDate.of(2026, 3, 8), utc))
        assertEquals("7 days ago", elapsed(mar1, mar8, utc))

        // Overdue on March 10 before completing
        val rowOnMar10Before = Row(tracker, mar1, 1)
        assertEquals(0, rowOnMar10Before.group(LocalDate.of(2026, 3, 10), utc)) // Overdue
        assertEquals("Overdue by 2 days", rowOnMar10Before.status(LocalDate.of(2026, 3, 10), utc))

        // Completed on March 10 -> next due March 17
        val rowOnMar10After = Row(tracker, mar10, 2)
        assertEquals(LocalDate.of(2026, 3, 17), rowOnMar10After.dueIn(utc))
        assertEquals(2, rowOnMar10After.group(LocalDate.of(2026, 3, 10), utc)) // Upcoming
    }

    // Test 07: 31 January plus one month in 2027 (28 Feb) and 2028 (29 Feb leap year)
    @Test
    fun testMonthClampingAndLeapYears() {
        val tracker = Tracker(name = "Bike service", every = 1, unit = "months")
        val jan31_2027 = ZonedDateTime.of(2027, 1, 31, 9, 0, 0, 0, utc).toInstant().toEpochMilli()
        val jan31_2028 = ZonedDateTime.of(2028, 1, 31, 9, 0, 0, 0, utc).toInstant().toEpochMilli()

        assertEquals(LocalDate.of(2027, 2, 28), tracker.due(jan31_2027, utc))
        assertEquals(LocalDate.of(2028, 2, 29), tracker.due(jan31_2028, utc))
    }

    // Test 08: Log 23:59, view 00:01 next day -> "Yesterday", one-day interval due today
    @Test
    fun testMidnightBoundaryElapsedAndDue() {
        val tracker = Tracker(name = "Journal", every = 1, unit = "days")
        val dec1_2359 = ZonedDateTime.of(2026, 12, 1, 23, 59, 0, 0, utc).toInstant().toEpochMilli()
        val dec2_0001 = ZonedDateTime.of(2026, 12, 2, 0, 1, 0, 0, utc).toInstant().toEpochMilli()

        assertEquals("Yesterday", elapsed(dec1_2359, dec2_0001, utc))
        assertEquals("Due today", Row(tracker, dec1_2359, 1).status(LocalDate.of(2026, 12, 2), utc))
    }

    // Test 09: New York spring gap 02:30 -> 03:00 EDT; autumn overlap 01:30 -> earlier EDT offset once
    @Test
    fun testNewYorkDstGapAndOverlap() {
        val springGapDate = LocalDate.of(2026, 3, 8)
        val springResolved = reminderAt(springGapDate, LocalTime.of(2, 30), ny).local(ny)
        assertEquals(3, springResolved.hour)
        assertEquals(0, springResolved.minute)
        assertEquals("-04:00", springResolved.offset.toString())

        val autumnOverlapDate = LocalDate.of(2026, 11, 1)
        val autumnResolved = reminderAt(autumnOverlapDate, LocalTime.of(1, 30), ny).local(ny)
        assertEquals(1, autumnResolved.hour)
        assertEquals(30, autumnResolved.minute)
        // Earlier occurrence during fall-back is EDT (-04:00), not EST (-05:00)
        assertEquals("-04:00", autumnResolved.offset.toString())
    }

    // Test 10: Clock rollback -> shows Check device time
    @Test
    fun testClockRollbackDetected() {
        val future = ZonedDateTime.of(2026, 12, 28, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        val nowMs = ZonedDateTime.of(2026, 12, 27, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertTrue(elapsed(future, nowMs, utc).contains("Check device time"))
    }

    @Test
    fun testElapsedBoundaries() {
        val base = ZonedDateTime.of(2026, 6, 15, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals("Just now", elapsed(base - 59_000L, base, utc))
        assertEquals("1 minute ago", elapsed(base - 60_000L, base, utc))
        assertEquals("5 minutes ago", elapsed(base - 5 * 60_000L, base, utc))
        assertEquals("1 hour ago", elapsed(base - 3_600_000L, base, utc))
        assertEquals("3 hours ago", elapsed(base - 3 * 3_600_000L, base, utc))
        val thirtyDaysAgo = ZonedDateTime.of(2026, 5, 16, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
        assertTrue(elapsed(thirtyDaysAgo, base, utc).startsWith("30 days ago · "))
    }

    @Test
    fun testElapsedPartsDisplayAndSpokenLabels() {
        val base = ZonedDateTime.of(2026, 6, 15, 12, 0, 0, 0, utc).toInstant().toEpochMilli()

        val empty = elapsedParts(null, base, utc)
        assertTrue(empty.isEmpty)
        assertEquals("—", empty.hero)
        assertEquals("Never logged", empty.spoken)

        val future = elapsedParts(base + 60_000L, base, utc)
        assertTrue(future.isFuture)
        assertEquals("!", future.hero)
        assertTrue(future.spoken.contains("Check device time"))

        val justNow = elapsedParts(base - 10_000L, base, utc)
        assertEquals("NOW", justNow.hero)
        assertEquals("Just now", justNow.spoken)

        val mins = elapsedParts(base - 5 * 60_000L, base, utc)
        assertEquals("5", mins.hero)
        assertEquals("MINS", mins.unit)
        assertEquals("5 minutes ago", mins.spoken)

        val oneDay = elapsedParts(base - 24 * 3_600_000L, base, utc)
        assertEquals("1", oneDay.hero)
        assertEquals("YDAY", oneDay.unit)
        assertEquals("Yesterday", oneDay.spoken)

        val nineDays = elapsedParts(base - 9 * 24 * 3_600_000L, base, utc)
        assertEquals("9", nineDays.hero)
        assertEquals("DAYS", nineDays.unit)
        assertEquals("9 days ago", nineDays.spoken)
        assertNull(nineDays.extraDate)

        val old = elapsedParts(base - 35 * 24 * 3_600_000L, base, utc)
        assertEquals("35", old.hero)
        assertEquals("DAYS", old.unit)
        assertNotNull(old.extraDate)
    }

    @Test
    fun testHomeGroupingOrderPinnedFirst() {
        val today = LocalDate.of(2026, 3, 10)
        val mar8 = ZonedDateTime.of(2026, 3, 8, 9, 0, 0, 0, utc).toInstant().toEpochMilli()
        val mar1 = ZonedDateTime.of(2026, 3, 1, 9, 0, 0, 0, utc).toInstant().toEpochMilli()

        val overdueUnpinned = Row(Tracker(id = "1", name = "Alpha", every = 7, unit = "days", pin = false), mar1, 1)
        val overduePinned = Row(Tracker(id = "2", name = "Zeta", every = 7, unit = "days", pin = true), mar1, 1)
        val todayItem = Row(Tracker(id = "3", name = "Plants", every = 2, unit = "days"), mar8, 1)
        val trackingItem = Row(Tracker(id = "4", name = "Haircut", every = 0), mar8, 1)
        val emptyItem = Row(Tracker(id = "5", name = "Dentist", every = 0), null, 0)

        val groups = homeGroups(
            listOf(emptyItem, overdueUnpinned, trackingItem, todayItem, overduePinned),
            today,
            filter = 0,
            query = "",
            zone = utc
        )
        assertEquals(listOf(0, 1, 3, 4), groups.keys.toList())
        assertEquals(listOf("2", "1"), groups[0]!!.map { it.a.id })
        assertEquals(listOf("3"), groups[1]!!.map { it.a.id })
    }

    @Test
    fun testBackupRoundTripAndValidation() {
        val mar1 = ZonedDateTime.of(2026, 3, 1, 10, 0, 0, 0, utc).toInstant().toEpochMilli()
        val t1 = Tracker(
            id = "act-1",
            name = "బట్టలు మార్చడం",
            created = mar1,
            updated = mar1,
            pin = true,
            every = 7,
            unit = "days",
            notifyMe = true,
            time = LocalTime.of(9, 30)
        )
        val e1 = Entry(
            id = "ent-1",
            owner = "act-1",
            at = mar1,
            note = "Line 1\nLine 2",
            zone = "Asia/Kolkata",
            offset = 19800,
            createdAt = mar1,
            updatedAt = mar1,
            source = "manual"
        )
        val bundle = BackupBundle(BACKUP_FORMAT_VERSION, mar1 + 1000, listOf(t1), listOf(e1))
        val encoded = encodeBackupJson(bundle)

        // Ensure private delivery tokens/settings are NOT leaked into export JSON
        assertFalse(encoded.contains("\"token\""))
        assertFalse(encoded.contains("\"delivered\""))
        assertFalse(encoded.contains("\"snooze\""))

        val decoded = decodeAndValidateBackup(encoded, mar1 + 5000)
        assertEquals(1, decoded.activities.size)
        assertEquals(1, decoded.entries.size)
        assertEquals("బట్టలు మార్చడం", decoded.activities[0].name)
        assertEquals("Line 1\nLine 2", decoded.entries[0].note)
        assertEquals("Asia/Kolkata", decoded.entries[0].zone)
        assertTrue(decoded.activities[0].notifyMe)

        val preview = buildRestorePreview(decoded, emptyList(), mar1 + 5000, utc)
        assertEquals(1, preview.incomingPausedAlerts)
        assertEquals(0, preview.incomingFutureEntries)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testBackupRejectsUnsupportedVersion() {
        decodeAndValidateBackup("""{"formatVersion":99,"activities":[],"completions":[]}""")
    }

    @Test(expected = IllegalArgumentException::class)
    fun testBackupRejectsBrokenForeignKey() {
        val json = """
            {
              "formatVersion": 1,
              "exportedAt": 1000,
              "activities": [],
              "completions": [{"id":"e1","activityId":"missing","occurredAt":1000}]
            }
        """.trimIndent()
        decodeAndValidateBackup(json)
    }

    @Test(expected = IllegalArgumentException::class)
    fun testBackupRejectsOversizedStream() {
        val payload = ByteArray(1024) { 'a'.code.toByte() }
        readBoundedUtf8(ByteArrayInputStream(payload), maxBytes = 512L)
    }

    @Test
    fun testSharedClockDelayScalesDownForIdleDays() {
        val clock = ZonedDateTime.of(2026, 5, 10, 10, 0, 0, 0, utc).toInstant().toEpochMilli()
        val oldEntry = ZonedDateTime.of(2026, 5, 1, 10, 0, 0, 0, utc).toInstant().toEpochMilli()
        val row = Row(Tracker(name = "Old"), oldEntry, 1)
        val delayMs = nextClockTickDelayMs(listOf(row), clock, utc)
        // Should wait until local midnight (14 hours = 50,400,000 ms), NOT 1 second!
        assertTrue("Expected delay until midnight, got $delayMs", delayMs >= 13 * 3_600_000L)

        // When entry is 10s old, wait ~50s until 1-minute mark
        val freshRow = Row(Tracker(name = "Fresh"), clock - 10_000L, 1)
        val freshDelay = nextClockTickDelayMs(listOf(freshRow), clock, utc)
        assertTrue("Expected ~50s delay, got $freshDelay", freshDelay in 49_000L..51_000L)
    }

    @Test
    fun testHomeGroupsUnicodeNormalizedSearch() {
        val today = LocalDate.of(2026, 3, 10)
        val cafe = Row(Tracker(id = "1", name = "Café beans"), null, 0)
        val haircut = Row(Tracker(id = "2", name = "Haircut"), null, 0)

        // Decomposed NFD accent matches composed NFC name
        val nfdGroups = homeGroups(listOf(cafe, haircut), today, filter = 0, query = "cafe\u0301", zone = utc)
        assertEquals(listOf("1"), nfdGroups[4]?.map { it.a.id })

        // Full-width ASCII query matches standard ASCII via NFKC
        val fwGroups = homeGroups(listOf(cafe, haircut), today, filter = 0, query = "Ｈａｉｒｃｕｔ", zone = utc)
        assertEquals(listOf("2"), fwGroups[4]?.map { it.a.id })
    }

    @Test
    fun testBackupRejectsNullLiteralsAndWrongTypes() {
        val cases = listOf(
            """{"formatVersion":"1","activities":[],"completions":[]}""",
            """{"formatVersion":1.5,"activities":[],"completions":[]}""",
            """{"formatVersion":1,"activities":[{"id":null,"displayName":"A","createdAt":1000}],"completions":[]}""",
            """{"formatVersion":1,"activities":[{"id":"a1","displayName":null,"createdAt":1000}],"completions":[]}""",
            """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000.5}],"completions":[]}""",
            """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000,"pinned":"true"}],"completions":[]}""",
            """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000,"intervalValue":"7","intervalUnit":"days"}],"completions":[]}""",
            """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000}],"completions":[{"id":"e1","activityId":"a1","occurredAt":1000,"createdAt":-1}]}""",
            """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000}],"completions":[{"id":"e1","activityId":"a1","occurredAt":1000,"updatedAt":-5}]}""",
            """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000}],"completions":[{"id":"e1","activityId":"a1","occurredAt":1000,"source":"${"x".repeat(41)}"}]}"""
        )
        for (payload in cases) {
            try {
                decodeAndValidateBackup(payload)
                fail("Expected IllegalArgumentException for payload: $payload")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun testBackupBoundariesAndDuplicates() {
        val valid = """
            {
              "formatVersion": 1,
              "exportedAt": 5000,
              "activities": [
                {"id":"a1","displayName":"${"n".repeat(80)}","createdAt":1000},
                {"id":"a2","displayName":"${"n".repeat(80)}","createdAt":1000}
              ],
              "completions": [
                {"id":"e1","activityId":"a1","occurredAt":2000,"note":"${"c".repeat(1000)}"}
              ]
            }
        """.trimIndent()
        val parsed = decodeAndValidateBackup(valid, 6000)
        assertEquals(2, parsed.activities.size)
        assertEquals(1000, characters(parsed.entries[0].note))

        val tooLongName = """{"formatVersion":1,"activities":[{"id":"a1","displayName":"${"n".repeat(81)}","createdAt":1000}],"completions":[]}"""
        val tooLongNote = """{"formatVersion":1,"activities":[{"id":"a1","displayName":"Ok","createdAt":1000}],"completions":[{"id":"e1","activityId":"a1","occurredAt":2000,"note":"${"c".repeat(1001)}"}]}"""
        val dupActivity = """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000},{"id":"a1","displayName":"B","createdAt":1000}],"completions":[]}"""
        val dupTimestamp = """{"formatVersion":1,"activities":[{"id":"a1","displayName":"A","createdAt":1000}],"completions":[{"id":"e1","activityId":"a1","occurredAt":2000},{"id":"e2","activityId":"a1","occurredAt":2000}]}"""

        for (bad in listOf(tooLongName, tooLongNote, dupActivity, dupTimestamp)) {
            try {
                decodeAndValidateBackup(bad)
                fail("Expected IllegalArgumentException for boundary payload")
            } catch (_: IllegalArgumentException) {
                // expected
            }
        }
    }

    @Test
    fun testComputeIntervalStats() {
        assertNull(computeIntervalStats(emptyList(), targetDays = 7, zone = utc))
        val day1 = ZonedDateTime.of(2026, 3, 1, 9, 0, 0, 0, utc).toInstant().toEpochMilli()
        val day8 = ZonedDateTime.of(2026, 3, 8, 9, 0, 0, 0, utc).toInstant().toEpochMilli()
        val day17 = ZonedDateTime.of(2026, 3, 17, 9, 0, 0, 0, utc).toInstant().toEpochMilli()
        val day23 = ZonedDateTime.of(2026, 3, 23, 9, 0, 0, 0, utc).toInstant().toEpochMilli()

        assertNull(computeIntervalStats(listOf(Entry(owner = "a", at = day1)), targetDays = 7, zone = utc))

        // Unsorted input must produce chronological gaps: [7, 9, 6]
        val stats = computeIntervalStats(
            listOf(
                Entry(owner = "a", at = day17),
                Entry(owner = "a", at = day1),
                Entry(owner = "a", at = day23),
                Entry(owner = "a", at = day8)
            ),
            targetDays = targetIntervalDays(1, "weeks"),
            zone = utc
        )
        assertNotNull(stats)
        assertEquals(listOf(7L, 9L, 6L), stats!!.gapsDays)
        assertEquals(6L, stats.minDays)
        assertEquals(9L, stats.maxDays)
        assertEquals(7, stats.targetDays)
        assertEquals(7.333, stats.averageDays, 0.01)
        assertNull(targetIntervalDays(0, "days"))
        assertEquals(30, targetIntervalDays(1, "months"))

        // Capped to maxGaps most recent intervals
        val many = (0..15).map { d ->
            Entry(owner = "a", at = ZonedDateTime.of(2026, 1, 1 + d, 9, 0, 0, 0, utc).toInstant().toEpochMilli())
        }
        val capped = computeIntervalStats(many, targetDays = null, zone = utc, maxGaps = 12)
        assertEquals(12, capped!!.gapsDays.size)
        assertNull(capped.targetDays)
    }
}
