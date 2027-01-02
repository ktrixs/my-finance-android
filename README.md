# My Finance (Android)

Local-first personal finance tracker for Rwanda: MTN MoMo, I&M Bank and Binance.
Everything stays on the phone, in an SQLCipher-encrypted database, behind a PIN.

## Modules

| Module | What it is |
|---|---|
| `core:parser` | Pure Kotlin parser engine (one strategy per provider) with JUnit 5 tests. No Android dependency. |
| `core:insights` | Pure Kotlin money logic: categories, loans, budgets, the salary plan, what is left today, living off savings. |
| `core:pay` | Pure Kotlin rules for paying: MTN's codes, phone and account numbers, fees, who you paid before, and which MoMo message belongs to which payment. |
| `app` | The Android app: Jetpack Compose (Material 3), Hilt, Room on SQLCipher, WorkManager. |

## How data gets in

| Source | How | Code |
|---|---|---|
| MoMo and MoKash SMS | Notification access: the SMS app's notifications, only from the `M-Money` and `MoKash` senders | `app/.../ingest/MomoNotificationListener.kt` |
| MoMo and MoKash SMS (`sms` build only) | `RECEIVE_SMS` broadcast and a one-off inbox import, `READ_SMS`, which goes on by itself the next time if the app was closed before its end; each time the app is opened the last five days are read once more, as a phone that has stopped the app to save its battery doesn't hand messages over | `app/src/sms/` |
| I&M alerts | Gmail over IMAP with an app password: at once when the app is opened and as they come in while it is open, otherwise every 15 minutes; only mail from `imbank.co.rw` is fetched, and the card emails below once they are turned on | `app/.../ingest/imap/` |
| Binance: balance, P2P orders, deposits, withdrawals and Binance Pay | Its API every 6 hours, with a read-only key (a key that can trade, withdraw or transfer is refused); or typed in by hand | `app/.../ingest/binance/` |
| Binance: card payments | Binance's emails about them, in the same Gmail, off until turned on: the API doesn't tell a read-only key about the card | `CardEmailSync` |

