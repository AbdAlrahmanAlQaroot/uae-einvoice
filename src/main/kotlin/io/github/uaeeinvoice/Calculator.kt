package io.github.uaeeinvoice

import java.math.BigDecimal
import java.math.RoundingMode

public data class LineAmounts(
    val net: BigDecimal,
    val tax: BigDecimal,
    val payable: BigDecimal,
)

public data class TaxBreakdown(
    val category: TaxCategory,
    val percent: BigDecimal?,
    val exemptionReasonCode: String?,
    val exemptionReason: String?,
    val taxable: BigDecimal,
    val tax: BigDecimal,
)

public data class Totals(
    val lines: List<LineAmounts>,
    val breakdown: List<TaxBreakdown>,
    val lineExtension: BigDecimal,
    val allowanceTotal: BigDecimal,
    val chargeTotal: BigDecimal,
    val taxExclusive: BigDecimal,
    val tax: BigDecimal,
    val taxInclusive: BigDecimal,
    val rounding: BigDecimal,
    val prepaid: BigDecimal,
    val payable: BigDecimal,
    val taxInAed: BigDecimal?,
    val taxInclusiveInAed: BigDecimal?,
)

public object Calculator {
    private val HUNDRED = BigDecimal(100)

    internal fun money(v: BigDecimal): BigDecimal = v.setScale(2, RoundingMode.HALF_UP)

    private fun taxOf(category: TaxCategory, percent: BigDecimal?, base: BigDecimal): BigDecimal =
        if (category == TaxCategory.STANDARD_RATED && percent != null) {
            money(base.multiply(percent).divide(HUNDRED))
        } else {
            money(BigDecimal.ZERO)
        }

    private fun normalisedPercent(category: TaxCategory, percent: BigDecimal?): BigDecimal? = when (category) {
        TaxCategory.EXEMPT, TaxCategory.NOT_SUBJECT -> null
        TaxCategory.ZERO_RATED -> BigDecimal.ZERO
        else -> percent
    }

    public fun compute(doc: PintAeDocument): Totals {
        val lineAmounts = doc.lines.map { line ->
            val base = line.netPrice.divide(line.baseQuantity, 10, RoundingMode.HALF_UP)
            val gross = line.quantity.multiply(base)
            val charges = line.charges.fold(BigDecimal.ZERO) { a, c -> a + c.amount }
            val allowances = line.allowances.fold(BigDecimal.ZERO) { a, c -> a + c.amount }
            val net = money(gross + charges - allowances)
            val tax = taxOf(line.item.tax.category, line.item.tax.percent, net)
            LineAmounts(net, tax, net + tax)
        }

        data class Key(val category: TaxCategory, val percent: BigDecimal?, val code: String?, val reason: String?)

        val taxable = LinkedHashMap<Key, BigDecimal>()
        fun add(key: Key, v: BigDecimal) {
            taxable[key] = (taxable[key] ?: BigDecimal.ZERO) + v
        }
        doc.lines.forEachIndexed { i, l ->
            val t = l.item.tax
            add(Key(t.category, normalisedPercent(t.category, t.percent)?.stripTrailingZeros(), t.exemptionReasonCode, t.exemptionReason), lineAmounts[i].net)
        }
        doc.charges.forEach {
            add(Key(it.taxCategory, normalisedPercent(it.taxCategory, it.taxPercent)?.stripTrailingZeros(), it.exemptionReasonCode, it.exemptionReason), it.amount)
        }
        doc.allowances.forEach {
            add(Key(it.taxCategory, normalisedPercent(it.taxCategory, it.taxPercent)?.stripTrailingZeros(), it.exemptionReasonCode, it.exemptionReason), it.amount.negate())
        }

        val breakdown = taxable.map { (k, base) ->
            val b = money(base)
            TaxBreakdown(k.category, k.percent, k.code, k.reason, b, taxOf(k.category, k.percent, b))
        }

        val lineExtension = money(lineAmounts.fold(BigDecimal.ZERO) { a, l -> a + l.net })
        val allowanceTotal = money(doc.allowances.fold(BigDecimal.ZERO) { a, x -> a + x.amount })
        val chargeTotal = money(doc.charges.fold(BigDecimal.ZERO) { a, x -> a + x.amount })
        val taxExclusive = lineExtension - allowanceTotal + chargeTotal
        val tax = money(breakdown.fold(BigDecimal.ZERO) { a, b -> a + b.tax })
        val taxInclusive = taxExclusive + tax
        val rounding = doc.payableRoundingAmount?.let { money(it) } ?: money(BigDecimal.ZERO)
        val prepaid = doc.prepaidAmount?.let { money(it) } ?: money(BigDecimal.ZERO)
        val payable = taxInclusive - prepaid + rounding

        val rate = doc.exchangeRate?.rate
        return Totals(
            lines = lineAmounts,
            breakdown = breakdown,
            lineExtension = lineExtension,
            allowanceTotal = allowanceTotal,
            chargeTotal = chargeTotal,
            taxExclusive = taxExclusive,
            tax = tax,
            taxInclusive = taxInclusive,
            rounding = rounding,
            prepaid = prepaid,
            payable = payable,
            taxInAed = if (doc.currency != "AED" && rate != null) money(tax.multiply(rate)) else null,
            taxInclusiveInAed = if (doc.currency != "AED" && rate != null) money(taxInclusive.multiply(rate)) else null,
        )
    }
}
