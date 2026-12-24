package app.myfinance.parser

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertInstanceOf
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Nested
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.ValueSource
import java.math.BigDecimal
import java.time.OffsetDateTime

class MomoSmsParserTest {

    private val engine = ParserEngine.default()
    private val ctx = ParserContext(ownerName = "Jean Mugisha")

    private fun sms(body: String) = RawMessage(SourceChannel.SMS, body, sender = "M-Money")

    private fun parsed(body: String, context: ParserContext = ctx): ParsedTransaction {
        val result = engine.parse(sms(body), context)
        return assertInstanceOf(ParseResult.Parsed::class.java, result, "result was $result").transaction
    }

    private fun bd(v: String) = BigDecimal(v)
    private fun kigali(v: String) = OffsetDateTime.parse("$v+02:00")

    @Nested
    inner class MerchantPayment {
        private val sample =
            "TxId:32625512151*S*Your payment of 2,000 RWF to Emmanuel 02111 was completed at 2026-12-15 09:05:24. " +
                "Balance: 2,865 RWF. Fee 0 RWF.*EN#"

        @Test
        fun `extracts all fields`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_MERCHANT_PAYMENT, tx.template)
            assertEquals("32625512151", tx.externalId)
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals(Direction.DEBIT, tx.direction)
            assertEquals(0, bd("2000").compareTo(tx.amount))
            assertEquals("RWF", tx.currency)
            assertEquals("Emmanuel 02111", tx.counterparty)
            assertEquals(kigali("2026-12-15T09:05:24"), tx.timestamp)
            assertEquals(0, bd("2865").compareTo(tx.balanceAfter))
            assertEquals(0, BigDecimal.ZERO.compareTo(tx.fee))
            assertEquals("MOMO:id:32625512151", tx.dedupKey)
        }

        @Test
        fun `tolerates no commas, missing spaces and colon after Fee`() {
            val tx = parsed(
                "TxId:1*S*Your payment of 12500RWF to Shop 123 was completed at 2026-12-15 09:05:24.Balance:865RWF.Fee: 0RWF.*EN#",
            )
            assertEquals(0, bd("12500").compareTo(tx.amount))
            assertEquals(0, bd("865").compareTo(tx.balanceAfter))
        }

        @Test
        fun `balance without RWF, as when the overdraft paid`() {
            val tx = parsed(
                "TxId:32714846352*S*Your payment of 2,700 RWF to SHOP Ltd 000123 was completed at 2026-12-19 01:52:41. " +
                    "Balance: 0. Fee 0 RWF.*EN#",
            )
            assertEquals(Template.MOMO_MERCHANT_PAYMENT, tx.template)
            assertEquals("SHOP Ltd 000123", tx.counterparty)
            assertEquals(0, bd("2700").compareTo(tx.amount))
            assertEquals(0, BigDecimal.ZERO.compareTo(tx.balanceAfter))
        }
    }

    @Nested
    inner class RequestToPay {
        // Real layout from 2026-12-19 (note the double space after "Fee"); the ET Id is changed.
        private val sample =
            "*164*S*Y'ello, A transaction of 10000 RWF by FIDOTECH RWANDA Ltd was completed at 2026-12-19 11:08:09. " +
                "Balance:22446 RWF. Fee  0 RWF. FT Id: 32720531954. ET Id: q7w3e9r1t5y8u2i4o6p0a3s5d7f9g1h2j.*EN#"

        @Test
        fun `extracts all fields`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_REQUEST_TO_PAY, tx.template)
            assertEquals(Wallet.MOMO, tx.wallet)
            assertEquals(Direction.DEBIT, tx.direction)
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals(0, bd("10000").compareTo(tx.amount))
            assertEquals("FIDOTECH RWANDA Ltd", tx.counterparty)
            assertEquals(kigali("2026-12-19T11:08:09"), tx.timestamp)
            assertEquals(0, bd("22446").compareTo(tx.balanceAfter))
            assertEquals(0, BigDecimal.ZERO.compareTo(tx.fee))
            assertEquals("32720531954", tx.externalId)
            assertEquals("MOMO:id:32720531954", tx.dedupKey)
        }

        @Test
        fun `without an FT Id the dedup key falls back to a hash`() {
            val tx = parsed(sample.replace(" FT Id: 32720531954.", ""))
            assertNull(tx.externalId)
            assertTrue(tx.dedupKey.startsWith("MOMO:h:"))
            assertEquals(0, bd("22446").compareTo(tx.balanceAfter))
        }

        @Test
        fun `topping up MoMo's virtual card counts as spending`() {
            val tx = parsed(
                "*164*S*Y'ello, A transaction of 20000 RWF by MOBILE MONEY RWANDA Limited was completed at " +
                    "2026-04-21 09:33:10. Balance:25000 RWF. Fee 0 RWF. FT Id: 27400000000. " +
                    "ET Id: 1a2b3c4d-0000-4e5f-a6b7-c8d9e0f1a2b3.*EN#",
            )
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals("MOBILE MONEY RWANDA Limited", tx.counterparty)
            assertEquals(0, bd("20000").compareTo(tx.amount))
            assertEquals("27400000000", tx.externalId)
        }
    }

    @Nested
    inner class P2pSent {
        private val sample =
            "*165*S*200 RWF transferred to Silas S. (2507XXXXXXXX) at 2026-12-14 17:40:44 .Fee: 20RWF." +
                "Balance: 4865RWF.Dial *182*1*3# and send money abroad *EN#"

        @Test
        fun `extracts all fields and ignores trailing promo`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_P2P_SENT, tx.template)
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals(0, bd("200").compareTo(tx.amount))
            assertEquals("Silas S.", tx.counterparty)
            assertEquals("2507XXXXXXXX", tx.counterpartyPhone)
            assertEquals(kigali("2026-12-14T17:40:44"), tx.timestamp)
            assertEquals(0, bd("20").compareTo(tx.fee))
            assertEquals(0, bd("4865").compareTo(tx.balanceAfter))
            assertNull(tx.externalId)
            assertTrue(tx.dedupKey.startsWith("MOMO:h:"))
        }

        @Test
        fun `dedup hash is deterministic and ignores promo text and spacing`() {
            val other = "*165*S*200 RWF transferred to  Silas S.  (2507XXXXXXXX) at 2026-12-14 17:40:44. Fee:20 RWF. " +
                "Balance:4,865 RWF. Some other promo *EN#"
            assertEquals(parsed(sample).dedupKey, parsed(other).dedupKey)
        }

        @Test
        fun `dedup hash changes when balance changes`() {
            val next = sample.replace("4865RWF", "4645RWF")
            assertNotEquals(parsed(sample).dedupKey, parsed(next).dedupKey)
        }

        @Test
        fun `negative balance`() {
            val tx = parsed(
                "*165*S*1000 RWF transferred to ALICE UWASE (250780000001) at 2026-05-13 18:06:32 .Fee: 20RWF." +
                    "Balance: -1020RWF.Dial *182*1*3# and send money abroad *EN#",
            )
            assertEquals(0, bd("1000").compareTo(tx.amount))
            assertEquals(0, bd("-1020").compareTo(tx.balanceAfter))
        }

        @Test
        fun `older layout with a space before the colon and the full phone number`() {
            val tx = parsed(
                "*165*S*2500 RWF transferred to ALICE UWASE (250780000001) at 2026-03-02 10:15:20 .Fee : 100 RWF. " +
                    "Balance: 7400 RWF. *EN#",
            )
            assertEquals(Template.MOMO_P2P_SENT, tx.template)
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals(0, bd("2500").compareTo(tx.amount))
            assertEquals("ALICE UWASE", tx.counterparty)
            assertEquals("250780000001", tx.counterpartyPhone)
            assertEquals(kigali("2026-03-02T10:15:20"), tx.timestamp)
            assertEquals(0, bd("100").compareTo(tx.fee))
            assertEquals(0, bd("7400").compareTo(tx.balanceAfter))
        }
    }

    @Nested
    inner class Received {
        private val sample =
            "You have received 150000 RWF from Kwizera P. (*********996) at 2026-12-14 08:18:17 . " +
                "Balance:290605 RWF. FT Id: 32601756225."

        @Test
        fun `extracts all fields`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_RECEIVED, tx.template)
            assertEquals("32601756225", tx.externalId)
            assertEquals(TxKind.INCOME, tx.kind)
            assertEquals(Direction.CREDIT, tx.direction)
            assertEquals(0, bd("150000").compareTo(tx.amount))
            assertEquals("Kwizera P.", tx.counterparty)
            assertEquals("*********996", tx.counterpartyPhone)
            assertEquals(kigali("2026-12-14T08:18:17"), tx.timestamp)
            assertEquals(0, bd("290605").compareTo(tx.balanceAfter))
            assertEquals(0, BigDecimal.ZERO.compareTo(tx.fee))
        }

        @Test
        fun `amounts with commas`() {
            val tx = parsed(sample.replace("150000", "150,000").replace("290605", "290,605"))
            assertEquals(0, bd("150000").compareTo(tx.amount))
            assertEquals(0, bd("290605").compareTo(tx.balanceAfter))
        }

        // Layouts used until Dec 2026, with the sender's message before the balance; names changed.
        @Test
        fun `message from your own I&M account is a transfer from I&M`() {
            val tx = parsed(
                "You have received 40000 RWF from JEAN MUGISHA (*********915) at 2026-10-31 16:33:00. Message from sender: " +
                    "Sender:JEAN MUGISHA,AcctId:12345678002,FSPId:010,FSP:IM Bank. Balance:33503 RWF. FT Id: 31611191866.",
            )
            assertEquals(Template.MOMO_RECEIVED, tx.template)
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals(Wallet.IM_BANK, tx.counterpartyWallet)
            assertEquals("IMBANK", tx.counterpartyBank)
            assertEquals("Sender:JEAN MUGISHA,AcctId:12345678002,FSPId:010,FSP:IM Bank", tx.description)
            assertEquals(0, bd("33503").compareTo(tx.balanceAfter))
            assertEquals("31611191866", tx.externalId)
        }

        @Test
        fun `payout with a short message is income`() {
            val tx = parsed(
                "You have received 124000 RWF from FIDOTECH RWANDA Ltd (*********965) at 2026-11-01 20:58:36. " +
                    "Message from sender: Withdrawal. Balance:93900 RWF. FT Id: 31643468671.",
            )
            assertEquals(TxKind.INCOME, tx.kind)
            assertEquals("FIDOTECH RWANDA Ltd", tx.counterparty)
            assertEquals("Withdrawal", tx.description)
            assertEquals(0, bd("124000").compareTo(tx.amount))
            assertEquals(0, bd("93900").compareTo(tx.balanceAfter))
        }

        @Test
        fun `empty message from the sender`() {
            val tx = parsed(
                "You have received 1714 RWF from SOME GAMES Ltd (*********731) at 2026-10-02 08:33:39. " +
                    "Message from sender: . Balance:0 RWF. FT Id: 30948650726.",
            )
            assertNull(tx.description)
            assertEquals("SOME GAMES Ltd", tx.counterparty)
            assertEquals(0, BigDecimal.ZERO.compareTo(tx.balanceAfter))
            assertEquals("30948650726", tx.externalId)
        }

        @Test
        fun `card offload is money back from MoMo's virtual card, not income`() {
            val tx = parsed(
                "You have received 20000 RWF from MOBILE MONEY RWANDA Limited (*********999) at 2026-04-21 09:41:35. " +
                    "Message from sender: Card offload. Balance:45000 RWF. FT Id: 27400000001.",
            )
            assertEquals(Direction.CREDIT, tx.direction)
            assertEquals(TxKind.REFUND, tx.kind)
            assertEquals("Card offload", tx.description)
            assertEquals("MOBILE MONEY RWANDA Limited", tx.counterparty)
            assertEquals(0, bd("20000").compareTo(tx.amount))
            assertEquals(0, bd("45000").compareTo(tx.balanceAfter))
            assertEquals("MOMO:id:27400000001", tx.dedupKey)
        }
    }

    @Nested
    inner class BankTransfer {
        private val sample =
            "TransactionId: 32600000630 Your payment of 280000 RWF to JEAN MUGISHA at IMBANK with token and ET Id: " +
                "SUCCESSFUL at 2026-12-14T08:46:32.415+02:00.Fee: 20 RWF. Balance 10585 RWF."

        @Test
        fun `to own I&M account is an internal transfer`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_BANK_TRANSFER, tx.template)
            assertEquals("32600000630", tx.externalId)
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals(Wallet.IM_BANK, tx.counterpartyWallet)
            assertEquals(0, bd("280000").compareTo(tx.amount))
            assertEquals("JEAN MUGISHA", tx.counterparty)
            assertEquals("IMBANK", tx.counterpartyBank)
            assertEquals(OffsetDateTime.parse("2026-12-14T08:46:32.415+02:00"), tx.timestamp)
            assertEquals(0, bd("20").compareTo(tx.fee))
            assertEquals(0, bd("10585").compareTo(tx.balanceAfter))
        }

        @Test
        fun `owner name match ignores case and extra spaces`() {
            val tx = parsed(sample, ParserContext(ownerName = "  jean   mugisha "))
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
        }

        @Test
        fun `owner name match ignores word order`() {
            assertEquals(TxKind.INTERNAL_TRANSFER, parsed(sample, ParserContext(ownerName = "Mugisha Jean")).kind)
        }

        @Test
        fun `someone else at IMBANK is an expense`() {
            val tx = parsed(sample.replace("JEAN MUGISHA", "ALICE UWASE"))
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertNull(tx.counterpartyWallet)
        }

        @Test
        fun `no owner name configured is an expense`() {
            assertEquals(TxKind.EXPENSE, parsed(sample, ParserContext(ownerName = null)).kind)
        }

        @Test
        fun `own name at another bank is an expense`() {
            assertEquals(TxKind.EXPENSE, parsed(sample.replace("IMBANK", "BKRW")).kind)
        }

        @Test
        fun `bank named in several words`() {
            val tx = parsed(
                "TransactionId: 32664106539 Your payment of 25000 RWF to ALICE UWASE at EQUITY BANK with token and ET Id: " +
                    "SUCCESSFUL at 2026-12-16T20:09:09.955+02:00.Fee: 20 RWF. Balance 91090 RWF.",
            )
            assertEquals(Template.MOMO_BANK_TRANSFER, tx.template)
            assertEquals("ALICE UWASE", tx.counterparty)
            assertEquals("EQUITYBANK", tx.counterpartyBank)
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals(0, bd("91090").compareTo(tx.balanceAfter))
        }

        @Test
        fun `additional SMS and USSD fee is added to the fee`() {
            val tx = parsed(
                "TransactionId: 32419328666 Your payment of 36000 RWF to ALICE UWASE at EQUITY BANK with token and ET Id: " +
                    "SUCCESSFUL at 2026-12-05T21:26:03.758+02:00.Fee: 20 RWF, Additional Fee: 20 RWF for SMS and USSD. " +
                    "Balance 8928 RWF.",
            )
            assertEquals(0, bd("36000").compareTo(tx.amount))
            assertEquals(0, bd("40").compareTo(tx.fee))
            assertEquals(0, bd("8928").compareTo(tx.balanceAfter))
        }

        @Test
        fun `own name with no bank named is a transfer waiting for its match`() {
            val tx = parsed(
                "TransactionId: 31072168318 Your payment of 40000 RWF to JEAN MUGISHA with token and ET Id: " +
                    "SUCCESSFUL at 2026-10-07T15:49:22.493+02:00.Fee:20 RWF. Balance 8194 RWF.",
            )
            assertEquals("JEAN MUGISHA", tx.counterparty)
            assertNull(tx.counterpartyBank)
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertNull(tx.counterpartyWallet)
            assertEquals(0, bd("20").compareTo(tx.fee))
            assertEquals("31072168318", tx.externalId)
        }
    }

    @Nested
    inner class ReceivedWithSenderInfo {
        // Real layout from 2026-12-19; names changed.
        private val sample =
            "You have received 50000 RWF from JEAN MUGISHA (*********915) on your mobile money account at " +
                "2026-12-19 11:07:34. Message from Sender:JEAN MUGISHA,AcctId:XXXXXXXX002,FSP:IM Bank. " +
                "Your new balance:32446 RWF. Financial Transaction Id: 32720526251."

        @Test
        fun `money from your own I&M account is a transfer from I&M`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_RECEIVED_WITH_SENDER_INFO, tx.template)
            assertEquals(Direction.CREDIT, tx.direction)
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals(Wallet.IM_BANK, tx.counterpartyWallet)
            assertEquals("IMBANK", tx.counterpartyBank)
            assertEquals(0, bd("50000").compareTo(tx.amount))
            assertEquals("JEAN MUGISHA", tx.counterparty)
            assertEquals("*********915", tx.counterpartyPhone)
            assertEquals(kigali("2026-12-19T11:07:34"), tx.timestamp)
            assertEquals(0, bd("32446").compareTo(tx.balanceAfter))
            assertEquals("32720526251", tx.externalId)
            assertEquals("MOMO:id:32720526251", tx.dedupKey)
        }

        @Test
        fun `money from someone else's bank account is income`() {
            val tx = parsed(sample.replace("JEAN MUGISHA", "ALICE UWASE"))
            assertEquals(TxKind.INCOME, tx.kind)
            assertEquals("IMBANK", tx.counterpartyBank)
            assertNull(tx.counterpartyWallet)
        }

        @Test
        fun `your own money from another bank is a transfer from an untracked account`() {
            val tx = parsed(sample.replace("FSP:IM Bank", "FSP:Bank of Kigali"))
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals("BANKOFKIGALI", tx.counterpartyBank)
            assertNull(tx.counterpartyWallet)
        }

        @Test
        fun `phone number can be missing`() {
            val tx = parsed(
                "You have received 50000 RWF from JEAN MUGISHA on your mobile money account at 2026-12-06 13:01:31. " +
                    "Message from Sender:JEAN MUGISHA,AcctId:XXXXXXXX002,FSP:IM Bank. Your new balance:36793 RWF. " +
                    "Financial Transaction Id: 32429284684.",
            )
            assertEquals("JEAN MUGISHA", tx.counterparty)
            assertNull(tx.counterpartyPhone)
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals(Wallet.IM_BANK, tx.counterpartyWallet)
            assertEquals(0, bd("36793").compareTo(tx.balanceAfter))
        }

        @Test
        fun `payout message without a Sender label`() {
            val tx = parsed(
                "You have received 10000 RWF from FIDOTECH RWANDA Ltd (*********965) on your mobile money account at " +
                    "2026-12-16 16:35:16. Message from Withdrawal. Your new balance:126730 RWF. " +
                    "Financial Transaction Id: 32657623170.",
            )
            assertEquals(TxKind.INCOME, tx.kind)
            assertEquals("Withdrawal", tx.description)
            assertEquals(0, bd("126730").compareTo(tx.balanceAfter))
            assertEquals("32657623170", tx.externalId)
        }
    }

    @Nested
    inner class CashOut {
        // Real layouts from 2026-10-16 and 2026-04-14; agent names changed.
        private val sample =
            "You have via agent: PAUL HABIMANA KEZA - (*********160), withdrawn 30000 RWF at 2026-10-16 14:25:24 " +
                "Balance: 7733 RWF. Fee: 600 RWF. FT Id: 31272312594."

        @Test
        fun `extracts all fields`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_CASH_OUT, tx.template)
            assertEquals(Direction.DEBIT, tx.direction)
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals("PAUL HABIMANA KEZA", tx.counterparty)
            assertEquals("*********160", tx.counterpartyPhone)
            assertEquals(0, bd("30000").compareTo(tx.amount))
            assertEquals(0, bd("600").compareTo(tx.fee))
            assertEquals(0, bd("7733").compareTo(tx.balanceAfter))
            assertEquals(kigali("2026-10-16T14:25:24"), tx.timestamp)
            assertEquals("31272312594", tx.externalId)
        }

        @Test
        fun `mixed-case agent name`() {
            val tx = parsed(
                "You have via agent: Eric NDOLI - (*********486), withdrawn 14790 RWF at 2026-04-14 09:15:33 " +
                    "Balance: 542 RWF. Fee: 350 RWF. FT Id: 27304569282.",
            )
            assertEquals("Eric NDOLI", tx.counterparty)
            assertEquals(0, bd("14790").compareTo(tx.amount))
            assertEquals(0, bd("350").compareTo(tx.fee))
            assertEquals(0, bd("542").compareTo(tx.balanceAfter))
        }

        @Test
        fun `no dash before the agent's number`() {
            val tx = parsed(
                "You have via agent: JOHN DOE (*********604), withdrawn 50000 RWF at 2026-07-11 14:02:22 " +
                    "Balance: 14076 RWF. Fee: 1100 RWF. FT Id: 29127224992.",
            )
            assertEquals("JOHN DOE", tx.counterparty)
            assertEquals("*********604", tx.counterpartyPhone)
            assertEquals(0, bd("1100").compareTo(tx.fee))
            assertEquals(0, bd("14076").compareTo(tx.balanceAfter))
        }
    }

    @Nested
    inner class BankDeposit {
        // Real layout used until mid-2026.
        private val sample =
            "*113*R*A bank deposit of 50000 RWF has been added to your mobile money account at 2026-07-13 12:44:34. " +
                "Your NEW BALANCE :72556 RWF. payee.Thank you for using MTN MobileMoney.*EN#"

        @Test
        fun `money pushed in from a bank is a transfer, not a failure`() {
            val tx = parsed(sample)
            assertEquals(Template.MOMO_BANK_DEPOSIT, tx.template)
            assertEquals(Direction.CREDIT, tx.direction)
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals(0, bd("50000").compareTo(tx.amount))
            assertEquals(0, bd("72556").compareTo(tx.balanceAfter))
            assertEquals(kigali("2026-07-13T12:44:34"), tx.timestamp)
            assertNull(tx.externalId)
            assertTrue(tx.dedupKey.startsWith("MOMO:h:"))
        }
    }

    @Nested
    inner class BillPayment {
        // Real layouts from 2026-07 to 2026-12; the electricity token is changed.
        private val cashPower =
            "*162*TxId:29081636204*S*Your payment of 600 RWF to MTN Cash Power with token 12345-67890-11111-22222 " +
                "and ET Id: 12345-67890-11111-22222 5dae4cbb-d245-3a85-b00b-46ec3ae09400 was completed at " +
                "2026-07-09 14:00:46. Fee 0 RWF. Balance: 0 RWF . Message: - Electricity units: 1.4kwH.. *EN#"

        @Test
        fun `electricity keeps its token and units`() {
            val tx = parsed(cashPower)
            assertEquals(Template.MOMO_BILL_PAYMENT, tx.template)
            assertEquals(TxKind.EXPENSE, tx.kind)
            assertEquals("MTN Cash Power", tx.counterparty)
            assertEquals("12345-67890-11111-22222", tx.token)
            assertEquals("Electricity units: 1.4kwH", tx.description)
            assertEquals(0, bd("600").compareTo(tx.amount))
            assertEquals(0, BigDecimal.ZERO.compareTo(tx.fee))
            assertEquals(0, BigDecimal.ZERO.compareTo(tx.balanceAfter))
            assertEquals(kigali("2026-07-09T14:00:46"), tx.timestamp)
            assertEquals("29081636204", tx.externalId)
            assertEquals("MOMO:id:29081636204", tx.dedupKey)
        }

        @Test
        fun `airtime has no token and no message`() {
            val tx = parsed(
                "*162*TxId:30536056827*S*Your payment of 200 RWF to Airtime with token  and ET Id: 30536056827 " +
                    "was completed at 2026-09-13 10:47:24. Fee 0 RWF. Balance: 0 RWF . Message: - -. *EN#",
            )
            assertEquals("Airtime", tx.counterparty)
            assertNull(tx.token)
            assertNull(tx.description)
            assertEquals(0, bd("200").compareTo(tx.amount))
        }

        @Test
        fun `TV subscription`() {
            val tx = parsed(
                "*162*TxId:32480578788*S*Your payment of 22000 RWF to Canalplus with token  and ET Id: 4120918935 " +
                    "was completed at 2026-12-08 18:27:32. Fee 0 RWF. Balance: 23229 RWF . Message: - -. *EN#",
            )
            assertEquals(Template.MOMO_BILL_PAYMENT, tx.template)
            assertEquals("Canalplus", tx.counterparty)
            assertEquals(0, bd("22000").compareTo(tx.amount))
            assertEquals(0, bd("23229").compareTo(tx.balanceAfter))
            assertEquals(kigali("2026-12-08T18:27:32"), tx.timestamp)
            assertEquals("32480578788", tx.externalId)
        }
    }

    @Nested
    inner class Overdraft {
        // Real MoMoAdvance layouts from 2026-12-19; names, phone number and account changed.
        private val payment =
            "*165*S*1500 RWF transferred to ALICE UWASE (250780000001) at 2026-12-19 02:02:52 .Fee: 100RWF." +
                "Balance: 0RWF.Dial *182*1*3# and send money abroad *EN#"
        private val used =
            "You have used 1600 RWF on FRI:1234567/MM with access fee 52 RWF on 2026-12-19 02:02:52 from MoMoAdvance. " +
                "Your available overdraft balance is 13090 RWF. Financial transaction id: 32714854448."
        private val repaid =
            "The amount 17554 RWF has been repaid from your account FRI:1234567/MM on 2026-12-19 11:07:34. " +
                "Financial transaction id: 32720526251."
        private val credit =
            "You have received 50000 RWF from JEAN MUGISHA (*********915) on your mobile money account at " +
                "2026-12-19 11:07:34. Message from Sender:JEAN MUGISHA,AcctId:XXXXXXXX002,FSP:IM Bank. " +
                "Your new balance:32446 RWF. Financial Transaction Id: 32720526251."

        @Test
        fun `using the overdraft is a transfer into MoMo with an access fee`() {
            val tx = parsed(used)
            assertEquals(Wallet.MOMO_ADVANCE, tx.wallet)
            assertEquals(Template.MOMO_ADVANCE_USED, tx.template)
            assertEquals(Direction.DEBIT, tx.direction)
            assertEquals(TxKind.INTERNAL_TRANSFER, tx.kind)
            assertEquals(Wallet.MOMO, tx.counterpartyWallet)
            assertEquals(0, bd("1600").compareTo(tx.amount))
            assertEquals(0, bd("52").compareTo(tx.fee))
            assertEquals(0, bd("13090").compareTo(tx.overdraftAvailable))
            assertNull(tx.balanceAfter)
            assertEquals(kigali("2026-12-19T02:02:52"), tx.timestamp)
            assertEquals("32714854448", tx.externalId)
            assertEquals("MOMO_ADVANCE:id:32714854448", tx.dedupKey)
        }

        @Test
        fun `a payment that empties the wallet is covered by the overdraft message in the same second`() {
            val pay = parsed(payment)
            val use = parsed(used)
            assertEquals(Template.MOMO_P2P_SENT, pay.template)
            assertEquals("ALICE UWASE", pay.counterparty)
            assertEquals(0, BigDecimal.ZERO.compareTo(pay.balanceAfter))
            assertEquals(pay.timestamp, use.timestamp)
            // The overdraft paid the transfer and its fee: 1500 + 100.
            assertEquals(0, (pay.amount + pay.fee).compareTo(use.amount))
        }

        @Test
        fun `repayment is a transfer back, linked to the money that paid it`() {
            val repay = parsed(repaid)
            val incoming = parsed(credit)
            assertEquals(Wallet.MOMO_ADVANCE, repay.wallet)
            assertEquals(Template.MOMO_ADVANCE_REPAID, repay.template)
            assertEquals(Direction.CREDIT, repay.direction)
            assertEquals(TxKind.INTERNAL_TRANSFER, repay.kind)
            assertEquals(Wallet.MOMO, repay.counterpartyWallet)
            assertEquals(0, bd("17554").compareTo(repay.amount))
            assertEquals(0, BigDecimal.ZERO.compareTo(repay.fee))
            assertEquals(incoming.externalId, repay.linkedExternalId)
            assertEquals(incoming.timestamp, repay.timestamp)
            // The wallet was at 0: 50000 received - 17554 repaid = the 32446 balance MoMo reports.
            assertEquals(0, (incoming.amount - repay.amount).compareTo(incoming.balanceAfter))
        }

        @Test
        fun `repayment and the credit share an id but are not duplicates`() {
            assertEquals(parsed(repaid).externalId, parsed(credit).externalId)
            assertNotEquals(parsed(repaid).dedupKey, parsed(credit).dedupKey)
        }
    }

    @Nested
    inner class Skipped {
        @Test
        fun `failed transaction is ignored`() {
            val failed = "*143*R*Y'ello, the transaction with amount 10000 RWF for FIDOTECH RWANDA Ltd with message:  " +
                "failed at 2026-12-13 15:44:20 .Please Contact MobileMoney HelpLine for Assistance." +
                "Thank you for using MTN MobileMoney.*EN#"
            assertEquals(ParseResult.Ignored(IgnoreReason.FAILED), engine.parse(sms(failed), ctx))
        }

        @Test
        fun `pending transaction is ignored`() {
            val pending = "Your payment of 5,000 RWF to Shop 1 is pending approval. Dial *182*7*1# to approve the transaction."
            assertEquals(ParseResult.Ignored(IgnoreReason.PENDING), engine.parse(sms(pending), ctx))
        }

        @ParameterizedTest
        @ValueSource(
            strings = [
                "Your MoMo OTP is 123456. Do not share it with anyone.",
                "Your one-time code is 4821. It expires in 5 minutes.",
            ],
        )
        fun `OTP is ignored`(body: String) {
            assertEquals(ParseResult.Ignored(IgnoreReason.OTP), engine.parse(sms(body), ctx))
        }

        @Test
        fun `promo is ignored`() {
            val promo = "Y'ello! Get 2GB for 1,000 RWF. Dial *345# now *EN#"
            assertEquals(ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO), engine.parse(sms(promo), ctx))
        }

        // The bundle itself is paid by its own "*162*TxId:...*S*Your payment of ..." message.
        @ParameterizedTest
        @ValueSource(
            strings = [
                "Y'ello, The linked account at somebank.bank has been removed.*EN#",
                "*143*S*Your preapproval with identity 123456789 was canceled.Thank you for using MTN MobileMoney.*EN#",
                "Yello!You have successfully activated 5000Frw=7168MB worth 5,000 RWF",
            ],
        )
        fun `account notices are ignored`(body: String) {
            assertEquals(ParseResult.Ignored(IgnoreReason.PROMO_OR_INFO), engine.parse(sms(body), ctx))
        }

        @Test
        fun `unknown transaction format goes to review`() {
            val unknown = "TxId:999 Cash out of 10,000 RWF at Agent 4455 done. Balance 3,000 RWF."
            assertInstanceOf(ParseResult.Unrecognized::class.java, engine.parse(sms(unknown), ctx))
        }
    }

    @Test
    fun `notification text parses the same as SMS`() {
        val body = "You have received 150000 RWF from Kwizera P. (*********996) at 2026-12-14 08:18:17 . " +
            "Balance:290605 RWF. FT Id: 32601756225."
        val viaSms = parsed(body)
        val viaNotification = engine.parse(
            RawMessage(SourceChannel.NOTIFICATION, body, sender = "com.google.android.apps.messaging"),
            ctx,
        )
        assertEquals(viaSms, (viaNotification as ParseResult.Parsed).transaction)
    }
}
