package app.myfinance.insights

/**
 * Who pays your salary, as I&M's payroll alerts name them. The same company can also pay by eKash or to MoMo, where
 * no message says "salary": an amount like your salary is one, and a smaller one (costs paid back, an advance) is
 * money from work. Neither is money from a person.
 */
internal class Employers(salaries: List<Txn>) {
    private class Employer(val name: List<String>, val currency: String, val usualMinor: Long)

    private val all: List<Employer> = salaries
        .groupBy { nameOf(it) to it.currency }
        .filterKeys { (name, _) -> name.isNotEmpty() }
        .map { (key, paid) -> Employer(key.first, key.second, paid.map { it.amountMinor }.sorted()[(paid.size - 1) / 2]) }

    /** What money from [t]'s sender is when that sender pays your salary; null for anyone else. */
    fun categoryOf(t: Txn): Category? {
        if (all.isEmpty()) return null
        val name = nameOf(t)
        val employer = all.firstOrNull { it.name == name && it.currency == t.currency } ?: return null
        return if (t.amountMinor >= employer.usualMinor / 2) Categories.SALARY else Categories.OTHER_INCOME
    }

    private companion object {
        /** What a company's name can end in: MoMo and I&M don't always write it the same way. */
        val FORMS = setOf("LTD", "LIMITED", "PLC", "LLC", "INC", "CO", "COMPANY", "SARL", "SA")

        fun nameOf(t: Txn): List<String> = PersonNames.words(t.counterparty).filterNot { it in FORMS }
    }
}
