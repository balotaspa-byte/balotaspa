package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Test

class BackingPolicyTest {
    private val today = 20_600L
    private val seller = AppUser("ana", "Ana", "ana", role = UserRole.VENDEDOR)
    private val draw = Draw("d", closeTimeSort = 17 * 60, excessThreshold = 30.0)
    private val settings = AppSettings(saleLimits = SaleLimitSettings(
        perSeller = SaleLimits(perNumber = 40.0, total = 3.0),
        shared = SaleLimits(perNumber = 2.0, total = 1.0),
    ))
    private fun at(hour: Int) = panamaMidnight(today) + hour * 3_600_000L
    private fun expect(expected: Double?, actual: Double?) {
        if (expected == null) assertNull(actual) else assertEquals(expected, requireNotNull(actual), 0.0)
    }

    @Test fun legacyPrecedenceNeverTreatsAnOldSaleLimitOfZeroAsAllExcess() {
        val personal = seller.copy(saleLimits = UserSaleLimits(perNumber = 20.0, total = 1.0))
        val noDrawCap = draw.copy(excessThreshold = null)
        expect(10.0, backingFor(personal.copy(excessThreshold = 10.0), draw, today, settings))
        expect(20.0, backingFor(personal, draw, today, settings))
        expect(30.0, backingFor(seller, draw, today, settings))
        expect(40.0, backingFor(null, noDrawCap, today, settings))
        val optedOut = seller.copy(saleLimits = UserSaleLimits(perNumber = 0.0, total = 1.0))
        expect(null, backingFor(optedOut, noDrawCap, today, settings))
        expect(30.0, backingFor(optedOut, draw, today, settings))
        expect(0.0, backingFor(seller, draw.copy(excessThreshold = 0.0), today, settings))
        val onlyTotalsAndShared = settings.copy(saleLimits = settings.saleLimits.copy(perSeller = SaleLimits(total = 9.0)))
        expect(null, backingFor(seller, noDrawCap, today, onlyTotalsAndShared))
    }

    @Test fun firstEditFreezesYesterdayEvenWhenAdminOpensSettingsBeforeMigrationFinishes() {
        val draws = listOf(draw, Draw("other", isActive = false))
        val occurrence = backingOccurrence(draws, at(12))
        val plan = BackingEditPlan(draws, settings, occurrence, at(12))
        val observed = observeBacking(seller, draw, occurrence.day, settings)
        val first = plan.revised(seller, observed, 0.0)
        val migrated = seller.copy(backing = first)
        assertEquals(today - 1, first.baselineDay)
        expect(30.0, backingFor(migrated, draw.copy(excessThreshold = 999.0), today - 1, AppSettings()))
        expect(40.0, backingFor(migrated, Draw("other", excessThreshold = 999.0), today - 1, AppSettings()))
        expect(14.0, backingFor(migrated, Draw("deletedArchivedDraw", excessThreshold = 14.0), today - 1, AppSettings()))
        expect(0.0, backingFor(migrated, draw, today, settings))
        assertSame(first, freezeLegacyBacking(migrated, emptyList(), AppSettings(), today + 5))
        val justFrozen = freezeLegacyBacking(seller, draws, settings, today - 1)
        assertEquals(first, plan.revised(seller.copy(backing = justFrozen), observed, 0.0))
    }

    @Test fun editingAnEarlierOccurrenceKeepsFutureUnlimitedAndZeroChangesAcrossProfileUpdates() {
        val baseline = freezeLegacyBacking(seller, listOf(draw), settings, today - 1)
        val previous = seller.copy(backing = baseline.copy(changes = mapOf(today + 2 to null, today + 4 to 0.0)))
        val occurrence = backingOccurrence(listOf(draw), at(12))
        val changed = BackingEditPlan(listOf(draw), settings, occurrence, at(12)).revised(
            previous, observeBacking(previous, draw, today, settings), 85.0,
        )
        val profile = seller.copy(backing = changed).toFirestore() + ("name" to "Nombre nuevo")
        val restored = requireNotNull(appUserFromMap(seller.id, profile))
        assertEquals(changed, restored.backing)
        expect(30.0, backingFor(restored, draw, today - 1, settings))
        expect(85.0, backingFor(restored, draw, today + 1, settings))
        expect(null, backingFor(restored, draw, today + 3, settings))
        expect(0.0, backingFor(restored, draw, today + 4, settings))
        val newAccount = seller.copy(backing = UserBacking(today, null))
        expect(null, backingFor(newAccount, draw, today, settings))
    }

    @Test fun previewsCannotOverwriteConcurrentPolicyChangesOrSurviveAClosingTimeOrTransfer() {
        val draws = listOf(draw)
        val baseline = freezeLegacyBacking(seller, draws, settings, today - 1)
        val original = seller.copy(backing = baseline)
        val occurrence = backingOccurrence(draws, at(16))
        val old = observeBacking(original, draw, occurrence.day, settings)
        val concurrent = original.copy(backing = baseline.copy(changes = mapOf(today + 2 to 200.0)))
        val plan = BackingEditPlan(draws, settings, occurrence, at(16))
        assertThrows(StoreException::class.java) { plan.revised(concurrent, old, 90.0) }
        assertThrows(StoreException::class.java) { BackingEditPlan(draws, settings, occurrence, at(17)) }
        assertThrows(StoreException::class.java) { backingOccurrence(listOf(draw.copy(saleTransferFromDay = today)), at(16)) }
    }

    @Test fun closedAppliesToNextOccurrenceEvenForLegacyOrExhaustedCalendars() {
        val scheduled = draw.copy(scheduleDays = listOf(today, today + 4))
        assertEquals(today, backingOccurrence(listOf(scheduled), at(16)).day)
        assertEquals(today + 4, backingOccurrence(listOf(scheduled), at(17)).day)
        assertEquals(today + 1, backingOccurrence(listOf(draw.copy(scheduleDays = listOf(today))), at(17)).day)
        assertEquals(today + 4, backingOccurrence(listOf(draw.copy(scheduleDays = listOf(today + 4))), at(20)).day)
        assertEquals(today + 1, backingOccurrence(listOf(draw), at(17)).day)
        assertEquals(today + 1, backingOccurrence(listOf(draw.copy(results = listOf("12"))), at(12)).day)
        // Old results don't close today's occurrence. Before the 02:00 rollover, no edit can backdate to yesterday.
        val stale = draw.copy(results = listOf("12"), resultsEnteredAt = at(12) - 86_400_000L)
        assertEquals(today, backingOccurrence(listOf(stale), at(12)).day)
        assertEquals(today, backingOccurrence(listOf(draw), at(1)).day)
        assertEquals(today, backingOccurrence(listOf(draw.copy(closeTimeSort = 90)), at(1)).day)
        assertEquals(today - 2, backingYesterday(listOf(draw), at(1)))
        assertEquals(today - 1, backingYesterday(listOf(scheduled), at(1)))
    }

    @Test fun inputNeverSilentlyTurnsBlankNegativeOrMalformedAmountsIntoUnlimitedOrZero() {
        expect(0.0, parseBackingPieces("0"))
        expect(100.5, parseBackingPieces("100,50"))
        listOf("", "-5", "1.2.3", "NaN", "Infinity", "0.001", "1e9", "9999999999999999999").forEach {
            assertThrows(StoreException::class.java) { parseBackingPieces(it) }
        }
    }
}
