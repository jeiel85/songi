package com.jeiel85.songi.core

/** What is bought for the shed with coins, for every run to come. */
enum class Gear(val most: Int, private val price: Int, private val dearer: Int) {
    /** The dotted line shows more of the way. */ SPYGLASS(4, 40, 40),
    /** The basket can be shaken more often. */ APRON(5, 40, 45),
    /** For so many guests the vine waits a shot longer. */ ALMANAC(6, 50, 40),
    /** Big fruit bursts wider. */ STRAP(5, 60, 50),
    /** A run begins with so many tools. */ KEEPSAKE(3, 150, 200);
    fun cost(level: Int) = price + dearer * level
}

/** How many different guests there are. */
const val GUESTS = 18

/** What is kept between runs. It is written as one line: `2;best;stage;runs;coins;gear,…;guests,…`, where the last says how often each guest was served. */
class Save(line: String = "") {
    var best = 0; private set
    /** The most guests served in a run, and the one after. */
    var stage = 0; private set
    var runs = 0; private set
    var coins = 0; private set
    val gear = IntArray(Gear.entries.size)
    val guests = IntArray(GUESTS)

    init {
        val p = line.split(";")
        fun numbers(s: String, n: Int, most: (Int) -> Int) = s.split(",").map { it.toIntOrNull() ?: -1 }.takeIf { it.size == n && it.withIndex().all { (i, v) -> v in 0..most(i) } }
        if (p.size == 7 && p[0] == "2") {
            val whole = p.subList(1, 5).map { it.toIntOrNull() ?: -1 }; val g = numbers(p[5], gear.size) { Gear.entries[it].most }; val f = numbers(p[6], guests.size) { 1_000_000 }
            // (All or nothing: a line that makes no sense is not half believed.)
            if (whole.all { it >= 0 } && g != null && f != null) { best = whole[0]; stage = whole[1]; runs = whole[2]; coins = whole[3]; g.forEachIndexed { i, v -> gear[i] = v }; f.forEachIndexed { i, v -> guests[i] = v } }
        }
    }
    operator fun get(g: Gear) = gear[g.ordinal]
    val line get() = "2;$best;$stage;$runs;$coins;${gear.joinToString(",")};${guests.joinToString(",")}"
    val met get() = guests.count { it > 0 }

    /** Buys the next level, if there is one and enough coins. */
    fun buy(g: Gear): Boolean {
        val l = this[g]; if (l >= g.most || coins < g.cost(l)) return false
        coins -= g.cost(l); gear[g.ordinal]++; return true
    }
    /** A guest went home content. Says whether it was the first time. */
    fun serve(guest: Int): Boolean { guests[guest]++; return guests[guest] == 1 }
    fun earn(coins: Int) { this.coins = (this.coins + coins).coerceAtMost(9_999_999) }
    /** A run is over. Says whether it beat the best score there was. */
    fun note(score: Int, stage: Int): Boolean { val beat = runs > 0 && score > best; runs++; best = maxOf(best, score); this.stage = maxOf(this.stage, stage); return beat }
    fun wipe() { best = 0; stage = 0; runs = 0; coins = 0; gear.fill(0); guests.fill(0) }

    /** Who comes at a stage: one not met yet while there are any, else any, but never the one before; the same for the same run and stage. */
    fun next(seed: Int, stage: Int, last: Int = -1): Int {
        val r = kotlin.random.Random(seed * 31 + stage); val left = guests.indices.filter { guests[it] == 0 && it != last }; val any = guests.indices.filter { it != last }
        return if (left.isNotEmpty() && (stage <= 2 || r.nextInt(3) > 0)) left[if (stage <= 2) 0 else r.nextInt(left.size)] else any[r.nextInt(any.size)]
    }
}
