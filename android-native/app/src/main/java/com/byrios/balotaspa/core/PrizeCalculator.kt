package com.byrios.balotaspa.core

data class PrizeResult(val prize: Double, val winningPosition: String? = null)

private val NO_PRIZE = PrizeResult(0.0)

/** Exact port of prizeCalculator.ts `calculateEntryPrize`. */
fun calculateEntryPrize(entry: Entry, draw: Draw, settings: AppSettings): PrizeResult {
    if (!hasCompleteDrawResults(draw)) return NO_PRIZE

    val results = draw.results ?: emptyList()
    val r1 = results.getOrNull(0)
    val r2 = results.getOrNull(1)
    val r3 = results.getOrNull(2)
    var prize = 0.0
    var winningPosition: String? = null

    val win1 = if (!r1.isNullOrEmpty()) getResultDigitsForPlay(draw, r1, 2, PlayKind.CHANCE, 0) else ""
    val win2 = if (!r2.isNullOrEmpty()) getResultDigitsForPlay(draw, r2, 2, PlayKind.CHANCE, 1) else ""
    val win3 = if (!r3.isNullOrEmpty()) getResultDigitsForPlay(draw, r3, 2, PlayKind.CHANCE, 2) else ""

    when (entry.type) {
        GameType.CHANCE -> {
            val priceConfig = settings.chancePrices.firstOrNull { it.id == entry.priceId }
                ?: settings.chancePrices.firstOrNull { it.isDefault == true }
            val chancePayouts = priceConfig?.payouts ?: ChancePayouts()

            if (draw.isSpecial) {
                val defaultPayouts = listOf(chancePayouts.first, chancePayouts.second, chancePayouts.third)
                results.forEachIndexed { index, result ->
                    val rule = draw.specialPrizeRules?.getOrNull(index)
                    val skip = if (rule != null) !rule.chanceEnabled else draw.allowedSpecialBets.chance == false
                    if (skip) return@forEachIndexed
                    val winningDigits = getResultDigitsForPlay(draw, result, 2, PlayKind.CHANCE, index)
                    val payout = rule?.chancePayoutPerPiece
                        ?: draw.specialChancePayouts?.getOrNull(index)
                        ?: defaultPayouts[minOf(index, 2)]
                    if (entry.number == winningDigits) {
                        prize += entry.pieces * payout
                        if (winningPosition == null) winningPosition = getWinningPosition(index)
                    }
                }
                return PrizeResult(prize, winningPosition)
            }

            val playedNum = jsSlice(entry.number, -2)
            val chanceMatches = listOf(
                Triple(jsSlice(r1 ?: "", -2), chancePayouts.first, "1er"),
                Triple(jsSlice(r2 ?: "", -2), chancePayouts.second, "2do"),
                Triple(jsSlice(r3 ?: "", -2), chancePayouts.third, "3er"),
            )
            chanceMatches.forEach { (result, payout, position) ->
                if (playedNum == result) {
                    prize += entry.pieces * payout
                    if (winningPosition == null) winningPosition = position
                }
            }
        }

        GameType.PALE -> {
            val (n1, n2) = getPaleParts(entry.number) ?: return NO_PRIZE

            if (draw.isSpecial) {
                val defaults = settings.pale.payouts
                val legacyPairs = listOf(
                    SpecialPalePairRule(0, 1, true, defaults.firstSecond),
                    SpecialPalePairRule(0, 2, true, defaults.firstThird),
                    SpecialPalePairRule(1, 2, true, defaults.secondThird),
                )
                val pairs = draw.specialPalePairs?.takeIf { it.isNotEmpty() } ?: legacyPairs
                pairs.filter { it.enabled }.forEach { pair ->
                    val firstResult = results.getOrNull(pair.firstPrizeIndex)
                    val secondResult = results.getOrNull(pair.secondPrizeIndex)
                    if (firstResult.isNullOrEmpty() || secondResult.isNullOrEmpty()) return@forEach
                    val firstDigits = getResultDigitsForPlay(draw, firstResult, 2, PlayKind.CHANCE, pair.firstPrizeIndex)
                    val secondDigits = getResultDigitsForPlay(draw, secondResult, 2, PlayKind.CHANCE, pair.secondPrizeIndex)
                    if ((n1 == firstDigits && n2 == secondDigits) || (n1 == secondDigits && n2 == firstDigits)) {
                        prize += entry.amount * pair.multiplier
                        if (winningPosition == null) {
                            winningPosition = "${getWinningPosition(pair.firstPrizeIndex)} + ${getWinningPosition(pair.secondPrizeIndex)}"
                        }
                    }
                }
                return PrizeResult(prize, winningPosition)
            }

            val palePayouts = settings.pale.payouts
            fun matchesPair(first: String, second: String) = (n1 == first && n2 == second) || (n1 == second && n2 == first)

            if (matchesPair(win1, win2)) {
                prize = entry.amount * palePayouts.firstSecond
                winningPosition = "1er + 2do"
            } else if (matchesPair(win1, win3)) {
                prize = entry.amount * palePayouts.firstThird
                winningPosition = "1er + 3er"
            } else if (matchesPair(win2, win3)) {
                prize = entry.amount * palePayouts.secondThird
                winningPosition = "2do + 3er"
            }
        }

        GameType.BILLETE -> {
            if (!draw.isSpecial && draw.digitsMode != 4) return NO_PRIZE
            val table = settings.billete.payouts
            val payouts = listOf(table.firstPrize, table.secondPrize, table.thirdPrize)

            results.forEachIndexed { idx, result ->
                val rule = draw.specialPrizeRules?.getOrNull(idx)
                if (draw.isSpecial && (rule?.billeteEnabled != true || result.length < 4)) return@forEachIndexed
                val payoutTable = payouts[minOf(idx, payouts.size - 1)]
                val winningDigits = getResultDigitsForPlay(draw, result, 4, PlayKind.BILLETE, idx)
                val played = entry.number
                var best = 0.0

                if (played == winningDigits) {
                    best = payoutTable.exact4
                } else if (
                    jsSubstring(played, 0, 3) == jsSubstring(winningDigits, 0, 3) ||
                    jsSubstring(played, 1, 4) == jsSubstring(winningDigits, 1, 4)
                ) {
                    best = payoutTable.exact3PrefixOrSuffix
                } else if (
                    jsSubstring(played, 0, 2) == jsSubstring(winningDigits, 0, 2) ||
                    jsSubstring(played, 2, 4) == jsSubstring(winningDigits, 2, 4)
                ) {
                    best = payoutTable.exact2PrefixOrSuffix
                }

                if (idx == 0 && jsSlice(played, -1) == jsSlice(winningDigits, -1)) {
                    best = maxOf(best, payoutTable.lastDigit ?: 0.0)
                }

                if (best > 0) {
                    prize += entry.pieces * best
                    when {
                        idx == 0 -> winningPosition = "1er"
                        idx == 1 && winningPosition == null -> winningPosition = "2do"
                        idx == 2 && winningPosition == null -> winningPosition = "3er"
                        winningPosition == null -> winningPosition = getWinningPosition(idx)
                    }
                }
            }
        }

        GameType.BILLETE_ESPECIAL -> {
            if (!draw.isSpecial) return NO_PRIZE
            val billeteDigits = draw.specialBilleteDigits?.takeIf { it != 0 } ?: 5
            results.forEachIndexed { index, result ->
                val rule = draw.specialPrizeRules?.getOrNull(index)
                if (rule == null || !rule.billeteExtraEnabled || result.length < billeteDigits) return@forEachIndexed
                val winningDigits = getResultDigitsForPlay(draw, result, billeteDigits, PlayKind.BILLETE_EXTRA, index)
                var matchedDigits = 0
                for (count in billeteDigits downTo 1) {
                    val prefixMatches = jsSlice(entry.number, 0, count) == jsSlice(winningDigits, 0, count)
                    val suffixMatches = jsSlice(entry.number, -count) == jsSlice(winningDigits, -count)
                    if (prefixMatches || suffixMatches) {
                        matchedDigits = count
                        break
                    }
                }
                val payout = rule.billeteExtraPayouts.getOrNull(matchedDigits) ?: 0.0
                if (payout > 0) {
                    prize += entry.pieces * payout
                    if (winningPosition == null) winningPosition = getWinningPosition(index)
                }
            }
        }
    }

    return PrizeResult(prize, winningPosition)
}
