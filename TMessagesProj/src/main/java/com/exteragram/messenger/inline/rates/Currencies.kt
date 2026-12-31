/*

 This is the source code of exteraGram for Android.

 We do not and cannot prevent the use of our code,
 but be respectful and credit the original author.

 Copyright @exteraGram, 2022-2026

 Licensed under the GNU GPL v. 3 or later, with the additional terms
 in ADDITIONAL_TERMS.md at the root of the repository.

*/

package com.exteragram.messenger.inline.rates

import com.exteragram.messenger.inline.math.MathUnit

import java.util.Currency
import java.util.Locale

object Currencies {

    const val FALLBACK = "USD"
    const val STARS = "XTR"
    const val GRAM = "GRAM"

    private val symbols = mapOf(
        '$' to "USD",
        '€' to "EUR",
        '₽' to "RUB",
        '£' to "GBP",
        '¥' to "JPY",
        '₸' to "KZT",
        '₴' to "UAH",
        '₺' to "TRY",
        '₹' to "INR",
        '₪' to "ILS",
        '₩' to "KRW",
        '₾' to "GEL",
        '₼' to "AZN",
        '֏' to "AMD",
        '₫' to "VND",
        '฿' to "THB",
        '₱' to "PHP",
        '₦' to "NGN",
        '₿' to "BTC",
        '⭐' to STARS,
        '★' to STARS
    )

    private val labels: Map<String, String> = symbols.entries
        .filter { it.value != "BTC" && it.key != '★' }
        .associate { it.value to it.key.toString() }

    private val lowercaseCodes = setOf(
        "usd", "eur", "rub", "gbp", "kzt", "uah", "byn", "cny", "jpy", "pln", "czk", "aed", "inr", "ils",
        "chf", "cad", "aud", "uzs", "kgs", "azn", "krw", "thb", "vnd", "sgd", "hkd", "brl", "mxn", "sek",
        "huf", "btc", "eth", "usdt", "xtr"
    )

    private val conversions = setOf("в", "у", "to", "in")

    private val words: Map<String, String> = buildMap {
        fun add(code: String, vararg forms: String) = forms.forEach { put(it, code) }
        add(
            "USD", "доллар", "доллара", "долларов", "доллары", "долларах", "доллару", "долларом", "долларам", "долларами", "долл",
            "бакс", "бакса", "баксов", "баксы", "баксах", "баксом", "баксам", "баксами", "dollar", "dollars", "buck", "bucks",
            "долар", "долара", "доларів", "долари", "доларах", "долару", "доларом", "доларам", "доларами", "дол", "баксів", "бакси"
        )
        add("EUR", "евро", "euro", "euros", "євро")
        add(
            "RUB", "рубль", "рубля", "рублей", "рубли", "рублях", "рублю", "рублём", "рублем", "рублям", "рублями", "руб", "р",
            "ruble", "rubles", "rouble", "roubles", "рублі", "рублів"
        )
        add(
            "GBP", "фунт", "фунта", "фунтов", "фунты", "фунтах", "фунтом", "фунтам", "фунтами",
            "фунти", "фунтів"
        )
        add("KZT", "тенге", "tenge")
        add(
            "BYN", "бун", "буна", "бунов", "буны", "бунах", "буну", "буном", "бунам", "бунами",
            "бунів", "буни"
        )
        add(
            "UAH", "гривна", "гривны", "гривен", "гривнах", "гривну", "гривной", "гривне", "гривнам", "гривнами", "грн",
            "hryvnia", "hryvnias", "hryvnya", "hryvnyas",
            "гривня", "гривні", "гривень", "гривнях", "гривню", "гривнею", "гривням", "гривнями"
        )
        add(
            "CNY", "юань", "юаня", "юаней", "юани", "юанях", "юаню", "юанем", "юаням", "юанями", "yuan", "yuans", "renminbi",
            "юані", "юанів"
        )
        add(
            "JPY", "иена", "иены", "иен", "иенах", "иену", "иеной", "иенам", "иенами",
            "йена", "йены", "йен", "йенах", "йену", "йеной", "йенам", "йенами", "yen",
            "єна", "єни", "єн", "єнах", "єну", "єною", "єнам", "єнами"
        )
        add(
            "TRY", "лира", "лиры", "лир", "лирах", "лиру", "лирой", "лирам", "лирами", "lira", "liras", "lire",
            "ліра", "ліри", "лір", "лірах", "ліру", "лірою", "лірам", "лірами"
        )
        add(
            "PLN", "злотый", "злотого", "злотых", "злотые", "злотым", "злотыми", "zloty", "zlotys", "zł", "złoty", "złote", "złotych",
            "злотий", "злоті", "злотих", "злотим", "злотими"
        )
        add(
            "CZK", "kč", "крона", "кроны", "крон", "кронах", "кроне", "крону", "кроной", "кронам", "кронами",
            "коруна", "коруны", "корун", "корунах", "коруне", "коруну", "коруной", "корунам", "корунами",
            "koruna", "koruny", "korun", "korunas",
            "крони", "кроні", "кроною", "коруни", "коруні", "коруною"
        )
        add(
            "INR", "рупия", "рупии", "рупий", "рупиях", "рупию", "рупией", "рупиям", "рупиями", "rupee", "rupees",
            "рупія", "рупії", "рупій", "рупіях", "рупію", "рупією", "рупіям", "рупіями"
        )
        add(
            "ILS", "шекель", "шекеля", "шекелей", "шекели", "шекелях", "шекелем", "шекелям", "шекелями", "shekel", "shekels",
            "шекелі", "шекелів"
        )
        add(
            "CHF", "франк", "франка", "франков", "франки", "франках", "франком", "франкам", "франками", "franc", "francs",
            "франків"
        )
        add(
            "AED", "дирхам", "дирхама", "дирхамов", "дирхамы", "дирхамах", "дирхамом", "дирхамам", "дирхамами", "dirham", "dirhams",
            "дирхами", "дирхамів"
        )
        add("THB", "бат", "бата", "батов", "баты", "батах", "батом", "батам", "батами", "baht", "бати", "батів")
        add("GEL", "лари", "lari", "ларі")
        add("AMD", "драм", "драма", "драмов", "драмы", "драмах", "драмам", "драмами", "dram", "drams", "драми", "драмів")
        add("UZS", "сум", "сума", "сумов", "сумы", "сумах", "сумам", "сумами", "сумів")
        add("KGS", "сом", "сома", "сомов", "сомы", "сомах", "сомам", "сомами", "som", "соми", "сомів")
        add(
            "BTC", "биткоин", "биткоина", "биткоинов", "биткоины", "биткоинах", "биткоином", "биткоинам", "биткоинами",
            "биткойн", "биткойна", "биткойнов", "биткойны", "биткойнах", "bitcoin", "bitcoins",
            "біткоїн", "біткоїна", "біткоїни", "біткоїнів", "біткоїнах", "біткойн", "біткойна", "біткойни", "біткойнів"
        )
        add("ETH", "эфириум", "эфириума", "эфириумов", "эфириумах", "ethereum", "ether", "ефіріум", "ефіріуму", "ефіріумів")
        add(
            GRAM, "gram", "grams", "грам", "грама", "грамов", "грамы", "грамах",
            "ton", "тон", "тона", "тонов", "тонах", "toncoin", "toncoins", "тонкоин", "тонкоина", "тонкоинов",
            "тонкоїн", "тонкоїна", "тонкоїнів"
        )
        add("USDT", "tether")
        add(
            STARS, "звезда", "звезды", "звёзды", "звезд", "звёзд", "звездах", "звёздах", "звездами", "звёздами",
            "звезду", "звездой", "звёздой", "звездам", "звёздам", "star", "stars",
            "старс", "старса", "старсов", "старсы", "старсах",
            "зірка", "зірки", "зірок", "зірках", "зірку", "зіркою", "зіркам", "зірками"
        )
    }

