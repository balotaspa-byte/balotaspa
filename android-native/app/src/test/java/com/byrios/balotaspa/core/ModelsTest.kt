package com.byrios.balotaspa.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Date

class ModelsTest {
    @Test
    fun ticketsSurviveAFirestoreRoundTrip() {
        val entries = listOf(
            Entry("12", 1.0, 1.0, GameType.CHANCE, prize = 60.0, status = "winner", winningPosition = "1er", priceId = "default"),
            Entry("3412", 0.5, 1.0, GameType.PALE, status = "loser"),
        )
        val ticket = Ticket(
            id = "t1",
            userId = "uid",
            drawId = "a",
            drawIds = listOf("a"),
            drawNames = listOf("A"),
            entryTypes = listOf(GameType.CHANCE, GameType.PALE),
            hasResults = true,
            isWinner = true,
            drawEntries = listOf(DrawEntryGroup("a", "A", entries, 1.5)),
            entries = entries,
            total = 1.5,
            timestamp = 1_700_000_000_000L,
            totalPrize = 60.0,
            customerName = "Pedro",
            sequenceNumber = 3,
            sellerName = "Ana",
            sellerId = "SELL01",
            commission = 0.3,
            commissionRateApplied = 0.2,
        )
        val data = ticket.toFirestore()
        assertEquals(ticket, ticketFromMap("t1", data))

        @Suppress("UNCHECKED_CAST")
        val firstEntry = (data["entries"] as List<Map<String, Any?>>)[0]
        assertEquals(1L, firstEntry["amount"])
        assertEquals("CHANCE", firstEntry["type"])
        assertEquals(1.5, data["total"])
        assertFalse(data.containsKey("isPaid"))
    }

    @Test
    fun drawsSurviveAFirestoreRoundTrip() {
        val draw = Draw(
            id = "d1",
            drawType = "special",
            name = "Gordito",
            drawTime = "13:00",
            drawTimeSort = 780,
            closeTime = "12:55",
            closeTimeSort = 775,
            excessBaseline = mapOf("global" to mapOf("71" to 8.0, "05" to 0.5)),
            excessThreshold = 5.0,
            digitsMode = 4,
            prizeCount = 2,
            chancePricePerPiece = 0.25,
            specialChancePayouts = listOf(14.0, null),
            chanceMatchPosition = "first",
            specialPrizeRules = listOf(
                SpecialPrizeRule(resultDigits = 5, chanceEnabled = true, chanceSegment = "last", billeteExtraPayouts = listOf(0.0, 2.5)),
                null,
            ),
            specialPalePairs = listOf(SpecialPalePairRule(0, 1, true, 1.5)),
            allowedSpecialBets = AllowedSpecialBets(chance = true, pale = true),
            results = listOf("12345", "6789"),
            resultsEnteredAt = 1_700_000_100_000L,
            createdAt = 1_700_000_000_000L,
            updatedAt = 1_700_000_050_000L,
            createdBy = "ceo",
            updatedBy = "ceo",
            saleTransferFromDay = 20_600L,
            saleTransferToDay = 20_602L,
            saleTransferStartAt = 1_779_840_000_000L,
            saleTransferEndAt = 1_780_012_800_000L,
        )
        assertEquals(draw, drawFromMap("d1", draw.toFirestore()))
    }

    @Test
    fun publicDrawDataKeepsResultsButNotPrivateSalesBaselines() {
        val draw = Draw(
            id = "d",
            name = "Sorteo",
            results = listOf("07", "08", "09"),
            excessBaseline = mapOf("global" to mapOf("07" to 30.0)),
            excessThreshold = 50.0,
            saleTransferFromDay = 20_600L,
            saleTransferToDay = 20_602L,
            saleTransferStartAt = 1_779_840_000_000L,
            saleTransferEndAt = 1_780_012_800_000L,
        )
        val data = draw.toPublicFirestore()
        assertFalse(data.containsKey("excessBaseline"))
        assertFalse(data.containsKey("excessThreshold"))
        assertFalse(data.containsKey("saleTransferFromDay"))
        assertFalse(data.containsKey("saleTransferToDay"))
        assertEquals(
            draw.copy(
                excessBaseline = null,
                excessThreshold = null,
                saleTransferFromDay = null,
                saleTransferToDay = null,
                saleTransferStartAt = null,
                saleTransferEndAt = null,
            ),
            drawFromMap(draw.id, data),
        )
    }

    @Test
    fun parsingToleratesMixedNumberTypesAndSkipsInvalidEntries() {
        val ticket = ticketFromMap(
            "x",
            mapOf(
                "timestamp" to Date(1_000L),
                "sequenceNumber" to 3.0,
                "total" to 2L,
                "drawIds" to "not-a-list",
                "entries" to listOf(
                    mapOf("number" to 12, "type" to "CHANCE", "amount" to 1),
                    mapOf("number" to "34", "type" to "UNKNOWN", "amount" to 1),
                    "garbage",
                    mapOf("number" to "56", "type" to "PALE", "amount" to 1L, "pieces" to 1.0),
                ),
            ),
        )!!
        assertEquals(1_000L, ticket.timestamp)
        assertEquals(3, ticket.sequenceNumber)
        assertEquals(2.0, ticket.total, 1e-9)
        assertEquals(emptyList<String>(), ticket.drawIds)
        assertEquals(listOf(Entry("56", 1.0, 1.0, GameType.PALE)), ticket.entries)

        assertNull(ticketFromMap("y", mapOf("total" to 1L)))

        val draw = drawFromMap("d", mapOf("drawTimeSort" to 780.0, "results" to listOf("12", 34)))!!
        assertEquals(780, draw.drawTimeSort)
        assertEquals(2, draw.digitsMode)
        assertEquals(listOf("12", ""), draw.results)
        assertEquals(true, draw.isActive)
    }

    @Test
    fun usersNeedASupportedRole() {
        val seller = appUserFromMap("u1", mapOf("name" to "Ana", "username" to "ana", "role" to "vendedor"))!!
        assertEquals(UserRole.VENDEDOR, seller.role)
        assertEquals(0.2, seller.commission, 1e-9)
        assertEquals("active", seller.status)
        assertNull(appUserFromMap("u2", mapOf("role" to "admin")))
    }

    @Test
    fun settingsMergeKeepDefaultsForMissingFields() {
        val general = AppSettings().mergeGeneral(
            mapOf(
                "commissionRate" to 0.25,
                "chancePrices" to listOf(mapOf("id" to "p2", "name" to "Dos", "value" to 2L, "payouts" to mapOf("first" to 120L))),
            ),
        )
        assertEquals(1.0, general.pricePerTime, 1e-9)
        assertEquals(0.25, general.commissionRate, 1e-9)
        assertEquals(listOf(ChancePrice("p2", "Dos", 2.0, null, ChancePayouts(120.0, 8.0, 4.0))), general.chancePrices)

        val billete = BilleteSettings().merge(mapOf("unitPrice" to 2L, "payouts" to mapOf("secondPrize" to mapOf("exact4" to 700L))))
        assertEquals(2.0, billete.unitPrice, 1e-9)
        assertEquals(BilletePayouts(700.0, 20.0, 2.0), billete.payouts.secondPrize)
        assertEquals(BilletePayoutTable().firstPrize, billete.payouts.firstPrize)
    }
}
