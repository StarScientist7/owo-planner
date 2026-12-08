package com.owo.planner

// What Planner's OWO says. Short, warm, encouraging; never pushy, never guilt-tripping.
// Facts are well-established ones only: OWO must never teach anyone something false.

import kotlin.random.Random

object OwoLines {
    private fun pick(vararg s: String) = s[Random.nextInt(s.size)]
    private fun cut(t: String, n: Int) = t.trim().let { if (it.length <= n) it else it.take(n - 1).trimEnd(' ', ',', '.') + "…" }
    /** the user's first name, short enough for a bubble ("" if they skipped it) */
    private fun first(name: String) = cut(name.trim().split(" ").firstOrNull().orEmpty(), 12)
    private fun hi(name: String, s: String) = if (first(name).isEmpty()) s else "$s, ${first(name)}"

    fun step(left: Int) = when (left) {
        0 -> pick("last step! goal complete ✨", "every step ticked. that's the goal!")
        1 -> pick("one step to go!", "almost there: one left")
        else -> pick("one step closer ✓", "nice! $left to go", "tick! keep going", "progress ✓")
    }
    fun add(title: String) = pick("new goal: “${cut(title, 22)}”. let's go!", "“${cut(title, 22)}”, noted ✍", "a fresh page. you've got this")
    fun done(title: String, name: String) = pick("you did it! “${cut(title, 22)}” ✨", "${hi(name, "well done")}! 🎉", "goal complete. proud of you ✨")
    fun streak(n: Int, unit: String) = when {
        n <= 1 -> pick("day one! every streak starts here 🔥", "the first spark 🔥")
        else -> pick("$n ${unit}s in a row 🔥", "streak: $n ${unit}s. keep it warm 🔥", "$n and counting 🔥")
    }
    fun keep(title: String) = pick("a new keepsake: $title ✨", "$title is yours now ✨", "look! you earned $title")
    fun deleted() = pick("gone. tap UNDO if you didn't mean it", "cleared away")

    fun morning(name: String) = pick(hi(name, "good morning") + " ☀", "a fresh day. what's the first step?", hi(name, "morning") + "! one small step today?")
    fun evening(name: String) = pick(hi(name, "good evening"), "how did today go?", "one more step before bed?")
    fun late(name: String) = pick("still up? rest counts too 🌙", hi(name, "go to sleep") + " 🌙", "big plans? sleep on them 🌙")
    fun none() = pick("a blank page! tap + for your first goal", "no goals yet. start small: tap +")

    fun tap() = pick("hi!", "plotting something?", "OWO at your service!", "one step at a time", "o w o")
    fun wake() = pick("I was NOT asleep 👀", "huh? I was just resting my eyes", "five more pages…")
    fun drop() = pick("wheee!", "whoa, careful!", "my glasses!", "again! again!")

    fun fact() = "did you know? " + FACTS[Random.nextInt(FACTS.size)]
    /** now and then, instead of a fact: a nudge towards the help links */
    fun hint() = pick("psst! every tab has a ? link at the very bottom. tap it and I'll show you around",
        "stuck? scroll to the bottom of any tab and tap ? for a mini tour",
        "fun fact: I give mini tours! tap ? at the bottom of a tab")
    private val FACTS = listOf(
        "in a UCL study, a new habit took about 66 days on average to stick.",
        "reviewing over several days beats cramming the night before.",
        "sleep helps your brain hold on to what you learned that day.",
        "the Pomodoro technique works in 25-minute blocks with short breaks.",
        "“kaizen” is Japanese for steady improvement through small changes.",
        "some bamboo can grow almost a metre in a single day.",
        "a seed's very first root is called the radicle.",
        "Leonardo da Vinci's surviving notebooks fill thousands of pages.",
        "Edison's team tested thousands of materials for the light bulb filament.",
        "the first Harry Potter book was turned down by a dozen publishers.",
        "the Great Wall of China was built over many centuries, bit by bit.",
        "your brain uses about a fifth of your body's energy.",
        "a marathon is 42.195 km, run one step at a time.",
        "Everest climbers rest at camps on the way up to get used to the altitude.",
        "breaking a big task into small steps makes it easier to start.",
        "writing a task down frees your mind from having to remember it.",
        "short walks can help you think more creatively.",
        "the oldest known written stories are over 4,000 years old.",
    )
}