Every source goes through `MessageIngestor`: parse, find or create the wallet, save once (a unique
dedup key per transaction). Alerts from MoMo, MoKash or I&M in an unknown layout go to a review list ([below](#messages-the-app-cant-read)).

All of it comes in by itself. Whoever wants to be sure draws Home or Activity down: `AccountsCheck` then asks every source
that can be asked at the same time, and says how many entries are new and who didn't answer.

### Keeping up with I&M's alerts

I&M's balance is only as new as its last alert email, so those are read as soon as they are there:

- `GmailWatch` works while the app is open. It connects as the app opens, reads what is new and stays connected; Gmail then
  says when an email has come in (IMAP's IDLE), and a look every 20 seconds makes up for one it didn't tell of. Leaving
  the app hangs up.
- `SyncScheduler` plans the looks for when the app is closed (`GmailLookIn`): two minutes after you left it, two minutes
  after a MoMo message about the bank, and every 15 minutes. There is one at a time, and it ends when the app is opened.
- Every question to Gmail costs a trip there and back, so `AlertMailbox` asks for all it needs at once and `ReadEmails`
  remembers what has been read. When there is a lot to read, the newest come first (`AlertEmails.batches`), because they
  have the balance of now.
- I&M's times have no seconds, and its emails can overtake each other. Of alerts of the same minute, the last is the one
  that no other started from (`BalanceHistory.newest`).
- The bank takes a minute or two to send an email, and longer at times. Nothing here can change that, so Home says how
  old the balance is and whether the app is checking.

### Messages the app can't read

MTN changes the words of its messages now and then, and a payment in new words must not go missing without a word.

- **A message from MoMo or MoKash that tells of money is never dropped.** It counts as an advert only if it has no amount that
  moved (`RoughReading.tellsOfMoney`): a stated balance, a time, or a word for paying beside the amount, in English, French or
  Kinyarwanda. The rest goes to "Alerts to review". Home says how many there are, and that no figure has them in.
- **"Count it" counts one.** The app fills in what it can make of it (`RoughReading.of`), you put right what isn't, and it is a
  payment like any other (`MessageIngestor.countByHand`), under a key of its own.
- **Every new version tries them again** (`readKeptAgain`), and those it can read leave the list. One you counted isn't counted
  twice: the message takes the place of what you typed and keeps your category and note. Dismissed ones stay away.
- A parser that keeps more than before says from which `SMS_READING` on, in `ParseResult.Unrecognized.since`. Raising that
  number has the whole inbox read once more, and only what no version has shown yet comes to the list.

### Money the bank doesn't tell of

I&M doesn't send an alert for everything, but every alert says what is on the account. Where one doesn't lead to the next, money
moved that no page could count (`UntoldMoney` in `core/insights`).

- I&M's page says so and lists it, with the two balances that show it (`UntoldScreen`). Insights says it for a month in which it
  matters.
- **It is in no figure until you count it.** The app can't know whether it was a payment, a loan or your own money. A tap saves
  it as a payment, or as money in, on the day the balance first showed it, and the app asks what it was for. If an alert for it
  comes after all, that takes its place.
- Money between I&M and MoMo that only MoMo told of isn't missing, nor is an alert that came out of order, nor a charge of less
  than 500 RWF. An alert has until the end of the next day to come in.

## Every figure adds up

Whoever takes a pencil to a page finds its total from its rows, and the same total on every other page that has it.

- **Three colours.** What is black in a list is what it cost, what is green came in, what is grey isn't counted: your own money
  moving, savings, loans, and what came back. The black amounts and the fees beside them make what went out, the green ones what
  came in (`TxItem.counts`).
- **Money that comes back is taken off the payment it came back from** (`MoneyBack`), in that payment's month. So no month falls
  below zero, and nothing is income that was yours all along. The payment says what came back, and what came back says of which
  payment. Where the app knows no such payment, it is money in.
- **An average names its months**, and is made from the bars that stand above it. A budget is suggested from the middle one of the
  last three, which one large payment doesn't move (`BudgetMath.suggestFor`). "Usually" is always that middle one, "on average" always
  the average: the plan and living off your savings go by averages, as their lines have to come to the total.
- **A budget says nothing about months before it was set** (`Budget.countsIn`).
- A change is said in one way everywhere (`Change`): "About the same" under 3%, then "29% more", and "4 times as much" from there on.
- `PagesAddUpTest` goes through every page of every month like that, over all the sample data there is. A new page or figure goes
  into `PagesAddUp`.

## Binance in the month's figures

What is on Binance is savings, in USDT. A P2P buy moves money there and isn't spending; what is paid from there, by card
or with Binance Pay, is.

- `UsdtRates` turns it into RWF at the rate of that moment, which is that of the last buy or sale by then or the one
  typed in. Every total in RWF is taken from `Ledger.inRwf`; `Ledger.categorized` keeps each account in its own currency.
- What was spent from Binance comes off what was saved, and so do sales.
- Transfers to and from other wallets are neither spending nor income until someone picks a category for them.
- A payment in euros or another coin counts at Binance's closing price of its day (`UsdtPrices`), dollars one for one.
- Paid from Binance, a payment to make seldom matches to the franc. Within 10% Home asks whether it was that payment.
- What was last paid from Binance is expected to be paid from there again, as far as the balance goes, so no MoMo or I&M
  money is set aside for it (`SafeToSpendCalculator`).

## Payments to make

School fees, a loan: what the salary must pay before anything is spent (`PlannedPayments`). The plan sets each aside and shares
out the rest, and what pays one stays out of the budgets.

- A payment pays one because you said so, because it is exactly its amount, or because it is filed under the category the
  payment to make names (`LinkedBy`): school fees are seldom the same amount twice. One due every month takes all that is filed
  there from the month it was added, a one-off until it is paid. Your own word comes first, then the amount, then the category.
- Where the name of a payment to make points to a category ("Tuition", Education) that holds at least half its amount, the
  plan and Home ask once whether that is it (`CategoryAsk`), and its editor has the same choice under "Paid by". A little
  filed there isn't asked about: it is seldom the payment, and a no is a no for good. Nothing that anything can be filed
  under, such as Card payments or Other spending, is offered.
- Earlier payments like it, from before it was added, are the same payment (`Ledger.plannedFor`). The plan's usual spending
  and what a budget starts from leave them out (`Ledger.everyday`), or last term's fees would be set aside twice: once as the
  payment to make and once as what the category usually takes. The fee of such a payment stays in the plan
  (`Ledger.usualForPlan`): the payment's amount doesn't hold it. Your own money moving between accounts is never one.
- **One that is still unpaid is said** (`StillUnpaid`): from five days before payday, and when it is three days later than last
  month. Home says it, and so does a morning reminder, once for each of the two (`ReminderText.unpaid`). "Not this time" ends both
  until payday and changes no figure. One the app has a question about waits for that answer, as it may well be paid.
- Money put on MTN's virtual card says nothing about what the card bought, so it is a card payment that asks what it was for
  (`BuiltInRules.isCardTopUp`). One answer files every time money went on the card, and what came back from it.
- The database is at version 8 for this: `planned_payments.category_key`, null until it is said and empty for "none". Room adds
  the column from the schema files, as it did for versions 2 to 6, and `MigrationTest` opens a version 7 database with the app.

## What is left today

One figure says what can still be spent today. Home, its widget, Budgets and the page of a payment all have the same one, from
`LeftNow`, and say it in the same words, from `LeftText`.

- A day may cost its share of the money until payday, or of the monthly budget until the month ends, whichever leaves less
  (`LeftToday`). The money until payday is what MoMo and I&M hold, less what must come out before then: payments to make, regular
  payments and what your plan saves (`SafeToSpendCalculator`).
- What today cost so far comes off that share. It is what Activity has for today.
- Bills take nothing from the day they are paid on, because the days only share what is left once those are set aside. So the
  rent doesn't put a day hundreds of thousands over. Home says beside the figure what went to bills.
- When more must come out before payday than there is, that is what the figure says instead: how much is short.
- A tap on it opens the page with both sums, line by line (`TodayScreen`).
- The sun beside it has 24 points, which go out one by one as the money is spent (`SunGauge`).

## Sorting a payment where you see it

A payment the app can't tell the category of (`LedgerRow.unsorted`) asks what it was for wherever it is listed: on Home,
in Activity, under Other spending and on its own page (`PaymentRow`, `SortHere`).

- **The likeliest categories are one tap away** (`Likely` in `core/insights`). They follow from the words of the name, from
  the amount and the time of day, and from what you filed yourself before. The rest are behind the round button, with the
  likely ones on top there too. In a list the newest payment to a payee asks, since one answer goes for all of them.
- **One tap files every payment to that payee**, those before and those to come, and says so in the same place, with "Undo"
  (`Sorter`). A payment that names no one is filed alone, and has a place of its own on the page that sorts everything
  (`SortScreen`). What you picked a category for by hand keeps it.
- **Nothing moves under your finger.** What was filed stays where it was, and can be taken back, until you go to another
  page. So the payments under Activity's "To sort" can be done one after the other.
- **The question also comes to you** (`PaymentQuestions`). When MoMo's message about such a payment comes in and the app
  isn't on screen, a notification has the three likeliest as buttons, and what is left to spend today. A button files it
  without opening the app, and "Undo" is there for a few seconds. It comes without a sound, a locked screen shows neither
  amount nor name, and another payment to the same payee takes its place. Settings, "Ask what a payment was for",
  switches it off.

## A page for every shop and person

A name in the app opens the page of everything that went to it and came from it (`PayeeScreen`): under a category, among those
you paid most and pay regularly, on a payment, in Loans, and at the top of what a search in Activity finds.

- **What does this shop cost me?** The page says what the month came to, with the last six as bars that can be chosen, how often
  you go (`Rhythm`) and what you usually pay there, once there is enough to tell. It adds up as the lists do that lead to it
  (`Analytics.places`), so that a shop never has two figures. Of someone who sends you more than you send them, the page has what
  came from them, but opened from a list of what you paid it has what you paid. The other of the two is said under it.
- **Between people, what is open comes first**: who owes whom since when, and how much of it is back. Under it stands everything
  that was sent, lent and paid back, and what was settled in cash, which can be taken back there.
- **What to do next stands under it**: pay there again, pay someone back over MoMo, or file everything there under one category.
  A betting company has no button to pay it.
- **A shop is told by its name** (`ShopNames`). MoMo writes the code of the till behind it, and a supermarket has a code at
  every till, so the code isn't part of who it is. Only where the name is a single word, as "Emmanuel 02111", does the code
  belong to it: that is someone who sells under their first name, and there are many of those. Two in one list that are called
  alike have their code beside them.
- **People are told by their words** (`SamePeople`), since MoMo and the bank write a name in different orders, and one of them with
  an initial. A name that could be two people's is never put together. One rule goes for every spelling of someone, whichever
  of them it was made under (`Ledger.people`).

## Why a month cost more

Insights begins with what made the month cost more or less than the one before (`DifferencePart`).

- **The reasons add up to the difference.** Each category has its part in it, by the same day of the month before
  (`MonthSummary.changes`), as a bar from where nothing changed. The five largest have a line each, "Everything else" is
  one that unfolds, and the last line is the difference itself, so nothing is left unsaid.
- **A line has both months and says the difference in words**: "160,000 less" over "Nov 40,000 · Oct 200,000". A minus
  before a figure is money going out everywhere else in the app, and a difference alone can't be found on any other page:
  read as what was spent it disagrees with the page that the line opens. So every category that cost anything in either
  month is in the list, also what cost the same, and the two columns add up to what the two months came to
  (`DifferenceUi`). A month that isn't over says "Nov by the 21st" beside its amount for the one before.
- **The page behind a line has the same amounts** (`comparisonText`): "2 payments · 160,000 RWF less than October's
  200,000 RWF", and for a month that isn't over what the one before had come to by the same day and in the end.
  `PagesAddUp` holds every line against the page it opens.
- **Only what asks for something stands out in words** (`InsightWriter`): a budget that runs over, payments without a
  category, the overdraft, money that moved on I&M without an alert. What the page shows by itself isn't said a second time.
- **What is looked at once a month is one line** that says its figure in short and has the rest under a tap (`FoldedLine`):
  day by day, regular payments, fees, what was paid from Binance, where money came from, loans. The page moves up with what
  unfolds, so that all of it is seen, and it stays open in another month.
- **The name of the month lists the others** (`MonthsSheet`), with what each of them cost.
- Everything counts in RWF. The month in USDT is behind "Paid from Binance".

## The first day

Until something of your own comes in, the pages show an example: half a year on the MoMo of someone who doesn't exist
(`ExampleMonths`). So someone new sees what the app is for before their first message.

- **Every page of it is marked** (`ExamplePill`). A tap on the mark, or on one of its payments, says what it is. The example can
  be taken away there as well.
- **It makes way for the first payment of your own** (`FirstDay`). A page is never partly an example: there is none without
  MoMo, and none once something is known of Binance.
- **Only pages show it.** It is never saved, and its payments have ids below zero, which no saved one has. The widget,
  notifications, paying and backups go by your own ledger, and nothing can be filed, paid or set from the example.
- **What happens on a day goes by its date alone**, so the example stays the same however often it is looked at, and goes on with
  the days. Its names say what they are for ("Corner Market", "Landlord") instead of being anybody's, and the app files them by
  its own rules.
- **Three first steps stand on Home** (`FirstStepsCard`): MoMo's messages, the next payday and a budget for the month. These are
  yours already, and count from your first message on. In the `sms` build "Turn on" lets Android ask right there
  (`rememberSmsQuestion`), and a yes brings in the months that are in the inbox already; the other build opens notification access.

## Betting in the month's figures

What goes to a betting company and what comes back from it are both filed under Betting, so that a month has one figure
for it.

- `Keywords` has the betting companies in Rwanda by the names MoMo shows for them, for money in both directions.
- `Betting.settle` goes through each month's payments in order. What comes back is first taken off what was put in, and
  only what is on top of that is income. So a day that has passed never changes because of a later payout.
- The lists show every payment as it was: a bet is money out, a payout money in.
- The page says what it came to, and sets a limit when asked. It never proposes one (`BudgetMath.suggestFor`).

## How it looks and moves

The app is a land of straight lines, and money in it is drawn as printed notes. The land has a pale sky with wide rays, a
yellow sun with 24 points, hills in the blue of the distance, and the closest hill is the page itself. Where the app's logo
stands, in the sun that the app opens with, the hills are yellow and green: with the sky over them they are in the colours of
the flag of Rwanda, like the logo ([The logo](#the-logo)). Light is the day and dark is the night over the same land. Each
was chosen for itself (`ui/theme/Theme.kt`): neither is the other one turned around.

Nearly all of a page is quiet, and bright colour is kept for what is small and says something: it takes about a tenth of the
first screen of a tab, by day and at night. The sky, the notes and the tiles have a breath of their colour, enough to be told
apart by. The full colour is for the sun, for this month's hill, and for a bar, a dot or an icon (`HueColors.mark`, `icon`).
Ask of anything bright on a new page what it says there; if it only decorates, it is too bright.

A few rules hold on every page, so that new ones fit in (`ui/components`, `ui/land`, `ui/motion`):

- **The page is plain, and one thing leads it.** It is white, or near-black in the dark, without boxes around its parts.
  One figure or one note is much larger than all the rest (`PageLead`, `RollingAmount`). What only has to be read stands
  straight on the page, its rows from one side to the other (`PagePart`). A soft box is for what is pressed or filled in
  (`AppCard`), such as today's figure on Home.
- **A tab begins with its land, and the hills are your figures** (`LandPart`, `Scenery`). On Home the page itself rises and
  falls with the balance of the last 30 days, with the first of them and today named under it; where the days hardly differ
  it stays low, since a few percent are no cliff. Activity has a peak for each of the last 14 days, in Insights this month's
  spending is the yellow hill in front of last month's blue one, and in Budgets what is left goes downhill to the end of the
  month. The sun always stands over today. A finger along the hills takes it to another day, and the figure above goes with
  it (`SunLine`). Pages that open over the tabs have no land: they are about one thing, which is on a note at the top.
- **The tabs stand on the ground** (`TabBar`), which is white by day and dark at night. It rises to a hill under the open tab,
  with the sun coming up behind it. When another tab is opened the sun rolls over there, and the icons fill up from their lines
  as it comes past. What a page has last must be able to scroll out above both (`LocalBarRoom`).
- **Every colour has one job.** Words are ink, and so is what can be pressed and what is chosen. Green is money that came
  in, red is trouble. An account has the colour of its note, a category that of its tile, and nothing you spend on is green.
  Everything reads at 4.5:1 or more on what it is printed on (`ContrastTest`), and no colour says something alone: there is a
  sign, an icon or a word with it.
- **A note stands for money** (`PrintedNote`): the accounts on Home, a payment that went through, an electricity token, and
  what the page of a payment, a category or your loans begins with, in the colour of its category (`PageLead`). Its print is
  after [imigongo](https://en.wikipedia.org/wiki/Imigongo), Rwanda's art of zigzags, diamonds and spirals in raised bands, a
  different one for each account (`Pattern`). The app's own logo is an M of the same bands. What stands on a note or on the
  sky takes the colours that read there (`OnNote`, `OnSky`).
- **What you tap becomes the next page.** A page grows out of the note, row or button that was touched, and folds back into
  it (`Opening`). `Modifier.opensNext` marks the part it grows out of.
- **One land turns into the next.** From one tab to another, and from the PIN to the tab behind it, the sun goes over to where
  the next one has it and the closest hill becomes the next figures, with the page coming through it (`TabMoves`, `LandAhead`,
  `Turning`). For that a land can say how it stands once nothing moves any more (`Scenery.standing`). A tab that is scrolled
  away from its beginning has none to turn, and then the next tab comes in over it from its own side.
- **Home and Activity drawn down are a sunrise** (`PullDown`, `SunRise`). The land goes down with the finger while the words over it stay,
  and the sun comes up from behind the hill. Let go far enough down, it turns for as long as your accounts are asked, what
  came of it stands beside it, and the hills come up again. A finger on its way up closes it before the page is scrolled.
- **Things change where you can see it.** While a page lies over Home, Home keeps what it showed (`collectWhenSeen`). So a
  payment comes off the balance and lands in the list once you are back.
- **One large button says what comes next** (`MainButton`): grey while something is missing, in words that name it. Beside
  the thing it is about, a button is small (`SmallButton`).
- **Figures follow the hand.** The app has its own number keys (`KeyPad`), typed digits come into their places
  (`TypedNumber`), and a percentage is dragged on a ruler (`PercentRuler`) while everything that depends on it moves along.
- **What you type in stays in sight.** A page that needs the phone's own keyboard ends where that begins
  (`Modifier.aboveKeyboard`), so the field that is written in is scrolled up to above it (`RoomForKeyboardTest`).
- **A company's logo says whose account or number it is** (`Company`), always next to its name and never for the app itself. See
  [Companies' logos](#companies-logos) before a release on Google Play.
- **Light, dark, or as the phone is** (`Appearance`), chosen at the top of Settings. The app changes over while it is open
  (`ColourChange`) and isn't put together again for it, so nothing may keep a colour it was first drawn in: `ScreenshotTest`
  changes every page over and compares. Android 12 and later are told too (`tellAndroid`), so that the screen Android shows
  while the app starts has the same colours. The widget goes by the phone, like the rest of the home screen.
- **The app opens on its land** (`AppStart`, `LandScape`). Android shows the sun with the logo in it from the tap on
  (`start_logo.xml` since Android 12, `start_window.xml` before that). The app's first picture has both at the same place.
  From there the logo waves once like a flag, and the hills come up with the app's name while the figures are read. Then the
  closest hill rises and brings the PIN's keys, or the first page of the setup. It takes a second and a quarter. A tap ends
  it, a reminder, the widget and a shortcut leave it out, and so does a switch in Settings. `AppStartTest` compares the three
  pictures dot by dot, so change them together. Nothing moves before Android has handed its screen over: it gives an app two
  seconds for that, and helps itself after them.
- **The land is dressed for the time of year** (`Season`): clouds and a paper plane, or stars at night; from 10 to 30 December
  strings of pennants or lights, and a bauble, a coin and a lidded basket that swing with the phone and with a finger
  (`Hanging`, `Tilt`); fireworks from 31 December to 3 January. None of it comes down over what a page says, and no hill
  comes up behind it, however low the phone is (`LockScreenTest`).
- **Drawn for slow phones too.** What moves is made of small shapes with few corners, each made once for the size of the screen
  (`Shapes.kt`), and only values that are read while drawing change from one picture to the next. Hills have more corners than
  Android leaves to the graphics chip, and it paints them on the processor. It keeps what it painted while they are only moved
  by whole dots, so that is how they go (`Hills`, `HillsTest`). A tab's land is a layer of its own, which is just moved along
  as the page is scrolled (`LandPart`).
- **Nothing lies over the lock.** The setup, the PIN page and what the app opens with cover the app (`Lockable`), and sheets
  and dialogs, which are windows of their own, are only there while it is open (`OverPage.kt`). A PIN is typed on the same
  keys wherever it is asked for (`PinPad`), and the last digit is all it takes where the app knows how many there are.
- **Nothing important is cut.** With large text or on a narrow phone a figure goes under its name (`WordsAndEnd`), names get
  a second line (`RowName`), a line that has to stay one gets smaller (`Shrinking`), and so do words side by side, all by
  the same amount (`rememberFitting`). In a sentence no line ends between an amount and its currency (`moneyText`). A
  small line of several parts with dots between them ends a line after a dot where its longest part has room, and between
  two words where it has not (`DottedLine`): look at such a line on a phone 360 dp wide at the usual text size too.

All of it stands still where Android's animations are off, and a screen reader hears figures as words.

### The logo

An M of three zigzag bands in the colours of the flag of Rwanda, always on white, by day and at night. From the top down they
are blue (Pantone 299 C), yellow (RAL 1023) and green (RAL 6029), as in
[the law on the flag](https://crwflags.com/FotW/Flags/rw.html). The logo is on the phone's icon, on the white face of the sun
that the app opens with, over the PIN, on the first page of the setup and in Settings, and in one colour on themed icons,
notifications and the coin that hangs in the sky for the holidays.

It is neither the flag itself nor an emblem of the state. Nothing beside it, on a store page either, may make the app look like
one of the government's: [Google Play](https://support.google.com/googleplay/android-developer/answer/9888374) doesn't allow
that.

`tools/draw_logo.py` writes all the pictures of it that Android needs from one set of measures, and with `--svg <folder>` the
same for a store page or a website. Where it moves, the app draws it itself (`LogoBands`), by the same measures: change them
together. `AppLogoTest` and `AppStartTest` compare the two dot by dot.

### The typeface

Words and figures are set in [Google Sans Flex](https://fonts.google.com/specimen/Google+Sans+Flex) (SIL Open Font License).
It is one font that can be drawn at any weight, width and size. The app holds nine still cuts of it (`res/font/sans_*.ttf`,
`ui/theme/Type.kt`) with only the letters it writes: four for reading, a heavier one for titles, three narrow ones for
figures, so that seven digits stay large on a phone, and the heaviest and widest of all for the app's name as it opens. Its
digits have equal widths, which lines amounts up in a list and keeps them in place while they turn. `tools/cut_typeface.py`
makes the cuts again and says how to get the font.

The icons are from [Phosphor](https://phosphoricons.com) (MIT licence), as paths in `ui/icons/AppIcons.kt`: filled where one
stands for a thing, in thick lines where it is something to press. Both licences are in `src/main/assets/licenses`.

## Paying from the app

The app doesn't pay. It dials MTN's own `*182#` code for the payment, with who gets it and how much already filled in.
MTN shows the name and asks for the PIN, in a window the app can't see into.

| To | Dials | If MTN refuses that |
|---|---|---|
| An MTN number | `*182*1*1*NUMBER*AMOUNT#` | `*182*1*1#` |
| An Airtel number, by eKash | `*182*1*2*NUMBER*AMOUNT#` | `*182*1*2#` |
| Your own bank account, by eKash | `*182*1*2*ACCOUNT*AMOUNT#` | `*182*1*2#` |
| A shop, by MoMoPay | `*182*8*1*CODE*AMOUNT#` | `*182*8*1*CODE#` |
| Airtime, for your own line or someone else's on MTN | `*182*2*1*1*1*AMOUNT#`, `*182*2*1*1*2*AMOUNT*NUMBER#` | `*182*2*1#` |
| Electricity (Cash Power) | `*720*1*METER*AMOUNT#` | `*720*1#` |
| Water (WASAC) | `*182*3*5*CUSTOMER#` | `*182*3*5#` |
| Irembo | `*182*3*7*BILL#` | `*182*3*7#` |
| Taxes (RRA) | `*182*3*6*DECLARATION#` | `*182*3*6#` |
| TV, CanalBox, bundles | `*182*3*1#`, `*182*2*4#`, `*345#` | |

The Pay tab leads to all of them (`PayTab`), and begins with one field that takes a name, a number or a shop's code. Under
it is whoever and whatever was paid before: a tap there fills in what they got the last time, and the first digit typed
puts another amount in its place. The first four of these payments have a button too, as they have on MoMo's own page and
behind the app's icon. Without MoMo among the accounts there is no Pay tab.

Paying is two pages: who gets it, then how much, with the fee and what is left next to the amount as it is typed. What the
one field makes of what is typed in it (`PayForm.anyone`, `PayUi`):

- Letters find everyone paid before, the person's own accounts and meters, and bills by any of their names ("Cash Power").
- Digits are a mobile number if they begin like one (07, +250), and a shop's code otherwise. A few codes begin with 07 too,
  so such digits can be picked as a code while there are as many of them as a code has.
- The network of someone paid before is the one an earlier payment showed. A new number's is told by how it starts (078 and
  079 are MTN's, 072 and 073 Airtel's), with a button to correct that. The app asks only when neither tells. A number that
  moves to the other network keeps its start, and its mobile money wallet stays where it was, so the start goes on telling
  which wallet it has.

The pages behind the four buttons know the way to pay already. There a number typed under the wrong network moves to its own
by how it starts, unless an earlier payment to it, or the person paying, says otherwise.

The codes on the left are what people pass on and what other apps in Rwanda open (December 2026). Those on the right
are the ones MTN and Airtel tell people to dial, and if they fail too there is MTN's whole menu, `*182#`. All codes are
in `MtnCodes`, so that a changed menu is one place to follow. Three of those on the left are only what the order of MTN's
own questions suggests, and still have to be seen to work: electricity, water and taxes with a number in them.

With two SIM cards, the right one matters (`MomoSim`). MTN's codes open on any of its lines, but on a line without MoMo
MTN refuses every payment at once, with an error that names no reason. So the app never just takes the first card. It
dials on the one the person chose, or else on the one that MoMo's messages come in on, or else on the only one that is
MTN's. The Pay page says which card that is, and asks when nothing tells.

The app can't see a refusal, so it is for the person to say (`CodeWay`):

- While a payment waits, "Did MTN refuse it?" opens the same payment on the other SIM card, if MoMo may be on that one,
  or else a code with less filled in.
- What a code leaves out is to be typed in MTN's window. The app copies the number or account to paste, and shows what
  to do before that window covers it: on a page of its own the first time, under the Pay button from then on.
- Later payments of that kind start the same way. After one went through, the app offers to fill in everything again.
  That stays if MoMo's message says that payment went through too, and otherwise the next one goes the way that worked.

What happens with a payment:

1. `PayViewModel` saves it as waiting (`started_payments`), and `PhoneCodeOpener` dials the code. Without the
   permission to make calls, the code opens in the phone's dialer instead.
2. MoMo's own message comes in like any other. `PaymentMatch` ties it to the waiting payment by its kind, its amount,
   the time and what it shows of the payee; with another amount only if it shows the payee beyond doubt, since the
   amount may have been typed in MTN's window. Only that message turns the payment into a transaction, with what it
   says.
3. The transaction gets the category and note chosen beforehand, and the payee is remembered (`payees`), with the
   number that MoMo's messages mask.

What is particular about bills (`Bills` has what each one says, `Billers` the companies as MoMo names them):

- Meters, customer numbers, cards and routers are kept under a name of your own. MoMo's messages never say which one a
  payment was for, so the app writes that with the transaction itself.
- Water, Irembo and taxes come to what the bill says, and TV, CanalBox and bundles are picked in MTN's menu. So MTN's
  window has the amount, the waiting payment has none (`AMOUNT_AT_MTN`), and the transaction gets it from MoMo's message.
- The token for the electricity meter comes in that same message. It is on the Pay tab for three days, on the page of
  the payment, and in a list of all of them (`PowerToken`), to copy or send.
- MTN's own charge is known for water (300 RWF) and taxes (by amount); for the others it is nothing (`MoMoFees`).

## Build flavours

- `notif`: reads MoMo from notifications. No SMS permission, so it can ship on Google Play first.
- `sms`: adds the SMS permissions, for when Play accepts the SMS-permission declaration.

### Companies' logos

The app shows the logos of MoMo, I&M Bank, MoKash, Binance and Airtel (`res/drawable/logo_*.xml`) for the accounts and
numbers that are theirs. They belong to those companies, and Google Play's policies on
[intellectual property](https://support.google.com/googleplay/android-developer/answer/9888072) and
[impersonation](https://support.google.com/googleplay/android-developer/answer/9888374) want their permission for it.
Until each of them has given it, build what goes to Google Play with `-PnoLogos`: a release build made that way has no
logo in it (R8 leaves out what nothing refers to), and shows the app's own icons instead.

## Build and test

Needs JDK 17+ and an Android SDK with platform `android-37.2` (set `sdk.dir` in `local.properties`).

```
./gradlew :core:parser:test :core:insights:test :core:pay:test :app:testNotifDebugUnitTest   # unit tests
./gradlew :app:testSmsDebugUnitTest --tests 'app.myfinance.sms.*'   # reading the SMS inbox, which only the sms build does
./gradlew :app:assembleNotifDebug                         # app/build/outputs/apk/notif/debug/, to try things out
./gradlew :app:assembleNotifRelease :app:assembleSmsRelease   # app/build/outputs/apk/<flavour>/release/, for phones
```

Only release builds say anything about speed: a debug build starts and scrolls several times slower.

Two extras for the unit tests, off by default:

- `-Pscreenshots` writes every screen, light and dark, to `app/build/screenshots/`. Add `-Pphone=w360dp-h592dp-xhdpi` for
  another phone and `-Ptext=2.0` for another text size: a page has to hold on a small one, on its side and with large text.
  A few of the tests look for something that is further down on such a phone, and fail there; their pictures are written.
- `-Pfilm` writes the motion frame by frame to `app/build/film/` (`MotionFilm`), to look at what a still can't show.

Test data lives in `core/parser/src/test/resources/fixtures/`. The I&M fixtures copy the
layout of real alerts (two layouts, checked against 50 alerts from Sep to Dec 2026) with
made-up names, accounts and amounts. `credit_usd_compact.html` is still synthetic: no real
USD alert has been seen yet. Tests never use real names, phone numbers or accounts.

### Baseline profile

`app/src/main/baselineProfiles/baseline-prof.txt` lists the code that runs when the app opens and when its screens
are used. Android compiles it ahead of time instead of while you wait. A rule that no longer matches anything does
no harm, so it only needs recording again after bigger changes:

1. Install a release build made with `-Punshrunk` (R8 changes the names) on an emulator with root, and clear what it
   recorded before: `adb shell pm art clear-app-profiles app.myfinance`.
2. Open the app and go through every screen, then run `adb shell cmd package dump-profiles
   --dump-classes-and-methods app.myfinance`. It writes what ran to `/data/misc/profman/`: pull that as `tour.txt`.
3. `python3 tools/profile_rules.py tour.txt` writes the profile.

## Backups

A backup is a file locked with a password you choose (`BackupCipher`), put wherever you like. It has everything but the PIN, the
Gmail password and the Binance key.

- Saving, restoring and exporting run outside the page that asks for them (`DataJobs`), so each goes on to its end when you leave
  Settings. How it went waits there, and is said in a few words over the page you went to.
- Payments are written and read one at a time (`BackupJson`): ten years of them as one text are too much for a small phone.
- A file is always written from its start with nothing of an older one left behind it (`openEmpty`). Since Android 10 that has to
  be asked for, and a backup with anything after its end doesn't open.
- Restoring adds what the phone is missing and deletes nothing, all of it or none.

## Security notes

- Database key: 32 random bytes, encrypted by an AES key in the Android Keystore, kept in no-backup storage.
- The Gmail app password and the Binance key are stored the same way.
- PIN: PBKDF2-HMAC-SHA256, 120,000 iterations, random salt. That is slow on purpose. The app keeps how many digits the PIN
  has, so the last one opens it. With a PIN from before it did, the check starts with the fourth digit and is mostly over
  by the time you tap Unlock. Nothing is told, or counted as a try, before that. A new PIN is kept by the app and not by the
  page it is chosen on (`AppPin`), and nothing says that it is changed before it is. The app locks after a minute in the
  background.
- Backups and device-to-device transfer are off (`allowBackup=false`, `data_extraction_rules.xml`).
- The app never asks for the MoMo PIN. It uses no accessibility service and doesn't read MTN's window.
- A payment only starts with a tap on Pay. What other apps can send (the shortcuts' intents) opens the empty screen.
