package app.myfinance.insights

/**
 * What a category counts as in totals. Transfers count as neither spending nor income, and so do
 * loans: money lent comes back, money borrowed goes back, and the app keeps count per person.
 */
enum class CategoryType { SPENDING, INCOME, TRANSFER, LOAN }

/** The colour family of a category's icon. The app picks the light and dark shades. Green is for money that comes in, or back. */
enum class Hue { BLUE, ORANGE, AQUA, YELLOW, MAGENTA, GREEN, VIOLET, RED, GRAY }

data class Category(
    /** Stable id, stored with your choices. Never shown. */
    val key: String,
    val name: String,
    val type: CategoryType,
    val hue: Hue,
)

/** The built-in categories, in the order pickers show them. */
object Categories {
    // Spending
    val GROCERIES = Category("groceries", "Groceries", CategoryType.SPENDING, Hue.ORANGE)
    val EATING_OUT = Category("eating_out", "Eating out", CategoryType.SPENDING, Hue.ORANGE)
    val TRANSPORT = Category("transport", "Transport", CategoryType.SPENDING, Hue.BLUE)
    val AIRTIME_DATA = Category("airtime_data", "Airtime & data", CategoryType.SPENDING, Hue.YELLOW)
    val UTILITIES = Category("utilities", "Electricity & water", CategoryType.SPENDING, Hue.YELLOW)
    val TV_SUBSCRIPTIONS = Category("tv_subscriptions", "TV & subscriptions", CategoryType.SPENDING, Hue.VIOLET)
    val HOME_RENT = Category("home_rent", "Rent & home", CategoryType.SPENDING, Hue.BLUE)
    val SHOPPING = Category("shopping", "Shopping", CategoryType.SPENDING, Hue.VIOLET)
    val CARD_PAYMENTS = Category("card_payments", "Card payments", CategoryType.SPENDING, Hue.VIOLET)
    val ONLINE_PAYMENTS = Category("online_payments", "Online payments", CategoryType.SPENDING, Hue.AQUA)
    val HEALTH = Category("health", "Health", CategoryType.SPENDING, Hue.RED)
    val PERSONAL_CARE = Category("personal_care", "Personal care", CategoryType.SPENDING, Hue.MAGENTA)
    val EDUCATION = Category("education", "Education", CategoryType.SPENDING, Hue.AQUA)
    val ENTERTAINMENT = Category("entertainment", "Going out & fun", CategoryType.SPENDING, Hue.MAGENTA)

    /** Runs both ways: what a betting company sends back comes off what went to it. See [Betting]. */
    val BETTING = Category("betting", "Betting", CategoryType.SPENDING, Hue.VIOLET)
    val SENT_PEOPLE = Category("sent_people", "Sent to people", CategoryType.SPENDING, Hue.MAGENTA)
    val GIFTS = Category("gifts", "Gifts & giving", CategoryType.SPENDING, Hue.RED)
    val INSURANCE = Category("insurance", "Insurance", CategoryType.SPENDING, Hue.BLUE)
    val TAXES_GOV = Category("taxes_gov", "Taxes & government", CategoryType.SPENDING, Hue.GRAY)
    val CASH = Category("cash", "Cash withdrawals", CategoryType.SPENDING, Hue.YELLOW)
    val FEES = Category("fees", "Fees & charges", CategoryType.SPENDING, Hue.GRAY)
    val OTHER = Category("other", "Other spending", CategoryType.SPENDING, Hue.GRAY)

    // Income
    val SALARY = Category("salary", "Salary", CategoryType.INCOME, Hue.GREEN)
    val FROM_PEOPLE = Category("from_people", "From people", CategoryType.INCOME, Hue.MAGENTA)
    val REFUNDS = Category("refunds", "Refunds & reversals", CategoryType.INCOME, Hue.AQUA)
    val OTHER_INCOME = Category("other_income", "Other income", CategoryType.INCOME, Hue.GREEN)

    // Neither
    val TRANSFERS = Category("transfers", "Between my accounts", CategoryType.TRANSFER, Hue.BLUE)
    val SAVINGS = Category("savings", "Savings & crypto", CategoryType.TRANSFER, Hue.AQUA)

    /** Money lent to or borrowed from someone, and paid back either way. */
    val LOANS = Category("loans", "Loans", CategoryType.LOAN, Hue.GREEN)

    val all: List<Category> = listOf(
        GROCERIES, EATING_OUT, TRANSPORT, AIRTIME_DATA, UTILITIES, TV_SUBSCRIPTIONS, HOME_RENT, SHOPPING,
        CARD_PAYMENTS, ONLINE_PAYMENTS, HEALTH, PERSONAL_CARE, EDUCATION, ENTERTAINMENT, BETTING, SENT_PEOPLE,
        GIFTS, INSURANCE, TAXES_GOV, CASH, FEES, OTHER,
        SALARY, FROM_PEOPLE, REFUNDS, OTHER_INCOME,
        TRANSFERS, SAVINGS,
        LOANS,
    )

    private val byKey = all.associateBy { it.key }

    /** Unknown keys (a category removed in a later version) fall back to "Other". */
    fun byKey(key: String?): Category? = key?.let { byKey[it] }

    fun of(type: CategoryType): List<Category> = all.filter { it.type == type }
}
