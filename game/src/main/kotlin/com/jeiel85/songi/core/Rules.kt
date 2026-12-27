package com.jeiel85.songi.core

/** The fruits, small to big. Two of a kind that touch in the basket become one of the next. The first six also grow on the vine. */
enum class Fruit { BLUEBERRY, CHERRY, LIME, TANGERINE, LEMON, PEACH, PEAR, MELON, WATERMELON }

/** Every number that decides how the game feels. Lengths are in fruits of the vine: one is 1 across, the screen is 10 wide, y goes up from the bottom of the basket. */
object Rules {
    const val WIDE = 10f
    const val COLS = 10
    const val R = .5f
    const val ROW = .866f
    /** The branch the vine hangs from. */
    const val TOP = 18f
    /** A fruit of the vine whose middle is lower than this ends the run. */
    const val LINE = 7.6f
    const val SLING_X = 5f
    const val SLING_Y = 6.1f
    /** The upper edge of the basket. */
    const val RIM = 4.7f
    const val SPEED = 27f
    /** A shot moves in steps of this length, whatever the frame rate: so the dotted line and the shot agree. */
    const val STEP = .06f
    /** Half the width of each kind in the basket. */
    val SIZE = floatArrayOf(.34f, .42f, .52f, .64f, .78f, .94f, 1.12f, 1.33f, 1.58f)
    val WORTH = intArrayOf(5, 10, 20, 40, 80, 160, 320, 640, 1280)
    /** From this kind on, a fruit of the basket can be put in the sling. */
    const val HEAVY = 5
    const val REACH = 1.55f
    const val GROW = .55f
    const val GRAVITY = -34f
    /** Merges that follow one another this closely are a chain. */
    const val LINKED = .4f
    /** How long a fruit is in the basket before it can merge: that makes chains go off one after another. */
    const val RIPENS = .14f
    fun kinds(stage: Int) = when { stage < 3 -> 4; stage < 8 -> 5; else -> 6 }
    fun rows(stage: Int) = (5 + (stage + 1) / 3).coerceAtMost(8)
    /** How much of a new row is dry knots. */
    fun knots(stage: Int) = (.03f + (stage - 4) * .012f).coerceAtMost(.3f)
    /** Rows that come down when an order is filled. */
    fun harvest(stage: Int) = when { stage < 8 -> 3; stage < 14 -> 2; else -> 1 }
    /** Rows that the vine comes lower at a time. */
    fun drop(stage: Int) = if (stage < 17) 1 else 2
    /** Shots until the vine comes lower. */
    fun patience(stage: Int) = when { stage == 1 -> 6; stage < 5 -> 4; stage < 9 -> 3; stage < 15 -> 2; else -> 1 }
}