    private val qualifiers: Map<String, Pair<String, String>> = buildMap {
        fun add(base: String, code: String, vararg forms: String) = forms.forEach { put(it, base to code) }
        add(
            "RUB", "BYN", "белорусский", "белорусского", "белорусских", "белорусские", "белорусскому", "белорусским",
            "белорусскими", "белорусском", "білоруський", "білоруського", "білоруських", "білоруські",
            "білоруському", "білоруським", "білоруськими", "belarusian"
        )
        add(
            "CZK", "CZK", "чешская", "чешской", "чешских", "чешские", "чешскую", "чешским", "чешскими",
            "чешском", "чеська", "чеської", "чеських", "чеські", "чеську", "чеською", "чеським", "чеськими", "czech"
        )
    }

    val symbolChars: Set<Char> = symbols.keys

    fun isConversion(word: String): Boolean = word.lowercase(Locale.ROOT) in conversions

    fun isWord(word: String): Boolean = word.lowercase(Locale.ROOT) in words

    fun symbol(c: Char, rates: CurrencyRates): MathUnit? {
        val code = symbols[c] ?: return null
        return if (rates.supports(code)) MathUnit(code, if (code == STARS) label(code) else c.toString()) else null
    }

    fun word(word: String, rates: CurrencyRates): MathUnit? {
        val lower = word.lowercase(Locale.ROOT)
        val alias = words[lower]
        val code = when {
            alias != null -> alias
            word.all { it in 'A'..'Z' } -> word
            lower in lowercaseCodes -> lower.uppercase(Locale.ROOT)
            else -> return null
        }
        if (!rates.supports(code)) {
            return null
        }
        return MathUnit(code, if (alias != null) label(code) else code)
    }

    fun isQualifier(word: String): Boolean = word.lowercase(Locale.ROOT) in qualifiers

    fun qualified(adjective: String, word: String, rates: CurrencyRates): MathUnit? {
        val (base, code) = qualifiers[adjective.lowercase(Locale.ROOT)] ?: return null
        if (words[word.lowercase(Locale.ROOT)] != base || !rates.supports(code)) {
            return null
        }
        return MathUnit(code, label(code))
    }

    fun unit(code: String): MathUnit = MathUnit(code, label(code))

    fun sign(code: String): String? = labels[code]

    fun fractionDigits(code: String): Int = if (code == STARS) 0 else try {
        Currency.getInstance(code).defaultFractionDigits
    } catch (e: IllegalArgumentException) {
        -1
    }

    private fun label(code: String): String = labels[code] ?: code
}
