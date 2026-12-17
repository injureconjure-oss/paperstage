package app.paper.stickers

/**
 * Поиск стикеров по словам: понимает формы слов (звезда — звёзды), синонимы (кот — кошка — cat),
 * не различает «е» и «ё» и ставит точные совпадения выше. Чистый Kotlin, без Android.
 */
object StickerSearch {
    private val endings = listOf(
        "иями", "ями", "ами", "ого", "его", "ому", "ему", "ыми", "ими", "ьев", "ья", "ьи", "ах", "ях", "ов", "ев", "ей", "ом", "ем",
        "ам", "ям", "ую", "юю", "ая", "яя", "ое", "ее", "ые", "ие", "ый", "ий", "ой", "ых", "их", "ым", "им",
        "а", "я", "о", "е", "ы", "и", "у", "ю", "ь", "й"
    )

    /** Слова из одной строки считаются одним и тем же. */
    private val synonymGroups = listOf(
        "кот кошка кошек котик котенок котята cat kitten", "собака пес песик щенок dog puppy", "медведь мишка медвежонок bear teddy",
        "птица птичка bird", "бабочка butterfly мотылек moth", "рыба рыбка fish", "пчела пчелка bee", "краб crab", "заяц зайка кролик rabbit bunny",
        "лягушка frog", "ракушка раковина shell", "сердце сердечко heart", "звезда звездочка star", "луна месяц moon", "солнце солнышко sun",
        "цветок цветы цветочек flower", "роза розочка rose", "лист листок листик листочек leaf", "гриб грибок грибочек mushroom",
        "дерево деревья tree", "елка ель", "яблоко яблочко apple", "клубника земляника strawberry", "вишня черешня cherry", "лимон lemon",
        "торт тортик пирожное cake", "печенье печенька cookie", "пончик donut", "мороженое эскимо пломбир icecream", "конфета конфетка candy",
        "кофе coffee", "чай tea", "чашка кружка cup mug", "напиток drink", "газировка лимонад soda", "еда еды food", "овощ овощи vegetable",
        "фрукт фрукты fruit", "пицца pizza", "бургер гамбургер burger", "суши ролл роллы sushi", "хлеб тост bread", "сыр cheese",
        "глаз глаза глазик eye", "губы рот lips", "рука ладонь hand", "лицо личико face", "череп skull", "скелет skeleton", "ангел angel",
        "ключ ключик key", "замок замочек lock", "часы часики clock watch", "деньги купюра монета доллар money",
        "письмо конверт почта envelope mail", "кола кока cola coke", "спрайт sprite", "фанта fanta", "пепси pepsi", "марка stamp", "открытка postcard", "печать сургуч штамп seal wax",
        "пуговица пуговка button", "скрепка зажим clip", "булавка pin", "кнопка пин", "ножницы scissors", "бумага бумажка paper",
        "скотч лента ленточка tape ribbon", "бант бантик bow", "камера фотоаппарат camera", "фото фотография снимок photo",
        "пластинка винил vinyl", "кассета cassette", "диск cd", "музыка music", "книга книжка book", "машина машинка авто автомобиль car",
        "дом домик house", "подарок gift present", "свеча свечка candle", "снег снежинка snow", "кольцо колечко ring", "корона crown",
        "украшение брошь кулон подвеска jewelry", "гирлянда огоньки", "игрушка toy", "новогодний рождество рождественский christmas xmas",
        "красный red", "розовый pink", "оранжевый orange", "желтый yellow", "зеленый изумрудный green", "синий blue", "голубой бирюзовый",
        "фиолетовый сиреневый лиловый purple violet", "коричневый brown", "белый white", "черный black", "серый grey gray",
        "золотой золотистый gold", "серебряный серебристый silver"
    )

    private val latin: Map<Char, String> = "абвгдезийклмнопрстуфх".toList()
        .zip(listOf("a", "b", "v", "g", "d", "e", "z", "i", "y", "k", "l", "m", "n", "o", "p", "r", "s", "t", "u", "f", "x")).toMap()

    private val letterWords = setOf("буква", "letter", "цифра")
    private val stopWords = setOf("и", "в", "на", "с", "со", "из", "для", "под", "the", "a", "of", "with")

    internal class Word(val text: String, val stem: String)
    class Doc internal constructor(internal val name: List<Word>, internal val rest: List<Word>)

    private fun words(s: String): List<String> =
        s.lowercase().replace('ё', 'е').split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }

    /** Отрезает окончание, оставляя не меньше трёх букв. */
    fun stem(w: String): String {
        if (w.any { it in 'а'..'я' }) {
            val e = endings.firstOrNull { w.length - it.length >= 3 && w.endsWith(it) } ?: return w
            return w.dropLast(e.length)
        }
        return if (w.length > 3 && w.endsWith("s") && !w.endsWith("ss")) w.dropLast(1) else w
    }

    private val synonyms: Map<String, Set<String>> = HashMap<String, MutableSet<String>>().also { map ->
        for (g in synonymGroups) {
            val stems = words(g).map { stem(it) }
            for (s in stems) map.getOrPut(s) { HashSet() }.addAll(stems)
        }
    }

    fun doc(name: String, category: String, tags: List<String>): Doc {
        fun w(s: String) = words(s).map { Word(it, stem(it)) }
        return Doc(w(name), w(category + " " + tags.joinToString(" ")))
    }

    private fun score(q: String, qs: String, w: Word): Int = when {
        w.text == q -> 100
        q.length < 2 -> 0
        w.stem == qs -> 80
        synonyms[qs]?.contains(w.stem) == true -> 60
        w.text.startsWith(q) && !(q.length <= 3 && qs in synonyms) -> 40         // слово ещё не дописано (но «кот» — не «котлета»)
        w.text.length >= 4 && q.length - w.text.length <= 3 && q.startsWith(w.text) -> 30   // сургучный -> сургуч
        else -> 0
    }

    /** Подходящие элементы, лучшие первыми; при равенстве сохраняется исходный порядок. */
    fun <T> filter(items: List<T>, query: String, docOf: (T) -> Doc): List<T> {
        val typed = words(query)
        if (typed.isEmpty()) return items
        // предлоги не ищем; одна буква сразу после слова «буква» — это сама буква (в наборе они латинские: «буква м» → M)
        val terms = typed.mapIndexedNotNull { i, t ->
            when {
                t.length == 1 && i > 0 && typed[i - 1] in letterWords -> latin[t[0]] ?: t
                t in stopWords -> null
                else -> t
            }
        }.ifEmpty { typed }
        val stems = terms.map { stem(it) }

        val found = ArrayList<Pair<T, Int>>()
        for (item in items) {
            val d = docOf(item)
            var total = 0
            var ok = true
            for (i in terms.indices) {
                var best = 0
                for (w in d.name) { val s = score(terms[i], stems[i], w); if (s > 0) best = maxOf(best, s + 50) }   // название важнее тегов
                for (w in d.rest) best = maxOf(best, score(terms[i], stems[i], w))
                if (best == 0) { ok = false; break }
                total += best
            }
            if (ok) found.add(item to total)
        }
        if (found.isNotEmpty()) return found.sortedByDescending { it.second }.map { it.first }

        // совсем ничего: ищем кусок слова где угодно (по одной-двум буквам это дало бы мусор)
        if (terms.any { it.length < 3 }) return emptyList()
        return items.filter { item -> val d = docOf(item); terms.all { t -> d.name.any { it.text.contains(t) } || d.rest.any { it.text.contains(t) } } }
    }
}
