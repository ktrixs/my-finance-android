package app.myfinance.ui.pay

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.vector.ImageVector
import app.myfinance.insights.Hue
import app.myfinance.pay.FilledIn
import app.myfinance.pay.PayRoute
import app.myfinance.pay.PayeeKind
import app.myfinance.ui.icons.AppIcons

/** One kind of bill, as the app draws it and what it says about it. */
@Immutable
class Bill internal constructor(
    val kind: PayeeKind,
    /** On its button and at the top of its page. */
    val title: String,
    val icon: ImageVector,
    val hue: Hue,
    /** The two things to choose in MoMo's whole menu. */
    val menu: Pair<String, String>,
    /** What MTN asks for when it is told no more than which bill it is. */
    val asks: String,
    /** What MTN shows before it asks for your PIN. */
    val shows: String,
    /** What opens MTN's window, where that is the next to say how much. */
    val button: String = "",
    val number: BillNumber? = null,
    /** What people call it besides its [title], to find it by. */
    others: String = "",
) {
    val route: PayRoute = PayRoute.of(kind)

    /** Every name it goes by. */
    val called: String = "$title $others"

    /** MTN's code holds the number, so it has to be there before MTN's window opens. */
    val needsNumber: Boolean get() = number != null && route.most > FilledIn.KIND
}

/** The number a bill goes by. */
@Immutable
class BillNumber internal constructor(
    /** "meter number", for the field you type it in. */
    val name: String,
    /** "the meter number", in a sentence. */
    val the: String,
    /** Where you find it. */
    val where: String,
    /** Above those you have saved; null for a number that is another one every time. */
    val saved: String? = null,
    val addAnother: String = "",
)

/** The bills that MTN's menus take, in the order they are offered. */
object Bills {
    private val airtime = Bill(
        PayeeKind.LINE, "Airtime", AppIcons.Phone, Hue.AQUA,
        menu = "Airtime and bundles" to "airtime",
        asks = "whose line it is for, how much and your PIN",
        shows = "the number and the amount",
        others = "Units Top-up",
    )
    private val bundles = Bill(
        PayeeKind.BUNDLES, "Bundles", AppIcons.SimCard, Hue.ORANGE,
        menu = "Airtime and bundles" to "bundles",
        asks = "the bundle you want, how you pay and your PIN",
        shows = "what is in the bundle and what it costs",
        button = "See MTN's bundles",
        others = "Data Internet Calls SMS",
    )
    private val electricity = Bill(
        PayeeKind.METER, "Electricity", AppIcons.Lightning, Hue.YELLOW,
        menu = "Pay bills" to "electricity",
        asks = "the meter number, how much and your PIN",
        shows = "the meter, its owner's name and the amount",
        number = BillNumber("Meter number", "the meter number", "Mostly 11 digits, on the meter or a receipt.", "Your meters", "Add another meter"),
        others = "Cash Power",
    )
    private val water = Bill(
        PayeeKind.WATER, "Water", AppIcons.Drop, Hue.BLUE,
        menu = "Pay bills" to "water",
        asks = "your customer number and your PIN",
        shows = "whose water it is and what there is to pay",
        button = "Pay for water",
        number = BillNumber("Customer number", "your customer number", "It's on your WASAC bill.", "Your water", "Add another customer number"),
        others = "WASAC",
    )
    private val tv = Bill(
        PayeeKind.TV, "TV", AppIcons.Television, Hue.VIOLET,
        menu = "Pay bills" to "TV",
        asks = "your TV company, your card number, how much and your PIN",
        shows = "the name on the card and the amount",
        button = "Open MTN's TV menu",
        number = BillNumber("Card number", "your card number", "It's on your card or decoder.", "Your TV", "Add another card"),
        others = "Television CANAL+ StarTimes DStv",
    )
    private val canalbox = Bill(
        PayeeKind.CANALBOX, "CanalBox", AppIcons.Wifi, Hue.MAGENTA,
        menu = "Airtime and bundles" to "CanalBox",
        asks = "your router number, how much and your PIN",
        shows = "whose internet it is and the amount",
        button = "Open MTN's CanalBox menu",
        number = BillNumber("Router number", "your router number", "It's on the router and on receipts.", "Your CanalBox", "Add another router"),
        others = "Internet Wi-Fi",
    )
    private val irembo = Bill(
        PayeeKind.IREMBO, "Irembo", AppIcons.Bank, Hue.GREEN,
        menu = "Pay bills" to "Irembo",
        asks = "the bill number and your PIN",
        shows = "what the bill is for and how much it is",
        button = "Pay this bill",
        number = BillNumber("Bill number", "the bill number", "Irembo sends it when you ask for a service. It mostly starts with 88."),
        others = "Government",
    )
    private val taxes = Bill(
        PayeeKind.TAXES, "Taxes", AppIcons.Receipt, Hue.GRAY,
        menu = "Pay bills" to "RRA",
        asks = "the reference number and your PIN",
        shows = "the declaration and how much it is",
        button = "Pay this declaration",
        number = BillNumber("RRA reference number", "the reference number", "It's on the receipt that RRA gives you when you declare."),
        others = "RRA Rwanda Revenue Authority",
    )

    val ALL: List<Bill> = listOf(airtime, bundles, electricity, water, tv, canalbox, irembo, taxes)

    fun of(kind: PayeeKind): Bill? = ALL.firstOrNull { it.kind == kind }
}
